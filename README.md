# Rusil TV

A lightweight Android TV home screen with a tvOS-inspired look, written in plain Java. It builds without Gradle and runs smoothly on a 2 GB Google TV box.

## Features
- Custom "Rusil TV" startup animation with boot music. It also plays when the TV wakes on the home screen.
- Glass dock and a 6-column app grid with smooth focus and hover motion.
- A banner behind the dock for the focused app, plus a "Popular on Netflix" trailer shelf.
- Genie-style open animation when launching apps.
- Control Center (hold **Back** on the home screen) with Power Off (sleep), Wi-Fi / Ethernet status and a working Do Not Disturb toggle.
- Dark and light themes that follow the system setting.

## Install (2 minutes)

**1. On the TV:** Settings → Device Preferences → About → click **Build** 7 times. Then go to Developer options and turn on **USB debugging** (and **Network debugging** if your TV has it). Note the TV's IP address from Settings → Network.

**2. On your computer** (same Wi-Fi as the TV), run:

```bash
curl -fsSL https://raw.githubusercontent.com/RusilKoirala/rusil-tv/main/install.sh | bash -s YOUR_TV_IP
```

Accept the "Allow debugging" popup on the TV. The script downloads the app, installs it, sets it as the home screen and turns on its features.

**3. On the TV:** Settings → Accessibility → **Home Power Off** → On (needed for the Power Off button).

### Or let your AI agent do it

Paste this into Claude Code, Cursor, Codex or any coding agent:

> Install the Rusil TV launcher on my Android TV at IP `YOUR_TV_IP`. Follow the README at https://github.com/RusilKoirala/rusil-tv: make sure `adb` is installed (install it if missing), then run its `install.sh` with my TV's IP. If the connection fails, tell me exactly what to turn on in the TV's Developer options.

## Build from source
Requires the Android SDK (build-tools 36, platform 34) and a JDK.

```bash
./build.sh
./install.sh YOUR_TV_IP   # uses your fresh out/Home.apk
```

App logos and icons belong to their owners and are used here only for a personal demo.
