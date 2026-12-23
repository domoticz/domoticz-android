"""Read-only, renaming relay between the Domoticz app and a Domoticz server.

For store screenshots. Listens on 127.0.0.1 only, forwards allow-listed reads
with the bearer token from $DOMOTICZ, and rewrites every response before the
app sees it. Fail closed: a field that is not listed here is dropped, and a
string that does not look like the field's expected value is blanked.

Domoticz also writes with GET, so requests are filtered on their parameters,
not on the method. Login, getauth and getusers are answered locally.

Run: python relay.py --upstream HOST:PORT [--port 8765] [--names names.json]
"""
import argparse
import base64
import binascii
import http.client
import json
import os
import re
import sys
import threading
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit

HERE = os.path.dirname(os.path.abspath(__file__))
TIMEOUT = 30
MAX_LOGIN_BODY = 2048
MAX_RESPONSE = 64 * 1024 * 1024

# --- requests ---------------------------------------------------------------

IDX = r"\d{1,9}"
FLAG = r"true|false"
DAY = r"\d{4}-\d\d-\d\d"
# Per command: the parameters it may carry (beyond type and param) and the
# values each may have. Anything else is refused.
COMMANDS = {
    "getversion": {},
    "getdevices": {"filter": r"all|light|temp|weather|utility",
                   "used": FLAG, "favorite": r"0|1", "plan": IDX,
                   "rid": r"\d{1,9}(,\d{1,9}){0,199}"},
    "getscenes": {},
    "getlightswitches": {},
    "getplans": {},
    "getplandevices": {"idx": IDX},
    "getlightlog": {"idx": IDX},
    "gettextlog": {"idx": IDX},
    "getscenelog": {"idx": IDX},
    "gettimers": {"idx": IDX},
    "getscenetimers": {"idx": IDX},
    "getSunRiseSet": {},
    "getnotifications": {"idx": IDX},
    "getsecstatus": {},
    "getconfig": {},
    "getusers": {},
    "getauth": {},
    "graph": {"idx": IDX, "sensor": r"[A-Za-z]{1,20}",
              "range": rf"day|week|month|year|{DAY}T{DAY}", "date": DAY,
              "graphtype": IDX, "graphTemp": FLAG, "graphChill": FLAG,
              "graphHum": FLAG, "graphBaro": FLAG, "graphDew": FLAG,
              "graphSet": FLAG},
    "getenergydashboarddevices": {},
    "getenergybalance": {"series": r"1", "day": DAY},
}
# No percent or plus encoding: nothing can decode into something else upstream.
SAFE_QUERY = re.compile(r"[A-Za-z0-9_.,=&-]*")
I18N_PATH = re.compile(r"/i18n/domoticz-[A-Za-z]{2,3}([_-][A-Za-z]{2})?\.json")
KNOWN_NAMES = frozenset(["type", "param"]).union(*COMMANDS.values())


def check(method, target):
    """Returns (command, params, None) if allowed, else (None, None, reason)."""
    def no(reason):
        return None, None, reason

    path, _, query = target.partition("?")
    if method == "GET" and I18N_PATH.fullmatch(path):
        return no("query on i18n") if "?" in target else ("i18n", {}, None)
    if method not in ("GET", "POST"):
        return no("method")
    if path != "/json.htm":
        return no("path")
    if not SAFE_QUERY.fullmatch(query):
        return no("characters")
    values, seen = {}, set()
    for pair in filter(None, query.split("&")):
        name, sep, value = pair.partition("=")
        if not sep or not name:
            return no("malformed query")
        if name.lower() in seen:
            return no("duplicate name")
        seen.add(name.lower())
        values[name] = value
    if values.pop("type", None) != "command":
        return no("type")
    command = values.pop("param", None)
    if method == "POST":
        if command != "logincheck" or values:
            return no("POST")
        return command, values, None
    if command not in COMMANDS:
        return no("param not allowed")
    for name, value in values.items():
        pattern = COMMANDS[command].get(name)
        if pattern is None or not re.fullmatch(pattern, value):
            return no("argument not allowed")
    return command, values, None


