# Rusil TV

A lightweight Android TV home screen with a tvOS-inspired look, written in plain Java. It builds without Gradle and runs smoothly on a 2 GB Google TV box.

## Features
- Custom "Rusil TV" startup animation with boot music. It also plays when the TV wakes on the home screen.
- Glass dock and a 6-column app grid with smooth focus and hover motion.
- A banner behind the dock for the focused app, plus a "Popular on Netflix" trailer shelf.
- Genie-style open animation when launching apps.
- Control Center (hold **Back**) with Power Off (sleep), Wi-Fi / Ethernet status and a working Do Not Disturb toggle.
- Dark and light themes that follow the system setting.

## Build
Requires the Android SDK (build-tools 36, platform 34) and a JDK.

```bash
./build.sh
adb install -r out/Home.apk
```

After installing, grant the features their permissions:

```bash
adb shell cmd notification allow_dnd com.rusil.home
adb shell pm grant com.rusil.home android.permission.ACCESS_FINE_LOCATION
```

Then turn on **Home Power Off** in Settings → Accessibility so Power Off can sleep the TV.

App logos and icons belong to their owners and are used here only for a personal demo.
