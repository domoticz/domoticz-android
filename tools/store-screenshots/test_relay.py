import base64
import contextlib
import http.client
import io
import json
import os
import sys
import threading
import unittest
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import relay  # noqa: E402

TOKEN = "aaa.bbb.ccc"
# Marks every invented private value; it must never reach the app or the log.
SECRET = "Zorblat"


def b64(text):
    return base64.b64encode(text.encode()).decode()


LAMP = {
    "idx": "7", "Name": f"{SECRET} lamp", "Type": "Light/Switch",
    "SubType": "Selector Switch", "SwitchType": "Selector", "SwitchTypeVal": 18,
    "TypeImg": "lightbulb", "Image": f"{SECRET}icon", "CustomImage": 101,
    "LevelNames": b64(f"Off|{SECRET} one|{SECRET} two"),
    "LevelActions": f"http://{SECRET}|x", "Status": "Set Level: 10 %",
    "Data": f"{SECRET} one", "Level": 10, "HardwareID": 3,
    "HardwareName": f"{SECRET} gateway", "HardwareType": f"{SECRET}",
    "Description": f"{SECRET} desc", "ID": f"{SECRET}0001", "Unit": 1,
    "LastUpdate": "2026-01-02 10:11:12", "PlanID": "2", "PlanIDs": [2],
    "UsedByCamera": True, "Favorite": 1, "SignalLevel": "-",
    "BrandNewField": f"{SECRET} new", "BrandNewObject": {"x": SECRET},
    "Color": json.dumps({"temp": [{"from": 1, "to": 2, "color": "#ff0000",
                                   "label": SECRET}]}),
}
METER = {
    "idx": "8", "Name": f"{SECRET} meter", "Type": "General", "SubType": "kWh",
    "Data": "1234.567 kWh", "Usage": "42 Watt", "CounterToday": "1.2 kWh",
    "Temp": 21.5, "Humidity": 55, "HumidityStatus": "Comfortable",
    "vunit": f"{SECRET}",
}
TEXT = {"idx": "9", "Name": f"{SECRET} text", "Type": "General",
        "SubType": "Text", "Data": f"{SECRET} is away until 12",
        "Status": "12345"}
SCENE = {"idx": "7", "Name": f"{SECRET} scene", "Type": "Scene",
         "Status": "Off", "OnAction": f"script://{SECRET}",
         "OffAction": f"http://{SECRET}", "Description": SECRET}


def result(*rows, **top):
    return dict({"status": "OK", "title": "Devices", "result": list(rows),
                 "message": f"{SECRET} message",
                 "app_version": SECRET}, **top)