# Answered here: the server's accounts are never asked for or shown.
LOCAL = {
    "logincheck": {"status": "OK", "title": "logincheck", "version": "",
                   "user": "demo", "rights": 0},
    "getauth": {"status": "OK", "title": "getauth", "user": "demo",
                "rights": 0},
    "getusers": {"status": "OK", "title": "Users", "result": []},
}

# --- responses --------------------------------------------------------------

UNITS = (
    "c f k °c °f % w kw mw wh kwh mwh v mv a ma va var kvar hz m3 m³ dm3 l "
    "liter l/h l/min m3/h m³/h hpa pa kpa bar mbar mm mm/h cm m km m/s km/h "
    "mph kn bft ppm ppb µg/m3 µg/m³ lux lx uvi db dbm w/m2 w/m² kg g gj mj "
    "bpm rpm s sec min h hr hours days watt watts volt amp ampere cb "
    "kcal co2 eur € $ £").split()
WORDS = (
    "on off open opened close closed stop stopped up down set level mixed "
    "normal click double long press pressed motion no yes panic alarm "
    "disarmed armed arm disarm home away group all auto heat heating cool "
    "cooling eco economy low medium high comfortable dry wet humid unknown "
    "sunny clear cloudy partly rain rainy snow fog thunderstorm night stable "
    "n/a n nne ne ene e ese se sse s ssw sw wsw w wnw nw nnw locked unlocked "
    "lock unlock detected humidity temperature pressure temporary permanent "
    "override following schedule custom dayoff autowitheco heatingoff chime "
    "video bright dim nightmode full white colour color toggle true false"
).split()
UNIT_SET, WORD_SET = frozenset(UNITS), frozenset(WORDS)
NUMBER = re.compile(r"[+-]?\d{1,12}([.]\d{1,12})?([eE][+-]?\d{1,3})?")
NUMBER_UNIT = re.compile(r"[+-]?\d{1,12}([.]\d{1,12})?(?P<unit>\D.*)")
DATE_OR_TIME = re.compile(
    r"\d{4}-\d\d(-\d\d([ T]\d\d:\d\d(:\d\d(\.\d+)?)?)?)?|\d\d-\d\d-\d{4}|\d{1,2}:\d\d(:\d\d)?")


def is_reading(text):
    """True if every part of text is a number, date, unit or status word."""
    if len(text) > 200:
        return False
    if DATE_OR_TIME.fullmatch(text):
        return True
    for part in re.split(r"[\s;,|]+", text):
        part = part.rstrip(":").lower()
        if (not part or part == "-" or part in WORD_SET or part in UNIT_SET
                or NUMBER.fullmatch(part) or DATE_OR_TIME.fullmatch(part)):
            continue
        match = NUMBER_UNIT.fullmatch(part)
        if not match or match.group("unit") not in UNIT_SET:
            return False
    return True


# Numbers and booleans pass; strings only if is_reading().
READINGS = frozenset("""
idx devidx Devices Order order HardwareID PlanID Favorite Protected
Timers Notifications ShowNotifications SignalLevel BatteryLevel HaveTimeout
HaveDimmer HaveGroupCmd IsDimmer IsSubDevice Level LevelInt MaxDimLevel
LevelOffHidden SelectorStyle SwitchTypeVal Used Mode SetPoint step max min
Temp Humidity Barometer Forecast DewPoint Chill Direction Speed Gust Rain
RainRate UVI Visibility Radiation Counter CounterToday CounterDeliv
CounterDelivToday Usage UsageDeliv ReversePosition ReverseState
ForecastStr HumidityStatus DirectionStr vunit SensorUnit rights
Active Cmd Days MDay Month Occurence Persistent Randomness Time
Priority SendAlways secstatus secondelay ActTime Revision
DayLength Sunrise Sunset SunAtSouth CivTwilightStart CivTwilightEnd
NautTwilightStart NautTwilightEnd AstrTwilightStart AstrTwilightEnd
TempScale WindScale DegreeDaysBaseTemperature FiveMinuteHistoryDays
EnableTabCustom EnableTabDashboard EnableTabProxy EnableTabLights
EnableTabFloorplans EnableTabScenes EnableTabTemp EnableTabUtility
EnableTabWeather ShowUpdatedEffect DashboardType
ConvertWaterM3ToLiter DegreeDaysWeighted DisplayFlowWithLines
DisplayOutsideTemp DisplayTime UseCustomIcons idP1 idSolar idBatteryWatt
idBatterySoc idBatteryVolt idBatteryEnergyIn idBatteryEnergyOut idGas idWater
idOutsideTempSensor idTextSensor idExtra1 idExtra2 idExtra3
BatteryIn BatteryOut BatteryToGrid BatteryToHouse Export GridToBattery
GridToHouse House Import Intervals SelfSufficiency Solar SolarToBattery
SolarToGrid SolarToHouse bg bs g s d
ba c ch co2 co2_avg co2_max co2_min di dp eg eu gu hu lux lux_avg lux_max
lux_min mm r1 r2 se sm sx sp ta te tm u u_min u_max uvi v v1 v2 v3 v4 v5 v6
v_avg v_min v_max
""".split())
# Numbers or one of the server's own fixed names.
ENUM = re.compile(r"[A-Za-z0-9 ./&+()_-]{0,40}")
ENUMS = frozenset((
    "Type", "SubType", "SwitchType", "TypeImg", "status", "title",
    "WindSign", "TempSign", "method"))
