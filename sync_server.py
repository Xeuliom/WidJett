# -*- coding: utf-8 -*-
"""
sync_server.py — WidJett LAN Sync Server
=========================================
Runs a lightweight HTTP server inside the WidJett desktop process so the
Android companion app can synchronise data over the local Wi-Fi network.

No external dependencies — uses stdlib only (http.server, json, socket).

Endpoints (all require X-WidJett-Token header matching the paired token):
  GET  /ping         → {"app":"widjett","version":"1.0","paired":true/false}
  GET  /sync         → full data bundle (todos, notes, alarms, calendar, clipboard)
  POST /sync         → phone posts its local changes; server merges & saves
  GET  /qr-token     → generate/refresh pairing token (called by QR dialog)
  POST /unpair       → revoke the current token

Usage (from main.py):
  from sync_server import SyncServer
  _sync_server = SyncServer(data_ref=data, port=7788)
  _sync_server.start()          # daemon thread — stops with the process
"""

import hashlib
import json
import os
import re
import socket
import secrets
import threading
import time
from http.server import BaseHTTPRequestHandler
try:
    from http.server import ThreadingHTTPServer as _HTTPServerBase
except ImportError:
    from http.server import HTTPServer as _HTTPServerBase
from pathlib import Path
from urllib.parse import urlparse, unquote, unquote_plus, parse_qs, quote

try:
    from widgets.common import DATA_LOCK, atomic_write_json, load_json_safe
except ImportError:
    DATA_LOCK = threading.RLock()

    def load_json_safe(path: Path, default=None):
        with DATA_LOCK:
            try:
                if path.exists():
                    with open(path, "r", encoding="utf-8") as f:
                        return json.load(f)
            except Exception:
                pass
        return default() if callable(default) else default

    def atomic_write_json(path: Path, data, *, indent: int | None = 2) -> None:
        import tempfile
        with DATA_LOCK:
            path.parent.mkdir(parents=True, exist_ok=True)
            tmp_path = None
            try:
                with tempfile.NamedTemporaryFile(
                    mode="w", encoding="utf-8", dir=str(path.parent),
                    prefix=f".{path.stem}_", suffix=".tmp", delete=False,
                ) as tmp:
                    tmp_path = tmp.name
                    json.dump(data, tmp, indent=indent, ensure_ascii=False)
                os.replace(tmp_path, str(path))
                tmp_path = None
            finally:
                if tmp_path and os.path.exists(tmp_path):
                    try:
                        os.unlink(tmp_path)
                    except OSError:
                        pass

# ─── Ports ────────────────────────────────────────────────────────────────────
SYNC_PORT = 7788
SYNC_DISCOVERY_PORT = 7789

# ─── Token length (URL-safe random bytes → hex string) ────────────────────────
_TOKEN_BYTES = 16


def _get_local_ip() -> str:
    """Return the machine's primary LAN IP (not 127.0.0.1), even if offline."""
    # Method 1: Standard outbound UDP route check
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        if ip and not ip.startswith("127."):
            return ip
    except Exception:
        pass

    # Method 2: Dummy connect to local subnet broadcast
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("192.168.255.255", 9))
        ip = s.getsockname()[0]
        s.close()
        if ip and not ip.startswith("127."):
            return ip
    except Exception:
        pass

    # Method 3: Inspect local host addresses
    try:
        hostname = socket.gethostname()
        for ip in socket.gethostbyname_ex(hostname)[2]:
            if not ip.startswith("127."):
                return ip
    except Exception:
        pass

    return "127.0.0.1"


def _get_all_local_ips() -> list[str]:
    """Return all non-loopback IPv4 addresses across all active network adapters."""
    ips = []
    primary = _get_local_ip()
    if primary and primary != "127.0.0.1":
        ips.append(primary)

    try:
        hostname = socket.gethostname()
        for ip in socket.gethostbyname_ex(hostname)[2]:
            if ip and not ip.startswith("127.") and not ip.startswith("169.254.") and ip not in ips:
                ips.append(ip)
    except Exception:
        pass

    try:
        import psutil
        for iface, addrs in psutil.net_if_addrs().items():
            for addr in addrs:
                if addr.family == socket.AF_INET:
                    ip = addr.address
                    if ip and not ip.startswith("127.") and not ip.startswith("169.254.") and ip not in ips:
                        ips.append(ip)
    except Exception:
        pass

    return ips if ips else ["127.0.0.1"]


def _get_data_last_modified(data_ref: dict, data_dir: Path) -> float:
    """Return the latest modification timestamp across all data files and todos."""
    files = [
        data_dir / "notes.json",
        data_dir / "alarms.json",
        data_dir / "clipboard_history.json",
        data_dir / "calendar_events.json",
        data_dir / "prayer_settings.json",
    ]
    ts = 0.0
    
    # Check max updated_at of todos instead of data.json's mtime to ignore window moves
    with DATA_LOCK:
        for t in list(data_ref.get("todos", [])):
            t_updated = t.get("updated_at", 0.0)
            if t_updated > ts:
                ts = t_updated

    for f in files:
        try:
            mtime = f.stat().st_mtime
            if mtime > ts:
                ts = mtime
        except FileNotFoundError:
            pass
    return ts