RESPONSES = {
    "getdevices": result(LAMP, METER, TEXT, SCENE,
                         ServerTime="2026-01-02 10:11:12"),
    "getscenes": result(SCENE),
    "getlightswitches": result({"idx": "7", "Name": f"{SECRET} lamp",
                                "Type": "Light/Switch", "IsDimmer": False}),
    "getplans": result({"idx": "2", "Name": f"{SECRET} room", "Devices": 2,
                        "Order": "1"}),
    "getplandevices": result(
        {"idx": "1", "devidx": "7", "type": 0, "Name": f"{SECRET} lamp"},
        {"idx": "2", "devidx": "7", "type": 1, "Name": f"{SECRET} scene"}),
    "getlightlog": result(
        {"idx": "100", "Date": "2026-01-02 10:00:00", "Data": f"{SECRET} two",
         "Status": "Set Level: 20 %", "User": SECRET, "Level": 20},
        {"idx": "101", "Date": "2026-01-02 09:00:00",
         "Data": f"{SECRET} unknown", "Status": "On"}),
    "gettextlog": result({"idx": "102", "Date": "2026-01-02 10:00:00",
                          "Data": "555 1234", "User": SECRET}),
    "getscenelog": result({"idx": "103", "Date": "2026-01-02 10:00:00",
                           "Data": "On", "User": SECRET}),
    "gettimers": result({"idx": "5", "Active": "true", "Time": "07:30",
                         "Type": 2, "Cmd": 0, "Level": 100, "Color": "",
                         "TimerName": SECRET}),
    "getscenetimers": result({"idx": "6", "Active": "false", "Time": "23:00"}),
    "getnotifications": result(
        {"idx": "1", "Params": "T;>;25.0", "CustomMessage": SECRET,
         "ActiveSystems": SECRET, "Priority": 0},
        {"idx": "2", "Params": f"=;{SECRET}"},
        notifiers=[{"name": SECRET, "description": SECRET}]),
    "getSunRiseSet": {"status": "OK", "title": "getSunRiseSet",
                      "Sunrise": "07:45", "Sunset": "17:05",
                      "ServerTime": "2026-01-02 10:11:12", "lat": SECRET},
    "getsecstatus": {"status": "OK", "secstatus": 0, "secondelay": 30,
                     "seccode": SECRET},
    "getconfig": {"status": "OK", "Latitude": 51.5, "Longitude": "4.4",
                  "TempSign": "C", "WindSign": "m/s", "language": "nl",
                  "Location": SECRET, "result": {"EnableTabScenes": True}},
    "getversion": {"status": "OK", "version": "2024.7", "hash": SECRET,
                   "SystemName": SECRET, "DomoticzUpdateURL": SECRET,
                   "HaveUpdate": True, "Revision": 16000},
    "graph": {"status": "OK", "title": "Graph day", "result": [
        {"d": "2026-01-02 10:00", "v": "12.5", "te": 3.5, "note": SECRET}],
        "resultprev": [{"d": "2025-01-02", "v": "1"}]},
    "getenergydashboarddevices": {"status": "OK", "result": {"ESettings": {
        "idP1": 8, "idAirco": [7], "DisplayTime": True, "Extra1Field": "Usage",
        "Extra1Icon": "fa-solid fa-car", "Extra2Icon": f"{SECRET}!",
        "Title": SECRET}}},
    "getenergybalance": {"status": "OK", "Day": "2026-01-02",
                         "method": "counter", "Import": 1.5, "Series": [
                             {"d": "10:00", "g": 1, "s": 2}]},
}


class Stub(BaseHTTPRequestHandler):
    def do_GET(self):
        self.server.seen.append((self.command, self.path, dict(self.headers)))
        status, headers, data = self.server.answer(self.path)
        self.send_response(status)
        for name, value in headers.items():
            self.send_header(name, value)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    do_POST = do_GET

    def log_message(self, *args):
        pass


def answer(path):
    if path.startswith("/i18n/"):
        body = {"Temperature": "Temperature"}
    else:
        body = RESPONSES[path.split("param=")[1].split("&")[0]]
    return 200, {"Content-Type": "application/json",
                 "Set-Cookie": f"SID={SECRET}"}, json.dumps(body).encode()


def start(server):
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server


NAMES = {"devices": {"8": "Solar Meter"}, "scenes": {}, "plans": {},
         "hardware": {}, "levels": {}}


class Base(unittest.TestCase):
    def setUp(self):
        self.stub = start(ThreadingHTTPServer(("127.0.0.1", 0), Stub))
        self.stub.seen, self.stub.answer = [], answer
        self.relay = start(relay.make_server(
            TOKEN, f"127.0.0.1:{self.stub.server_port}", names=NAMES))
        self.log = io.StringIO()
        redirect = contextlib.redirect_stderr(self.log)
        redirect.__enter__()
        self.addCleanup(redirect.__exit__, None, None, None)
        for server in (self.stub, self.relay):
            self.addCleanup(server.server_close)
            self.addCleanup(server.shutdown)

    def send(self, method, path, body=None, headers=None):
        c = http.client.HTTPConnection("127.0.0.1", self.relay.server_port,
                                       timeout=5)
        try:
            c.request(method, path, body=body, headers=headers or {})
            r = c.getresponse()
            return r.status, dict(r.getheaders()), r.read()
        finally:
            c.close()

    def get(self, query):
        status, _, body = self.send("GET", "/json.htm?type=command&param=" + query)
        self.assertEqual(200, status, query)
        self.assertNotIn(SECRET.encode(), body, query)
        return json.loads(body)

    def rows(self, query):
        return self.get(query)["result"]