DATES = frozenset(("LastUpdate", "Date", "ServerTime", "Day", "OldestDay"))
# Kept because the app reads them, always emptied.
EMPTIED = frozenset((
    "Description", "User", "OnAction", "OffAction", "CustomMessage",
    "ActiveSystems", "Username", "Password"))
FIXED = {"Latitude": 0, "Longitude": 0, "UsedByCamera": False,
         "HaveUpdate": False, "UseUpdate": False, "language": "en"}
NUMBER_LISTS = frozenset(("PlanIDs", "idAirco"))
CONTAINERS = frozenset(("result", "resultprev", "ESettings", "Series"))
STOCK_IMAGES = frozenset((
    "Irrigation Alarm Freezing Amplifier Speaker GoogleDevsHomeMini Computer "
    "ComputerPC Cooling Door Fan Generic Heating Light Media Phone TV "
    "WallSocket Water Printer Harddisk Fireplace ChristmasTree").split())
COLOR_KEYS = frozenset(
    "m t r g b cw ww temp hum speed rain baro uvi data from to color".split())
PARAM_TOKEN = re.compile(r"[STDHBWGRUPVMNO]|!?=|[<>]=?|On|Off")
ENERGY_ICON = re.compile(r"(fa[a-z]?[ -])?[a-z0-9 -]{0,40}")
ENERGY_FIELD = re.compile(r"[A-Za-z]{0,30}")
SCENE_TYPES = ("Scene", "Group")


class Renamer:
    """Demo names, stable for the lifetime of the relay."""

    def __init__(self, names=None):
        names = names or {}
        self.fixed = {kind: dict(names.get(kind, {}))
                      for kind in ("devices", "scenes", "plans", "hardware")}
        self.fixed_levels = dict(names.get("levels", {}))
        self.given = {}
        self.counts = {}
        self.levels = {}  # device idx -> {real level name: demo name}
        self.lock = threading.Lock()

    def name(self, kind, idx, label):
        key = str(idx)
        if key in self.fixed[kind]:
            return self.fixed[kind][key]
        if idx is None:
            return label
        with self.lock:
            if (kind, key) not in self.given:
                self.counts[label] = self.counts.get(label, 0) + 1
                self.given[kind, key] = f"{label} {self.counts[label]}"
            return self.given[kind, key]


def label_for(row):
    """A generic English word for a device, from its type fields."""
    kind, sub, switch, image = (str(row.get(k) or "").lower() for k in
                                ("Type", "SubType", "SwitchType", "TypeImg"))
    for needle, label in (
            ("blind", "Blind"), ("dimmer", "Dimmer"), ("selector", "Selector"),
            ("door", "Door"), ("motion", "Motion Sensor"),
            ("contact", "Contact"), ("smoke", "Smoke Detector"),
            ("push", "Button")):
        if needle in switch:
            return label
    if image == "lightbulb" or kind.startswith(("light", "color")):
        return "Light"
    if switch:
        return "Switch"
    for needle, label in (
            ("temp", "Temperature"), ("humidity", "Humidity"),
            ("wind", "Wind"), ("rain", "Rain"), ("uv", "UV"),
            ("thermostat", "Thermostat"), ("setpoint", "Thermostat"),
            ("gas", "Gas Meter"), ("kwh", "Energy Meter"),
            ("p1", "Energy Meter"), ("usage", "Power Meter"),
            ("text", "Message"), ("alert", "Alert")):
        if needle in kind or needle in sub:
            return label
    return "Sensor"


