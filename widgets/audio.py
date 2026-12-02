# -*- coding: utf-8 -*-
"""
Shared Windows audio playback and built-in Takbir asset helpers for WidJett.

Uses Windows MCI (winmm.dll) on a dedicated owning worker thread so `.mp3`,
`.wav`, `.wma`, `.m4a`, `.aac`, and `.mid` files can be played with volume
control and stopped safely from any thread, with winsound fallback for WAV/beeps.
"""

from __future__ import annotations

import ctypes
import math
import shutil
import struct
import sys
import threading
import wave
from pathlib import Path

try:
    import winsound
    _HAS_WINSOUND = True
except ImportError:
    winsound = None  # type: ignore
    _HAS_WINSOUND = False

ADHAN_ALIAS = "widjett_adhan"
SFX_ALIAS = "widjett_sfx"


def ensure_appdata_asset(filename: str, bundled_src: Path | None, data_dir: Path) -> Path:
    """Copy a bundled asset into persistent APPDATA storage once so async audio is never cut off."""
    data_dir.mkdir(parents=True, exist_ok=True)
    dest = data_dir / filename
    try:
        if bundled_src is not None and bundled_src.exists() and not dest.exists():
            shutil.copy2(str(bundled_src), str(dest))
    except Exception as e:
        print(f"[Audio] Could not copy {filename}: {e}")
    return dest


