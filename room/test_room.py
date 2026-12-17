"""Run with the installed environment from the repository root."""
from datetime import datetime, timezone
from unittest import TestCase, IsolatedAsyncioTestCase
from unittest.mock import patch, call
from pathlib import Path
from tempfile import TemporaryDirectory
from aiohttp.test_utils import AioHTTPTestCase
from aiohttp import web
import accounts
import device
import ollama
import server
import transit


class StubSpeech:
    async def speak(self, request):
        return web.Response()

    async def listen(self, request):
        return web.Response()


class LocalServer(AioHTTPTestCase):
    async def get_application(self):
        return server.make_app(StubSpeech())

    async def test_only_local_page_can_call_api(self):
        headers = {"Host": server.HOST, "Origin": server.ORIGIN}
        self.assertEqual((await self.client.post("/api/status", headers=headers, json={})).status, 200)
        for override in [{"Host": "example.org"}, {"Origin": "https://example.org"}, {"Origin": "null"}]:
            response = await self.client.post("/api/status", headers={**headers, **override}, json={})
            self.assertEqual(response.status, 403)
        self.assertEqual((await self.client.get("/api/listen", headers={"Host": server.HOST})).status, 403)
        for path in ["/room/.runtime/calendar.bin", "/room/server.py", "/.git/config", "/README.md"]:
            self.assertEqual((await self.client.get(path, headers=headers)).status, 404)
        for name in server.FILES:
            self.assertTrue((server.ROOT / name).is_file(), name)

    async def test_no_calendar_writes_without_connection(self):
        with patch.object(accounts, "connected", return_value=[]), patch.object(accounts, "create_event") as save:
            with self.assertRaises(ValueError):
                server.dispatch("event", {}, None)
            save.assert_not_called()

    async def test_app_manifest_and_sleep_request(self):
        headers = {"Host": server.HOST, "Origin": server.ORIGIN}
        response = await self.client.get("/manifest.json", headers=headers)
        manifest = await response.json(content_type=None)
        self.assertEqual((manifest["display"], manifest["start_url"]), ("standalone", "/#room"))
        with patch.object(device.IdleGuard, "start", return_value=True) as start, \
                patch.object(device.IdleGuard, "stop") as stop:
            first = await self.client.ws_connect("/api/awake", headers=headers)
            self.assertTrue((await first.receive_json())["active"])
            second = await self.client.ws_connect("/api/awake", headers=headers)
            self.assertTrue((await second.receive_json())["active"])
            await first.close()
            stop.assert_not_called()
            await second.close()
            start.assert_awaited_once()
            stop.assert_awaited_once()


class Desktop(IsolatedAsyncioTestCase):
    async def test_windows_allows_monitor_sleep_and_releases_system_request(self):
        guard = device.IdleGuard()
        with patch.object(device.sys, "platform", "win32"), patch.object(device.ctypes, "windll", create=True) as dll:
            self.assertTrue(await guard.start())
            await guard.stop()
            self.assertEqual(dll.kernel32.SetThreadExecutionState.call_args_list, [call(0x80000001), call(0x80000000)])

    def test_browser_opens_in_app_mode(self):
        with patch.object(device, "app_browser", return_value="chrome"), patch("subprocess.Popen") as launch:
            device.launch(server.ORIGIN + "/#room")
            self.assertIn("--app=" + server.ORIGIN + "/#room", launch.call_args.args[0])


