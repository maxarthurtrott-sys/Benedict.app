"""Small, reversible desktop integrations. Never change OS power settings."""
import asyncio
import ctypes
import os
from pathlib import Path
import shutil
import sys
import subprocess
import webbrowser

from aiohttp import web


def app_browser():
    if sys.platform == "win32":
        for path in (r"Google\Chrome\Application\chrome.exe", r"Microsoft\Edge\Application\msedge.exe"):
            for key in ("PROGRAMFILES", "PROGRAMFILES(X86)", "LOCALAPPDATA"):
                if os.environ.get(key):
                    candidate = Path(os.environ[key]) / path
                    if candidate.is_file():
                        return str(candidate)
    for name in ("google-chrome", "chromium", "chromium-browser", "microsoft-edge"):
        found = shutil.which(name)
        if found:
            return found
    return None


def launch(url):
    browser = app_browser()
    if browser:
        try:
            subprocess.Popen([browser, "--app=" + url, "--window-size=520,740"])
            return
        except OSError:
            pass
    webbrowser.open(url)


class IdleGuard:
    """Hold one idle inhibitor while one or more opted-in windows are connected."""
    def __init__(self):
        self.users = 0
        self.lock = asyncio.Lock()
        self.process = None

    async def start(self):
        if sys.platform == "win32":
            # Continuous + system required. The monitor may still turn off.
            return bool(ctypes.windll.kernel32.SetThreadExecutionState(0x80000001))
        if sys.platform.startswith("linux") and shutil.which("systemd-inhibit"):
            self.process = await asyncio.create_subprocess_exec(
                "systemd-inhibit", "--what=idle", "--mode=block", "--who=Benedict",
                "--why=Room assistant is active", sys.executable, "-c", "import sys; sys.stdin.read()",
                stdin=asyncio.subprocess.PIPE, stderr=asyncio.subprocess.DEVNULL)
            await asyncio.sleep(.2)
            return self.process.returncode is None
        return False

    async def stop(self):
        if sys.platform == "win32":
            ctypes.windll.kernel32.SetThreadExecutionState(0x80000000)
        elif self.process is not None:
            self.process.stdin.close()
            await self.process.wait()
            self.process = None

    async def handle(self, request):
        socket = web.WebSocketResponse(heartbeat=25, max_msg_size=256)
        await socket.prepare(request)
        active = False
        try:
            async with self.lock:
                if self.users or await self.start():
                    self.users += 1
                    active = True
            await socket.send_json({"active": active})
            if active:
                async for _ in socket:
                    pass
        except OSError:
            await socket.close()
        finally:
            if active:
                async with self.lock:
                    self.users -= 1
                    if self.users == 0:
                        await self.stop()
        return socket
