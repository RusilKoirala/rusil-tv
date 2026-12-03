#!/usr/bin/env bash
# Rusil TV installer. Usage:  ./install.sh <TV_IP>
# or, without cloning:        curl -fsSL https://raw.githubusercontent.com/RusilKoirala/rusil-tv/main/install.sh | bash -s <TV_IP>
set -e
main() {
IP="$1"
APK_URL="https://github.com/RusilKoirala/rusil-tv/releases/latest/download/Home.apk"

if [ -z "$IP" ]; then
  echo "Usage: ./install.sh <TV_IP>   (find it on the TV: Settings > Network & Internet > your network)"; return 1
fi
if ! command -v adb >/dev/null; then
  echo "adb not found. Install it first:"
  echo "  macOS:   brew install android-platform-tools"
  echo "  Linux:   sudo apt install adb"
  echo "  Windows: winget install Google.PlatformTools"
  return 1
fi

echo "==> Connecting to $IP (accept the 'Allow USB debugging' prompt on the TV if it appears)"
adb connect "$IP:5555" >/dev/null
export ANDROID_SERIAL="$IP:5555"
for i in 1 2 3 4 5 6 7 8 9 10; do adb get-state >/dev/null 2>&1 && break; sleep 2; done
adb get-state >/dev/null || { echo "Could not connect. Turn on Developer options > USB debugging (and Network debugging) on the TV, then retry."; return 1; }

APK="Home.apk"
if [ -f out/Home.apk ]; then APK=out/Home.apk; else
  echo "==> Downloading the latest Rusil TV build"
  APK="$(mktemp -d)/Home.apk"; curl -fsSL "$APK_URL" -o "$APK"
fi

echo "==> Installing"
adb install -r "$APK"

echo "==> Turning on features"
adb shell cmd notification allow_dnd com.rusil.home || true
adb shell pm grant com.rusil.home android.permission.ACCESS_FINE_LOCATION || true
adb shell cmd package set-home-activity com.rusil.home/.Home >/dev/null 2>&1 || true
adb shell am start -n com.rusil.home/.Home >/dev/null

echo
echo "Done! Rusil TV is now your home screen."
echo "Last step (on the TV): Settings > Accessibility > 'Home Power Off' > On, so Power Off can sleep the TV."
echo "Tip: hold Back on the home screen to open Control Center."
}
# </dev/null: stops adb from eating the rest of this script when run via curl | bash
main "$@" </dev/null