class RequestTest(Base):
    def assert_blocked(self, method, path, body=None):
        self.stub.seen.clear()
        status = self.send(method, path, body)[0]
        self.assertEqual(403, status, f"{method} {path}")
        self.assertEqual([], self.stub.seen, f"{method} {path}")

    def test_listens_on_loopback_only(self):
        self.assertEqual("127.0.0.1", self.relay.server_address[0])

    def test_app_requests_pass(self):
        for query in (
                "getdevices&filter=all&used=true",
                "getdevices&filter=all&used=true&favorite=1&plan=2",
                "getdevices&filter=all",
                "getdevices&filter=weather&used=true",
                "getdevices&rid=7,8,9",
                "graph&idx=8&range=day&sensor=counter",
                "graph&idx=8&range=month&sensor=Percentage&date=2026-01-02",
                "graph&sensor=temp&idx=8&range=2026-01-01T2026-01-05"
                "&graphtype=1&graphTemp=true&graphSet=false",
                "getenergybalance&series=1&day=2026-01-02",
                "getplandevices&idx=2", "getnotifications"):
            with self.subTest(query=query):
                self.get(query)
                self.assertIn(query, self.stub.seen[-1][1])

    def test_every_command_passes(self):
        for command in relay.COMMANDS:
            with self.subTest(command=command):
                self.get(command)
        self.assertEqual(len(relay.COMMANDS) - 2, len(self.stub.seen))

    def test_writes_and_tricks_are_rejected(self):
        base = "/json.htm?type=command&param="
        for path in [base + q for q in (
                "switchlight&idx=1&switchcmd=On", "setused&idx=1&used=false",
                "setcolbrightnessvalue&idx=1&hue=1&brightness=5",
                "switchscene&idx=1&switchcmd=On", "getsetused&idx=1",
                "udevice&idx=1&nvalue=0&svalue=1", "makefavorite&idx=1",
                "enabletimer&idx=1", "deletemobiledevice&uuid=1",
                "addlogmessage&message=x", "dologout", "getsettings",
                "getcameras", "getuservariables", "logincheck", "unknown",
                "GetDevices",
                # arguments an allowed command does not take
                "getdevices&switchcmd=On", "getdevices&used=1",
                "getdevices&idx=1", "getscenes&idx=1", "getconfig&Latitude=1",
                "graph&idx=1&range=day&sensor=temp&action=clear",
                "getlightlog&idx=1&clear=true", "getlightlog&idx=x",
                # duplicates, either order, any case
                "getdevices&param=switchlight", "getdevices&Param=switchlight",
                "switchlight&param=getdevices", "getdevices&rid=1&rid=2",
                # encodings and separator tricks
                "switch%6Cight", "getdevices%26param%3Dswitchlight",
                "getdevices;param=switchlight", "getdevices+x", "getdevices&x",
                "getdevices&rid=1%2C2",
        )] + [
                "/json.htm?type=setused&idx=1&used=false",
                "/json.htm?type=setused&param=getdevices",
                "/json.htm?type=command&par%61m=switchlight&param=getdevices",
                "/camsnapshot.jpg?idx=1", "/json.htm", "/", "/images/x.png",
                "//json.htm?type=command&param=getdevices",
                "/x/../json.htm?type=command&param=getdevices",
                "/json%2Ehtm?type=command&param=getdevices",
                "http://example.invalid/json.htm?type=command&param=getdevices",
                "/i18n/../json.htm", "/i18n/domoticz-nl.js",
                "/i18n/domoticz-nl.json?param=switchlight",
                "/i18n/domoticz-nl.json?",
        ]:
            with self.subTest(path=path):
                self.assert_blocked("GET", path)

    def test_other_methods_are_rejected(self):
        for method in ("POST", "PUT", "DELETE", "HEAD", "PATCH", "BREW"):
            with self.subTest(method=method):
                self.assert_blocked(method, "/json.htm?type=command&param=getdevices")
        self.assert_blocked("POST", "/json.htm?type=command&param=logincheck&idx=1")
        self.assert_blocked("POST", "/json.htm?type=command&param=logincheck",
                            b"x" * 4000)

    def test_login_auth_and_users_are_answered_locally(self):
        status, _, body = self.send(
            "POST", "/json.htm?type=command&param=logincheck",
            b"username=ZHVtbXk%3D&password=abc")
        self.assertEqual(200, status)
        self.assertEqual(("OK", 0), (json.loads(body)["status"],
                                     json.loads(body)["rights"]))
        self.assertEqual(0, self.get("getauth")["rights"])
        self.assertEqual([], self.rows("getusers"))
        self.assertEqual([], self.stub.seen)

    def test_credential_goes_upstream_only(self):
        _, headers, body = self.send(
            "GET", "/json.htm?type=command&param=getversion",
            headers={"Authorization": "Basic ZHVtbXk6ZHVtbXk=", "Cookie": "a=1"})
        sent = self.stub.seen[0][2]
        self.assertEqual("Bearer " + TOKEN, sent["Authorization"])
        self.assertNotIn("Cookie", sent)
        self.assertNotIn("Set-Cookie", headers)
        self.assertNotIn(TOKEN, str(headers) + body.decode() + self.log.getvalue())

    def test_log_has_names_but_no_values(self):
        self.get("getdevices&rid=424242")
        self.send("GET", f"/json.htm?type=command&param=getdevices&{SECRET}=31337")
        log = self.log.getvalue()
        self.assertIn("GET [type,param,rid] 200", log)
        self.assertIn("[type,param,?] 403", log)
        for value in ("424242", "31337", SECRET, "getdevices"):
            self.assertNotIn(value, log)

    def test_redirects_and_errors_are_not_followed_or_passed_on(self):
        for status in (301, 302, 307, 401, 500):
            with self.subTest(status=status):
                self.stub.seen.clear()
                self.stub.answer = lambda path: (
                    status, {"Location": f"/json.htm?{SECRET}"},
                    SECRET.encode())
                got, headers, body = self.send(
                    "GET", "/json.htm?type=command&param=getdevices")
                self.assertEqual(502, got)
                self.assertEqual(1, len(self.stub.seen))
                self.assertNotIn("Location", headers)
                self.assertNotIn(SECRET.encode(), body)

    def test_non_json_is_rejected(self):
        for data in (f"<html>{SECRET}</html>".encode(), b'["a"]', b""):
            self.stub.answer = lambda path: (200, {}, data)
            for path in ("/json.htm?type=command&param=getdevices",
                         "/i18n/domoticz-en.json"):
                with self.subTest(path=path, data=data):
                    status, _, body = self.send("GET", path)
                    self.assertEqual(502, status)
                    self.assertEqual(b"Upstream failed\n", body)
        self.assertNotIn(SECRET, self.log.getvalue())

    def test_translation_file(self):
        status, _, body = self.send("GET", "/i18n/domoticz-en.json")
        self.assertEqual((200, {"Temperature": "Temperature"}),
                         (status, json.loads(body)))
        self.stub.answer = lambda path: (200, {}, b'{"a": {"b": 1}}')
        self.assertEqual(502, self.send("GET", "/i18n/domoticz-en.json")[0])


