#!/bin/sh
# Builds an UNSIGNED release APK with only the Android SDK tools your OS packages:
#   sudo apt-get install aapt apksigner zipalign dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless
# No Gradle, no Kotlin, no downloaded libraries.
set -eu
cd "$(dirname "$0")/.."
ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/gen" "$OUT/classes"

aapt package -f -m -J "$OUT/gen" -M app/src/main/AndroidManifest.xml -S app/src/main/res \
    -A app/src/main/assets -I "$ANDROID_JAR" -F "$OUT/unaligned.apk" \
    --min-sdk-version 28 --target-sdk-version 36 --version-code 3 --version-name 0.3.0

# No lambdas: dalvik-exchange does not desugar them.
javac -source 8 -target 8 -encoding UTF-8 -Xlint:deprecation -Xlint:-options \
    -bootclasspath "$ANDROID_JAR" -d "$OUT/classes" \
    $(find app/src/main/java "$OUT/gen" -name '*.java')
dalvik-exchange --dex --min-sdk-version=26 --output="$OUT/classes.dex" "$OUT/classes"

(cd "$OUT" && aapt add unaligned.apk classes.dex >/dev/null)
zipalign -f 4 "$OUT/unaligned.apk" "$OUT/spinup-unsigned.apk"
sha256sum "$OUT/spinup-unsigned.apk"
