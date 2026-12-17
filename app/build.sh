#!/bin/sh
# Builds SelectBrightness.apk without Gradle.
# Needs: Android platform android.jar (API 23+), aapt, javac (JDK 8+), dx or d8, zipalign, apksigner.
# Debian/Ubuntu: apt install aapt apksigner android-sdk-platform-23 dalvik-exchange zipalign default-jdk
#   ANDROID_JAR=/usr/lib/android-sdk/platforms/android-23/android.jar KEYSTORE=my.jks ./build.sh
set -e
cd "$(dirname "$0")"
SDK=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
KS=${KEYSTORE:?set KEYSTORE to your signing keystore (keytool -genkeypair ...)}
rm -rf build && mkdir -p build/gen build/obj
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$SDK" -F build/res.apk
javac -source 8 -target 8 -nowarn -bootclasspath "$SDK" -d build/obj build/gen/io/github/selectbrightness/R.java src/io/github/selectbrightness/*.java
dalvik-exchange --dex --output=build/classes.dex build/obj   # or: d8 --output build build/obj/**/*.class
cp build/res.apk build/unsigned.apk && (cd build && aapt add unsigned.apk classes.dex)
zipalign -f 4 build/unsigned.apk build/aligned.apk
apksigner sign --ks "$KS" --out build/SelectBrightness.apk build/aligned.apk
echo "built build/SelectBrightness.apk"