class ResponseTest(Base):
    def device(self, idx, scene=False):
        for row in self.rows("getdevices"):
            if row["idx"] == idx and (row["Type"] == "Scene") == scene:
                return row

    def test_no_private_value_in_any_response(self):
        for command in relay.COMMANDS:
            with self.subTest(command=command):
                self.get(command)  # asserts SECRET is absent

    def test_unknown_fields_are_dropped(self):
        lamp = self.device("7")
        for key in ("BrandNewField", "BrandNewObject", "ID", "Unit",
                    "HardwareType", "LevelActions"):
            self.assertNotIn(key, lamp)
        self.assertNotIn("message", self.get("getdevices"))
        self.assertNotIn("notifiers", self.get("getnotifications"))

    def test_private_fields_are_emptied(self):
        lamp = self.device("7")
        self.assertEqual(("", "", False, 0),
                         (lamp["Description"], lamp["Image"],
                          lamp["UsedByCamera"], lamp["CustomImage"]))
        config = self.get("getconfig")
        self.assertEqual((0, 0, "en", "C", "m/s", {"EnableTabScenes": True}), (
            config["Latitude"], config["Longitude"], config["language"],
            config["TempSign"], config["WindSign"], config["result"]))
        scene = self.rows("getscenes")[0]
        self.assertEqual(("", "", ""), (scene["OnAction"], scene["OffAction"],
                                        scene["Description"]))
        self.assertEqual("", self.rows("getlightlog&idx=7")[0]["User"])
        first, second = self.rows("getnotifications&idx=7")
        self.assertEqual(("T;>;25.0", "", ""), (
            first["Params"], first["CustomMessage"], second["Params"]))
        text = self.device("9")
        self.assertEqual(("", ""), (text["Data"], text["Status"]))
        self.assertEqual("", self.rows("gettextlog&idx=9")[0]["Data"])
        self.assertFalse(self.get("getversion")["HaveUpdate"])

    def test_readings_are_unchanged(self):
        meter = self.device("8")
        for key in ("idx", "Data", "Usage", "CounterToday", "Temp", "Humidity",
                    "HumidityStatus", "Type", "SubType"):
            self.assertEqual(METER[key], meter[key], key)
        self.assertEqual("", meter["vunit"])
        lamp = self.device("7")
        for key in ("Status", "Level", "LastUpdate", "PlanID", "PlanIDs",
                    "Favorite", "SignalLevel", "SwitchTypeVal"):
            self.assertEqual(LAMP[key], lamp[key], key)
        self.assertEqual({"temp": [{"from": 1, "to": 2, "color": "#ff0000"}]},
                         json.loads(lamp["Color"]))
        graph = self.get("graph&idx=8&range=day&sensor=counter")
        self.assertEqual({"d": "2026-01-02 10:00", "v": "12.5", "te": 3.5},
                         graph["result"][0])
        self.assertEqual([{"d": "2025-01-02", "v": "1"}], graph["resultprev"])
        balance = self.get("getenergybalance")
        self.assertEqual((1.5, "counter", [{"d": "10:00", "g": 1, "s": 2}]), (
            balance["Import"], balance["method"], balance["Series"]))
        settings = self.get("getenergydashboarddevices")["result"]["ESettings"]
        self.assertEqual((8, [7], "Usage", "fa-solid fa-car", ""), (
            settings["idP1"], settings["idAirco"], settings["Extra1Field"],
            settings["Extra1Icon"], settings["Extra2Icon"]))
        self.assertEqual("07:45", self.get("getSunRiseSet")["Sunrise"])
        self.assertEqual("07:30", self.rows("gettimers&idx=7")[0]["Time"])

    def test_names_are_the_same_on_every_screen(self):
        lamp = self.device("7")["Name"]
        scene = self.device("7", scene=True)["Name"]
        self.assertEqual(("Selector 1", "Scene 1"), (lamp, scene))
        self.assertEqual("Solar Meter", self.device("8")["Name"])
        self.assertEqual(lamp, self.rows("getlightswitches")[0]["Name"])
        self.assertEqual(lamp, self.rows("getdevices&rid=7")[0]["Name"])
        self.assertEqual(scene, self.rows("getscenes")[0]["Name"])
        self.assertEqual([lamp, scene],
                         [r["Name"] for r in self.rows("getplandevices&idx=2")])
        self.assertEqual("Room 1", self.rows("getplans")[0]["Name"])
        self.assertEqual("Hardware 1", self.device("7")["HardwareName"])

    def test_selector_levels(self):
        lamp = self.device("7")
        self.assertEqual("Off|Level 1|Level 2",
                         base64.b64decode(lamp["LevelNames"]).decode())
        self.assertEqual("Level 1", lamp["Data"])
        known, unknown = self.rows("getlightlog&idx=7")
        self.assertEqual(("Level 2", "Set Level: 20 %"),
                         (known["Data"], known["Status"]))
        self.assertEqual(("", "On"), (unknown["Data"], unknown["Status"]))

    def test_names_file_replaces_levels_and_modes_are_renamed(self):
        renamer = relay.Renamer({"levels": {"7": ["Off", "Cinema", "Music"]}})
        row = relay.Sanitizer(renamer, "getdevices", {}).row(
            dict(LAMP, Modes=f"Off;{SECRET};Heat"))
        self.assertEqual("Off|Cinema|Music",
                         base64.b64decode(row["LevelNames"]).decode())
        self.assertEqual(("Cinema", "Off;Mode 1;Heat"),
                         (row["Data"], row["Modes"]))

    def test_free_text_is_not_a_reading(self):
        for text in (f"{SECRET}", "192.168.1.10", "a@b.example", "12 Elm",
                     "AB:CD:EF:01", "http://x"):
            self.assertFalse(relay.is_reading(text), text)
        for text in ("21.5 C, 55 %", "180.00;S;10;20;15.0;15.0", "55%",
                     "1013 hPa", "Set Level: 10 %", "12.5 m/s", "On", "-"):
            self.assertTrue(relay.is_reading(text), text)


