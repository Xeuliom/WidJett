<div align="center">

# 🪟 WidJett
### Floating Desktop Widgets for Windows

**A lightweight, always-on-desktop widget engine built with PyQt5.**  
Glassmorphic UI · Customizable themes · Windows-native integration

![Python](https://img.shields.io/badge/Python-3.8%2B-blue?style=flat-square&logo=python)
![PyQt5](https://img.shields.io/badge/PyQt5-5.15%2B-green?style=flat-square)
![Platform](https://img.shields.io/badge/Platform-Windows%2010%2F11-0078D4?style=flat-square&logo=windows)
![License](https://img.shields.io/badge/License-MIT-purple?style=flat-square)

</div>

---

## ✨ Features

| Widget | Description |
|---|---|
| 🕐 **Clock** | Live digital clock with date display |
| 📅 **Calendar** | Monthly calendar grid with persistent custom events |
| ⏱️ **Timer & Alarm** | Countdown timer + multi-alarm system (repeating days, editing, toggles) |
| ✅ **Todo** | Task list with priorities, autosaved to disk |
| 📋 **Clipboard** | Tracks last 12 clipboard entries across apps |
| 📒 **Smart Notes** | Full note-taking panel with search and tagging |
| 🕌 **Prayer Times** | Live Aladhan API integration with next-prayer countdown |

**Hub features:**
- 🎨 Fully customizable widget theme (header + body RGBA)
- 🖋️ Global custom font selection 
- 📌 Pin (Always on Top) per widget
- 🚀 Optional Windows startup integration toggle
- 💾 All data persisted in `%APPDATA%\Roaming\widjett\`

---

## 🛠️ Installation

> **Requires Python 3.8+ and Windows 10/11**

### 1. Clone the repo

```bash
git clone https://github.com/youruser/widjett.git
cd widjett
```

### 2. Install dependencies

```bash
pip install -r requirements.txt
```

### 3. Run

```bash
python main.py
```

---

## 📦 Build Standalone EXE

```bash
python -m PyInstaller --clean widjett.spec
```

Output: `dist/widjett.exe` — single-file, no Python installation required.

---

## 📁 Project Structure

```
widjett/
├── main.py               # Entry point & all core widgets
├── widgets/
│   └── smartnotes.py     # Smart Notes widget module
├── alarm.wav             # Alarm sound (bundled into exe)
├── logo.png              # App icon (bundled into exe)
├── widjett.spec          # PyInstaller build spec
├── requirements.txt      # pip dependencies
└── data.json             # Runtime data (auto-generated)
```

---

## ⚙️ Data & Persistence

All user data is stored in:

```
%APPDATA%\widjett\
├── data.json              # Widget positions, todos, theme colors, global fonts
├── notes.json             # Smart Notes content
├── calendar_events.json   # Calendar widget events
└── prayer_settings.json   # Prayer Times location settings
```

These files are created automatically on first run.

---

## 🔑 Dependencies

| Package | Use |
|---|---|
| `PyQt5` | UI framework (widgets, layouts, painting) |
| `requests` | Live API polling (Prayer Times) |
| `pywin32` | Windows clipboard, process, registry APIs |
| `pynput` | Global hotkey listener |
| `watchdog` | File system watcher for Smart Notes live reload |
| `psutil` | CPU / RAM / disk metrics for Radar widget |

---

## 🔄 Changelog

### v1.3.0 - System Monitor Dashboard *(2026-08-04)*

#### 💻 System Monitor Widget
- **New Widget**: Added a comprehensive System Monitor widget to track real-time system performance.
- **Premium Dashboard UI**: Designed a compact, modern layout featuring circular progress rings (donut charts) for CPU, RAM, and Disk space.
- **Core Heatmap**: Replaced bulky vertical bars with a dense, minimalist grid of blocks that light up based on individual core activity.
- **Background Data Polling**: Offloaded all heavy `psutil` system sampling to a background `QThread` to ensure smooth, lag-free UI interactions.
- **Accurate CPU Scaling**: Normalized process CPU usage by dividing by logical core count, providing true 0-100% metrics and ignoring the "System Idle Process" to match real resource usage.

---

### v1.2.0 - UI Fixes & Prayer Times Launch *(2026-07-19)*

#### 🕌 Prayer Times Widget — Now Live
- **Widget enabled**: Removed the temporary UI disable comment; `Prayer Times` now appears in the Hub launcher alongside all other widgets.
- **Thread-safe fetch**: Replaced the old `QTimer.singleShot` cross-thread calls with a proper `queue.Queue` drain pattern (`_fetch_queue`). Background fetch results are now safely consumed on the main thread via a new `_tick()` method.
- **Daily auto-refresh**: Moved the "re-fetch if date changed" check into `_tick()` so it happens once per second without blocking the UI.
- **Graceful `requests` handling**: If the `requests` package is not installed the countdown label now shows a clear ❌ message instead of crashing.
- **URL encoding**: City names with spaces/special characters are now `urllib.parse.quote`-encoded before being sent to the Aladhan API.
- **Dedicated `LocationDialog`**: Replaced the hacked `EditTaskDialog` reuse with a proper `LocationDialog` class — a clean glassmorphic input dialog with Cancel / Save buttons.
- **Button polish**: Settings ⚙ and Refresh ⟳ buttons now have full styled hover states matching the app's purple/teal accent palette with tooltips.

#### 📅 Calendar Widget Improvements
- **Jump-to-date picker**: Clicking the month/year label now opens a popup dialog (`_select_month_year`) with a month combo-box and year spin-box so you can jump to any month/year instantly.
- **Month label → clickable button**: Replaced the static `QLabel` with a `QPushButton` (pointing-hand cursor, transparent style) to make the jump-to-date feature discoverable.
- **Navigation arrow glyphs**: Swapped `◀`/`▶` for plain `<`/`>` to avoid potential font-rendering issues on some Windows configurations.
- **Day button sizing**: Font size raised to `14px` and transparent borders added on non-event days to prevent layout jitter on hover.

#### 🪟 Widget Drag — Edge Snapping
- **Screen-edge snap**: Dragging any floating widget now snaps to the edges of the primary monitor when within 12 px, making neat widget arrangement effortless.

#### 📒 Smart Notes
- **Wider default size**: Minimum width increased from `420px` → `560px` and default resize set to `560×580` for a more comfortable writing area.

#### 🏗️ Build / Spec
- **Aggressive exclusions in `widjett.spec`**: Added a comprehensive exclusion list for unused PyQt5 sub-modules (`QtNetwork`, `QtWebEngine`, `QtSql`, `QtOpenGL`, etc.) and heavy scientific packages (`numpy`, `pandas`, `scipy`, `PIL`, `IPython`). This significantly reduces EXE build time and output size.

---

### v1.1.0 - Hub & Widgets Overhaul
- **Hub UI Overhaul**: Replaced "Customize Colors" with a unified "General Settings" menu. Added the ability to select a global custom font and toggle Run on Windows Startup.
- **New Widget**: Added the `Calendar` widget featuring an interactive grid, current-day highlighting, and a persistent daily events editor.
- **Alarm Widget Rework**: Completely rebuilt from a single timer into a fully-fledged multi-alarm system (like a smartphone). Features include repeating days ("Mon", "Tue"), individual on/off toggles, and edit/delete capabilities with proper UI formatting.
- **Smart Notes**: Fixed a bug where hitting "Enter" for newlines would get mangled upon saving/reopening.
- **Clipboard**: Widened the "Clear" button for correct rendering and themed the horizontal scrollbar to match the rest of the app's glassmorphic design.
- **Prayer Times (Beta)**: Merged the backend logic for a new Aladhan API widget (currently disabled in UI pending final polish).
- **Build Spec**: Updated `widjett.spec` to correctly bundle `requests`, `urllib3`, and `email` for seamless `.exe` generation.

---

## 📜 License

MIT — free to use, modify, and distribute.
