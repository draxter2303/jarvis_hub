#!/bin/bash
# Compila Jarvis Hub senza Gradle, con gli strumenti Android di Ubuntu
# (apt install aapt apksigner zipalign dalvik-exchange libandroid-23-java).
set -euo pipefail
cd "$(dirname "$0")"
VERSION_CODE=1
VERSION_NAME=1.0
AJ=/usr/lib/android-sdk/platforms/android-23/android.jar
M=app/src/main
rm -rf build && mkdir -p build/classes build/gen

# manifest con pacchetto e versioni (in Gradle li mette app/build.gradle)
sed -e 's#<manifest xmlns:android="http://schemas.android.com/apk/res/android">#<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.draxter.jarvishub" android:versionCode="'$VERSION_CODE'" android:versionName="'$VERSION_NAME'">\n    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="28" />#' \
    $M/AndroidManifest.xml > build/AndroidManifest.xml

# 1) risorse → R.java e APK senza codice
aapt package -f -m -J build/gen -M build/AndroidManifest.xml -S $M/res -I "$AJ" -F build/app.unsigned.apk
# 2) Java (bytecode 8) → dex
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$AJ" -d build/classes \
    $(find build/gen $M/java -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output=build/classes.dex build/classes
( cd build && aapt add app.unsigned.apk classes.dex > /dev/null )
# 3) allineamento e firma con la chiave fissa (gli aggiornamenti si installano sopra)
zipalign -f -p 4 build/app.unsigned.apk build/app.aligned.apk
apksigner sign --ks app/jarvishub.jks --ks-pass pass:jarvishub --key-pass pass:jarvishub \
    --ks-key-alias jarvishub --out build/JarvisHub.apk build/app.aligned.apk
apksigner verify --verbose build/JarvisHub.apk | head -4
