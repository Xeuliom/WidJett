# -*- coding: utf-8 -*-
"""
SysMonitorWidget — Live System Monitor
=======================================
Shows real-time CPU usage, RAM / swap usage, disk usage, network I/O rates,
and the top-5 CPU-hungry processes using a modern, compact dashboard layout.

All heavy sampling is done on a background QThread to avoid freezing the UI.
Dependencies: psutil (already in requirements.txt)
"""

from __future__ import annotations

import os
import math
import time
from collections import deque

from PyQt5.QtCore import Qt, QTimer, QRectF, QPointF, QSize, QThread, pyqtSignal
from PyQt5.QtGui import (
    QColor, QFont, QPainter, QBrush, QPen,
    QLinearGradient, QPainterPath, QFontMetrics,
)
from PyQt5.QtWidgets import (
    QWidget, QLabel, QVBoxLayout, QHBoxLayout, QGridLayout,
    QFrame, QSizePolicy
)

try:
    import psutil
    _HAS_PSUTIL = True
except ImportError:
    _HAS_PSUTIL = False

# ── Design tokens ────────────────────────────────────────────────────────────
_BG         = "rgba(14, 14, 22, 0)"
_ACCENT     = "#9d8df5"   # violet
_ACCENT2    = "#5dd6b5"   # teal
_ACCENT3    = "#f472b6"   # pink
_ACCENT4    = "#fb923c"   # orange
_TEXT       = "#eeeef8"
_TEXT_DIM   = "#7a7a9a"
_TRACK_BG   = "rgba(255, 255, 255, 12)"

_BAR_GRAD   = [
    (0.0,  "#5dd6b5"),   # teal   — calm / low
    (0.55, "#9d8df5"),   # violet — moderate
    (0.80, "#f472b6"),   # pink   — elevated
    (1.0,  "#fb4555"),   # red    — critical
]

_HISTORY_LEN = 60

def _lerp_color(t: float) -> QColor:
    """Linearly interpolate through _BAR_GRAD stops for value t in [0, 1]."""
    t = max(0.0, min(1.0, t))
    for i in range(len(_BAR_GRAD) - 1):
        t0, c0 = _BAR_GRAD[i]
        t1, c1 = _BAR_GRAD[i + 1]
        if t <= t1:
            alpha = (t - t0) / (t1 - t0) if (t1 - t0) > 0 else 0.0
            a = QColor(c0)
            b = QColor(c1)
            return QColor(
                int(a.red()   + alpha * (b.red()   - a.red())),
                int(a.green() + alpha * (b.green() - a.green())),
                int(a.blue()  + alpha * (b.blue()  - a.blue())),
            )
    return QColor(_BAR_GRAD[-1][1])


# ── UI Components ────────────────────────────────────────────────────────────

class _RingGraph(QWidget):
    """Circular progress ring with percentage in the middle and label below."""
    def __init__(self, label: str, parent=None):
        super().__init__(parent)
        self._label = label
        self._value = 0.0
        self.setFixedSize(80, 100)
        self.setAttribute(Qt.WA_TranslucentBackground)

    def set_value(self, v: float):
        self._value = max(0.0, min(100.0, v))
        self.update()

    def paintEvent(self, _event):
        painter = QPainter(self)
        painter.setRenderHint(QPainter.Antialiasing)

        w = self.width()
        ring_size = 64
        thickness = 7
        margin_x = (w - ring_size) / 2
        rect = QRectF(margin_x, 5, ring_size, ring_size)

        # Draw track
        painter.setPen(QPen(QColor(_TRACK_BG), thickness, Qt.SolidLine, Qt.RoundCap))
        painter.drawArc(rect, 0, 360 * 16)

        # Draw fill
        t = self._value / 100.0
        span_angle = int(-360 * t * 16)
        if span_angle != 0:
            color = _lerp_color(t)
            pen = QPen(color, thickness, Qt.SolidLine, Qt.RoundCap)
            painter.setPen(pen)
            # Start at 90 degrees (12 o'clock)
            painter.drawArc(rect, 90 * 16, span_angle)

        # Center Text
        pct_text = f"{self._value:.0f}%"
        font_size = 10 if self._value >= 100 else 11
        font = QFont("Segoe UI", font_size, QFont.Bold)
        painter.setFont(font)
        painter.setPen(QColor(_TEXT))
        painter.drawText(rect, Qt.AlignCenter, pct_text)

        # Label Text
        lbl_font = QFont("Segoe UI", 9, QFont.Medium)
        painter.setFont(lbl_font)
        painter.setPen(QColor(_TEXT_DIM))
        lbl_rect = QRectF(0, ring_size + 10, w, 20)
        painter.drawText(lbl_rect, Qt.AlignHCenter | Qt.AlignTop, self._label)

        painter.end()


