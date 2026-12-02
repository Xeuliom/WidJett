import sys
import os
from pathlib import Path

def setup_logging():
    """Ensure sys.stdout and sys.stderr are valid writable streams even in windowed (noconsole) mode."""
    app_data = os.environ.get('APPDATA')
    base = Path(app_data) if app_data else Path.home()
    log_dir = base / "widjett"
    try:
        log_dir.mkdir(parents=True, exist_ok=True)
        log_file = log_dir / "widjett.log"
    except Exception:
        log_file = None

    class SafeStream:
        def __init__(self, target):
            self.target = target
        def write(self, text):
            if self.target:
                try:
                    with open(self.target, "a", encoding="utf-8") as f:
                        f.write(text)
                except Exception:
                    pass
        def flush(self):
            pass
        def isatty(self):
            return False

    if sys.stdout is None:
        sys.stdout = SafeStream(log_file)
    if sys.stderr is None:
        sys.stderr = SafeStream(log_file)

def _parse_ver(v: str) -> tuple[int, ...]:
    try:
        return tuple(int(x) for x in str(v).strip().split("."))
    except Exception:
        return (0,)


def setup_auto_updater():
    import json
    app_data = os.environ.get('APPDATA')
    base = Path(app_data) if app_data else Path.home()
    updates_dir = base / "widjett" / "updates"
    upd_ver_file = updates_dir / "version.json"
    if not (updates_dir.exists() and upd_ver_file.exists()):
        return

    bundled_base = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent))
    bundled_ver_file = bundled_base / "version.json"
    try:
        upd_ver = _parse_ver(json.loads(upd_ver_file.read_text(encoding="utf-8")).get("version", "0"))
        bun_ver = (
            _parse_ver(json.loads(bundled_ver_file.read_text(encoding="utf-8")).get("version", "0"))
            if bundled_ver_file.exists()
            else (0,)
        )
        # Only load updates_dir when its staged version is strictly newer than the bundled EXE.
        if upd_ver > bun_ver:
            sys.path.insert(0, str(updates_dir))
    except Exception:
        pass

if __name__ == "__main__":
    setup_logging()
    setup_auto_updater()
    # Now import and run main
    import main
    main.main()
