package com.widjett.app.data

// WidJett LAN Sync Repository
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.widjett.app.data.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Handles all communication with the WidJett desktop sync server.
 * On every call it first tries the network; failures are silent so the
 * rest of the app stays fully functional offline.
 */
class SyncRepository(
    private val context: Context,
    private val db: WidJettDatabase
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("widjett_sync", Context.MODE_PRIVATE)
    private val gson = Gson()

    // ── Config persistence ─────────────────────────────────────────────────────

    fun loadConfig(): SyncConfig {
        return SyncConfig(
            ip       = prefs.getString("ip", "") ?: "",
            port     = prefs.getInt("port", 7788),
            token    = prefs.getString("token", "") ?: "",
            lastSyncTs = prefs.getLong("last_sync_ts", 0L)
        )
    }

    fun getKnownIps(): List<String> {
        val raw = prefs.getString("known_ips_csv", "") ?: ""
        val list = raw.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() && it != "127.0.0.1" }
            .toMutableList()

        // Backward compatibility: migrate old SharedPreferences StringSet if present
        try {
            val oldSet = prefs.getStringSet("known_ips", null)
            if (!oldSet.isNullOrEmpty()) {
                for (ip in oldSet) {
                    val trimmed = ip.trim()
                    if (trimmed.isNotBlank() && trimmed != "127.0.0.1" && trimmed !in list) {
                        list.add(trimmed)
                    }
                }
                prefs.edit().remove("known_ips").putString("known_ips_csv", list.joinToString(",")).apply()
            }
        } catch (e: Exception) {}
        return list
    }

    fun addKnownIps(ips: Collection<String>) {
        val current = getKnownIps().toMutableList()
        var changed = false
        for (ip in ips) {
            val trimmed = ip.trim()
            if (trimmed.isNotBlank() && trimmed != "127.0.0.1" && !trimmed.startsWith("169.254.") && trimmed !in current) {
                current.add(trimmed)
                changed = true
            }
        }
        if (changed) {
            prefs.edit().putString("known_ips_csv", current.joinToString(",")).apply()
        }
    }

    fun addKnownIp(ip: String) {
        addKnownIps(listOf(ip))
    }

    fun saveConfig(config: SyncConfig) {
        prefs.edit()
            .putString("ip", config.ip)
            .putInt("port", config.port)
            .putString("token", config.token)
            .putLong("last_sync_ts", config.lastSyncTs)
            .apply()
        if (config.ip.isNotBlank()) {
            addKnownIp(config.ip)
        }
    }

    fun clearConfig() {
        prefs.edit().clear().apply()
    }

    // ── HTTP Clients ──────────────────────────────────────────────────────────

    /** Ultra-fast client dedicated to ping and LAN candidate discovery sweeps. */
    private val fastPingClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 80
            maxRequestsPerHost = 15
        }
        OkHttpClient.Builder()
            .connectTimeout(1200, TimeUnit.MILLISECONDS)
            .readTimeout(1500, TimeUnit.MILLISECONDS)
            .writeTimeout(1500, TimeUnit.MILLISECONDS)
            .callTimeout(2000, TimeUnit.MILLISECONDS)
            .dispatcher(dispatcher)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val transferClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.MINUTES)
            .writeTimeout(10, TimeUnit.MINUTES)
            .build()
    }

    // ── Auto-Discovery & Zero-Touch Reconnection ──────────────────────────────

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun getSubnetBroadcastAddress(): InetAddress? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                for (addr in iface.interfaceAddresses) {
                    val broadcast = addr.broadcast
                    if (broadcast != null) return broadcast
                }
            }
        } catch (e: Exception) {}
        return null
    }

    private fun getLocalIpAddresses(): List<String> {
        val list = mutableListOf<String>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return list
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                for (addr in iface.inetAddresses) {
                    val ip = addr.hostAddress ?: continue
                    if (ip.contains(".") && !ip.startsWith("127.") && !ip.startsWith("169.254.")) {
                        list.add(ip)
                    }
                }
            }
        } catch (e: Exception) {}
        return list
    }

    private fun getCandidateSubnets(knownIps: List<String>): List<String> {
        val subnets = mutableSetOf<String>()
        for (localIp in getLocalIpAddresses()) {
            val parts = localIp.split(".")
            if (parts.size == 4) subnets.add("${parts[0]}.${parts[1]}.${parts[2]}.")
        }
        for (ip in knownIps) {
            val parts = ip.split(".")
            if (parts.size == 4) subnets.add("${parts[0]}.${parts[1]}.${parts[2]}.")
        }
        return subnets.toList()
    }

    private fun generateSweepCandidates(subnets: List<String>, knownIps: List<String>): List<String> {
        val candidates = mutableListOf<String>()
        val phoneIps = getLocalIpAddresses().toSet()
        val knownHostOctets = knownIps.mapNotNull { it.split(".").getOrNull(3)?.toIntOrNull() }

        for (prefix in subnets) {
            val targetedHosts = mutableSetOf<Int>()
            for (knownHost in knownHostOctets) {
                for (offset in -15..15) {
                    val h = knownHost + offset
                    if (h in 2..254) targetedHosts.add(h)
                }
            }
            val commonHosts = (2..35).toList() + (100..135).toList() + (50..75).toList()
            val allHosts = (targetedHosts + commonHosts).distinct()

            for (h in allHosts) {
                val candidate = "$prefix$h"
                if (candidate !in phoneIps && candidate !in knownIps) {
                    candidates.add(candidate)
                }
            }
        }
        return candidates
    }

    /**
     * Fast check whether a candidate IP is running the paired WidJett server.
     * Completes in < 500ms.
     */
    private suspend fun fastPingAndVerify(ip: String, port: Int, token: String): Boolean = withContext(Dispatchers.IO) {
        if (ip.isBlank() || ip == "127.0.0.1") return@withContext false
        try {
            val req = Request.Builder()
                .url("http://$ip:$port/ping")
                .header("X-WidJett-Token", token)
                .get().build()
            fastPingClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false
                val body = resp.body?.string() ?: return@withContext false
                val map  = gson.fromJson<Map<String, Any>>(body,
                    object : TypeToken<Map<String, Any>>() {}.type)
                if (map["app"] == "widjett") {
                    val allIps = (map["all_ips"] as? List<*>)?.filterIsInstance<String>()
                    if (!allIps.isNullOrEmpty()) {
                        addKnownIps(allIps)
                    }
                    addKnownIp(ip)
                    return@withContext true
                }
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun udpDiscover(config: SyncConfig, knownIps: List<String>): SyncConfig? = withContext(Dispatchers.IO) {
        val expectedHash = sha256(config.token.trim())
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = try {
            wifi?.createMulticastLock("widjett_udp_discovery")?.apply {
                setReferenceCounted(true)
                acquire()
            }
        } catch (e: Exception) { null }

        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                broadcast = true
                soTimeout = 800
            }

            val queryJson = JSONObject().apply {
                put("cmd", "widjett_discover")
                put("token_hash", expectedHash)
            }.toString().toByteArray(Charsets.UTF_8)

            val targets = mutableListOf<InetAddress>()
            try { targets.add(InetAddress.getByName("255.255.255.255")) } catch (e: Exception) {}
            getSubnetBroadcastAddress()?.let { targets.add(it) }
            for (ip in knownIps) {
                try { targets.add(InetAddress.getByName(ip)) } catch (e: Exception) {}
            }

            for (target in targets.distinct()) {
                try {
                    val packet = DatagramPacket(queryJson, queryJson.size, target, 7789)
                    socket.send(packet)
                } catch (e: Exception) {}
            }

            val buf = ByteArray(2048)
            val startTime = System.currentTimeMillis()

            while (System.currentTimeMillis() - startTime < 1000) {
                try {
                    val respPacket = DatagramPacket(buf, buf.size)
                    socket.receive(respPacket)

                    val text = String(respPacket.data, 0, respPacket.length, Charsets.UTF_8)
                    val json = JSONObject(text)
                    val cmd = json.optString("cmd")
                    if (cmd == "widjett_announce" || cmd == "widjett_beacon") {
                        val replyHash = json.optString("token_hash")
                        if (replyHash == expectedHash) {
                            var discoveredIp = json.optString("ip")
                            val discoveredPort = json.optInt("port", 7788)

                            val senderIp = respPacket.address?.hostAddress
                            if (!senderIp.isNullOrBlank() && senderIp != "127.0.0.1") {
                                discoveredIp = senderIp
                            }

                            val allIpsJson = json.optJSONArray("all_ips")
                            if (allIpsJson != null) {
                                val ips = mutableListOf<String>()
                                for (i in 0 until allIpsJson.length()) {
                                    ips.add(allIpsJson.getString(i))
                                }
                                addKnownIps(ips)
                            }

                            if (!discoveredIp.isNullOrBlank()) {
                                val newCfg = config.copy(ip = discoveredIp, port = discoveredPort)
                                return@withContext newCfg
                            }
                        }
                    }
                } catch (e: SocketTimeoutException) {
                    break
                } catch (e: Exception) {}
            }
        } catch (e: Exception) {
            android.util.Log.w("WidJettDiscovery", "UDP discovery error: ${e.message}")
        } finally {
            try { socket?.close() } catch (e: Exception) {}
            try { if (multicastLock?.isHeld == true) multicastLock.release() } catch (e: Exception) {}
        }
        null
    }

    suspend fun autoDiscover(config: SyncConfig): SyncConfig? = withContext(Dispatchers.IO) {
        if (config.token.isBlank()) return@withContext null
        val port = config.port
        val knownIps = (getKnownIps() + listOfNotNull(config.ip.takeIf { it.isNotBlank() })).distinct()

        // ── Stage 1: Ultra-fast parallel probe across ALL known IPs (~500ms max) ──
        if (knownIps.isNotEmpty()) {
            val winner = coroutineScope {
                val deferreds = knownIps.map { ip ->
                    async {
                        if (fastPingAndVerify(ip, port, config.token)) ip else null
                    }
                }
                deferreds.awaitAll().firstOrNull { it != null }
            }
            if (winner != null) {
                android.util.Log.i("WidJettDiscovery", "⚡ Reconnected via known IP: $winner")
                val newCfg = config.copy(ip = winner)
                saveConfig(newCfg)
                return@withContext newCfg
            }
        }

        // ── Stage 2: UDP Discovery broadcast (port 7789, ~800ms) ──
        val udpDiscovered = udpDiscover(config, knownIps)
        if (udpDiscovered != null) {
            android.util.Log.i("WidJettDiscovery", "📡 Discovered via UDP: ${udpDiscovered.ip}")
            saveConfig(udpDiscovered)
            return@withContext udpDiscovered
        }

        // ── Stage 3: Subnet Neighbor Parallel Sweep (~1s) ──
        // Handles cases where Wi-Fi or DHCP changed the PC's IP address
        val candidateSubnets = getCandidateSubnets(knownIps)
        if (candidateSubnets.isNotEmpty()) {
            val sweepCandidates = generateSweepCandidates(candidateSubnets, knownIps)
            for (batch in sweepCandidates.chunked(30)) {
                val foundIp = coroutineScope {
                    val deferreds = batch.map { ip ->
                        async {
                            if (fastPingAndVerify(ip, port, config.token)) ip else null
                        }
                    }
                    deferreds.awaitAll().firstOrNull { it != null }
                }
                if (foundIp != null) {
                    android.util.Log.i("WidJettDiscovery", "🎯 Subnet sweep found desktop at: $foundIp")
                    val newCfg = config.copy(ip = foundIp)
                    saveConfig(newCfg)
                    return@withContext newCfg
                }
            }
        }

        null
    }

    // ── Ping ──────────────────────────────────────────────────────────────────

    data class ServerStatus(val online: Boolean, val lastModified: Double)

    /** Cheap status check using fast client — reads /ping only, returns online state and desktop
     *  data timestamp so we can skip a full sync when nothing changed. */
    suspend fun pingWithStatus(config: SyncConfig): ServerStatus = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext ServerStatus(false, 0.0)
        try {
            val req = Request.Builder()
                .url("${config.baseUrl}/ping")
                .header("X-WidJett-Token", config.token)
                .get().build()
            fastPingClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext ServerStatus(false, 0.0)
                val body = resp.body?.string() ?: return@withContext ServerStatus(false, 0.0)
                val map  = gson.fromJson<Map<String, Any>>(body,
                    object : TypeToken<Map<String, Any>>() {}.type)
                val lastMod = (map["last_modified"] as? Number)?.toDouble() ?: 0.0

                // Capture any multi-IP addresses advertised by the desktop
                val allIps = (map["all_ips"] as? List<*>)?.filterIsInstance<String>()
                if (!allIps.isNullOrEmpty()) {
                    addKnownIps(allIps)
                }
                if (config.ip.isNotBlank()) {
                    addKnownIp(config.ip)
                }

                ServerStatus(true, lastMod)
            }
        } catch (e: Exception) { ServerStatus(false, 0.0) }
    }

    suspend fun ping(config: SyncConfig): Boolean =
        pingWithStatus(config).online

    // ── Pull full sync bundle from desktop ────────────────────────────────────

    suspend fun pullFromDesktop(config: SyncConfig): SyncResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext SyncResult.NotConfigured

        try {
            val req = Request.Builder()
                .url("${config.baseUrl}/sync")
                .header("X-WidJett-Token", config.token)
                .get().build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SyncResult.Error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: return@withContext SyncResult.Error("Empty body")
                val bundle = gson.fromJson(body, SyncBundle::class.java)
                mergeBundleIntoDb(bundle)
                prefs.edit().putLong("last_sync_ts", System.currentTimeMillis()).apply()

                // Extract prayer city
                val prayerCity = bundle.prayer_cfg["city"]?.takeIf { it.isNotBlank() }

                SyncResult.Success(prayerCity = prayerCity)
            }
        } catch (e: Exception) {
            SyncResult.Error(e.message ?: "Network error")
        }
    }

    // ── Push local changes to desktop ─────────────────────────────────────────

    suspend fun pushToDesktop(config: SyncConfig, prayerCity: String = ""): SyncResult = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext SyncResult.NotConfigured

        try {
            val todos     = db.todoDao().getAll()
            val alarms    = db.alarmDao().getAll()
            val calEvents = db.calendarDao().getAll()
            val clips     = db.clipboardDao().getAll()
            val notesList = db.noteDao().getAll()

            val payload = mutableMapOf<String, Any>(
                "todos"     to todos.map { t ->
                    val m = mutableMapOf<String, Any?>(
                        "uuid" to t.uuid, "title" to t.title,
                        "description" to t.description, "done" to t.done,
                        "deleted" to t.deleted,
                        "updated_at" to t.updatedAt / 1000.0
                    )
                    if (t.noteId != null) m["note_id"] = t.noteId
                    m
                },
                "alarms"    to alarms.map { a ->
                    mapOf(
                        "id" to a.id,
                        "label" to a.label,
                        "hour" to a.hour,
                        "minute" to a.minute,
                        "days" to a.days,
                        "days_list" to (0..6).filter { (a.days and (1 shl it)) != 0 },
                        "enabled" to a.enabled,
                        "active" to a.enabled,
                        "deleted" to a.deleted,
                        "updated_at" to a.updatedAt / 1000.0
                    )
                },
                "calendar"  to calEvents.associate { it.dateKey to it.text },
                "clipboard" to clips.map { c ->
                    mapOf("text" to c.text, "timestamp" to c.timestamp / 1000.0)
                },
                "notes"     to notesList.map { n ->
                    val m = mutableMapOf<String, Any?>(
                        "id" to n.id, "title" to n.title, "body" to n.body,
                        "deleted" to n.deleted,
                        "color" to n.color,
                        "is_task_group" to n.isTaskGroup,
                        "hide_in_todo" to n.hideInTodo,
                        "pinned" to n.pinned,
                        "updatedAt" to n.updatedAt
                    )
                    if (n.dueDate != null) m["due_date"] = n.dueDate
                    m
                }
            )
            if (prayerCity.isNotBlank()) {
                payload["prayer_cfg"] = mapOf("city" to prayerCity)
            }

            val json = gson.toJson(payload)
            val body = json.toRequestBody("application/json".toMediaType())
            val req  = Request.Builder()
                .url("${config.baseUrl}/sync")
                .header("X-WidJett-Token", config.token)
                .post(body).build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext SyncResult.Error("HTTP ${resp.code}")
                prefs.edit().putLong("last_sync_ts", System.currentTimeMillis()).apply()
                val respStr = resp.body?.string() ?: ""
                val lm = try {
                    val map = gson.fromJson<Map<String, Any>>(respStr, object : TypeToken<Map<String, Any>>() {}.type)
                    (map["last_modified"] as? Number)?.toDouble()
                } catch (e: Exception) { null }
                SyncResult.Success(lastModified = lm)
            }
        } catch (e: Exception) {
            SyncResult.Error(e.message ?: "Network error")
        }
    }

    // ── File Sharing ──────────────────────────────────────────────────────────

    data class SharedFile(val name: String, val size: Long)

    suspend fun getSharedFiles(config: SyncConfig): List<SharedFile>? = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext null
        try {
            val req = Request.Builder()
                .url("${config.baseUrl}/files/list")
                .header("X-WidJett-Token", config.token)
                .get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val map = gson.fromJson<Map<String, Any>>(body, object : TypeToken<Map<String, Any>>() {}.type)
                val fileList = map["files"] as? List<Map<String, Any>> ?: return@withContext null
                fileList.mapNotNull { f ->
                    val name = f["name"] as? String
                    val size = (f["size"] as? Number)?.toLong()
                    if (name != null && size != null) SharedFile(name, size) else null
                }
            }
        } catch (e: Exception) { null }
    }

    suspend fun uploadFile(config: SyncConfig, fileBytes: ByteArray, filename: String): Boolean = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext false
        try {
            val encodedFilename = java.net.URLEncoder.encode(filename, "UTF-8")
            val body = fileBytes.toRequestBody("application/octet-stream".toMediaType())
            val req = Request.Builder()
                .url("${config.baseUrl}/files/upload")
                .header("X-WidJett-Token", config.token)
                .header("X-File-Name", encodedFilename)
                .post(body).build()
            transferClient.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        } catch (e: Exception) { false }
    }

    suspend fun uploadFileUri(config: SyncConfig, uri: android.net.Uri, filename: String): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext Pair(false, "Desktop not paired. Scan QR code.")
        var tempFile: File? = null
        try {
            val encodedFilename = java.net.URLEncoder.encode(filename, "UTF-8")
            
            // Always buffer to cache to guarantee exact byte count and avoid Uri permission expiration
            tempFile = File(context.cacheDir, "upload_${System.currentTimeMillis()}.tmp")
            val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: -1L

            if (copied < 0 || !tempFile.exists()) {
                return@withContext Pair(false, "Cannot read file from device")
            }

            val actualLength = tempFile.length()
            val body = object : RequestBody() {
                override fun contentType(): MediaType = "application/octet-stream".toMediaType()
                override fun contentLength(): Long = actualLength
                override fun writeTo(sink: BufferedSink) {
                    tempFile.inputStream().use { input ->
                        val buffer = ByteArray(65536)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            sink.write(buffer, 0, read)
                        }
                    }
                }
            }

            val req = Request.Builder()
                .url("${config.baseUrl}/files/upload")
                .header("X-WidJett-Token", config.token)
                .header("X-File-Name", encodedFilename)
                .post(body).build()

            transferClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    Pair(true, null)
                } else {
                    val msg = when (resp.code) {
                        401 -> "HTTP 401: Token mismatch (re-scan QR on PC)"
                        404 -> "HTTP 404: Endpoint not found (restart desktop app)"
                        500 -> "HTTP 500: Desktop server error"
                        else -> "HTTP ${resp.code}: ${resp.message}"
                    }
                    android.util.Log.e("WidJettSync", "Upload failed: $msg")
                    Pair(false, msg)
                }
            }
        } catch (e: java.net.ConnectException) {
            android.util.Log.e("WidJettSync", "Upload connection failed: ${e.message}")
            Pair(false, "Cannot connect to PC (${config.ip}:${config.port}). Check Wi-Fi & Firewall.")
        } catch (e: java.net.SocketTimeoutException) {
            android.util.Log.e("WidJettSync", "Upload timed out: ${e.message}")
            Pair(false, "Upload timed out")
        } catch (e: Exception) {
            android.util.Log.e("WidJettSync", "Upload error: ${e.message}", e)
            Pair(false, e.message ?: "Upload failed")
        } finally {
            try { tempFile?.delete() } catch (e: Exception) {}
        }
    }

    fun getDownloadUrl(config: SyncConfig, filename: String): String {
        val encodedFilename = java.net.URLEncoder.encode(filename, "UTF-8")
        val encodedToken = java.net.URLEncoder.encode(config.token, "UTF-8")
        return "${config.baseUrl}/files/download/$encodedFilename?token=$encodedToken"
    }

    /** Direct in-app download via OkHttp with Scoped Storage / MediaStore support and fallback.
     *  Returns Pair(savedFile, errorMessage). */
    suspend fun downloadFile(config: SyncConfig, filename: String): Pair<File?, String?> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) return@withContext Pair(null, "Desktop not paired. Scan QR code.")
        try {
            val url = getDownloadUrl(config, filename)
            val req = Request.Builder()
                .url(url)
                .header("X-WidJett-Token", config.token)
                .get()
                .build()

            transferClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        401 -> "HTTP 401: Token mismatch (re-scan QR on PC)"
                        404 -> "HTTP 404: File not found on PC"
                        500 -> "HTTP 500: Desktop server error"
                        else -> "HTTP ${resp.code}: ${resp.message}"
                    }
                    android.util.Log.e("WidJettSync", "Download failed: $msg")
                    return@withContext Pair(null, msg)
                }
                val body = resp.body ?: return@withContext Pair(null, "Empty response body from PC")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ext = filename.substringAfterLast('.', "").lowercase()
                    val mimeType = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        ?: "application/octet-stream"

                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    var uri: android.net.Uri? = null
                    try {
                        uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    } catch (e: Exception) {
                        android.util.Log.w("WidJettSync", "MediaStore.Downloads insert failed: ${e.message}")
                    }

                    if (uri != null) {
                        try {
                            resolver.openOutputStream(uri)?.use { output ->
                                body.byteStream().use { input ->
                                    input.copyTo(output)
                                }
                            } ?: throw IOException("Cannot open output stream for MediaStore URI")

                            values.clear()
                            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                            resolver.update(uri, values, null, null)
                            return@withContext Pair(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), filename), null)
                        } catch (e: Exception) {
                            try { resolver.delete(uri, null, null) } catch (e: Exception) {}
                            android.util.Log.e("WidJettSync", "Error writing to MediaStore URI: ${e.message}", e)
                        }
                    }

                    // Fallback for Android 10+ if MediaStore insert failed (e.g. duplicate or scoped storage quirk)
                    val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: context.filesDir
                    val dest = File(fallbackDir, filename)
                    body.byteStream().use { input ->
                        dest.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    return@withContext Pair(dest, null)
                } else {
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS
                    )
                    downloadsDir.mkdirs()
                    val dest = File(downloadsDir, filename)
                    body.byteStream().use { input ->
                        dest.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    return@withContext Pair(dest, null)
                }
            }
        } catch (e: java.net.ConnectException) {
            android.util.Log.e("WidJettSync", "Download connection failed: ${e.message}")
            Pair(null, "Cannot connect to PC (${config.ip}:${config.port}). Check Wi-Fi & Firewall.")
        } catch (e: java.net.SocketTimeoutException) {
            android.util.Log.e("WidJettSync", "Download timed out: ${e.message}")
            Pair(null, "Download timed out")
        } catch (e: Exception) {
            android.util.Log.e("WidJettSync", "Download error: ${e.message}", e)
            Pair(null, e.message ?: "Download failed")
        }
    }



    private suspend fun mergeBundleIntoDb(bundle: SyncBundle) {
        val now = System.currentTimeMillis()

        // ── Todos ─────────────────────────────────────────────────────────────
        val localTodos = db.todoDao().getAll().associateBy { it.uuid }
        val receivedUuids = mutableSetOf<String>()
        bundle.todos.forEach { raw ->
            val uuid        = raw["uuid"] as? String ?: return@forEach
            val title       = raw["title"] as? String ?: ""
            val desc        = raw["description"] as? String ?: ""
            val done        = raw["done"] as? Boolean ?: false
            val deleted     = raw["deleted"] as? Boolean ?: false
            val updatedSec  = (raw["updated_at"] as? Double) ?: 0.0
            val updatedMs   = (updatedSec * 1000).toLong()
            val noteId      = raw["note_id"] as? String

            receivedUuids.add(uuid)
            val local = localTodos[uuid]
            if (local == null || updatedMs > local.updatedAt) {
                db.todoDao().upsert(Todo(uuid, title, desc, done, updatedMs, noteId, deleted))
            }
        }
        // Delete local todos absent from desktop, but protect freshly created/edited local items
        localTodos.values
            .filter { it.uuid !in receivedUuids && (now - it.updatedAt) > 30_000L }
            .forEach { db.todoDao().delete(it) }

        // ── Alarms ────────────────────────────────────────────────────────────
        val localAlarms = db.alarmDao().getAll().associateBy { it.id }
        val receivedAlarmIds = mutableSetOf<String>()
        bundle.alarms.forEach { raw ->
            val id         = raw["id"] as? String ?: return@forEach
            val label      = raw["label"] as? String ?: ""
            val hour       = (raw["hour"] as? Number)?.toInt() ?: 0
            val minute     = (raw["minute"] as? Number)?.toInt() ?: 0

            // Robust days parsing: Number bitmask OR List<Int>
            val days = when (val rawDays = raw["days"]) {
                is Number -> rawDays.toInt()
                is List<*> -> {
                    rawDays.mapNotNull { (it as? Number)?.toInt() }
                        .fold(0) { acc, d -> acc or (1 shl d) }
                }
                else -> {
                    when (val rawMask = raw["days_mask"]) {
                        is Number -> rawMask.toInt()
                        else -> 0
                    }
                }
            }

            val enabled    = (raw["enabled"] as? Boolean)
                ?: (raw["active"] as? Boolean)
                ?: true
            val deleted    = raw["deleted"] as? Boolean ?: false
            val updatedMs  = ((raw["updated_at"] as? Number)?.toDouble() ?: 0.0).times(1000).toLong()

            receivedAlarmIds.add(id)
            val local = localAlarms[id]

            val hasChanged = local == null ||
                    local.enabled != enabled ||
                    local.days != days ||
                    local.hour != hour ||
                    local.minute != minute ||
                    local.label != label ||
                    local.deleted != deleted

            val isNewer = local == null || updatedMs > (local.updatedAt + 1000L)
            val diff = if (local != null) updatedMs - local.updatedAt else 0L
            val isTie = local != null && diff in -1000L..1000L

            if (isNewer || (isTie && hasChanged)) {
                db.alarmDao().upsert(
                    AlarmItem(
                        id = id,
                        label = label,
                        hour = hour,
                        minute = minute,
                        days = days,
                        enabled = enabled,
                        updatedAt = if (updatedMs > 0) updatedMs else (local?.updatedAt ?: System.currentTimeMillis()),
                        deleted = deleted,
                        ringtoneUri = local?.ringtoneUri ?: "",
                        ringtoneTitle = local?.ringtoneTitle ?: "Default alarm sound",
                        snoozeMinutes = local?.snoozeMinutes ?: 5,
                        snoozeCount = local?.snoozeCount ?: 3
                    )
                )
            }
        }
        localAlarms.values
            .filter { it.id !in receivedAlarmIds && (now - it.updatedAt) > 30_000L }
            .forEach { db.alarmDao().delete(it) }

        // ── Calendar events ───────────────────────────────────────────────────
        bundle.calendar.forEach { (dateKey, text) ->
            db.calendarDao().upsert(CalendarEvent(dateKey, text))
        }

        // ── Clipboard ─────────────────────────────────────────────────────────
        db.clipboardDao().removeDuplicates()
        val existingTexts = db.clipboardDao().getAll().map { it.text }.toSet()
        bundle.clipboard.forEach { raw ->
            val text = raw["text"] as? String ?: return@forEach
            val ts   = ((raw["timestamp"] as? Double) ?: 0.0).times(1000).toLong()
            if (text !in existingTexts) {
                db.clipboardDao().insert(ClipboardEntry(text = text, timestamp = ts))
            }
        }

        // ── Notes ─────────────────────────────────────────────────────────────
        val localNotes = db.noteDao().getAll().associateBy { it.id }
        val receivedNoteIds = mutableSetOf<String>()
        val rawNotes = bundle.notes
        if (rawNotes is List<*>) {
            for (item in rawNotes) {
                if (item is Map<*, *>) {
                    val id = item["id"] as? String ?: ""
                    if (id.isBlank()) continue

                    val title = item["title"] as? String ?: ""
                    val noteBody = item["body"] as? String ?: ""
                    val deleted = when (val d = item["deleted"]) {
                        is Boolean -> d
                        is Number  -> d.toInt() != 0
                        is String  -> d.equals("true", ignoreCase = true)
                        else       -> false
                    }
                    val color = item["color"] as? String ?: "#1e1e2e"
                    val isTaskGroup = when (val g = item["is_task_group"]) {
                        is Boolean -> g
                        is Number  -> g.toInt() != 0
                        is String  -> g.equals("true", ignoreCase = true)
                        else       -> false
                    }
                    val hideInTodo = when (val h = item["hide_in_todo"]) {
                        is Boolean -> h
                        is Number  -> h.toInt() != 0
                        is String  -> h.equals("true", ignoreCase = true)
                        else       -> false
                    }
                    val desktopPinned = when (val p = item["pinned"]) {
                        is Boolean -> p
                        is Number  -> p.toInt() != 0
                        is String  -> p.equals("true", ignoreCase = true) || p == "1"
                        else       -> false
                    }
                    val dueDate = item["due_date"] as? String
                    val updatedIso = item["updated"] as? String ?: ""
                    var updatedMs = 0L
                    if (updatedIso.isNotBlank()) {
                        try {
                            val instant = java.time.LocalDateTime.parse(updatedIso)
                                .atZone(java.time.ZoneId.systemDefault()).toInstant()
                            updatedMs = instant.toEpochMilli()
                        } catch (e: Exception) {
                            try {
                                val instant = java.time.OffsetDateTime.parse(updatedIso).toInstant()
                                updatedMs = instant.toEpochMilli()
                            } catch (e: Exception) {}
                        }
                    } else if (item["updatedAt"] is Number) {
                        updatedMs = (item["updatedAt"] as Number).toLong()
                    }
                    receivedNoteIds.add(id)
                    val local = localNotes[id]

                    if (updatedMs == 0L) {
                        updatedMs = local?.updatedAt ?: 0L
                    }

                    val isNewer = local == null || updatedMs > (local.updatedAt + 1000L)
                    val diff = if (local != null) updatedMs - local.updatedAt else 0L
                    val isTie = local != null && diff in -1000L..1000L

                    // Determine effective pinned status:
                    val effectivePinned = when {
                        local == null -> desktopPinned
                        isNewer -> desktopPinned
                        else -> local.pinned
                    }

                    val needsPinnedUpdate = local != null && local.pinned != effectivePinned
                    val needsDueDateUpdate = local != null && local.dueDate != dueDate && !dueDate.isNullOrBlank()
                    val effectiveDeleted = deleted

                    if (isNewer || needsPinnedUpdate || needsDueDateUpdate || (isTie && (local?.deleted != effectiveDeleted || local?.title != title || local?.body != noteBody))) {
                        db.noteDao().upsert(
                            Note(
                                id          = id,
                                title       = if (isNewer || isTie) title else (local?.title ?: title),
                                body        = if (isNewer || isTie) noteBody else (local?.body ?: noteBody),
                                updatedAt   = maxOf(updatedMs, local?.updatedAt ?: 0L),
                                deleted     = effectiveDeleted,
                                color       = if (isNewer || isTie) color else (local?.color ?: color),
                                isTaskGroup = isTaskGroup,
                                hideInTodo  = hideInTodo,
                                pinned      = effectivePinned,
                                dueDate     = if (isNewer || isTie) dueDate else (dueDate ?: local?.dueDate)
                            )
                        )
                        // If desktop marked note/group as deleted, clean up linked todos locally
                        if (effectiveDeleted && (isNewer || isTie)) {
                            val linkedTodos = localTodos.values.filter { it.noteId == id }
                            if (linkedTodos.isNotEmpty()) {
                                if (isTaskGroup) {
                                    db.todoDao().upsertAll(linkedTodos.map { it.copy(noteId = null, updatedAt = now) })
                                } else {
                                    db.todoDao().upsertAll(linkedTodos.map { it.copy(deleted = true, updatedAt = now) })
                                }
                            }
                        }
                    }
                }
            }
        }
        localNotes.values
            .filter { it.id !in receivedNoteIds && (now - it.updatedAt) > 30_000L }
            .forEach { db.noteDao().delete(it) }
    }
}

sealed class SyncResult {
    data class Success(val prayerCity: String? = null, val lastModified: Double? = null) : SyncResult()
    object NotConfigured : SyncResult()
    data class Error(val message: String) : SyncResult()
}