class _CoreHeatmap(QWidget):
    """Tiny grid representing per-core CPU usage."""
    def __init__(self, n_cores: int, parent=None):
        super().__init__(parent)
        self.n_cores = n_cores
        self._values = [0.0] * n_cores
        
        # Calculate grid layout
        self.cols = 8 if n_cores >= 8 else n_cores
        self.rows = math.ceil(n_cores / self.cols)
        
        self.block_size = 10
        self.spacing = 3
        
        w = self.cols * self.block_size + (self.cols - 1) * self.spacing
        h = self.rows * self.block_size + (self.rows - 1) * self.spacing
        
        self.setFixedSize(max(10, w), max(10, h))
        self.setAttribute(Qt.WA_TranslucentBackground)

    def set_values(self, values: list[float]):
        for i in range(min(self.n_cores, len(values))):
            self._values[i] = max(0.0, min(100.0, values[i]))
        self.update()

    def paintEvent(self, _event):
        painter = QPainter(self)
        painter.setRenderHint(QPainter.Antialiasing)
        painter.setPen(Qt.NoPen)

        for i in range(self.n_cores):
            r = i // self.cols
            c = i % self.cols
            x = c * (self.block_size + self.spacing)
            y = r * (self.block_size + self.spacing)
            
            val = self._values[i] / 100.0
            
            # Base color
            bg_color = QColor(_TRACK_BG)
            painter.setBrush(bg_color)
            painter.drawRoundedRect(x, y, self.block_size, self.block_size, 2, 2)
            
            # Active color
            if val > 0.05:
                active_color = _lerp_color(val)
                active_color.setAlpha(int(100 + 155 * val))
                painter.setBrush(active_color)
                painter.drawRoundedRect(x, y, self.block_size, self.block_size, 2, 2)

        painter.end()


# ── Background Worker ────────────────────────────────────────────────────────

class SysMonitorWorker(QThread):
    """Background thread to poll psutil without blocking the UI."""
    stats_updated = pyqtSignal(dict)

    def __init__(self, refresh_ms=1000, parent=None):
        super().__init__(parent)
        self.refresh_ms = refresh_ms
        self.running = True
        self._net_sent_prev = None
        self._net_recv_prev = None

    def run(self):
        if not _HAS_PSUTIL:
            return

        psutil.cpu_percent(percpu=True, interval=None)

        while self.running:
            start_t = time.time()
            stats = self._gather_stats()
            if not self.running:
                break
            self.stats_updated.emit(stats)

            elapsed = time.time() - start_t
            sleep_time = max(0.0, (self.refresh_ms / 1000.0) - elapsed)
            time.sleep(sleep_time)

    def stop(self):
        self.running = False
        self.wait()

    def _gather_stats(self) -> dict:
        stats = {}
        
        # 1. CPU
        try:
            stats['cpu_total'] = psutil.cpu_percent(interval=None)
            stats['cpu_per'] = psutil.cpu_percent(percpu=True, interval=None)
            freq = psutil.cpu_freq()
            stats['cpu_freq'] = freq.current if freq else None
        except Exception:
            stats['cpu_total'] = 0.0
            stats['cpu_per'] = []
            stats['cpu_freq'] = None

        # 2. Memory
        try:
            vm = psutil.virtual_memory()
            stats['mem'] = {
                'percent': vm.percent,
                'used': vm.used,
                'total': vm.total
            }
        except Exception:
            stats['mem'] = None

        # 3. Disk (Primary C: drive or first available)
        try:
            parts = psutil.disk_partitions(all=False)
            if parts:
                best_part = next((p for p in parts if p.mountpoint == 'C:\\'), parts[0])
                usage = psutil.disk_usage(best_part.mountpoint)
                stats['disk_primary'] = usage.percent
            else:
                stats['disk_primary'] = 0.0
        except Exception:
            stats['disk_primary'] = 0.0

        # 4. Network
        try:
            io = psutil.net_io_counters()
            sent = io.bytes_sent
            recv = io.bytes_recv
            if self._net_sent_prev is not None:
                ds = (sent - self._net_sent_prev) / (self.refresh_ms / 1000.0)
                dr = (recv - self._net_recv_prev) / (self.refresh_ms / 1000.0)
                stats['net'] = {'sent_bps': ds, 'recv_bps': dr}
            else:
                stats['net'] = {'sent_bps': 0, 'recv_bps': 0}
            self._net_sent_prev = sent
            self._net_recv_prev = recv
        except Exception:
            stats['net'] = None

        # 5. Top Processes
        try:
            procs = []
            n_cpus = psutil.cpu_count(logical=True) or 1
            for p in psutil.process_iter(["name", "cpu_percent", "memory_info"]):
                try:
                    info = p.info
                    name = info["name"] or "?"
                    if name.lower() in ("system idle process", "system"):
                        continue
                        
                    cpu = info.get("cpu_percent") or 0.0
                    cpu = cpu / n_cpus
                    
                    mem_info = info.get("memory_info")
                    mem_rss = mem_info.rss if mem_info else 0
                    procs.append((name, cpu, mem_rss))
                except (psutil.NoSuchProcess, psutil.AccessDenied, AttributeError):
                    continue
            procs.sort(key=lambda x: x[1], reverse=True)
            stats['procs'] = procs[:5]
        except Exception:
            stats['procs'] = []

        return stats