def rename_parts(text, separator, idx, renamer, word):
    """Renames a separated list (selector levels, thermostat modes)."""
    fixed = renamer.fixed_levels.get(str(idx)) if word == "Level" else None
    out, mapping = [], {}
    for position, part in enumerate(text.split(separator)):
        if fixed and position < len(fixed):
            new = fixed[position]
        elif not part or part.lower() in WORD_SET or NUMBER.fullmatch(part):
            new = part
        else:
            new = f"{word} {position}"
        mapping[part] = new
        out.append(new)
    if word == "Level" and idx is not None:
        with renamer.lock:
            renamer.levels[str(idx)] = mapping
    return separator.join(out)


def encoded_list(value, idx, renamer, word):
    """LevelNames and Modes come plain or base64 encoded; keep the form."""
    if not isinstance(value, str) or not value:
        return ""
    text, encoded = value, False
    try:
        text = base64.b64decode(value, validate=True).decode("utf-8")
        encoded = True
    except (binascii.Error, UnicodeDecodeError):
        pass
    separator = "|" if "|" in text else ";"
    text = rename_parts(text, separator, idx, renamer, word)
    if encoded:
        return base64.b64encode(text.encode()).decode("ascii")
    return text


def clean_color(node):
    if isinstance(node, dict):
        return {k: clean_color(v) for k, v in node.items() if k in COLOR_KEYS}
    if isinstance(node, list):
        return [clean_color(v) for v in node]
    if isinstance(node, str):
        return node if re.fullmatch(r"#?[0-9A-Fa-f]{6,8}", node) else ""
    return node


def color(value):
    """A lamp colour or colour ranges, as an object or a JSON string."""
    if not isinstance(value, str):
        return clean_color(value)
    try:
        node = json.loads(value)
    except ValueError:
        return ""
    if not isinstance(node, (dict, list)):
        return ""
    return json.dumps(clean_color(node), separators=(",", ":"))