def get_shared_dirs() -> tuple[Path, Path]:
    """Return (from_pc, from_phone) directories, creating them if needed."""
    base = Path.home() / "Documents" / "WidJett" / "Shared"
    from_pc = base / "From_PC"
    from_phone = base / "From_Phone"
    from_pc.mkdir(parents=True, exist_ok=True)
    from_phone.mkdir(parents=True, exist_ok=True)
    return from_pc, from_phone


# ─── SyncServer ───────────────────────────────────────────────────────────────

class SyncServer(threading.Thread):
    """
    Background daemon thread that owns an HTTPServer.
    Holds a reference to the live data_ref dict used by all widgets, plus
    the paths to supplementary JSON files (alarms, clipboard, etc.).
    """

    def __init__(self, data_ref: dict, data_dir: Path, port: int = SYNC_PORT, bridge=None):
        super().__init__(daemon=True, name="WidJettSyncServer")
        self._data_ref        = data_ref
        self._data_dir        = data_dir
        self._port            = port
        self._server          = None
        self._discovery_sock  = None
        self._stopped         = False
        self.bridge           = bridge
        self.is_listening     = False
        self.bind_error       = ""
        self.discovery_active = False
        self.discovery_error  = ""

        # Ensure token persists across restarts (stored in data_ref["sync_token"])
        if not data_ref.get("sync_token"):
            data_ref["sync_token"] = secrets.token_hex(_TOKEN_BYTES)
            self._save_token()

    def _save_token(self) -> None:
        """Persist sync_token into data.json immediately so it survives restarts."""
        try:
            with DATA_LOCK:
                data_file = self._data_dir / "data.json"
                disk_data = load_json_safe(data_file, default={})
                if not isinstance(disk_data, dict):
                    disk_data = {}
                if "sync_token" in self._data_ref:
                    disk_data["sync_token"] = self._data_ref["sync_token"]
                else:
                    disk_data.pop("sync_token", None)
                atomic_write_json(data_file, disk_data, indent=2)
        except Exception as e:
            print(f"[SyncServer] Error saving sync_token: {e}")

    # ── public helpers ─────────────────────────────────────────────────────────

    @property
    def local_ip(self) -> str:
        return _get_local_ip()

    @property
    def all_ips(self) -> list[str]:
        return _get_all_local_ips()

    @property
    def port(self) -> int:
        return self._port

    @property
    def token(self) -> str:
        return self._data_ref.get("sync_token", "")

    def rotate_token(self) -> str:
        """Generate a fresh token and persist it immediately."""
        new_tok = secrets.token_hex(_TOKEN_BYTES)
        self._data_ref["sync_token"] = new_tok
        self._save_token()
        return new_tok

    def qr_payload(self) -> str:
        """URI string encoded in the QR code with all candidate interface IPs."""
        ips_param = ",".join(self.all_ips)
        return f"widjett://{self.local_ip}:{self._port}?token={self.token}&ips={ips_param}"

    # ── UDP Discovery Responder ───────────────────────────────────────────────

    def _start_discovery_responder(self) -> None:
        """Start UDP listener on port 7789 to answer discovery probes from paired phone."""
        def _loop():
            sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            self._discovery_sock = sock
            try:
                sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
            except Exception:
                pass
            try:
                sock.bind(("", SYNC_DISCOVERY_PORT))
                self.discovery_active = True
                self.discovery_error = ""
                print(f"[SyncServer 📡 Discovery] Auto-discovery active on UDP port {SYNC_DISCOVERY_PORT}")
            except Exception as e:
                self.discovery_active = False
                self.discovery_error = str(e)
                print(f"[SyncServer ⚠️ Discovery] Could not bind UDP discovery port {SYNC_DISCOVERY_PORT}: {e}")
                return

            sock.settimeout(2.0)
            last_beacon = 0.0

            while not self._stopped:
                now = time.time()
                # Broadcast an announcement beacon every 12s to help phones catch IP updates
                if now - last_beacon > 12.0:
                    last_beacon = now
                    try:
                        tok = self.token
                        if tok:
                            tok_hash = hashlib.sha256(tok.strip().encode("utf-8")).hexdigest()
                            all_ips = self.all_ips
                            beacon = json.dumps({
                                "cmd": "widjett_announce",
                                "ip": self.local_ip,
                                "all_ips": all_ips,
                                "port": self._port,
                                "hostname": socket.gethostname(),
                                "token_hash": tok_hash
                            }).encode("utf-8")
                            try:
                                sock.sendto(beacon, ("255.255.255.255", SYNC_DISCOVERY_PORT))
                            except Exception:
                                pass
                            # Also broadcast to each active interface subnet
                            for ip in all_ips:
                                try:
                                    parts = ip.split(".")
                                    if len(parts) == 4:
                                        bcast = f"{parts[0]}.{parts[1]}.{parts[2]}.255"
                                        sock.sendto(beacon, (bcast, SYNC_DISCOVERY_PORT))
                                except Exception:
                                    pass
                    except Exception:
                        pass

                try:
                    data, addr = sock.recvfrom(2048)
                    if not data:
                        continue
                    try:
                        msg = json.loads(data.decode("utf-8", errors="ignore"))
                    except Exception:
                        continue

                    if msg.get("cmd") == "widjett_discover":
                        tok = self.token
                        if not tok:
                            continue
                        expected_hash = hashlib.sha256(tok.strip().encode("utf-8")).hexdigest()
                        req_hash = msg.get("token_hash", "")
                        if req_hash and req_hash == expected_hash:
                            reply = json.dumps({
                                "cmd": "widjett_announce",
                                "ip": self.local_ip,
                                "all_ips": self.all_ips,
                                "port": self._port,
                                "hostname": socket.gethostname(),
                                "token_hash": expected_hash
                            }).encode("utf-8")
                            sock.sendto(reply, addr)
                            print(f"[SyncServer 📡 Discovery] Responded to probe from {addr[0]}:{addr[1]} -> Announced {self.local_ip}:{self._port}")
                except socket.timeout:
                    continue
                except Exception:
                    if not self._stopped:
                        time.sleep(0.5)

            try:
                sock.close()
            except Exception:
                pass

        t = threading.Thread(target=_loop, name="WidJettDiscoveryServer", daemon=True)
        t.start()

    # ── threading.Thread ──────────────────────────────────────────────────────

    def run(self) -> None:
        self._start_discovery_responder()
        handler = _make_handler(self._data_ref, self._data_dir, self)
        try:
            self._server = _QuietHTTPServer(("0.0.0.0", self._port), handler)
            self._port = int(self._server.server_address[1])
            self.is_listening = True
            self.bind_error = ""
            print("=" * 64)
            print("  🚀 WidJett LAN Sync Server Active")
            print(f"  Listening on : http://{self.local_ip}:{self._port}")
            print(f"  Token Prefix : {self.token[:8]}...")
            print(f"  Discovery    : UDP Port {SYNC_DISCOVERY_PORT}")
            print(f"  Shared Dirs  : Documents/WidJett/Shared/From_PC & From_Phone")
            print("=" * 64)
            self._server.serve_forever()
        except OSError as e:
            self.is_listening = False
            self.bind_error = str(e)
            print(f"[SyncServer ❌ ERROR] Could not bind to port {self._port}: {e}")
            print(f"    👉 Port {self._port} is already in use by another process (e.g. widjett.exe or another Python instance).")
            print(f"    👉 Close existing WidJett / Python instances and restart so the updated sync server can bind to port {self._port}.")

    def stop(self) -> None:
        self._stopped = True
        self.is_listening = False
        self.discovery_active = False
        if self._discovery_sock:
            try:
                self._discovery_sock.close()
            except Exception:
                pass
        if self._server:
            self._server.shutdown()
            try:
                self._server.server_close()
            except Exception:
                pass


