package com.widjett.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.widjett.app.data.models.CalendarEvent
import com.widjett.app.data.models.Note
import com.widjett.app.ui.screens.*
import com.widjett.app.ui.theme.WidJettTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    private var pendingRoute by mutableStateOf<String?>(null)

    // Notification permission for Android 13+
    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* granted or denied — silently continue */ }

    // ZXing QR scanner launcher
    private val qrLauncher = registerForActivityResult(ScanContract()) { result ->
        val uri = result.contents
        if (!uri.isNullOrBlank()) vm.pairFromQrUri(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Request notification permission on Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        handleIntent(intent)

        setContent {
            WidJettTheme {
                WidJettApp(
                    vm = vm,
                    onScanQr = { launchQrScanner() },
                    pendingRoute = pendingRoute,
                    onRouteNavigated = { pendingRoute = null }
                )
            }
        }
    }

    private fun launchQrScanner() {
        val opts = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Scan the QR from WidJett desktop")
            setOrientationLocked(false)
            setBeepEnabled(false)
        }
        qrLauncher.launch(opts)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        if (intent == null) return
        val navTarget = intent.getStringExtra("navigate")
        if (!navTarget.isNullOrBlank()) {
            pendingRoute = navTarget
        }

        if (intent.action == android.content.Intent.ACTION_SEND) {
            val uri = intent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
            if (uri != null) {
                vm.uploadSharedFiles(listOf(uri), this)
                android.widget.Toast.makeText(this, "Uploading file to PC...", android.widget.Toast.LENGTH_SHORT).show()
            }
        } else if (intent.action == android.content.Intent.ACTION_SEND_MULTIPLE) {
            val uris = intent.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
            if (!uris.isNullOrEmpty()) {
                vm.uploadSharedFiles(uris, this)
                android.widget.Toast.makeText(this, "Uploading ${uris.size} files to PC...", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
fun WidJettApp(
    vm: MainViewModel,
    onScanQr: () -> Unit,
    pendingRoute: String? = null,
    onRouteNavigated: () -> Unit = {}
) {
    val navController = rememberNavController()

    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            try {
                navController.navigate(route) {
                    launchSingleTop = true
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            onRouteNavigated()
        }
    }
    val config        by vm.config.collectAsState()
    val online        by vm.online.collectAsState()
    val syncStatus    by vm.syncStatus.collectAsState()
    val todos         by vm.todos.collectAsState()
    val clips         by vm.clipItems.collectAsState()
    val notes         by vm.notes.collectAsState()
    val calEvents     by vm.calEvents.collectAsState()
    val prayerCity    by vm.prayerCity.collectAsState()
    val prayerTimes   by vm.prayerTimes.collectAsState()
    val hijriDate     by vm.hijriDate.collectAsState()
    val alarms        by vm.alarms.collectAsState()
    val transfers     by vm.transfers.collectAsState()
    val isDiscovering by vm.isDiscovering.collectAsState()

    NavHost(navController = navController, startDestination = "home") {

        composable("home") {
            HomeScreen(
                todos         = todos,
                calEvents     = calEvents,
                alarms        = alarms,
                prayerTimes   = prayerTimes,
                hijriDate     = hijriDate,
                notes         = notes,
                onNavigate    = { route -> navController.navigate(route) },
                onPairClick   = { navController.navigate("pair") },
                syncConnected = online,
                syncStatus    = syncStatus
            )
        }

        composable("pair") {
            PairScreen(
                currentConfig  = config,
                onScanQr       = onScanQr,
                onManualPair   = { ip, port, token -> vm.saveConfig(ip, port, token) },
                onUnpair       = { vm.unpair() },
                onBack         = { navController.popBackStack() },
                isDiscovering  = isDiscovering,
                onAutoDiscover = { vm.triggerAutoDiscover() }
            )
        }

        composable("fileshare") {
            val sharedFiles by vm.sharedFiles.collectAsState()
            LaunchedEffect(Unit) {
                while (true) {
                    vm.fetchSharedFiles()
                    kotlinx.coroutines.delay(3000)
                }
            }
            val context = LocalContext.current
            FileShareScreen(
                files            = sharedFiles,
                transfers        = transfers,
                onDownload       = { filename -> vm.downloadSharedFile(filename, context) },
                onUpload         = { uri -> vm.uploadSharedFile(uri, context) },
                onUploadMultiple = { uris -> vm.uploadSharedFiles(uris, context) },
                onRefresh        = { vm.fetchSharedFiles() },
                onBack           = { navController.popBackStack() },
                syncStatus       = syncStatus
            )
        }



        composable("todo") {
            TodoScreen(
                todos         = todos,
                notes         = notes,
                onNavigate    = { route -> navController.navigate(route) },
                onAdd         = { title, noteId -> vm.addTodo(title, noteId) },
                onAddGroup    = { title, color ->
                    vm.saveNote(
                        Note(
                            id = java.util.UUID.randomUUID().toString(),
                            title = title,
                            color = color,
                            body = "",
                            isTaskGroup = true,
                            hideInTodo = false
                        )
                    )
                },
                onUpdateGroup = { id, title, color ->
                    val existing = notes.firstOrNull { it.id == id }
                    if (existing != null) {
                        vm.saveNote(
                            existing.copy(
                                title = title,
                                color = color,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    }
                },
                onDeleteGroup = { id ->
                    vm.deleteGroup(id)
                },
                onToggle      = { vm.toggleTodo(it) },
                onDelete      = { vm.deleteTodo(it) },
                onBack        = { navController.popBackStack() },
                syncStatus    = syncStatus
            )
        }

        composable("timer") {
            TimerScreen(
                alarms      = alarms,
                onAddAlarm  = { label, hour, minute, days, ringtoneUri, ringtoneTitle, snoozeMins, snoozeCount ->
                    vm.addAlarm(label, hour, minute, days, ringtoneUri, ringtoneTitle, snoozeMins, snoozeCount)
                },
                onToggle    = { vm.toggleAlarm(it) },
                onUpdate    = { vm.updateAlarm(it) },
                onDelete    = { vm.deleteAlarm(it) },
                onBack      = { navController.popBackStack() },
                syncStatus  = syncStatus
            )
        }

        composable("clipboard") {
            ClipboardScreen(
                entries       = clips,
                onAddEntry    = { vm.addClip(it) },
                onDeleteEntry = { vm.deleteClip(it) },
                onClearAll    = { vm.clearClips() },
                onBack        = { navController.popBackStack() },
                syncStatus    = syncStatus
            )
        }

        composable(
            route = "notes?noteId={noteId}",
            arguments = listOf(androidx.navigation.navArgument("noteId") { type = androidx.navigation.NavType.StringType; nullable = true })
        ) { backStackEntry ->
            val initialNoteId = backStackEntry.arguments?.getString("noteId")
            NotesScreen(
                notes         = notes,
                todos         = todos,
                initialNoteId = initialNoteId,
                onSave        = { vm.saveNote(it) },
                onDelete      = { vm.deleteNote(it) },
                onAddTodo     = { title, noteId -> vm.addTodo(title, noteId) },
                onToggleTodo  = { vm.toggleTodo(it) },
                onDeleteTodo  = { vm.deleteTodo(it) },
                onBack        = { navController.popBackStack() },
                syncStatus    = syncStatus
            )
        }

        composable("calendar") {
            val eventsMap = remember(calEvents) {
                calEvents.associateBy { it.dateKey }
            }
            CalendarScreen(
                events     = eventsMap,
                onSave     = { key, text -> vm.saveCalEvent(key, text) },
                onDelete   = { key -> vm.deleteCalEvent(key) },
                onBack     = { navController.popBackStack() },
                syncStatus = syncStatus
            )
        }

        composable("prayer") {
            PrayerScreen(
                city         = prayerCity,
                prayerTimes  = prayerTimes,
                hijriDate    = hijriDate,
                onCityChange = { vm.updatePrayerCity(it) },
                onFetchTimes = { vm.fetchPrayerTimesIfNeeded() },
                onBack       = { navController.popBackStack() }
            )
        }
    }
}
