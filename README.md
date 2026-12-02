<div align="center">

# 🪟 WidJett
### Floating Desktop Widgets & Mobile Companion Ecosystem

**A lightweight, always-on-desktop widget engine built with PyQt5 paired with a modern Android companion app.**  
Glassmorphic UI · Two-Way LAN Sync · Global Quick Capture · Home Screen Widgets · Native System Integration

[![Python](https://img.shields.io/badge/Python-3.8%2B-3776AB?style=flat-square&logo=python&logoColor=white)](https://python.org)
[![PyQt5](https://img.shields.io/badge/PyQt5-5.15%2B-41CD52?style=flat-square&logo=qt&logoColor=white)](https://riverbankcomputing.com/software/pyqt/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Jetpack Compose](https://img.shields.io/badge/Android-Jetpack%20Compose-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Platform](https://img.shields.io/badge/Platform-Windows%2010%2F11%20%7C%20Android-0078D4?style=flat-square&logo=windows&logoColor=white)](https://microsoft.com/windows)
[![License](https://img.shields.io/badge/License-MIT-purple?style=flat-square)](LICENSE)

</div>

---

## ✨ Desktop Widgets

| Widget | Description |
|---|---|
| 🕐 **Clock** | Digital clock with real-time seconds, date, and always-on-top mode. |
| 📅 **Calendar** | Monthly calendar grid, jump-to-date picker, daily event editor, and clickable due tasks/notes that jump straight to their source widget. |
| ⏱️ **Timer & Alarm** | Countdown timer + smartphone-grade multi-alarm system (repeating days, custom audio alerts, and instant launch from Quick Capture). |
| ✅ **Todo** | Persistent task list with group progress badges (`active/total`, `✓`), responsive auto-fit width, word wrapping, inline descriptions, filters (`All` / `Active` / `Due`), Clear Completed, and right-click reordering/group moves. |
| 📋 **Clipboard** | Multi-entry history monitor tracking your recent clipboard copies. |
| 📒 **Smart Notes** | Dedicated note-taking panel with instant search, color themes, pinning, due dates, and debounced auto-saving. |
| 🕌 **Prayer Times** | Aladhan API integration with live next-prayer countdown, background **Always On** `PrayerService`, configurable advance reminders, Windows tray/toast alerts, and built-in/custom **Takbir & Adhan** audio playback. |
| 💻 **System Monitor** | Live CPU core heatmap, circular progress donuts for RAM & Disk, and top process monitor. |
| 📑 **Daily Agenda** | Unified dashboard aggregating overdue, today, tomorrow, and 7-day tasks, notes, and calendar events — click any card to jump directly to the target task group, note, or date. |
| 📁 **File Share** | Direct local file transfer hub between Windows desktop and Android devices over Wi-Fi. |

### 🎛️ Desktop Hub & Engine Capabilities
- ⚡ **Global Quick Capture (`Ctrl+Shift+Space`)**: System-wide hotkey (also in the Hub & System Tray) to quickly add a Task (with group & due date), write a Note, or launch a Countdown Timer (`5m` / `15m` / `25m` / `45m` presets or custom).
- 🔒 **Title Bar Context Menu**: Right-click any widget header to **Lock Position**, toggle **Always on Top**, **Minimize / Restore**, or set per-widget **Opacity** (`35%`–`100%`).
- 🖥️ **Multi-Monitor Reclamation & Hub Quick-Close**: Automatically detects display changes (`screenRemoved` / `primaryScreenChanged`) to rescue offscreen windows onto an active monitor, and displays contextual `✕` close buttons next to open widgets in the Hub.
- 🛡️ **Sync Diagnostics & Firewall Helper**: Pair Phone dialog shows live TCP/UDP server bind status (`7788`/`7789`), all local IP addresses, and a one-click elevated **Windows Firewall** rule button.
- 🔒 **Thread-Safe Atomic Persistence**: Shared `DATA_LOCK` (`RLock`) and atomic temp-file writes (`fsync` + `os.replace`) protect all JSON storage across GUI and background sync threads.
- 🎨 **Glassmorphism, Fonts & Startup**: Custom header/body RGBA tinting, global system font picker, 12 px magnetic edge snapping, Windows startup toggle, and background GitHub auto-updates.

---

## 📱 Android Companion App

WidJett includes a native Android companion app built with **Kotlin, Jetpack Compose, Room, WorkManager, and Jetpack Glance** located in [`android/`](android/).

- ⚡ **Seamless QR Pairing**: Pair phone and PC instantly by scanning a QR code from the Desktop Hub.
- 🔄 **Resilient Multi-Network LAN Sync**:
  - Automatically discovers the desktop via UDP discovery broadcasts (`7789`) and re-discovers seamlessly in `SyncWorker` if the desktop IP changes.
  - Reconnects automatically across different Wi-Fi networks and subnets with token-authenticated HTTP REST sync (`7788`).
  - Refreshes all home screen widgets automatically after syncs and local edits.
- 📲 **5 Android Home Screen App Widgets (Jetpack Glance)**:
  - **To-Do List Widget**: Live Room-backed pending tasks with group labels, tap-to-complete checkboxes (with instant background sync), and `+ Add` quick button.
  - **Quick Notes Widget**: Pinned-first note cards preserving note colors; tap any note to edit it in place or tap `+ Write` for a new note.
  - **Daily Agenda Widget**: Today's date, calendar event, pending task count & top task, next enabled alarm time, and quick `+ Todo` / `+ Note` buttons.
  - **Prayer Times Widget**: Next prayer time (including tomorrow's Fajr rollover), Hijri date, offline cache fallback, and tap-to-refresh.
  - **Sync & Quick Actions Bar**: Live sync indicator dot (green/amber/red + last sync time), tap-to-sync trigger, and `+ To-Do` / `+ Note` shortcuts.
- ✨ **Floating Quick Entry Overlay (`QuickEntryActivity`)**: Translucent Material 3 dialog launched directly from home screen widgets to add tasks (with group chips & `+ Add More` continuous mode) or create/edit colored, pinnable notes over your launcher without opening the full app.
- ⏰ **Background Alarm & Reminders**: Foreground `TimerService` and Android `AlarmManager` with device reboot persistence (`BootReceiver`) and `DailyReminderWorker`.
- 📂 **Instant File Sharing**: Send and receive files between PC and Android (including Android Share Sheet integration) without cloud storage or cables.

---

## 🛠️ Getting Started

### Prerequisites
- **Windows**: Windows 10 or 11, Python 3.8+
- **Android** (Optional): Android 8.0+ (API 26+) for the companion app

---

### 🖥️ Windows Desktop Setup

#### 1. Clone the repository
```bash
git clone https://github.com/Xeuliom/WidJett.git
cd WidJett
```

#### 2. Install dependencies
```bash
pip install -r requirements.txt
```

#### 3. Run WidJett
```bash
python main.py
```
*(Or run via the bootstrapper with windowed logging & staged update checks: `python boot.py`)*

#### 4. Build Standalone Windows Executable
Run the one-click Windows build script:
```cmd
build_pc.bat
```
*Or invoke PyInstaller directly:*
```bash
python -m PyInstaller --clean widjett.spec
```
The compiled single-file binary will be located at `dist/widjett.exe` (and copied to `release/WidJett-Windows.exe` when using `build_pc.bat`).

#### 5. Build Full Release Bundle (Windows EXE + Android APK)
Build both the Windows executable and Android debug APK into `release/`:
```cmd
build_releases.bat
```
Outputs `release/WidJett-Windows.exe` and `release/WidJett-Android.apk`.

---

### 📱 Android Companion Setup

Ensure your Android device has **USB Debugging** (or Wireless Debugging) enabled and is connected via USB or `adb connect`.

#### Automated 1-Click Install
Run the provided batch or PowerShell script from the repository root (auto-detects `adb.exe` across standard Android SDK paths and launches the app after installation):
```cmd
install_mobile.bat
```
*Or with PowerShell:*
```powershell
.\install_mobile.ps1
```

#### Developer Hot-Reload / Auto-Deploy
Watch Kotlin and Android resource files for changes and automatically rebuild/deploy to your device:
```bash
python watch_and_deploy.py
```

---

## 📁 Project Structure

```
WidJett/
├── boot.py                   # Entry bootstrapper (noconsole logging, version-guarded auto-updater)
├── main.py                   # Desktop application, Hub, Quick Capture, PrayerService & widgets
├── sync_server.py            # Desktop LAN sync server (HTTP + UDP discovery beacon)
├── widjett.spec              # PyInstaller single-file EXE build specification
├── requirements.txt          # Python package dependencies
├── version.json              # Version metadata for updater
│
├── widgets/                  # Modular desktop widgets & shared utilities
│   ├── common.py             # Thread-safe DATA_LOCK, atomic JSON persistence, shared date picker
│   ├── audio.py              # Windows MCI / winsound Takbir & Adhan audio engine + WAV synth
│   ├── sysmonitor.py         # Advanced system monitor (CPU heatmap, RAM, Disk, processes)
│   └── smartnotes.py         # Smart Notes editor with search, pinning, due dates & autosave
│
├── android/                  # Native Android Companion App (Jetpack Compose)
│   ├── app/src/main/
│   │   ├── java/com/widjett/app/
│   │   │   ├── MainActivity.kt           # Mobile UI entry, Share Sheet & deep-link routing
│   │   │   ├── MainViewModel.kt          # Shared state, live sync & widget update triggers
│   │   │   ├── data/                     # Room DB, SyncRepository, SyncWorker, WidJettApp
│   │   │   ├── alarm/                    # TimerService, AlarmScheduler, AlarmReceiver, BootReceiver
│   │   │   ├── notifications/            # DailyReminderWorker, NotificationHelper, full-screen alarm
│   │   │   ├── ui/screens/               # Home, Todos, Notes, Calendar, Clipboard, Prayer, Timer, FileShare, Pair
│   │   │   └── widget/                   # 5 Glance Home Widgets + QuickEntryActivity overlay
│   │   ├── res/
│   │   │   ├── drawable/                 # App icons & widget card/pill drawables
│   │   │   ├── layout/                   # Home screen widget preview layouts
│   │   │   ├── values/                   # Strings, widget labels/descriptions & overlay theme
│   │   │   └── xml/                      # AppWidgetProvider metadata (Todo, Notes, Agenda, Prayer, Sync)
│   │   └── AndroidManifest.xml
│   ├── build.gradle.kts      # Android Gradle build scripts
│   └── settings.gradle.kts
│
├── build_pc.bat              # One-click Windows PyInstaller EXE release builder
├── build_releases.bat        # Combined Windows EXE + Android APK release builder
├── install_mobile.bat        # Automated ADB build & install script
├── install_mobile.ps1        # PowerShell ADB installer with SDK auto-detection
├── watch_and_deploy.py       # Live file watcher & auto-deploy daemon
└── logo.png                  # Application branding asset
```

---

## ⚙️ Data & Persistence

All desktop user data, audio assets, logs, and staged updates are stored locally in:

```
%APPDATA%\widjett\
├── data.json              # Widget positions, lock/opacity states, theme, font, todos, sync token
├── notes.json             # Smart Notes content & task groups
├── alarms.json            # Repeating alarm configurations
├── clipboard_history.json # Monitored clipboard entries
├── calendar_events.json   # Calendar daily events
├── prayer_settings.json   # Location, reminder, Always On & Takbir audio settings
├── prayer_cache.json      # Cached monthly Aladhan prayer timings
├── pomodoro.json          # Pomodoro stats & session counts
├── takbir.wav             # Persistent default Hijaz-maqam Takbir audio asset
├── alarm.wav              # Persistent default alarm sound asset
├── widjett.log            # Application stdout/stderr log (frozen windowed mode)
├── updates/               # Staged auto-update modules & version.json
└── tasks.txt              # System vacuum and logged tasks
```

---

## 🔑 Dependencies

| Component | Library | Purpose |
|---|---|---|
| **GUI** | `PyQt5` | Main window management, rendering, layouts |
| **Windows APIs** | `pywin32` | Clipboard monitoring, process management, registry startup |
| **Hotkeys** | `pynput` | Global hotkey hooks (`Ctrl+Shift+Space` Quick Capture) |
| **System Info** | `psutil` | CPU, RAM, Disk, and per-process usage statistics |
| **File Watcher** | `watchdog` | Live reload for notes and file modifications |
| **HTTP Client** | `requests` | Aladhan API integration for Prayer Times & Hijri events |
| **QR Pairing** | `qrcode[pil]` | Generates pairing QR codes directly in the Hub dialog |
| **Android UI & Widgets** | Jetpack Compose & Glance | Material 3 screens, overlay quick entry, and 5 home screen widgets |
| **Android Sync & Storage** | Room, DataStore, WorkManager & Retrofit/OkHttp | Offline-first storage, widget data bridge, and resilient LAN sync |

---

## 🔄 Changelog

### Latest Updates
- **⚡ Global Quick Capture (`Ctrl+Shift+Space`)**:
  - Added floating `QuickCaptureDialog` accessible globally via `Ctrl+Shift+Space`, the Hub, or the System Tray to rapidly add tasks (with group & due date), save notes, or start countdown timers (`5m` / `15m` / `25m` / `45m` presets or custom).
- **🕌 Background Prayer Service & Takbir / Adhan Audio**:
  - Introduced shared `PrayerService` supporting **Always On** background prayer tracking, countdowns, advance reminders (`5`–`30` mins), and Windows tray/toast alerts even when the Prayer Times widget is closed.
  - Added [`widgets/audio.py`](widgets/audio.py) using Windows MCI (`winmm.dll`) + `winsound` fallback to play custom audio files (`.mp3`, `.wav`, `.m4a`, `.aac`, `.wma`, `.mid`) or a built-in/synthesized Hijaz-maqam `takbir.wav` chime.
  - Added unified `PrayerSettingsDialog` (per-prayer alert checkboxes, volume slider, sound browser, live preview, reminder chime) and interactive `PrayerToast` / Tray `Stop Adhan` controls.
- **📲 Expanded Android Home Screen Widgets & Quick Entry Overlay**:
  - Expanded Glance widgets from 3 to **5**: **To-Do List**, **Quick Notes**, **Daily Agenda**, **Prayer Times**, and **Sync & Quick Actions Bar**, complete with launcher preview layouts and resizing support.
  - Added translucent `QuickEntryActivity` overlay for instant task entry (with group chips & `+ Add More`) and in-place colored/pinned note creation & editing straight from the Android home screen.
  - Hardened `WidJettApp` lazy Room DB initialization and `SyncWorker` automatic LAN IP re-discovery (`autoDiscover`) with automatic widget refreshes.
- **✅ To-Do, Agenda & Calendar Enhancements**:
  - Added dynamic responsive width (`360px`–`580px`), smart word wrapping, inline task descriptions, group progress badges (`active/total`, `✓`), task filters (`All` / `Active` / `Due`), `Clear Completed`, and a task context menu (Move Up/Down, Move to Group, Due Date, Edit, Delete).
  - Clicking items in **Daily Agenda** or linked due tasks/notes in **Calendar** now opens and focuses the exact target task group, note editor, or calendar date.
- **🪟 Hub, Multi-Monitor & Widget Controls**:
  - Added title bar right-click context menu for **Lock Position**, **Always on Top**, **Minimize/Restore**, and **Opacity** (`35%`–`100%`).
  - Added contextual `✕` close buttons next to open widgets in the Hub, automatic offscreen window reclamation on monitor changes, and full `cleanup_on_quit` lifecycle handling.
- **🔒 Thread-Safe Persistence, Sync & Build Hardening**:
  - Added [`widgets/common.py`](widgets/common.py) (`DATA_LOCK` + atomic `fsync`/`os.replace` JSON writes) shared across `main.py`, `smartnotes.py`, and `sync_server.py`.
  - Upgraded `SyncServer` (`SO_EXCLUSIVEADDRUSE`, fast IP logging skipping reverse DNS) and added live TCP/UDP status + a one-click Windows Firewall rule helper in the Pair Phone dialog.
  - Hardened `boot.py` (windowed `widjett.log` logging & strict version-checked updater) and added [`build_pc.bat`](build_pc.bat), [`build_releases.bat`](build_releases.bat), and improved [`install_mobile.ps1`](install_mobile.ps1).

### v1.4.0 — Android Companion App & Multi-Network Sync
- **📱 Android Companion App**:
  - Full native mobile companion written in Kotlin + Jetpack Compose.
  - Seamless two-way synchronization for Todos, Notes, Alarms, Calendar Events, and Prayer Times.
  - Android home screen app widgets (Todo Widget, Prayer Times Widget, Sync Status Widget).
  - Background `TimerService` and resilient `AlarmManager` with `BootReceiver` support.
- **🔄 Multi-Network Resilient LAN Sync**:
  - UDP discovery beacon & automatic IP resolution: devices discover and sync even across dual Wi-Fi networks and multi-homed subnets without requiring manual re-pairing.
  - Fast-ping latency debounce preventing connection status flickering.
  - Built-in zero-cloud LAN File Share between PC and Android.
- **📑 Daily Agenda Widget**:
  - Added new floating `Agenda` widget providing a consolidated view of today's schedule, active tasks, reminders, and notes.
- **🛡️ Repository Hardening**:
  - Comprehensive `.gitignore` configuration protecting sensitive runtime configs, 700MB+ crash dumps, and build caches.

### v1.3.0 — System Monitor Dashboard
- **💻 Modern System Monitor**: Compact circular progress donuts for CPU, RAM, and Disk space.
- **🔥 Core Heatmap**: Grid-based per-core CPU utilization canvas.
- **⚡ Background Polling**: Offloaded all metric collection to dedicated `QThread` to eliminate UI stutter.

### v1.2.0 — UI Fixes & Prayer Times Launch
- **🕌 Prayer Times**: Aladhan API integration with next-prayer countdown, threaded updates, and dedicated `LocationDialog`.
- **📅 Calendar**: Interactive month/year jump dialog and polished button interactions.
- **🧲 Edge Snapping**: Window dragging magnetically snaps to display edges.

---

## 📜 License

Distributed under the MIT License. See `LICENSE` for more information.