class _QuietHTTPServer(_HTTPServerBase):
    """Threading HTTP server that concurrently handles requests and silently drops connection resets."""
    daemon_threads = True
    # On Windows, SO_REUSEADDR permits two live processes to double-bind the same port silently.
    allow_reuse_address = (os.name != "nt")

    def server_bind(self):
        if os.name == "nt" and hasattr(socket, "SO_EXCLUSIVEADDRUSE"):
            try:
                self.socket.setsockopt(socket.SOL_SOCKET, socket.SO_EXCLUSIVEADDRUSE, 1)
            except Exception:
                pass
        super().server_bind()

    def handle_error(self, request, client_address):
        import sys
        exc = sys.exc_info()[1]
        if isinstance(exc, (ConnectionAbortedError, ConnectionResetError, BrokenPipeError)):
            return  # client closed early — completely normal for mobile polling
        try:
            super().handle_error(request, client_address)
        except Exception:
            pass



# ─── Request handler factory ──────────────────────────────────────────────────

def _make_handler(data_ref: dict, data_dir: Path, server_obj: SyncServer):
    """
    We use a factory so the handler class can close over data_ref / data_dir
    without needing messy global state.
    """

    class _Handler(BaseHTTPRequestHandler):
        # Silence the default access log noise in the WidJett console
        timeout = 30  # seconds — allow time for large file uploads/downloads

        def address_string(self):
            # Fast IP string without slow reverse DNS lookups (socket.getfqdn) on LAN
            return str(self.client_address[0])

        def log_message(self, fmt, *args):
            # Formatted log with timestamp for visibility
            msg = fmt % args
            # Keep routine ping polling concise
            if "GET /ping" in msg:
                return
            try:
                import sys
                if sys.stdout is not None:
                    sys.stdout.write(f"[SyncServer {time.strftime('%H:%M:%S')}] {self.address_string()} - {msg}\n")
                    sys.stdout.flush()
            except Exception:
                pass

        def log_error(self, fmt, *args):
            import sys
            exc = sys.exc_info()[1]
            if isinstance(exc, (ConnectionAbortedError, ConnectionResetError, BrokenPipeError)):
                return
            try:
                if sys.stderr is not None:
                    sys.stderr.write(f"[SyncServer ERROR {time.strftime('%H:%M:%S')}] {fmt % args}\n")
                    sys.stderr.flush()
            except Exception:
                pass

        # ── auth helper ───────────────────────────────────────────────────────

        def _authorized(self) -> bool:
            tok = self.headers.get("X-WidJett-Token", "").strip()
            expected = (data_ref.get("sync_token") or "").strip()
            if tok and tok == expected:
                return True
            parsed = urlparse(self.path)
            qs = parse_qs(parsed.query)
            q_tok = qs.get("token", [""])[0].strip()
            if q_tok and q_tok == expected:
                return True

            # Informative log on auth mismatch
            tok_preview = (tok or q_tok or "(no token)")[:8] + "..." if (tok or q_tok) else "(none)"
            exp_preview = expected[:8] + "..." if expected else "(none)"
            print(f"[SyncServer ⚠️ 401 AUTH FAILED] {self.command} {self.path}")
            print(f"    Client IP   : {self.client_address[0]}")
            print(f"    Sent Token  : {tok_preview}")
            print(f"    Server Token: {exp_preview}")
            print(f"    👉 Re-pair phone: Open '📱 Pair Android App' on desktop and scan QR in mobile app.")
            return False

        def _send_json(self, code: int, payload: dict) -> None:
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Connection", "close")
            self.close_connection = True
            self.end_headers()
            self.wfile.write(body)

        def _read_body(self) -> dict:
            length = int(self.headers.get("Content-Length", 0))
            if length == 0:
                return {}
            raw = self.rfile.read(length)
            try:
                return json.loads(raw.decode("utf-8"))
            except Exception:
                return {}

        # ── routing ───────────────────────────────────────────────────────────

        def do_GET(self):
            path = urlparse(self.path).path.rstrip("/") or "/"

            if path == "/ping":
                self._send_json(200, {
                    "app":           "widjett",
                    "version":       "1.0",
                    "paired":        bool(data_ref.get("sync_token")),
                    "last_modified": _get_data_last_modified(data_ref, data_dir),
                    "primary_ip":    server_obj.local_ip,
                    "all_ips":       server_obj.all_ips,
                })

            elif path == "/qr-token":
                # Only callable from localhost (the Launcher QR dialog).
                # No auth required — this IS the auth setup step.
                client_ip = self.client_address[0]
                if client_ip not in ("127.0.0.1", "::1", "localhost"):
                    self._send_json(403, {"error": "qr-token only from localhost"})
                    return
                new_tok = server_obj.rotate_token()
                self._send_json(200, {
                    "token":      new_tok,
                    "ip":         server_obj.local_ip,
                    "all_ips":    server_obj.all_ips,
                    "port":       server_obj.port,
                    "qr_uri":     server_obj.qr_payload(),
                })

            elif path == "/sync":
                if not self._authorized():
                    self._send_json(401, {"error": "unauthorized"})
                    return
                bundle = _build_sync_bundle(data_ref, data_dir)
                self._send_json(200, bundle)

            elif path == "/files/list":
                if not self._authorized():
                    self._send_json(401, {"error": "unauthorized"})
                    return
                from_pc, _ = get_shared_dirs()
                files = []
                for f in sorted(from_pc.iterdir(), key=lambda x: x.name.lower()):
                    try:
                        if f.is_file() and not f.name.startswith(".") and f.name.lower() not in ("desktop.ini", "thumbs.db"):
                            files.append({"name": f.name, "size": f.stat().st_size})
                    except OSError:
                        continue
                print(f"[SyncServer] 📋 /files/list: {len(files)} file(s) available for phone")
                self._send_json(200, {"files": files})

            elif path.startswith("/files/download/") or path == "/files/download":
                if not self._authorized():
                    self._send_json(401, {"error": "unauthorized"})
                    return
                self.timeout = 300  # allow 5 minutes for file download
                # Extract filename from path or query string
                if path.startswith("/files/download/"):
                    raw_filename = path[len("/files/download/"):]
                else:
                    parsed = urlparse(self.path)
                    qs = parse_qs(parsed.query)
                    raw_filename = qs.get("file", [""])[0]

                filename = unquote_plus(raw_filename)
                filename = os.path.basename(filename)
                if not filename or "/" in filename or "\\" in filename:
                    print(f"[SyncServer ❌ 400] Invalid download filename: '{raw_filename}'")
                    self._send_json(400, {"error": "invalid filename"})
                    return
                from_pc, _ = get_shared_dirs()
                filepath = from_pc / filename
                if not filepath.exists() or not filepath.is_file():
                    print(f"[SyncServer ❌ 404] File not found for download: '{filename}' (path: {filepath})")
                    self._send_json(404, {"error": f"file not found: {filename}"})
                    return
                
                try:
                    import mimetypes
                    mime, _ = mimetypes.guess_type(str(filepath))
                    mime = mime or "application/octet-stream"
                    size = filepath.stat().st_size
                    ascii_fn = re.sub(r'[^\x20-\x7E]', '_', filename)
                    encoded_fn = quote(filename, encoding='utf-8')

                    self.send_response(200)
                    self.send_header("Access-Control-Allow-Origin", "*")
                    self.send_header("Content-Type", mime)
                    self.send_header("Content-Length", str(size))
                    self.send_header("Content-Disposition", f'attachment; filename="{ascii_fn}"; filename*=UTF-8\'\'{encoded_fn}')
                    self.send_header("Connection", "close")
                    self.close_connection = True
                    self.end_headers()
                    sent_bytes = 0
                    try:
                        with open(filepath, "rb") as f:
                            while True:
                                chunk = f.read(1 << 20)  # 1 MB chunks
                                if not chunk:
                                    break
                                self.wfile.write(chunk)
                                sent_bytes += len(chunk)
                        self.wfile.flush()
                        print(f"[SyncServer ✅ 200] Sent '{filename}' ({sent_bytes} bytes) to {self.client_address[0]}")
                    except (ConnectionAbortedError, ConnectionResetError, BrokenPipeError):
                        print(f"[SyncServer ⚠️] Client disconnected during download of '{filename}' ({sent_bytes}/{size} bytes sent)")
                except Exception as e:
                    print(f"[SyncServer ❌ 500] Error serving file '{filename}': {e}")
                    try:
                        self._send_json(500, {"error": str(e)})
                    except Exception:
                        pass

            else:
                print(f"[SyncServer ❌ 404 NOT FOUND] GET '{self.path}' from {self.client_address[0]}")
                self._send_json(404, {"error": f"endpoint not found: GET {self.path}"})

        def do_POST(self):
            path = urlparse(self.path).path.rstrip("/") or "/"

            if path == "/sync":
                if not self._authorized():
                    self._send_json(401, {"error": "unauthorized"})
                    return
                payload = self._read_body()
                result  = _merge_sync_payload(payload, data_ref, data_dir)
                last_mod = _get_data_last_modified(data_ref, data_dir)
                self._send_json(200, {"ok": True, "merged": result, "last_modified": last_mod})
                if server_obj.bridge:
                    server_obj.bridge.sync_completed.emit()

            elif path == "/unpair":
                if not self._authorized():
                    self._send_json(401, {"error": "unauthorized"})
                    return
                data_ref.pop("sync_token", None)
                server_obj._save_token()
                self._send_json(200, {"ok": True})

            elif path == "/files/upload":
                if not self._authorized():
                    self._send_json(401, {"error": "unauthorized"})
                    return

                self.timeout = 300  # allow 5 minutes for upload

                filename = self.headers.get("X-File-Name")
                if not filename:
                    print(f"[SyncServer ❌ 400] Upload missing X-File-Name header from {self.client_address[0]}")
                    self._send_json(400, {"error": "missing X-File-Name header"})
                    return
                raw_fn = filename
                filename = unquote_plus(raw_fn)
                filename = os.path.basename(filename)

                # Sanitize filename for Windows (remove illegal characters: < > : " / \ | ? *)
                safe_filename = re.sub(r'[<>:"/\\|?*]', '_', filename).strip('. ')
                if not safe_filename:
                    safe_filename = f"received_file_{int(time.time())}"

                # Guard against Windows reserved device names (CON, PRN, AUX, NUL, COM1-9, LPT1-9)
                _stem_lower = Path(safe_filename).stem.lower()
                _reserved_devs = {"con", "prn", "aux", "nul"} | {f"com{i}" for i in range(1, 10)} | {f"lpt{i}" for i in range(1, 10)}
                if _stem_lower in _reserved_devs:
                    safe_filename = f"_{safe_filename}"

                _, from_phone = get_shared_dirs()
                filepath = from_phone / safe_filename

                # Avoid file write locks & handle collisions
                base_stem = filepath.stem
                ext = filepath.suffix
                counter = 1
                while filepath.exists():
                    filepath = from_phone / f"{base_stem} ({counter}){ext}"
                    counter += 1
                    if counter > 500:
                        break

                is_chunked = self.headers.get("Transfer-Encoding", "").lower() == "chunked"
                length = int(self.headers.get("Content-Length", -1))
                received_bytes = 0

                try:
                    with open(filepath, "wb") as f:
                        if is_chunked:
                            while True:
                                line = self.rfile.readline().strip()
                                if not line:
                                    break
                                chunk_len = int(line, 16)
                                if chunk_len == 0:
                                    self.rfile.readline()
                                    break
                                chunk = self.rfile.read(chunk_len)
                                f.write(chunk)
                                received_bytes += len(chunk)
                                self.rfile.readline()
                        elif length >= 0:
                            rem = length
                            while rem > 0:
                                chunk = self.rfile.read(min(rem, 65536))
                                if not chunk:
                                    break
                                f.write(chunk)
                                received_bytes += len(chunk)
                                rem -= len(chunk)
                            if rem > 0:
                                f.close()
                                if filepath.exists():
                                    try: filepath.unlink()
                                    except Exception: pass
                                print(f"[SyncServer ❌ 400] Upload incomplete for '{safe_filename}': got {received_bytes} / {length} bytes")
                                self._send_json(400, {"error": "upload incomplete"})
                                return
                        else:
                            # Stream until EOF
                            while True:
                                chunk = self.rfile.read(65536)
                                if not chunk:
                                    break
                                f.write(chunk)
                                received_bytes += len(chunk)

                    print(f"[SyncServer ✅ 200] Successfully received '{filepath.name}' ({received_bytes} bytes) from {self.client_address[0]}")
                    self._send_json(200, {"ok": True, "filename": filepath.name})
                    if server_obj.bridge and hasattr(server_obj.bridge, 'file_received'):
                        server_obj.bridge.file_received.emit(filepath.name)
                except (ConnectionAbortedError, ConnectionResetError, BrokenPipeError):
                    print(f"[SyncServer ⚠️] Client disconnected during upload of '{safe_filename}' ({received_bytes} bytes received)")
                    if filepath.exists():
                        try: filepath.unlink()
                        except Exception: pass
                except Exception as e:
                    print(f"[SyncServer ❌ 500] Error receiving file '{safe_filename}': {e}")
                    if filepath.exists():
                        try: filepath.unlink()
                        except Exception: pass
                    self._send_json(500, {"error": str(e)})

            else:
                print(f"[SyncServer ❌ 404 NOT FOUND] POST '{self.path}' from {self.client_address[0]}")
                self._send_json(404, {"error": f"endpoint not found: POST {self.path}"})

        def do_OPTIONS(self):
            # CORS preflight (useful during development)
            self.send_response(204)
            self.send_header("Access-Control-Allow-Origin", "*")
            self.send_header("Access-Control-Allow-Headers", "X-WidJett-Token, X-File-Name, Content-Type")
            self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
            self.end_headers()

    return _Handler


