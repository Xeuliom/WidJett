import sys

with open('c:/Users/viewsonic/Desktop/winapp/main.py', 'r', encoding='utf-8') as f:
    content = f.read()

# 1. Imports
import_sysmon = '''
try:
    from widgets.sysmonitor import SysMonitorWidget as _SysMonitorWidget
    _HAS_SYSMONITOR = True
except ImportError as _sysmon_err:
    _HAS_SYSMONITOR = False
    print(f"[WARN] SysMonitor not loaded: {_sysmon_err}")
'''

content = content.replace('try:\n    import requests as _requests', import_sysmon + '\ntry:\n    import requests as _requests')

# 2. Wrapper class
wrapper_class = '''
class SysMonitorFloatingWidget(FloatingWidget):
    WIDGET_TYPE = "sysmonitor"
    def __init__(self, widget_id: str, data_ref: dict, x: int = 200, y: int = 200):
        super().__init__("💻  System Monitor", widget_id, data_ref, x, y)
        self.setFixedWidth(380)
        self._content_layout.setContentsMargins(12, 12, 12, 12)
        if _HAS_SYSMONITOR:
            self.mon = _SysMonitorWidget(self)
            self.add_to_content(self.mon)
        else:
            lbl = QLabel("SysMonitor requires psutil.")
            self.add_to_content(lbl)

'''
content = content.replace('class Launcher(QWidget):', wrapper_class + '\nclass Launcher(QWidget):')

# 3. Launcher init
content = content.replace('self._notes_widget:     SmartNotesFloatingWidget | None = None', 'self._notes_widget:     SmartNotesFloatingWidget | None = None\n        self._sysmonitor_widget:SysMonitorFloatingWidget | None = None')

# 4. Spawn buttons
btn_code = '''        self._btn_calendar = self._make_launch_btn(
            "📅  Calendar",           self._spawn_calendar,   "#3b82f6")
        self._btn_sysmonitor = self._make_launch_btn(
            "💻  System Monitor",     self._spawn_sysmonitor, "#fb923c")'''
content = content.replace('        self._btn_calendar = self._make_launch_btn(\n            "📅  Calendar",           self._spawn_calendar,   "#3b82f6")', btn_code)

content = content.replace('cv.addWidget(self._btn_calendar)', 'cv.addWidget(self._btn_calendar)\n        cv.addWidget(self._btn_sysmonitor)')

# 5. Spawn method
spawn_sys = '''    def _spawn_sysmonitor(self) -> None:
        self._spawn_singleton(
            "_sysmonitor_widget", SysMonitorFloatingWidget,
            "_btn_sysmonitor", "System Monitor", "sysmonitor")

'''
content = content.replace('    def _spawn_notes(self)      -> None:', spawn_sys + '    def _spawn_notes(self)      -> None:')

# 6. Close map
close_map_line = '            (SmartNotesFloatingWidget,   "_notes_widget",      "_btn_notes"),'
content = content.replace(close_map_line, close_map_line + '\n            (SysMonitorFloatingWidget,   "_sysmonitor_widget", "_btn_sysmonitor"),')

# 7. Type map
type_map_line = '            "smartnotes": SmartNotesFloatingWidget,'
content = content.replace(type_map_line, type_map_line + '\n            "sysmonitor": SysMonitorFloatingWidget,')

# 8. Restore map
restore_map_line = '                (SmartNotesFloatingWidget,   "_notes_widget",      "_btn_notes",      "Smart Notes"),'
content = content.replace(restore_map_line, restore_map_line + '\n                (SysMonitorFloatingWidget,   "_sysmonitor_widget", "_btn_sysmonitor", "System Monitor"),')

with open('c:/Users/viewsonic/Desktop/winapp/main.py', 'w', encoding='utf-8') as f:
    f.write(content)
