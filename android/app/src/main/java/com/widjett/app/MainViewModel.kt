package com.widjett.app

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.widjett.app.data.*
import com.widjett.app.data.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.time.LocalTime
import java.util.UUID

enum class TransferType { UPLOAD, DOWNLOAD }
enum class TransferStatus { IN_PROGRESS, SUCCESS, FAILED }

data class FileTransfer(
    val id: String = UUID.randomUUID().toString(),
    val filename: String,
    val type: TransferType,
    val status: TransferStatus = TransferStatus.IN_PROGRESS,
    val errorMessage: String? = null
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val db   = WidJettApp.database
    private val repo = SyncRepository(app, db)
    private val prefs = app.getSharedPreferences("widjett_vm", android.content.Context.MODE_PRIVATE)

    // ── Sync config ───────────────────────────────────────────────────────────
    private val _config = MutableStateFlow(repo.loadConfig())
    val config: StateFlow<SyncConfig> = _config.asStateFlow()

    private val _syncStatus = MutableStateFlow<String>("idle")
    val syncStatus: StateFlow<String> = _syncStatus.asStateFlow()

    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()
    private var _lastDiscoveryTs: Long = 0L
    private var _failedPollCount: Int = 0

    /** Epoch-seconds of the desktop's data as of our last successful pull. */
    private var _desktopSnapshotTs: Double = 0.0

    /** Epoch-ms of the last local mutation — triggers a push on the next tick. */
    @Volatile private var _localDirtyTs: Long = 0L

    // ── Data streams ──────────────────────────────────────────────────────────
    val todos:     StateFlow<List<Todo>>          = db.todoDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val alarms:    StateFlow<List<AlarmItem>>     = db.alarmDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val calEvents: StateFlow<List<CalendarEvent>> = db.calendarDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val clipItems: StateFlow<List<ClipboardEntry>> = db.clipboardDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Notes — persisted in Room
    val notes: StateFlow<List<Note>> = db.noteDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _sharedFiles = MutableStateFlow<List<SyncRepository.SharedFile>>(emptyList())
    val sharedFiles: StateFlow<List<SyncRepository.SharedFile>> = _sharedFiles.asStateFlow()

    private val _transfers = MutableStateFlow<List<FileTransfer>>(emptyList())
    val transfers: StateFlow<List<FileTransfer>> = _transfers.asStateFlow()

    // Prayer times — fetched from desktop config or local API
    private val _prayerCity  = MutableStateFlow(
        prefs.getString("prayer_city", "London, UK") ?: "London, UK"
    )
    private val _prayerTimes = MutableStateFlow<List<PrayerTime>>(emptyList())
    private val _hijriDate   = MutableStateFlow(prefs.getString("cached_hijri_date", "") ?: "")
    val prayerCity:  StateFlow<String>           = _prayerCity.asStateFlow()
    val prayerTimes: StateFlow<List<PrayerTime>> = _prayerTimes.asStateFlow()
    val hijriDate:   StateFlow<String>           = _hijriDate.asStateFlow()

    private var _pollJob: Job? = null
    private var _lastPrayerCity = "" // track city so we only re-fetch when it changes

    // ── Init ──────────────────────────────────────────────────────────────────
    init {
        startPeriodicSync()
        // Auto-fetch prayer times for the saved/default city on startup
        viewModelScope.launch {
            val city = _prayerCity.value
            if (city.isNotBlank()) {
                _lastPrayerCity = city
                fetchPrayerTimes(city)
            }
        }
        
        // Keep system alarms in sync with our DB
        viewModelScope.launch {
            alarms.collect { currentAlarms ->
                com.widjett.app.alarm.AlarmScheduler.scheduleAlarms(app, currentAlarms)
            }
        }

        // Auto-heal any task group that was inadvertently marked deleted while still holding active tasks
        viewModelScope.launch(Dispatchers.IO) {
            val allTodos = db.todoDao().getAll()
            val taskNoteIds = allTodos.filter { !it.deleted && it.noteId != null }.mapNotNull { it.noteId }.toSet()
            if (taskNoteIds.isNotEmpty()) {
                val allNotes = db.noteDao().getAll()
                allNotes.filter { it.deleted && it.id in taskNoteIds }.forEach {
                    db.noteDao().upsert(it.copy(deleted = false, isTaskGroup = true, updatedAt = System.currentTimeMillis()))
                }
            }
        }

        // Auto-discover immediately whenever network changes (Wi-Fi switch, reconnect, etc.)
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val cfg = _config.value
                    if (cfg.token.isNotBlank()) {
                        triggerAutoDiscover()
                    }
                }
            })
        } catch (e: Exception) {
            android.util.Log.w("WidJettVM", "NetworkCallback registration failed: ${e.message}")
        }
    }

    // ── Pairing ───────────────────────────────────────────────────────────────

    fun saveConfig(ip: String, port: Int, token: String) {
        val cfg = SyncConfig(ip, port, token)
        repo.saveConfig(cfg)
        _config.value = cfg
        // Reset timestamps so we do a full sync immediately after pairing
        _desktopSnapshotTs = 0.0
        _localDirtyTs = System.currentTimeMillis()
        startPeriodicSync()
    }

    /** Called when QR scanned — parses widjett://IP:PORT?token=TOKEN&ips=IP1,IP2 */
    fun pairFromQrUri(uri: String) {
        try {
            val stripped = uri.removePrefix("widjett://")
            val (hostPort, query) = stripped.split("?")
            val parts = hostPort.split(":")
            val ip    = parts[0]
            val port  = parts.getOrNull(1)?.toIntOrNull() ?: 7788

            var token = ""
            val queryParams = query.split("&")
            for (p in queryParams) {
                if (p.startsWith("token=")) {
                    token = p.removePrefix("token=")
                } else if (p.startsWith("ips=")) {
                    val ips = p.removePrefix("ips=").split(",").map { it.trim() }
                    repo.addKnownIps(ips)
                }
            }
            if (ip.isNotBlank()) repo.addKnownIp(ip)
            saveConfig(ip, port, token)
        } catch (e: Exception) {
            _syncStatus.value = "Invalid QR"
        }
    }

    fun unpair() {
        _pollJob?.cancel()
        repo.clearConfig()
        _config.value = SyncConfig("", 7788, "")
        _online.value = false
        _syncStatus.value = "idle"
        _desktopSnapshotTs = 0.0
        _localDirtyTs = 0L
    }

    /** Manually trigger auto-discovery for desktop across the current Wi-Fi network. */
    fun triggerAutoDiscover() {
        viewModelScope.launch {
            val cfg = _config.value
            if (cfg.token.isNotBlank() && !_isDiscovering.value) {
                _isDiscovering.value = true
                _syncStatus.value = "reconnecting"
                val discovered = repo.autoDiscover(cfg)
                _isDiscovering.value = false
                if (discovered != null) {
                    _config.value = discovered
                    pollOnce(discovered)
                } else {
                    _syncStatus.value = if (_online.value) "ok" else "offline"
                }
            }
        }
    }

    // ── Polling sync loop ─────────────────────────────────────────────────────

    /** Start (or restart) the 1.5-second polling loop. */
    private fun startPeriodicSync() {
        _pollJob?.cancel()
        _pollJob = viewModelScope.launch {
            while (isActive) {
                val cfg = _config.value
                if (cfg.isConfigured) {
                    pollOnce(cfg)
                }
                delay(1_500)
            }
        }
    }

    /**
     * Single poll tick:
     * 1. Ping desktop for online status + last_modified timestamp.
     * 2. If offline → auto-discover and debounce offline transitions.
     * 3. If desktop data changed → pull full bundle from desktop.
     * 4. If local data dirty     → push local changes to desktop.
     */
    private suspend fun pollOnce(cfg: SyncConfig) {
        var activeCfg = cfg
        var status = repo.pingWithStatus(activeCfg)

        if (!status.online) {
            _failedPollCount++
            val now = System.currentTimeMillis()
            // Auto-discover if paired and haven't tried discovery in last 3 seconds
            if (activeCfg.token.isNotBlank() && (now - _lastDiscoveryTs > 3_000L)) {
                _lastDiscoveryTs = now
                _isDiscovering.value = true
                val wasOnlineBefore = _online.value
                if (!wasOnlineBefore) {
                    _syncStatus.value = "reconnecting"
                }
                val discovered = repo.autoDiscover(activeCfg)
                _isDiscovering.value = false
                if (discovered != null) {
                    activeCfg = discovered
                    _config.value = discovered
                    status = repo.pingWithStatus(activeCfg)
                    if (status.online) {
                        _failedPollCount = 0
                    }
                }
            }
        } else {
            _failedPollCount = 0
        }

        // Only declare offline after at least 2 consecutive failed ticks (~3s)
        // to prevent momentary Wi-Fi power-save or jitter from flickering "offline".
        if (!status.online) {
            if (_failedPollCount >= 2 && _online.value) {
                _online.value = false
                _syncStatus.value = "offline"
            }
            return
        }

        val wasOffline = !_online.value
        _online.value = true
        _failedPollCount = 0

        // Always ensure status shows "ok" (Synced) when connected and idle
        if (_syncStatus.value != "syncing") {
            _syncStatus.value = "ok"
        }

        val desktopChanged = status.lastModified > _desktopSnapshotTs
        val localDirty     = _localDirtyTs > 0L

        // Nothing to do: server has same data and we haven't mutated locally
        if (!desktopChanged && !localDirty && !wasOffline) return

        _syncStatus.value = "syncing"

        // 1. Push local changes FIRST to avoid overwriting them on pull
        if (localDirty || wasOffline) {
            val pushRes = repo.pushToDesktop(activeCfg, _prayerCity.value)
            if (pushRes is SyncResult.Success) {
                _localDirtyTs = 0L
                pushRes.lastModified?.let { _desktopSnapshotTs = it }
            }
        }

        // 2. Pull if desktop has newer data (or we just reconnected)
        if (desktopChanged || wasOffline) {
            val res = repo.pullFromDesktop(activeCfg)
            if (res is SyncResult.Success) {
                _desktopSnapshotTs = status.lastModified
                // Sync prayer city and re-fetch times if city changed
                val newCity = res.prayerCity
                if (!newCity.isNullOrBlank() && newCity != _lastPrayerCity) {
                    _prayerCity.value = newCity
                    _lastPrayerCity = newCity
                    fetchPrayerTimes(newCity)
                }
            }
        }

        _syncStatus.value = "ok"
        
        // Update home screen widgets
        com.widjett.app.widget.WidgetDataStore.updateWidgetData(
            getApplication(),
            todos.value,
            _prayerTimes.value,
            System.currentTimeMillis(),
            _hijriDate.value
        )
        // Trigger Glance update
        val intent = android.content.Intent(getApplication(), com.widjett.app.widget.WidJettGlanceReceiver::class.java).apply {
            action = "com.widjett.app.UPDATE_WIDGETS"
        }
        getApplication<android.app.Application>().sendBroadcast(intent)
    }

    /** Force an immediate full sync (e.g. pull-to-refresh). */
    fun syncNow() {
        viewModelScope.launch {
            val cfg = _config.value
            if (cfg.isConfigured) {
                _desktopSnapshotTs = 0.0
                _localDirtyTs = System.currentTimeMillis()
                pollOnce(cfg)
            }
        }
    }

    // ── Alarms ────────────────────────────────────────────────────────────────

    fun addAlarm(
        label: String,
        hour: Int,
        minute: Int,
        days: Int = 0,
        ringtoneUri: String = "",
        ringtoneTitle: String = "Default alarm sound",
        snoozeMinutes: Int = 5,
        snoozeCount: Int = 3
    ) = viewModelScope.launch {
        val alarm = com.widjett.app.data.models.AlarmItem(
            id            = UUID.randomUUID().toString(),
            label         = label,
            hour          = hour,
            minute        = minute,
            days          = days,
            enabled       = true,
            updatedAt     = System.currentTimeMillis(),
            ringtoneUri   = ringtoneUri,
            ringtoneTitle = ringtoneTitle,
            snoozeMinutes = snoozeMinutes,
            snoozeCount   = snoozeCount
        )
        db.alarmDao().upsert(alarm)
        markLocalDirty()
    }

    fun toggleAlarm(alarm: com.widjett.app.data.models.AlarmItem) = viewModelScope.launch {
        db.alarmDao().upsert(alarm.copy(enabled = !alarm.enabled, updatedAt = System.currentTimeMillis()))
        markLocalDirty()
    }

    fun updateAlarm(alarm: com.widjett.app.data.models.AlarmItem) = viewModelScope.launch {
        db.alarmDao().upsert(alarm.copy(updatedAt = System.currentTimeMillis()))
        markLocalDirty()
    }

    fun deleteAlarm(alarm: com.widjett.app.data.models.AlarmItem) = viewModelScope.launch {
        db.alarmDao().upsert(alarm.copy(deleted = true, updatedAt = System.currentTimeMillis()))
        markLocalDirty()
    }

    // ── Todos ─────────────────────────────────────────────────────────────────

    fun addTodo(title: String, noteId: String? = null) = viewModelScope.launch {
        db.todoDao().upsert(Todo(UUID.randomUUID().toString(), title, noteId = noteId))
        markLocalDirty()
    }

    fun toggleTodo(todo: Todo) = viewModelScope.launch {
        db.todoDao().upsert(todo.copy(done = !todo.done, updatedAt = System.currentTimeMillis()))
        markLocalDirty()
    }

    fun deleteTodo(todo: Todo) = viewModelScope.launch {
        db.todoDao().upsert(todo.copy(deleted = true, updatedAt = System.currentTimeMillis()))
        markLocalDirty()
    }

    // ── Calendar ──────────────────────────────────────────────────────────────

    fun calEventMap(): Map<String, CalendarEvent> = calEvents.value.associateBy { it.dateKey }

    fun saveCalEvent(dateKey: String, text: String) = viewModelScope.launch {
        db.calendarDao().upsert(CalendarEvent(dateKey, text))
        markLocalDirty()
    }

    fun deleteCalEvent(dateKey: String) = viewModelScope.launch {
        db.calendarDao().deleteByDate(dateKey)
        markLocalDirty()
    }

    // ── Clipboard ─────────────────────────────────────────────────────────────

    fun addClip(text: String) = viewModelScope.launch {
        db.clipboardDao().insert(ClipboardEntry(text = text))
        markLocalDirty()
    }

    fun deleteClip(entry: ClipboardEntry) = viewModelScope.launch {
        db.clipboardDao().deleteByText(entry.text)
    }

    fun clearClips() = viewModelScope.launch { db.clipboardDao().clearAll() }

    // ── Notes ─────────────────────────────────────────────────────────────────

    fun saveNote(note: Note) = viewModelScope.launch {
        db.noteDao().upsert(note)
        markLocalDirty()
    }

    fun deleteNote(note: Note) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        db.noteDao().upsert(note.copy(deleted = true, updatedAt = now))
        val linkedTodos = db.todoDao().getAll().filter { it.noteId == note.id }
        if (linkedTodos.isNotEmpty()) {
            db.todoDao().upsertAll(linkedTodos.map { it.copy(deleted = true, updatedAt = now) })
        }
        markLocalDirty()
    }

    fun deleteGroup(groupId: String) = viewModelScope.launch {
        val existingNote = db.noteDao().getAll().firstOrNull { it.id == groupId }
        if (existingNote != null) {
            db.noteDao().upsert(existingNote.copy(deleted = true, updatedAt = System.currentTimeMillis()))
        }
        // Reassign tasks in this group to Global so the group doesn't resurrect
        val groupTodos = db.todoDao().getAll().filter { it.noteId == groupId }
        if (groupTodos.isNotEmpty()) {
            val now = System.currentTimeMillis()
            db.todoDao().upsertAll(groupTodos.map { it.copy(noteId = null, updatedAt = now) })
        }
        markLocalDirty()
    }

    // ── Prayer ────────────────────────────────────────────────────────────────

    fun updatePrayerCity(city: String) {
        _prayerCity.value = city
        prefs.edit().putString("prayer_city", city).apply()
        if (city.isNotBlank() && city != _lastPrayerCity) {
            _lastPrayerCity = city
            viewModelScope.launch { fetchPrayerTimes(city) }
        }
    }

    fun updatePrayerTimes(times: List<PrayerTime>) {
        _prayerTimes.value = times
    }

    /** Called from PrayerScreen to ensure times are loaded when screen opens. */
    fun fetchPrayerTimesIfNeeded() {
        val city = _prayerCity.value
        if (city.isNotBlank() && _prayerTimes.value.isEmpty()) {
            _lastPrayerCity = city
            viewModelScope.launch { fetchPrayerTimes(city) }
        }
    }

    private suspend fun fetchPrayerTimes(city: String) = withContext(Dispatchers.IO) {
        val now = java.time.LocalDate.now()
        val mStr = String.format("%02d", now.monthValue)
        val dStr = String.format("%02d", now.dayOfMonth)
        
        try {
            val cacheStr = prefs.getString("prayer_cache", null)
            if (cacheStr != null) {
                val cacheObj = JSONObject(cacheStr)
                if (cacheObj.optString("city") == city && cacheObj.optString("month") == mStr) {
                    val dataArr = cacheObj.getJSONArray("data")
                    for (i in 0 until dataArr.length()) {
                        val dayItem = dataArr.getJSONObject(i)
                        val dayStr = dayItem.optJSONObject("date")?.optJSONObject("gregorian")?.optString("day")
                        if (dayStr == dStr) {
                            val hijriObj = dayItem.optJSONObject("date")?.optJSONObject("hijri")
                            if (hijriObj != null) {
                                val hDay = hijriObj.optString("day", "")
                                val hMonth = hijriObj.optJSONObject("month")?.optString("en", "") ?: ""
                                val hYear = hijriObj.optString("year", "")
                                val hDate = listOf(hDay, hMonth, hYear).filter { it.isNotBlank() }.joinToString(" ")
                                if (hDate.isNotBlank()) {
                                    _hijriDate.value = hDate
                                    prefs.edit().putString("cached_hijri_date", hDate).apply()
                                }
                            }
                            val timings = dayItem.getJSONObject("timings")
                            val names = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
                            val list = names.map { name ->
                                val timeStr = timings.optString(name, "")
                                val parsed = runCatching { LocalTime.parse(timeStr.substringBefore(" ").trim()) }.getOrNull()
                                PrayerTime(name, parsed)
                            }
                            _prayerTimes.value = list
                            com.widjett.app.widget.WidgetDataStore.updateWidgetData(
                                getApplication(),
                                todos.value,
                                list,
                                System.currentTimeMillis(),
                                _hijriDate.value
                            )
                            val widgetIntent = android.content.Intent(getApplication(), com.widjett.app.widget.WidJettGlanceReceiver::class.java).apply {
                                action = "com.widjett.app.UPDATE_WIDGETS"
                            }
                            getApplication<android.app.Application>().sendBroadcast(widgetIntent)
                            return@withContext
                        }
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        try {
            val encoded = URLEncoder.encode(city, "UTF-8")
            val url = "https://api.aladhan.com/v1/calendarByAddress?address=$encoded"
            val json = JSONObject(URL(url).readText())
            if (json.optInt("code") == 200) {
                val cachePayload = JSONObject()
                cachePayload.put("city", city)
                cachePayload.put("month", mStr)
                cachePayload.put("data", json.getJSONArray("data"))
                prefs.edit().putString("prayer_cache", cachePayload.toString()).apply()

                val dataArr = json.getJSONArray("data")
                var list: List<PrayerTime>? = null
                for (i in 0 until dataArr.length()) {
                    val dayItem = dataArr.getJSONObject(i)
                    if (dayItem.optJSONObject("date")?.optJSONObject("gregorian")?.optString("day") == dStr) {
                        val hijriObj = dayItem.optJSONObject("date")?.optJSONObject("hijri")
                        if (hijriObj != null) {
                            val hDay = hijriObj.optString("day", "")
                            val hMonth = hijriObj.optJSONObject("month")?.optString("en", "") ?: ""
                            val hYear = hijriObj.optString("year", "")
                            val hDate = listOf(hDay, hMonth, hYear).filter { it.isNotBlank() }.joinToString(" ")
                            if (hDate.isNotBlank()) {
                                _hijriDate.value = hDate
                                prefs.edit().putString("cached_hijri_date", hDate).apply()
                            }
                        }
                        val timings = dayItem.getJSONObject("timings")
                        val names = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
                        list = names.map { name ->
                            val timeStr = timings.optString(name, "")
                            val parsed = runCatching { LocalTime.parse(timeStr.substringBefore(" ").trim()) }.getOrNull()
                            PrayerTime(name, parsed)
                        }
                        break
                    }
                }
                if (list != null) {
                    _prayerTimes.value = list
                    com.widjett.app.widget.WidgetDataStore.updateWidgetData(
                        getApplication(),
                        todos.value,
                        list,
                        System.currentTimeMillis(),
                        _hijriDate.value
                    )
                    val widgetIntent = android.content.Intent(getApplication(), com.widjett.app.widget.WidJettGlanceReceiver::class.java).apply {
                        action = "com.widjett.app.UPDATE_WIDGETS"
                    }
                    getApplication<android.app.Application>().sendBroadcast(widgetIntent)
                }
            } else {
                println("[PrayerFetch] API error code=${json.optInt("code")} for city=$city")
            }
        } catch (e: Exception) {
            println("[PrayerFetch] Failed for city=$city: ${e.message}")
        }
    }

    // ── File Sharing ──────────────────────────────────────────────────────────

    fun fetchSharedFiles() {
        viewModelScope.launch {
            val cfg = _config.value
            if (cfg.isConfigured) {
                val files = repo.getSharedFiles(cfg)
                if (files != null) {
                    _sharedFiles.value = files
                }
            }
        }
    }

    fun uploadSharedFiles(uris: List<android.net.Uri>, context: android.content.Context) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val cfg = _config.value

            // 1. Resolve filenames up front
            val itemsToUpload = uris.map { uri ->
                var filename = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    ?: "shared_file_${System.currentTimeMillis()}"
                try {
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (nameIndex != -1) {
                                val name = cursor.getString(nameIndex)
                                if (!name.isNullOrBlank()) filename = name
                            }
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }

                val transfer = FileTransfer(
                    filename = filename,
                    type = TransferType.UPLOAD,
                    status = if (!cfg.isConfigured) TransferStatus.FAILED else TransferStatus.IN_PROGRESS,
                    errorMessage = if (!cfg.isConfigured) "Desktop not paired. Scan QR code." else null
                )
                Triple(uri, filename, transfer)
            }

            // 2. Prepend all items to the transfers list so user sees them immediately
            val newTransfers = itemsToUpload.map { it.third }
            _transfers.value = newTransfers + _transfers.value.take(maxOf(0, 30 - newTransfers.size))

            if (!cfg.isConfigured) {
                return@launch
            }

            // 3. Upload sequentially to guarantee network stability and avoid connection saturation
            var anySuccess = false
            for ((uri, filename, transfer) in itemsToUpload) {
                try {
                    val (success, errorMsg) = repo.uploadFileUri(cfg, uri, filename)
                    if (success) anySuccess = true
                    _transfers.value = _transfers.value.map {
                        if (it.id == transfer.id) it.copy(
                            status = if (success) TransferStatus.SUCCESS else TransferStatus.FAILED,
                            errorMessage = errorMsg
                        ) else it
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    _transfers.value = _transfers.value.map {
                        if (it.id == transfer.id) it.copy(
                            status = TransferStatus.FAILED,
                            errorMessage = e.message ?: "Upload failed"
                        ) else it
                    }
                }
            }

            // 4. Refresh file list after batch upload finishes
            if (anySuccess) {
                val files = repo.getSharedFiles(cfg)
                if (files != null) _sharedFiles.value = files
            }
        }
    }

    fun uploadSharedFile(uri: android.net.Uri, context: android.content.Context) {
        uploadSharedFiles(listOf(uri), context)
    }

    fun downloadSharedFile(filename: String, context: android.content.Context) {
        viewModelScope.launch {
            val cfg = _config.value
            if (!cfg.isConfigured) {
                val failTransfer = FileTransfer(
                    filename = filename,
                    type = TransferType.DOWNLOAD,
                    status = TransferStatus.FAILED,
                    errorMessage = "Desktop not paired. Scan QR code."
                )
                _transfers.value = listOf(failTransfer) + _transfers.value.take(19)
                return@launch
            }
            val transfer = FileTransfer(filename = filename, type = TransferType.DOWNLOAD)
            _transfers.value = listOf(transfer) + _transfers.value.take(19)
            val (result, errorMsg) = repo.downloadFile(cfg, filename)
            val success = result != null
            _transfers.value = _transfers.value.map {
                if (it.id == transfer.id) it.copy(
                    status = if (success) TransferStatus.SUCCESS else TransferStatus.FAILED,
                    errorMessage = errorMsg
                ) else it
            }
            if (success && result != null) {
                // Notify the media scanner so Downloads shows up immediately
                try {
                    android.media.MediaScannerConnection.scanFile(
                        context, arrayOf(result.absolutePath), null, null
                    )
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** Mark local data as dirty; the next 3-second poll will push it. */
    private fun markLocalDirty() {
        _localDirtyTs = System.currentTimeMillis()
    }
}