# ── Main widget ───────────────────────────────────────────────────────────────

class SysMonitorWidget(QWidget):
    """Embeddable system monitor panel."""

    _REFRESH_MS = 1000

    def __init__(self, parent=None):
        super().__init__(parent)
        self.setAttribute(Qt.WA_TranslucentBackground)
        self.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Expanding)

        self._build_ui()

        if _HAS_PSUTIL:
            self._worker = SysMonitorWorker(self._REFRESH_MS, self)
            self._worker.stats_updated.connect(self._on_stats_updated)
            self.destroyed.connect(self._worker.stop)
            self._worker.start()

    def _build_ui(self):
        root = QVBoxLayout(self)
        root.setContentsMargins(4, 4, 4, 8)
        root.setSpacing(16)

        if not _HAS_PSUTIL:
            err = QLabel("⚠ psutil not installed.\\nRun: pip install psutil")
            err.setStyleSheet(f"color: #fb4555; font-size: 13px; font-weight: bold;")
            err.setAlignment(Qt.AlignCenter)
            root.addWidget(err)
            return

        # ── 1. Top Rings (CPU, RAM, Disk) ──
        rings_layout = QHBoxLayout()
        rings_layout.setSpacing(10)
        rings_layout.setContentsMargins(0, 0, 0, 0)
        
        self._cpu_ring = _RingGraph("CPU")
        self._ram_ring = _RingGraph("RAM")
        self._disk_ring = _RingGraph("DISK (C:)")
        
        rings_layout.addWidget(self._cpu_ring)
        rings_layout.addWidget(self._ram_ring)
        rings_layout.addWidget(self._disk_ring)
        root.addLayout(rings_layout)

        # ── 2. Middle Details (Network & Cores) ──
        mid_layout = QHBoxLayout()
        mid_layout.setContentsMargins(4, 0, 4, 0)
        
        # Network
        net_col = QVBoxLayout()
        net_col.setSpacing(2)
        net_hdr = QLabel("NETWORK")
        net_hdr.setStyleSheet(f"color: {_TEXT_DIM}; font-size: 9px; font-weight: bold; letter-spacing: 1px;")
        
        self._net_val = QLabel("↓ 0 B/s   ↑ 0 B/s")
        self._net_val.setStyleSheet(f"color: {_TEXT}; font-size: 11px;")
        net_col.addWidget(net_hdr)
        net_col.addWidget(self._net_val)
        net_col.addStretch()
        mid_layout.addLayout(net_col)

        # Cores Heatmap
        core_col = QVBoxLayout()
        core_col.setSpacing(4)
        core_hdr = QLabel("CORES")
        core_hdr.setStyleSheet(f"color: {_TEXT_DIM}; font-size: 9px; font-weight: bold; letter-spacing: 1px;")
        core_hdr.setAlignment(Qt.AlignRight)
        
        n_cores = psutil.cpu_count(logical=True) or 1 if _HAS_PSUTIL else 1
        self._heatmap = _CoreHeatmap(n_cores)
        
        core_col.addWidget(core_hdr)
        
        hm_row = QHBoxLayout()
        hm_row.addStretch()
        hm_row.addWidget(self._heatmap)
        hm_row.setContentsMargins(0,0,0,0)
        core_col.addLayout(hm_row)
        
        mid_layout.addLayout(core_col)
        root.addLayout(mid_layout)

        # Divider
        div = QFrame()
        div.setFrameShape(QFrame.HLine)
        div.setStyleSheet(f"background: rgba(255, 255, 255, 15); max-height: 1px; margin: 4px 0px;")
        root.addWidget(div)

        # ── 3. Top Processes Table ──
        proc_hdr = QLabel("TOP PROCESSES")
        proc_hdr.setStyleSheet(f"color: {_TEXT_DIM}; font-size: 9px; font-weight: bold; letter-spacing: 1px;")
        root.addWidget(proc_hdr)

        self._proc_container = QWidget()
        self._proc_container.setAttribute(Qt.WA_TranslucentBackground)
        self._proc_layout = QVBoxLayout(self._proc_container)
        self._proc_layout.setContentsMargins(0, 0, 0, 0)
        self._proc_layout.setSpacing(6)

        self._proc_rows = []
        for _ in range(5):
            row_w = QWidget()
            row_w.setAttribute(Qt.WA_TranslucentBackground)
            hl = QHBoxLayout(row_w)
            hl.setContentsMargins(4, 2, 4, 2)
            hl.setSpacing(6)

            name_lbl = QLabel("—")
            name_lbl.setStyleSheet(f"color: {_TEXT}; font-size: 11px;")
            name_lbl.setSizePolicy(QSizePolicy.Expanding, QSizePolicy.Fixed)
            name_lbl.setMaximumWidth(150)

            cpu_lbl = QLabel("—")
            cpu_lbl.setStyleSheet(f"color: {_ACCENT}; font-size: 11px; font-weight: bold; min-width: 40px;")
            cpu_lbl.setAlignment(Qt.AlignRight | Qt.AlignVCenter)

            mem_lbl = QLabel("—")
            mem_lbl.setStyleSheet(f"color: {_ACCENT2}; font-size: 11px; font-weight: bold; min-width: 55px;")
            mem_lbl.setAlignment(Qt.AlignRight | Qt.AlignVCenter)

            hl.addWidget(name_lbl)
            hl.addWidget(cpu_lbl)
            hl.addWidget(mem_lbl)

            self._proc_layout.addWidget(row_w)
            self._proc_rows.append({"name": name_lbl, "cpu": cpu_lbl, "mem": mem_lbl})

        root.addWidget(self._proc_container)
        root.addStretch()

    @staticmethod
    def _fmt_bytes(n: float) -> str:
        for unit in ("B", "KB", "MB", "GB", "TB"):
            if abs(n) < 1024:
                if unit == "B":
                    return f"{n:.0f} {unit}"
                return f"{n:.1f} {unit}"
            n /= 1024
        return f"{n:.1f} PB"

    def _on_stats_updated(self, stats: dict):
        if not stats:
            return

        # 1. Rings
        self._cpu_ring.set_value(stats.get('cpu_total', 0.0))
        
        mem = stats.get('mem')
        if mem:
            self._ram_ring.set_value(mem['percent'])
            
        self._disk_ring.set_value(stats.get('disk_primary', 0.0))

        # 2. Cores & Network
        cpu_per = stats.get('cpu_per', [])
        if cpu_per:
            self._heatmap.set_values(cpu_per)

        net = stats.get('net')
        if net:
            # Swap order for aesthetics
            dl = self._fmt_bytes(net['recv_bps'])
            ul = self._fmt_bytes(net['sent_bps'])
            self._net_val.setText(f"↓ {dl}/s   ↑ {ul}/s")

        # 3. Processes
        procs = stats.get('procs', [])
        for i, row in enumerate(self._proc_rows):
            if i < len(procs):
                name, cpu, mem_rss = procs[i]
                short_name = name if len(name) <= 22 else name[:20] + "…"
                row["name"].setText(short_name)
                row["cpu"].setText(f"{cpu:.1f}%")
                row["mem"].setText(self._fmt_bytes(mem_rss))
            else:
                row["name"].setText("—")
                row["cpu"].setText("—")
                row["mem"].setText("—")
