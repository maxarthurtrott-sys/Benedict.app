"""Local-only HTTP + audio service. The microphone is controlled by the browser."""
import argparse
import asyncio
import io
import json
from pathlib import Path
import re
import time
import wave
from datetime import datetime, timezone
from urllib.parse import quote

from aiohttp import web, WSMsgType
import requests

import accounts
import device
import ollama
import transit
from start import MODEL, RUNTIME

ROOT = Path(__file__).resolve().parents[1]
HOST = "127.0.0.1:8765"
ORIGIN = "http://" + HOST
FILES = set(("index.html app.css app.js olven.js planner.js ics-parser.js film-checklist.js "
             "service-worker.js vendor/ical.min.js icon180.png icon192.png icon512.png manifest.json "
             "room/room.html room/room.css room/room.js room/skills.js room/mic.js room/pcm.js").split())


@web.middleware
async def guard(request, handler):
    # Reject DNS rebinding, foreign pages/iframes and cross-site WebSocket handshakes.
    if request.host != HOST or request.headers.get("Origin", ORIGIN) != ORIGIN:
        raise web.HTTPForbidden()
    if request.path.startswith("/api/") and request.headers.get("Origin") != ORIGIN:
        raise web.HTTPForbidden()
    response = await handler(request)
    response.headers.update({"Cache-Control": "no-store", "X-Frame-Options": "DENY",
                             "Referrer-Policy": "no-referrer", "X-Content-Type-Options": "nosniff",
                             "Content-Security-Policy": "script-src 'self'; object-src 'none'; base-uri 'none'; frame-ancestors 'none'"})
    return response


async def asset(request):
    name = request.match_info["path"] or "index.html"
    if name not in FILES:
        raise web.HTTPNotFound()
    if name == "manifest.json":
        manifest = json.loads((ROOT / name).read_text(encoding="utf-8"))
        manifest.update(name="Benedict Room", short_name="Benedict", start_url="/#room",
                        orientation="any", description="Voice assistant and Pardubice departures")
        return web.json_response(manifest, content_type="application/manifest+json")
    response = web.FileResponse(ROOT / name)
    if name.endswith(".js"):  # Windows MIME registry can label modules text/plain.
        response.content_type = "text/javascript"
    return response


class Speech:
    def __init__(self, models):
        self.models = models
        self.model = self.voice = None
        self.lock = asyncio.Lock()

    def listener(self):
        from vosk import Model, KaldiRecognizer, SetLogLevel
        if self.model is None:
            SetLogLevel(-1)
            self.model = Model(str(self.models / MODEL))
        return KaldiRecognizer(self.model, 16000)

    def wav(self, text):
        if self.voice is None:
            from piper_tts import PiperVoice
            self.voice = PiperVoice.load(self.models / "northern.onnx")
        output = io.BytesIO()
        with wave.open(output, "wb") as file:
            self.voice.synthesize_wav(text, file)
        return output.getvalue()

    async def speak(self, request):
        text = (await request.text()).strip()
        if not text or len(text) > 1600:
            raise web.HTTPBadRequest()
        async with self.lock:
            audio = await asyncio.to_thread(self.wav, text)
        return web.Response(body=audio, content_type="audio/wav")

    async def listen(self, request):
        socket = web.WebSocketResponse(max_msg_size=16384, heartbeat=20)
        await socket.prepare(request)
        recognizer = await asyncio.to_thread(self.listener)
        async for message in socket:
            if message.type == WSMsgType.TEXT and message.data == "reset":
                recognizer.Reset()
            elif message.type == WSMsgType.BINARY and len(message.data) % 2 == 0:
                if await asyncio.to_thread(recognizer.AcceptWaveform, message.data):
                    text = json.loads(recognizer.Result()).get("text")
                    if text:
                        await socket.send_str(text)
        return socket


def google_feed(url):
    # Never act as a generic URL proxy, even for requests from the local page.
    if not re.fullmatch(r"https://calendar\.google\.com/calendar/ical/[a-zA-Z0-9._%+@-]+/"
                        r"(?:private-[a-zA-Z0-9_-]+|public)/basic\.ics", url):
        raise ValueError()
    with requests.get(url, timeout=9, stream=True, allow_redirects=False) as response:
        if response.status_code != 200:
            raise RuntimeError()
        content = bytearray()
        for part in response.iter_content(chunk_size=65536):
            content.extend(part)
            if len(content) > 16 * 1024 * 1024:
                raise ValueError()
    ics = content.decode("utf-8-sig")
    if not ics.lstrip().startswith("BEGIN:VCALENDAR"):
        raise ValueError()
    return {"ics": ics}