# ─── Sync bundle builder ──────────────────────────────────────────────────────

def _load_json_file(path: Path) -> object:
    """Read a JSON file; return None on error/missing."""
    return load_json_safe(path, default=None)


def _build_sync_bundle(data_ref: dict, data_dir: Path) -> dict:
    """Assemble everything the phone needs in one response."""
    with DATA_LOCK:
        alarms_raw     = _load_json_file(data_dir / "alarms.json") or []
        alarms = []
        for a in alarms_raw:
            if not isinstance(a, dict) or not a.get("id"):
                continue
            item = dict(a)
            is_active = bool(item.get("active", item.get("enabled", True)))
            item["active"] = is_active
            item["enabled"] = is_active
            days_val = item.get("days", [])
            if isinstance(days_val, int):
                days_mask = days_val
                days_list = [i for i in range(7) if days_mask & (1 << i)]
            elif isinstance(days_val, list):
                days_list = [i for i in days_val if isinstance(i, int)]
                days_mask = sum(1 << i for i in days_list if 0 <= i < 7)
            else:
                days_mask = 0
                days_list = []
            item["days"] = days_mask
            item["days_mask"] = days_mask
            item["days_list"] = days_list
            item["deleted"] = bool(item.get("deleted", False))
            if "updated_at" not in item:
                item["updated_at"] = time.time()
            alarms.append(item)

        clipboard      = _load_json_file(data_dir / "clipboard_history.json") or []
        calendar_evts  = _load_json_file(data_dir / "calendar_events.json") or {}
        prayer_cfg     = _load_json_file(data_dir / "prayer_settings.json") or {}

        # Smart notes — whatever the notes widget stores
        notes_raw = _load_json_file(data_dir / "notes.json") or []
        for n in notes_raw:
            if isinstance(n, dict):
                n["pinned"] = bool(n.get("pinned", False))
                n["deleted"] = bool(n.get("deleted", False))
                if "due_date" not in n:
                    n["due_date"] = None

        todos_snapshot = [dict(t) for t in data_ref.get("todos", [])]

        return {
            "server_time": time.time(),
            "todos":       todos_snapshot,
            "alarms":      alarms,
            "clipboard":   clipboard,
            "calendar":    calendar_evts,
            "prayer_cfg":  prayer_cfg,
            "notes":       notes_raw,
        }


