# Store screenshot kit

Shows the real Domoticz Android app your own Domoticz server, read-only, with
English demo names. `relay.py` sits between the app and the server and renames
everything before the app sees it.

## Requirements

- Python 3 on the PC (standard library only).
- Android Studio (or just its platform-tools for `adb`), with an emulator or a
  USB device that has USB debugging on.
- A Domoticz token (JWT) for your server.
- The app, for example the APK next to this file:
  `adb install domoticz-0.2.395-free-debug.apk`

## 1. Names (optional)

Copy `names.example.json` to `names.json` and fill in your own idx numbers.
Sections: `devices`, `scenes`, `plans`, `hardware`, and `levels` (selector level
names per device idx). Anything not listed gets a generic name such as
"Light 3"; these can change after a restart of the relay. Names you write here
are shown as they are. git ignores `names.json`.

## 2. Start the relay

In PowerShell, in this folder:

    $env:DOMOTICZ = Read-Host 'Token'
    python relay.py --upstream <server-host>:<port>

It listens on `127.0.0.1:8765` only (`--port` changes that). `--proxy` or the
usual proxy environment variables are used when set. A plain `http` server
receives the token unencrypted, so use `https://` outside your own network.

## 3. Connect the app

Set the device language to English. Add a server in the app, protocol HTTP, any
user name and password (for example `demo` / `demo`), and a neutral server name
such as "Demo home". Never enter your real address or password in the app.

- Emulator: host `10.0.2.2`, port `8765`.
- USB device: run `adb reverse tcp:8765 tcp:8765`, then host `127.0.0.1`,
  port `8765`.

Leave local/remote settings for any other server empty.

## 4. Take screenshots

    powershell -ExecutionPolicy Bypass -File capture.ps1 -Profile phone -Mode light

- `-Profile`: `phone` (1080x1920), `tablet7` (1200x1920) or `tablet10`
  (2560x1600). Emulator only; leave it out on a USB device.
- `-Mode`: `light` or `dark`.
- `-Serial`: needed when more than one device is connected. `-Adb`: path to adb
  if it is not found. `-OutDir`: default is `captures\<profile>-<mode>`.

Open a screen, type a name, press Enter. Useful screens: Dashboard, Switches,
Scenes, Temperature, Weather, Utilities, Energy, Plans (rooms) and a graph.

**Do not tap tiles, buttons or sliders.** The relay blocks every write, but the
app may then show an error or a wrong state in your picture.

Security panel, cameras, server log, events, user variables and all controls are
blocked, so do not use those screens.

## 5. Stop

Type `q` in the capture window (it restores size, density, status bar and night
mode), then press Ctrl+C in the relay window. If you closed the capture window
instead, restore by hand:

    adb shell wm size reset
    adb shell wm density reset
    adb shell cmd uimode night no
    adb shell am broadcast -a com.android.systemui.demo -e command exit

For a USB device also run `adb reverse --remove tcp:8765`.

## Before publishing

Look at every image at full size. Check for real names, places, addresses, user
names, notifications and anything else private. Sunrise and sunset times and
weather readings can hint at where you live.