class SettingsTest(unittest.TestCase):
    def test_upstream_forms(self):
        self.assertEqual(("http", "host", 8080), relay.parse_upstream("host:8080"))
        self.assertEqual(("https", "host", 443),
                         relay.parse_upstream("https://host/"))
        for bad in ("", "ftp://h", "http://u:p@h", "h/path", "h?x=1"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                relay.parse_upstream(bad)

    def test_credential_must_look_like_a_token(self):
        for bad in ("", "password", "a.b.c\r\nX: y"):
            with self.assertRaises(ValueError) as caught:
                relay.make_server(bad, "h:1")
            if bad:
                self.assertNotIn(bad, str(caught.exception))

    def test_proxy_is_used_only_when_set(self):
        saved = dict(os.environ)
        self.addCleanup(lambda: (os.environ.clear(), os.environ.update(saved)))
        for name in list(os.environ):
            if name.lower().endswith("_proxy"):
                del os.environ[name]
        self.assertIsNone(relay.environment_proxy("host.invalid:80"))
        os.environ["http_proxy"] = "http://proxy.invalid:3128"
        self.assertEqual(("proxy.invalid", 3128), relay.parse_proxy(
            relay.environment_proxy("host.invalid:80")))
        os.environ["no_proxy"] = "host.invalid"
        self.assertIsNone(relay.environment_proxy("host.invalid:80"))

    def test_requests_go_through_a_given_proxy(self):
        proxy = start(ThreadingHTTPServer(("127.0.0.1", 0), Stub))
        proxy.seen, proxy.answer = [], answer
        server = start(relay.make_server(
            TOKEN, "upstream.invalid:8080",
            proxy=("127.0.0.1", proxy.server_port)))
        for each in (proxy, server):
            self.addCleanup(each.server_close)
            self.addCleanup(each.shutdown)
        c = http.client.HTTPConnection("127.0.0.1", server.server_port, timeout=5)
        with contextlib.redirect_stderr(io.StringIO()):
            c.request("GET", "/json.htm?type=command&param=getscenes")
            self.assertEqual(200, c.getresponse().status)
        c.close()
        self.assertEqual("http://upstream.invalid:8080/json.htm?type=command"
                         "&param=getscenes", proxy.seen[0][1])

    def test_example_names_file_loads(self):
        names = relay.load_names(os.path.join(relay.HERE, "names.example.json"))
        renamer = relay.Renamer(names)
        self.assertEqual("Living Room Lights",
                         renamer.name("devices", 9001, "Light"))


if __name__ == "__main__":
    unittest.main()