def synthesize_takbir_wav(dest_path: Path, overwrite: bool = False) -> Path:
    """
    Generate a warm Hijaz-maqam harmonic Takbir chime WAV file as an offline
    default asset when no custom reciter audio file is selected.
    """
    if dest_path.exists() and not overwrite:
        return dest_path

    dest_path.parent.mkdir(parents=True, exist_ok=True)
    sample_rate = 22050
    max_amp = 23000

    # Two lyrical "Allaa-hu Ak-bar" phrases in Maqam Hijaz (D4, Eb4, F#4, G4, F#4, Eb4, D4)
    # Each tuple: (start_sec, duration_sec, freq_hz, amp_scale)
    phrase_1 = [
        (0.05, 0.55, 293.66, 0.72),   # D4  - Al-
        (0.55, 0.85, 311.13, 0.82),   # Eb4 - laa-
        (1.32, 0.75, 369.99, 0.92),   # F#4 - hu
        (2.05, 1.15, 392.00, 1.00),   # G4  - Ak-bar
    ]
    phrase_2 = [
        (3.45, 0.50, 369.99, 0.82),   # F#4 - Al-
        (3.92, 0.68, 392.00, 0.90),   # G4  - laa-
        (4.55, 0.65, 369.99, 0.88),   # F#4 - hu
        (5.15, 0.60, 311.13, 0.84),   # Eb4 - Ak-
        (5.70, 1.45, 293.66, 0.95),   # D4  - bar (warm cadence)
    ]
    notes = phrase_1 + phrase_2
    total_dur = 7.25
    n_samples = int(sample_rate * total_dur)
    buf = [0.0] * n_samples

    for start_s, dur_s, freq, scale in notes:
        i0 = max(0, int(start_s * sample_rate))
        i1 = min(n_samples, int((start_s + dur_s) * sample_rate))
        span = max(1, i1 - i0)
        attack_n = max(1, int(0.045 * sample_rate))
        for idx in range(i0, i1):
            t_local = (idx - i0) / sample_rate
            pos = idx - i0
            if pos < attack_n:
                env = pos / attack_n
            else:
                decay_u = (pos - attack_n) / max(1, span - attack_n)
                env = math.exp(-2.8 * decay_u) * (1.0 - decay_u * 0.25)

            # Warm gentle vibrato after initial attack
            vib = 1.0 + 0.0035 * math.sin(2.0 * math.pi * 5.2 * t_local) * min(1.0, t_local / 0.2)
            f = freq * vib
            # Rich warm timbre: fundamental + octave + soft 5th + subtle 2nd octave
            sig = (
                0.68 * math.sin(2.0 * math.pi * f * t_local)
                + 0.21 * math.sin(2.0 * math.pi * 2.0 * f * t_local) * math.exp(-1.5 * t_local)
                + 0.08 * math.sin(2.0 * math.pi * 3.0 * f * t_local) * math.exp(-3.0 * t_local)
                + 0.03 * math.sin(2.0 * math.pi * 4.0 * f * t_local) * math.exp(-4.5 * t_local)
            )
            buf[idx] += sig * env * scale

    peak = max((abs(x) for x in buf), default=1.0)
    norm = (max_amp / peak) if peak > 1.0 else max_amp
    pcm = bytearray(n_samples * 2)
    for i, sample in enumerate(buf):
        val = int(max(-32767, min(32767, sample * norm)))
        struct.pack_into("<h", pcm, i * 2, val)

    tmp_path = dest_path.with_suffix(".wav.tmp")
    with wave.open(str(tmp_path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(bytes(pcm))
    tmp_path.replace(dest_path)
    return dest_path


def get_takbir_wav_path(data_dir: Path, bundled_src: Path | None = None) -> Path:
    """Return a ready-to-play takbir.wav path inside APPDATA, copying or generating it."""
    dest = ensure_appdata_asset("takbir.wav", bundled_src, data_dir)
    if not dest.exists():
        try:
            synthesize_takbir_wav(dest)
        except Exception as e:
            print(f"[Audio] Could not synthesize takbir.wav: {e}")
    return dest


def _mci_send(command: str) -> tuple[int, str]:
    """Execute a Windows MCI command cleanly, returning (error_code, text_result)."""
    if sys.platform != "win32":
        return 1, ""
    try:
        buf = ctypes.create_unicode_buffer(512)
        err = ctypes.windll.winmm.mciSendStringW(command, buf, 511, None)
        return int(err), buf.value
    except Exception:
        return 1, ""


def _wav_duration_seconds(path: Path) -> float:
    try:
        if path.suffix.lower() == ".wav" and path.exists():
            with wave.open(str(path), "rb") as wf:
                fr = wf.getframerate()
                if fr > 0:
                    return wf.getnframes() / float(fr)
    except Exception:
        pass
    return 7.5


class _AudioManager:
    """Thread-safe controller for named async audio sessions (Adhan / SFX)."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._sessions: dict[str, threading.Event] = {}

    def is_playing(self, alias: str = ADHAN_ALIAS) -> bool:
        with self._lock:
            evt = self._sessions.get(alias)
            return evt is not None and not evt.is_set()

    def stop(self, alias: str = ADHAN_ALIAS) -> None:
        with self._lock:
            evt = self._sessions.pop(alias, None)
            if evt is not None:
                evt.set()
        # Fallback stop for winsound WAV if MCI was bypassed
        if alias == ADHAN_ALIAS and _HAS_WINSOUND:
            try:
                winsound.PlaySound(None, winsound.SND_ASYNC)
            except Exception:
                pass

    def stop_all(self) -> None:
        with self._lock:
            aliases = list(self._sessions.keys())
        for alias in aliases:
            self.stop(alias)

    def play(
        self,
        file_path: Path,
        *,
        alias: str = ADHAN_ALIAS,
        volume: int = 85,
        loop: bool = False,
        on_finished=None,
    ) -> bool:
        """
        Play `file_path` (.mp3, .wav, .wma, .m4a, etc.) asynchronously under `alias`.
        MCI commands are owned strictly by a dedicated worker thread so stop/close never
        fail due to Windows thread affinity.
        """
        resolved = Path(file_path)
        if not resolved.exists():
            print(f"[Audio] Sound file not found: {resolved}")
            if callable(on_finished):
                on_finished()
            return False

        self.stop(alias)
        stop_evt = threading.Event()
        vol_clamped = max(0, min(100, int(volume)))
        mci_vol = vol_clamped * 10  # MCI scale is 0..1000

        with self._lock:
            self._sessions[alias] = stop_evt

        def _worker() -> None:
            used_mci = False
            unique_alias = f"{alias}_{threading.get_ident()}"
            try:
                if sys.platform == "win32":
                    path_str = str(resolved).replace('"', "")
                    err, _ = _mci_send(f'open "{path_str}" alias {unique_alias}')
                    if err == 0:
                        used_mci = True
                        _mci_send(f"setaudio {unique_alias} volume to {mci_vol}")
                        repeat_flag = " repeat" if loop else ""
                        play_err, _ = _mci_send(f"play {unique_alias}{repeat_flag}")
                        if play_err == 0:
                            while not stop_evt.is_set():
                                if stop_evt.wait(0.2):
                                    break
                                if not loop:
                                    st_err, mode = _mci_send(f"status {unique_alias} mode")
                                    if st_err != 0 or mode.strip().lower() not in ("playing", "seeking"):
                                        break
                        else:
                            used_mci = False
                    if used_mci:
                        _mci_send(f"stop {unique_alias}")
                        _mci_send(f"close {unique_alias}")
                    else:
                        _mci_send(f"close {unique_alias}")

                # Fallback for `.wav` when MCI codec/device failed or on non-Windows
                if not used_mci and _HAS_WINSOUND and resolved.suffix.lower() == ".wav":
                    flags = winsound.SND_FILENAME | winsound.SND_NODEFAULT | winsound.SND_ASYNC
                    if loop:
                        flags |= winsound.SND_LOOP
                    winsound.PlaySound(str(resolved), flags)
                    dur = _wav_duration_seconds(resolved)
                    if loop:
                        stop_evt.wait()
                    else:
                        stop_evt.wait(dur + 0.25)
                    try:
                        winsound.PlaySound(None, winsound.SND_ASYNC)
                    except Exception:
                        pass
            except Exception as e:
                print(f"[Audio] Playback error ({resolved.name}): {e}")
            finally:
                stop_evt.set()
                with self._lock:
                    if self._sessions.get(alias) is stop_evt:
                        self._sessions.pop(alias, None)
                if callable(on_finished):
                    try:
                        on_finished()
                    except Exception:
                        pass

        threading.Thread(target=_worker, daemon=True).start()
        return True


_MANAGER = _AudioManager()


def play_adhan(
    file_path: Path,
    *,
    volume: int = 85,
    on_finished=None,
) -> bool:
    return _MANAGER.play(file_path, alias=ADHAN_ALIAS, volume=volume, loop=False, on_finished=on_finished)


def stop_adhan() -> None:
    _MANAGER.stop(ADHAN_ALIAS)


def is_adhan_playing() -> bool:
    return _MANAGER.is_playing(ADHAN_ALIAS)


def stop_all_sounds() -> None:
    _MANAGER.stop_all()


def play_reminder_chime() -> None:
    """Play a brief, gentle desktop notification chime for pre-prayer reminders."""
    def _ding() -> None:
        if not _HAS_WINSOUND:
            return
        try:
            winsound.MessageBeep(winsound.MB_ICONASTERISK)
        except Exception:
            try:
                winsound.Beep(660, 140)
            except Exception:
                pass

    threading.Thread(target=_ding, daemon=True).start()
