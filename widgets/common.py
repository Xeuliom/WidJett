# -*- coding: utf-8 -*-
"""
Shared thread-safe persistence and UI helpers for WidJett widgets.
"""

from __future__ import annotations

import json
import os
import tempfile
import threading
from pathlib import Path

# Re-entrant lock protecting in-memory data_ref and JSON disk persistence
# shared between the Qt GUI thread and the background SyncServer threads.
DATA_LOCK = threading.RLock()


def load_json_safe(path: Path, default=None):
    """Read and parse a JSON file safely under DATA_LOCK."""
    with DATA_LOCK:
        try:
            if path.exists():
                with open(path, "r", encoding="utf-8") as f:
                    return json.load(f)
        except Exception as e:
            print(f"[JSON] Failed to read {path.name}: {e}")
    return default() if callable(default) else default


def atomic_write_json(path: Path, data, *, indent: int | None = 2) -> None:
    """Atomically serialize JSON to `path` via a temp file + os.replace under DATA_LOCK."""
    with DATA_LOCK:
        path.parent.mkdir(parents=True, exist_ok=True)
        tmp_path: str | None = None
        try:
            with tempfile.NamedTemporaryFile(
                mode="w",
                encoding="utf-8",
                dir=str(path.parent),
                prefix=f".{path.stem}_",
                suffix=".tmp",
                delete=False,
            ) as tmp:
                tmp_path = tmp.name
                json.dump(data, tmp, indent=indent, ensure_ascii=False)
                tmp.flush()
                os.fsync(tmp.fileno())
            os.replace(tmp_path, str(path))
            tmp_path = None
        finally:
            if tmp_path and os.path.exists(tmp_path):
                try:
                    os.unlink(tmp_path)
                except OSError:
                    pass


def pick_date_dialog(parent, initial_date: str | None = None) -> tuple[str, str | None]:
    """
    Show a dark-themed popup QCalendarWidget dialog.

    Returns:
        ("set", "yyyy-MM-dd") when the user clicks Set Date
        ("clear", None)       when the user clicks Clear Date
        ("cancel", None)      when dismissed / cancelled
    """
    from PyQt5.QtCore import Qt, QDate
    from PyQt5.QtGui import QColor, QTextCharFormat
    from PyQt5.QtWidgets import (
        QCalendarWidget, QDialog, QHBoxLayout, QPushButton, QVBoxLayout,
    )

    dlg = QDialog(parent)
    dlg.setWindowFlags(Qt.FramelessWindowHint | Qt.Popup)
    dlg.setStyleSheet("""
        QDialog { background-color: rgba(18,18,30,255); border: 1px solid rgba(255,255,255,30); border-radius: 8px; }
        QCalendarWidget QWidget { alternate-background-color: rgba(255,255,255,5); background-color: rgba(18,18,30,255); }
        QCalendarWidget QAbstractItemView:enabled { color: white; background-color: rgba(18,18,30,255); selection-background-color: #9d8df5; selection-color: white; }
        QCalendarWidget QWidget#qt_calendar_navigationbar { background-color: rgba(30,28,52,255); }
        QCalendarWidget QToolButton { color: white; background-color: transparent; }
        QCalendarWidget QToolButton:hover { background-color: rgba(255,255,255,20); }
        QCalendarWidget QMenu { background-color: #1e1c34; color: white; }
        QCalendarWidget QSpinBox { background-color: transparent; color: white; selection-background-color: #9d8df5; }
    """)
    lay = QVBoxLayout(dlg)

    cal = QCalendarWidget()
    # Override Qt's default red weekend format so Sat/Sun match the dark theme.
    wknd_fmt = QTextCharFormat()
    wknd_fmt.setForeground(QColor("#eeeef8"))
    cal.setWeekdayTextFormat(Qt.Saturday, wknd_fmt)
    cal.setWeekdayTextFormat(Qt.Sunday, wknd_fmt)

    if initial_date:
        qd = QDate.fromString(initial_date[:10], "yyyy-MM-dd")
        if qd.isValid():
            cal.setSelectedDate(qd)

    lay.addWidget(cal)

    btn_row = QHBoxLayout()
    clear_btn = QPushButton("Clear Date")
    clear_btn.setStyleSheet(
        "padding: 6px; border-radius: 4px; background: rgba(200,50,50,150); color: white;"
    )
    clear_btn.clicked.connect(lambda: dlg.done(2))
    btn_row.addWidget(clear_btn)

    ok_btn = QPushButton("Set Date")
    ok_btn.setStyleSheet(
        "padding: 6px; border-radius: 4px; background: rgba(157,141,245,200); color: white;"
    )
    ok_btn.clicked.connect(dlg.accept)
    btn_row.addWidget(ok_btn)

    lay.addLayout(btn_row)

    res = dlg.exec_()
    if res == QDialog.Accepted:
        return "set", cal.selectedDate().toString("yyyy-MM-dd")
    if res == 2:
        return "clear", None
    return "cancel", None