class Sanitizer:
    def __init__(self, renamer, command, params):
        self.renamer, self.command, self.params = renamer, command, params

    def row(self, row):
        """One object: returns a new one holding only known, safe fields."""
        out = {}
        # LevelNames first: Data and Status may repeat a level name.
        device = self.params.get("idx") if "log" in self.command else None
        if "LevelNames" in row:
            device = row.get("idx")
            out["LevelNames"] = encoded_list(
                row["LevelNames"], device, self.renamer, "Level")
        levels = self.renamer.levels.get(str(device), {})
        private_text = (self.command == "gettextlog"
                        or row.get("SubType") in ("Text", "Alert"))
        for key, value in row.items():
            if key == "LevelNames":
                continue
            if key in ("Data", "Status"):
                if private_text:
                    out[key] = ""
                elif isinstance(value, str) and value in levels:
                    out[key] = levels[value]
                else:
                    out[key] = self.reading(value)
            elif key == "Name":
                out[key] = self.name(row)
            elif key == "HardwareName":
                # The app tells evohome zones apart by this exact name.
                out[key] = value if value == "evohome" else self.renamer.name(
                    "hardware", row.get("HardwareID"), "Hardware")
            elif key == "Modes":
                out[key] = encoded_list(value, row.get("idx"), self.renamer,
                                        "Mode")
            elif key == "Color":
                out[key] = color(value)
            elif key == "Image":
                out[key] = value if value in STOCK_IMAGES else ""
            elif key == "CustomImage":
                stock = row.get("Image") in STOCK_IMAGES
                out[key] = self.reading(value) if stock else 0
            elif key == "Params":
                ok = isinstance(value, str) and all(
                    PARAM_TOKEN.fullmatch(p) or NUMBER.fullmatch(p)
                    for p in value.split(";") if p)
                out[key] = value if ok else ""
            elif re.fullmatch(r"Extra[123](Icon|Field)", key):
                pattern = ENERGY_ICON if key.endswith("Icon") else ENERGY_FIELD
                ok = isinstance(value, str) and pattern.fullmatch(value)
                out[key] = value if ok else ""
            elif key in FIXED:
                out[key] = FIXED[key]
            elif key in EMPTIED:
                out[key] = ""
            elif key in NUMBER_LISTS:
                if isinstance(value, list):
                    out[key] = [v for v in value if isinstance(v, int)
                                or (isinstance(v, str) and v.isdigit())]
                else:
                    out[key] = self.reading(value)
            elif key in CONTAINERS:
                if isinstance(value, dict):
                    out[key] = self.row(value)
                elif isinstance(value, list):
                    out[key] = [self.row(v) for v in value
                                if isinstance(v, dict)]
            elif isinstance(value, (dict, list)):
                continue
            elif key == "version":
                ok = isinstance(value, str) and re.fullmatch(
                    r"\d{1,4}(\.\d{1,6}){0,3}( \(build \d+\))?", value)
                out[key] = value if ok else ""
            elif key in ENUMS:
                ok = not isinstance(value, str) or ENUM.fullmatch(value)
                out[key] = value if ok else ""
            elif key == "type" and self.command == "getplandevices":
                out[key] = self.reading(value)
            elif key in DATES:
                ok = not isinstance(value, str) or DATE_OR_TIME.fullmatch(value)
                out[key] = value if ok else ""
            elif key in READINGS:
                out[key] = self.reading(value)
            # Anything else is dropped.
        return out

    def reading(self, value):
        if isinstance(value, str):
            return value if is_reading(value) else ""
        return None if isinstance(value, (dict, list)) else value

    def name(self, row):
        rename = self.renamer.name
        if self.command == "getplans":
            return rename("plans", row.get("idx"), "Room")
        if self.command == "getplandevices":
            if str(row.get("type")) == "1":
                return rename("scenes", row.get("devidx"), "Scene")
            return rename("devices", row.get("devidx"), "Device")
        if self.command == "getscenes" or row.get("Type") in SCENE_TYPES:
            label = "Group" if row.get("Type") == "Group" else "Scene"
            return rename("scenes", row.get("idx"), label)
        return rename("devices", row.get("idx"), label_for(row))


def sanitize(command, params, data, renamer):
    """The safe version of an upstream body; ValueError if it is not one."""
    node = json.loads(data.decode("utf-8", "replace"), strict=False)
    if not isinstance(node, dict):
        raise ValueError("not a JSON object")
    if command == "i18n":
        # The server's static translation table: plain text to text.
        if not all(isinstance(v, str) for v in node.values()):
            raise ValueError("not a translation file")
        return node
    return Sanitizer(renamer, command, params).row(node)


# --- server -----------------------------------------------------------------


class Handler(BaseHTTPRequestHandler):
    def __getattr__(self, name):
        # Every method, known or not, goes through the same filter.
        if name.startswith("do_"):
            return self.relay
        raise AttributeError(name)

    def log_message(self, format, *args):
        pass  # the default logs the full request line, values included

    def log(self, result):
        query = self.target.partition("?")[2]
        names = [pair.partition("=")[0] for pair in query.split("&") if pair]
        names = ",".join(n if n in KNOWN_NAMES else "?" for n in names)
        method = self.command if self.command in ("GET", "POST") else "other"
        print(f"{method} [{names}] {result}", file=sys.stderr, flush=True)

    def reply(self, status, body, content_type="text/plain"):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        if self.command != "HEAD":
            self.wfile.write(body)

    def reply_json(self, node):
        self.reply(200, json.dumps(node).encode(),
                   "application/json; charset=utf-8")

    def reject(self, reason):
        self.log(f"403 {reason}")
        self.reply(403, b"Forbidden by read-only relay\n")

    def relay(self):
        # The raw target: self.path has had leading slashes collapsed.
        words = self.requestline.split()
        self.target = words[1] if len(words) > 1 else ""
        command, params, reason = check(self.command, self.target)
        if reason:
            return self.reject(reason)
        if self.command == "POST":
            # The dummy login is read and thrown away.
            length = self.headers.get("Content-Length", "")
            if (not length.isdigit() or int(length) > MAX_LOGIN_BODY
                    or self.headers.get("Transfer-Encoding")):
                return self.reject("body length")
            self.rfile.read(int(length))
        if command in LOCAL:
            self.log("200 local")
            return self.reply_json(LOCAL[command])
        try:
            status, data = self.fetch()
            if status != 200:
                self.log(f"502 upstream status {status}")
                return self.reply(502, b"Upstream failed\n")
            node = sanitize(command, params, data, self.server.renamer)
        except Exception as error:  # nothing from upstream may leak out
            self.log(f"502 {type(error).__name__}")
            return self.reply(502, b"Upstream failed\n")
        self.log("200")
        self.reply_json(node)

    def fetch(self):
        """GET self.target upstream. Redirects are never followed."""
        server = self.server
        scheme, host, port = server.upstream
        url = self.target
        connect = (http.client.HTTPSConnection if scheme == "https"
                   else http.client.HTTPConnection)
        if not server.proxy:
            connection = connect(host, port, timeout=TIMEOUT)
        else:
            connection = connect(*server.proxy, timeout=TIMEOUT)
            if scheme == "https":
                connection.set_tunnel(host, port)
            else:
                netloc = f"[{host}]" if ":" in host else host
                url = f"http://{netloc}:{port}{self.target}"
        try:
            connection.request("GET", url, headers={
                "Authorization": "Bearer " + server.token})
            response = connection.getresponse()
            data = response.read(MAX_RESPONSE + 1)
            if len(data) > MAX_RESPONSE:
                raise ValueError("response too large")
            return response.status, data
        finally:
            connection.close()


