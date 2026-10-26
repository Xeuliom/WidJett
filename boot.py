import sys
import os
from pathlib import Path

def setup_auto_updater():
    app_data = os.environ.get('APPDATA')
    base = Path(app_data) if app_data else Path.home()
    updates_dir = base / "widjett" / "updates"

    if updates_dir.exists():
        # Insert updates_dir at the beginning of sys.path so it overrides bundled modules
        sys.path.insert(0, str(updates_dir))

if __name__ == "__main__":
    setup_auto_updater()
    # Now import and run main
    import main
    main.main()
