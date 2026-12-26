"""Ninja ProChef (WP100) thermometer: local live view and recorder.

Only listens to the Bluetooth broadcast. It never connects to the thermometer.

Broadcast manufacturer data (company 0x0C4F), 14 bytes:
  0-3    06 64 01 01   byte 2 is 0 when the base has no link to the probe; the rest never changes
  4-9    probe Bluetooth address, reversed. Zeros for a few seconds after the base wakes up
  10-11  meat temperature, tenths of a degree F, little-endian
  12-13  ambient temperature, same format
                       FF FF means there is no value
"""
import asyncio, csv, json, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

from bleak import BleakScanner

HERE = Path(__file__).parent
CSV = HERE / "data" / "readings.csv"
FILES = {"/": "index.html", "/forecast.js": "forecast/forecast.js", "/forecast.txt": "android/app/src/main/resources/forecast.txt"}
COMPANY, PORT, SAVE_EVERY = 0x0C4F, 8765, 5
lock = threading.Lock()
history = []   # [time, meat C, ambient C]
latest = None  # {"t", "meat", "ambient", "rssi", "raw"}
no_probe_at = 0  # when the base last said it has no values from the probe
waking_at = 0    # ... because it just woke up and doesn't know its probe yet
probe, heard_at = None, 0   # the address of the thermometer that is followed, and when it was last heard


def to_c(raw):
    if raw == b"\xff\xff":
        return None
    f = int.from_bytes(raw, "little", signed=True) / 10
    return round((f - 32) / 1.8, 1) if -40 <= f <= 1000 else None


def decode(data):
    if len(data) != 14:
        return None
    meat, ambient = to_c(data[10:12]), to_c(data[12:14])
    return None if meat is None or ambient is None else (meat, ambient)


def on_advert(device, adv):
    global latest, no_probe_at, waking_at, probe, heard_at
    if adv.rssi <= -127:   # Windows repeats the last packet when a device goes silent
        return
    data = adv.manufacturer_data.get(COMPANY)
    if data and len(data) == 14 and any(data[4:10]):
        # Another one in range counts once this one has been gone for half an hour: its meat may be done already.
        if data[4:10] != probe and time.time() - heard_at < 1800:
            return
        probe, heard_at = data[4:10], time.time()
    temps = decode(data) if data else None
    if data and len(data) == 14 and not temps:
        if any(data[4:10]):
            no_probe_at = time.time()
        else:
            waking_at = time.time()
    if temps:
        with lock:
            latest = {"t": time.time(), "meat": temps[0], "ambient": temps[1],
                      "rssi": adv.rssi, "raw": data.hex()}


def load():
    if CSV.exists():
        with CSV.open(newline="") as f:
            for r in csv.DictReader(f):
                if int(r["rssi"]) <= -127 or not decode(bytes.fromhex(r["raw"])):
                    continue   # no value, or a packet that Windows repeated
                history.append([float(r["time"]), float(r["meat_c"]), float(r["ambient_c"])])


async def record():
    CSV.parent.mkdir(exist_ok=True)
    new = not CSV.exists()
    with CSV.open("a", newline="") as f:
        out = csv.writer(f)
        if new:
            out.writerow(["time", "meat_c", "ambient_c", "rssi", "raw"])
        saved = 0
        async with BleakScanner(on_advert, scanning_mode="active"):
            while True:
                await asyncio.sleep(SAVE_EVERY)
                with lock:
                    r = latest
                    if not r or r["t"] <= saved:
                        continue
                    saved = r["t"]
                    history.append([round(r["t"], 1), r["meat"], r["ambient"]])
                out.writerow([round(r["t"], 1), r["meat"], r["ambient"], r["rssi"], r["raw"]])
                f.flush()


class Web(BaseHTTPRequestHandler):
    def do_GET(self):
        url = urlparse(self.path)
        if url.path in FILES:
            return self.reply((HERE / FILES[url.path]).read_bytes(), "text/html; charset=utf-8" if url.path == "/" else "text/javascript; charset=utf-8")
        if url.path == "/api":
            since = float(parse_qs(url.query).get("since", ["0"])[0])
            with lock:
                body = {"now": time.time(), "latest": latest, "no_probe": time.time() - no_probe_at < 10,
                        "waking": time.time() - waking_at < 10, "history": [h for h in history if h[0] > since]}
            return self.reply(json.dumps(body).encode(), "application/json")
        self.send_error(404)

    def reply(self, body, kind):
        self.send_response(200)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


if __name__ == "__main__":
    load()
    server = ThreadingHTTPServer(("127.0.0.1", PORT), Web)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    print(f"Open http://localhost:{PORT}  (Ctrl+C to stop)", flush=True)
    try:
        asyncio.run(record())
    except KeyboardInterrupt:
        pass