class OptionalServices(TestCase):
    def test_only_approved_network_types_and_downloaded_model(self):
        for invalid in ("8.8.8.8", "169.254.169.254", "example.com", "10.1.1.1:8080"):
            with self.assertRaises(ValueError):
                ollama.target(invalid, "model")
        with TemporaryDirectory() as work, patch.object(ollama, "CONFIG", Path(work) / "config"), \
                patch.object(ollama, "request", return_value={"models": [{"name": "small:latest"}]}):
            device = {"host": "192.168.1.5", "model": "small"}
            self.assertEqual(ollama.configure(device), device)
            with self.assertRaises(ValueError):
                ollama.configure({**device, "model":"missing"})
            self.assertEqual(ollama.load(), device)
            ollama.configure({})
            self.assertIsNone(ollama.load())

    def test_calendar_access_and_write_scope(self):
        saved = {"service": {}, "id": "bedroom@example.com", "write": False}
        with patch("accounts.vault", return_value=saved), patch("accounts.shared_access",
                   return_value=("token", "https://www.googleapis.com/calendar/v3/calendars/shared/events")) as access, \
                patch("accounts.requests.request") as request:
            request.return_value.json.return_value = {"items": []}
            self.assertEqual(accounts.read("calendar"), [])
            access.assert_called_once_with(saved, False)
            self.assertIn("/shared/events", request.call_args.args[1])
        with self.assertRaises(PermissionError):
            accounts.shared_access(saved, writing=True)

    def test_pardubice_city_services_only(self):
        stop = {"place":{"departure":"2026-01-01T10:00:00Z"}, "tripId":"abc",
                "agencyName":"Dopravní podnik města Pardubic a.s.", "headsign":"Pardubice,Hůrka",
                "routeShortName":"9", "realTime":False}
        data = {"stopTimes":[stop,stop,{**stop,"tripId":"b","cancelled":True},
                             {**stop,"tripId":"c","agencyName":"Other"},
                             {**stop,"tripId":"d","place":{"departure":"2026-01-01T10:00:00Z","pickupType":"NOT_ALLOWED"}}]}
        with patch("transit.fetch", return_value=data):
            rows = transit.departures("test", 0)
            self.assertEqual(len(rows),1)
            self.assertEqual((rows[0]["to"], rows[0]["live"]), ("Hůrka",False))


class Sources(TestCase):
    def test_calendar_rejects_non_feed_urls(self):
        with patch("requests.get") as fetch:
            for url in ["http://localhost", "https://calendar.google.com@elsewhere.org/calendar/ical/a/public/basic.ics",
                        "https://calendar.google.com/calendar/ical/a/public/basic.ics?x=1"]:
                with self.assertRaises(ValueError):
                    server.google_feed(url)
            fetch.assert_not_called()

    def test_account_data_mapping(self):
        with patch.object(accounts, "call", return_value={"value": [
            {"status": "published", "displayName": "Book report", "dueDateTime": "2027-01-15T10:00:00Z"},
            {"status": "draft", "displayName": "Hidden", "dueDateTime": "2027-01-15T10:00:00Z"}]}):
            self.assertEqual([x["title"] for x in accounts.read("teams")], ["Book report"])
        with patch.object(accounts, "call", side_effect=[{"messages": [{"id": "test"}]}, {
                "payload": {"headers": [{"name": "Subject", "value": "School trip"}]}}]) as call:
            self.assertEqual(accounts.read("gmail"), ["School trip"])
            self.assertEqual(call.call_args.args[2]["format"], "metadata")
        with patch.object(accounts, "call", return_value={"items": [
            {"start": {"date": "2027-01-15"}, "end": {"date": "2027-01-16"}, "summary": "Holiday"}]}):
            self.assertTrue(accounts.read("calendar")[0]["allDay"])

    def test_ignore_cancelled_past_and_duplicate_buses(self):
        start = "2026-12-10T12:00:00Z"
        leg = {"mode": "BUS", "from": {"name": "A"}, "to": {"name": "B"}, "tripId": "id",
               "startTime": start, "routeShortName": "10", "realTime": True}
        trip = {"legs": [leg], "startTime": start, "endTime": "2026-12-10T13:00:00Z"}
        timetable = {"itineraries": [trip, trip, {**trip, "legs": [{**leg, "cancelled": True, "tripId": "2"}]}]}
        result = transit.journeys(timetable, datetime(2026, 12, 10, 11, tzinfo=timezone.utc))
        self.assertEqual(len(result), 1)
        self.assertTrue(result[0]["legs"][0]["live"])
        self.assertEqual(transit.journeys(timetable, datetime(2026, 12, 10, 13, tzinfo=timezone.utc)), [])