# ─── Merge incoming payload ───────────────────────────────────────────────────

def _merge_sync_payload(payload: dict, data_ref: dict, data_dir: Path) -> dict:
    """
    Merge phone-side changes into desktop data files.
    Strategy: last-write-wins per item, keyed by 'uuid' + 'updated_at'.
    Returns a dict describing what changed.
    """
    merged = {}

    with DATA_LOCK:
        # ── Todos ─────────────────────────────────────────────────────────────
        if "todos" in payload:
            desktop_todos = {t.get("uuid"): t for t in data_ref.get("todos", []) if t.get("uuid")}
            phone_todos   = {t.get("uuid"): t for t in payload["todos"] if t.get("uuid")}
            # Merge: phone wins on newer updated_at; desktop wins otherwise
            for uid, phone_item in phone_todos.items():
                desktop_item = desktop_todos.get(uid)
                if desktop_item is None:
                    desktop_todos[uid] = phone_item          # new on phone
                elif (phone_item.get("updated_at", 0) >
                      desktop_item.get("updated_at", 0)):
                    if "due_date" not in phone_item and "due_date" in desktop_item:
                        phone_item["due_date"] = desktop_item["due_date"]
                    desktop_todos[uid] = phone_item          # phone is newer
            # Re-build the list preserving order (new items appended)
            data_ref["todos"] = list(desktop_todos.values())
            try:
                data_file = data_dir / "data.json"
                disk_data = _load_json_file(data_file) or {}
                disk_data["todos"] = data_ref["todos"]
                atomic_write_json(data_file, disk_data, indent=2)
            except Exception as e:
                print(f"[SyncServer] Todos save failed: {e}")
            merged["todos"] = len(desktop_todos)

        # ── Calendar events ───────────────────────────────────────────────────
        if "calendar" in payload:
            cal_file = data_dir / "calendar_events.json"
            desktop_cal = _load_json_file(cal_file) or {}
            phone_cal   = payload["calendar"]
            # Simple dict merge — phone entries for a date win (last write)
            desktop_cal.update(phone_cal)
            try:
                atomic_write_json(cal_file, desktop_cal, indent=2)
            except Exception as e:
                print(f"[SyncServer] Calendar save failed: {e}")
            merged["calendar"] = len(desktop_cal)

        # ── Clipboard entries ─────────────────────────────────────────────────
        if "clipboard" in payload:
            cb_file = data_dir / "clipboard_history.json"
            desktop_cb = _load_json_file(cb_file) or []
            phone_cb   = payload["clipboard"]
            # Deduplicate by text; phone items go at the front
            existing_texts = {item.get("text") for item in desktop_cb}
            new_items = [i for i in phone_cb if i.get("text") not in existing_texts]
            combined  = new_items + desktop_cb
            try:
                atomic_write_json(cb_file, combined, indent=2)
            except Exception as e:
                print(f"[SyncServer] Clipboard save failed: {e}")
            merged["clipboard"] = len(combined)

        # ── Alarms ────────────────────────────────────────────────────────────
        if "alarms" in payload:
            alarm_file = data_dir / "alarms.json"
            desktop_alarms = {a.get("id"): a for a in (_load_json_file(alarm_file) or []) if a.get("id")}
            phone_alarms   = {a.get("id"): a for a in payload["alarms"] if a.get("id")}
            for aid, pa in phone_alarms.items():
                da = desktop_alarms.get(aid)
                is_active = bool(pa.get("active", pa.get("enabled", True)))

                # Normalize days to list format for desktop
                days_raw = pa.get("days")
                if isinstance(days_raw, int):
                    days_list = [i for i in range(7) if days_raw & (1 << i)]
                elif isinstance(days_raw, list):
                    days_list = [i for i in days_raw if isinstance(i, int)]
                else:
                    days_list = []

                p_up = pa.get("updated_at", 0)
                d_up = da.get("updated_at", 0) if da else 0

                # Strict Last-Write-Wins: phone wins if brand new or strictly newer.
                # On equal timestamp (within 0.5s skew), accept phone update if properties differ.
                is_newer = (da is None) or (p_up > (d_up + 0.5))
                is_tie = (da is not None) and (abs(p_up - d_up) <= 0.5)
                has_changed = (da is not None) and (
                    da.get("active") != is_active or
                    da.get("days") != days_list or
                    da.get("hour") != pa.get("hour") or
                    da.get("minute") != pa.get("minute") or
                    da.get("label") != pa.get("label") or
                    da.get("deleted") != pa.get("deleted", False)
                )

                if is_newer or (is_tie and has_changed):
                    merged_alarm = dict(da or {})
                    merged_alarm.update(pa)
                    merged_alarm["id"] = aid
                    merged_alarm["active"] = is_active
                    merged_alarm["enabled"] = is_active
                    merged_alarm["days"] = days_list
                    merged_alarm["deleted"] = bool(pa.get("deleted", False))
                    merged_alarm["updated_at"] = p_up if p_up > 0 else time.time()
                    desktop_alarms[aid] = merged_alarm
            try:
                atomic_write_json(alarm_file, list(desktop_alarms.values()), indent=2)
            except Exception as e:
                print(f"[SyncServer] Alarms save failed: {e}")
            merged["alarms"] = len(desktop_alarms)

        # ── Notes ─────────────────────────────────────────────────────────────
        if "notes" in payload:
            notes_file = data_dir / "notes.json"
            desktop_notes = {n.get("id"): n for n in (_load_json_file(notes_file) or []) if n.get("id")}
            phone_notes   = {n.get("id"): n for n in payload["notes"] if n.get("id")}
            from datetime import datetime
            now_iso = datetime.now().isoformat()
            for nid, pn in phone_notes.items():
                dn = desktop_notes.get(nid)
                p_ts = pn.get("updatedAt", 0.0) / 1000.0  # seconds
                d_ts = 0.0
                if dn and dn.get("updated"):
                    try:
                        d_ts = datetime.fromisoformat(dn["updated"]).timestamp()
                    except Exception:
                        pass

                updated_iso = now_iso
                if p_ts > 0:
                    try:
                        updated_iso = datetime.fromtimestamp(p_ts).isoformat()
                    except Exception:
                        updated_iso = now_iso

                phone_deleted = bool(pn.get("deleted", False))
                is_task_group = pn.get("is_task_group", dn.get("is_task_group", False) if dn else False)

                if dn is None:
                    desktop_notes[nid] = {
                        "id": nid,
                        "title": pn.get("title", ""),
                        "body": pn.get("body", ""),
                        "color": pn.get("color", "#9d8df5"),
                        "pinned": pn.get("pinned", False),
                        "due_date": pn.get("due_date"),
                        "created": updated_iso,
                        "updated": updated_iso,
                        "deleted": phone_deleted,
                        "is_task_group": pn.get("is_task_group", False),
                        "hide_in_todo": pn.get("hide_in_todo", False),
                    }
                elif p_ts >= d_ts:
                    dn["title"] = pn.get("title", dn.get("title", ""))
                    dn["body"] = pn.get("body", dn.get("body", ""))
                    dn["updated"] = updated_iso
                    if "color" in pn:
                        dn["color"] = pn["color"]
                    if "pinned" in pn:
                        dn["pinned"] = pn["pinned"]
                    if "due_date" in pn:
                        dn["due_date"] = pn["due_date"]
                    if "deleted" in pn:
                        dn["deleted"] = phone_deleted
                    if "is_task_group" in pn:
                        dn["is_task_group"] = pn["is_task_group"]
                    if "hide_in_todo" in pn:
                        dn["hide_in_todo"] = pn["hide_in_todo"]

                    # If phone deleted the note/group, cascade to tasks referencing it
                    if phone_deleted and "todos" in data_ref:
                        now_ts = time.time()
                        for t in data_ref["todos"]:
                            if t.get("note_id") == nid:
                                if is_task_group:
                                    t["note_id"] = None
                                else:
                                    t["deleted"] = True
                                t["updated_at"] = now_ts
                else:
                    if "is_task_group" in pn and "is_task_group" not in dn:
                        dn["is_task_group"] = pn["is_task_group"]
                    if "hide_in_todo" in pn and "hide_in_todo" not in dn:
                        dn["hide_in_todo"] = pn["hide_in_todo"]
                    if "color" in pn and "color" not in dn:
                        dn["color"] = pn["color"]
            try:
                atomic_write_json(notes_file, list(desktop_notes.values()), indent=2)
            except Exception as e:
                print(f"[SyncServer] Notes save failed: {e}")
            merged["notes"] = len(desktop_notes)

        # ── Prayer config ─────────────────────────────────────────────────────
        if "prayer_cfg" in payload:
            prayer_cfg = payload["prayer_cfg"]
            city = prayer_cfg.get("city", "").strip() if isinstance(prayer_cfg, dict) else ""
            if city:
                prayer_file = data_dir / "prayer_settings.json"
                try:
                    existing = _load_json_file(prayer_file) or {}
                    existing["city"] = city
                    atomic_write_json(prayer_file, existing, indent=2)
                    merged["prayer_cfg"] = city
                except Exception as e:
                    print(f"[SyncServer] Prayer config save failed: {e}")

    return merged
