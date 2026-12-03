#!/bin/zsh
set -e
cd "${0:A:h}"
SDK=${ANDROID_HOME:-$HOME/Library/Android/sdk}; BT=$SDK/build-tools/36.0.0; JAR=$SDK/platforms/android-34/android.jar
rm -rf out; mkdir -p out/classes out/dex
$BT/aapt2 compile -o out/res.zip res/xml/device_admin.xml res/xml/power_svc.xml
$BT/aapt2 link -o out/base.apk -I $JAR --manifest AndroidManifest.xml -A assets out/res.zip
javac --release 8 -nowarn -cp $JAR -d out/classes src/com/rusil/home/*.java 2>&1 | grep -v "^warning" || true
$BT/d8 --release --min-api 24 --lib $JAR --output out/dex out/classes/com/rusil/home/*.class
cp out/base.apk out/unsigned.apk; (cd out/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f 4 out/unsigned.apk out/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias key -keyalg RSA -validity 10000 -dname "CN=Home" >/dev/null 2>&1
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --out out/Home.apk out/aligned.apk
ls -lh out/Home.apk