def lookup(topic):
    response = requests.get("https://en.wikipedia.org/w/rest.php/v1/search/page",
                            params={"q": topic, "limit": 1}, headers={"User-Agent": transit.AGENT}, timeout=8)
    response.raise_for_status()
    pages = response.json().get("pages", [])
    if not pages:
        return {}
    key = quote(pages[0]["key"], safe="")
    summary = requests.get("https://en.wikipedia.org/api/rest_v1/page/summary/" + key,
                           headers={"User-Agent": transit.AGENT}, timeout=8)
    summary.raise_for_status()
    return {"text": summary.json().get("extract", "")[:600], "url": "https://en.wikipedia.org/wiki/" + key}


def dispatch(action, data, model):
    if action == "status":
        connection = model or ollama.load()
        return {"sources": accounts.connected(), "chat": bool(connection), "ollama": connection,
                "fixedModel": bool(model), "calendarMode": accounts.calendar_mode()}
    if action == "ollama" and not model:
        return ollama.configure(data)
    if action == "departures" and len(data.get("stop", "")) <= 300:
        return transit.departures(data.get("stop"), int(time.time() * 1000))
    if action == "feed":
        return google_feed(data["url"])
    if action == "stops" and 2 <= len(data["name"]) <= 120:
        return transit.stops(data["name"], bool(data.get("pardubice")))
    if action == "buses" and all(0 < len(data[k]) <= 300 for k in ("from", "to")):
        after = int(data["after"])
        if time.time() - 90 < after / 1000 < time.time() + 2 * 86400:
            return transit.buses(data["from"], data["to"], after)
    if action == "lookup" and 1 <= len(data["topic"]) <= 180:
        return lookup(data["topic"])
    if action == "chat" and (connection := model or ollama.load()):
        history = data["messages"][-5:]
        if all(m["role"] in ("user", "assistant") and len(m["content"]) <= 1000 for m in history):
            return ollama.chat(connection, [{"role": m["role"], "content": m["content"]} for m in history])
    if action in accounts.connected():
        return accounts.read(action)
    if action == "event" and "calendar" in accounts.connected():
        start, end = [datetime.fromisoformat(data[k].replace("Z", "+00:00")) for k in ("start", "end")]
        if (0 < len(data["title"].strip()) <= 160 and re.fullmatch("[0-9a-f]{32}", data["id"])
                and datetime.now(timezone.utc) < start < end and (end - start).total_seconds() <= 86400):
            return accounts.create_event(data["title"], data["start"], data["end"], data["id"])
    raise ValueError()


def make_app(speech, model=None):
    async def api(request):
        try:
            if request.content_type != "application/json":
                raise web.HTTPBadRequest()
            payload = await request.json()
            result = await asyncio.to_thread(dispatch, request.match_info["action"], payload, model)
            return web.json_response(result)
        except (ValueError, KeyError, TypeError, OverflowError):
            return web.json_response({"error": "Invalid request"}, status=400)
        except Exception:
            # OAuth, transport and search exceptions can contain private URLs or data.
            return web.json_response({"error": "Source unavailable"}, status=502)

    app = web.Application(middlewares=[guard], client_max_size=16 * 1024)
    app.router.add_get("/api/awake", device.IdleGuard().handle)
    app.router.add_get("/api/listen", speech.listen)
    app.router.add_post("/api/speak", speech.speak)
    app.router.add_post("/api/{action}", api)
    app.router.add_get("/{path:.*}", asset)
    return app


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--models", type=Path, default=RUNTIME)
    parser.add_argument("--ollama", metavar="MODEL", help="Name of an already installed local Ollama model")
    parser.add_argument("--no-browser", action="store_true")
    args = parser.parse_args()
    if not args.no_browser:
        # A second launch should reopen the app, not start another listener.
        with requests.Session() as session:
            session.trust_env = False
            try:
                running = session.get(ORIGIN + "/manifest.json", timeout=1, allow_redirects=False)
                if running.json().get("name") == "Benedict Room":
                    device.launch(ORIGIN + "/#room")
                    raise SystemExit(0)
            except (requests.RequestException, ValueError, AttributeError):
                pass
    application = make_app(Speech(args.models), ollama.target("127.0.0.1", args.ollama) if args.ollama else None)

    def ready(_):
        print("Open " + ORIGIN + "/#room to use Benedict. Press Ctrl+C here to quit.", flush=True)
        if not args.no_browser:
            device.launch(ORIGIN + "/#room")

    web.run_app(application, host="127.0.0.1", port=8765, access_log=None, print=ready)