class Server(ThreadingHTTPServer):
    def handle_error(self, request, client_address):
        print(f"connection error: {sys.exc_info()[0].__name__}",
              file=sys.stderr, flush=True)


def parse_upstream(text):
    """(scheme, host, port) from HOST:PORT or http(s)://HOST[:PORT]."""
    url = urlsplit(text if "://" in text else "http://" + text)
    if (url.scheme not in ("http", "https") or not url.hostname
            or url.username or url.password or url.query or url.fragment
            or url.path not in ("", "/")):
        raise ValueError("upstream must be HOST:PORT or http(s)://HOST:PORT")
    return (url.scheme, url.hostname,
            url.port or (443 if url.scheme == "https" else 80))


def parse_proxy(text):
    url = urlsplit(text if "://" in text else "http://" + text)
    if url.scheme != "http" or not url.hostname or url.username:
        raise ValueError("proxy must be http://HOST:PORT without a login")
    return url.hostname, url.port or 80


def make_server(token, upstream, proxy=None, port=0, names=None):
    """upstream as for parse_upstream; proxy is (host, port) or None."""
    if not re.fullmatch(r"[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+", token):
        raise ValueError("credential is not a bearer token (JWT)")
    server = Server(("127.0.0.1", port), Handler)
    server.token, server.proxy = token, proxy
    server.upstream = parse_upstream(upstream)
    server.renamer = Renamer(names)
    return server


def environment_proxy(upstream):
    scheme, host, port = parse_upstream(upstream)
    proxy = urllib.request.getproxies_environment().get(scheme)
    if not proxy or urllib.request.proxy_bypass_environment(f"{host}:{port}"):
        return None
    return proxy


def load_names(path):
    """The names file; none at the default place means generic names only."""
    if path is None:
        path = os.path.join(HERE, "names.json")
        if not os.path.exists(path):
            return None
    with open(path, encoding="utf-8-sig") as handle:
        return json.load(handle)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--upstream",
                        default=os.environ.get("DOMOTICZ_UPSTREAM"),
                        help="Domoticz HOST:PORT (or $DOMOTICZ_UPSTREAM)")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--proxy", help="upstream HTTP proxy")
    parser.add_argument("--names", help="names file (default: names.json)")
    args = parser.parse_args()
    if not args.upstream:
        parser.error("give --upstream or set DOMOTICZ_UPSTREAM")
    try:
        proxy = args.proxy or environment_proxy(args.upstream)
        server = make_server(
            os.environ.get("DOMOTICZ", "").strip(), args.upstream,
            proxy=parse_proxy(proxy) if proxy else None, port=args.port,
            names=load_names(args.names))
    except (ValueError, OSError) as error:
        sys.exit(f"cannot start: {error}")
    print(f"relay on 127.0.0.1:{server.server_port}", file=sys.stderr,
          flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
