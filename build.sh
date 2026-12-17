#!/usr/bin/env bash
set -euo pipefail

# Locate Android build tools automatically (works on local SDK or GitHub Actions)
BUILD_TOOLS_DIR=""
if [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME/build-tools" ]; then
    BUILD_TOOLS_DIR=$(ls -1d "$ANDROID_HOME"/build-tools/* 2>/dev/null | sort -V | tail -n 1 || true)
fi

find_tool() {
    local name="$1"
    if command -v "$name" >/dev/null 2>&1; then
        command -v "$name"
    elif [ -n "$BUILD_TOOLS_DIR" ] && [ -x "$BUILD_TOOLS_DIR/$name" ]; then
        echo "$BUILD_TOOLS_DIR/$name"
    else
        return 1
    fi
}

if [ -n "${ANDROID_JAR:-}" ] && [ -f "$ANDROID_JAR" ]; then
    AJ="$ANDROID_JAR"
elif [ -f "/usr/lib/android-sdk/platforms/android-23/android.jar" ]; then
    AJ="/usr/lib/android-sdk/platforms/android-23/android.jar"
elif [ -n "${ANDROID_HOME:-}" ] && [ -d "$ANDROID_HOME/platforms" ]; then
    AJ=$(ls -1 "$ANDROID_HOME"/platforms/android-*/android.jar 2>/dev/null | sort -V | tail -n 1 || true)
else
    echo "Error: Could not locate android.jar. Set ANDROID_JAR or ANDROID_HOME." >&2
    exit 1
fi

AAPT=$(find_tool aapt)
ZIPALIGN=$(find_tool zipalign)
APKSIGNER=$(find_tool apksigner)
OUT="build/aospqs-v1.2.apk"

echo "Using android.jar: $AJ"
rm -rf build
mkdir -p build/stubs build/classes

javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -d build/stubs $(find stubs -name '*.java' | sort)
javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -cp build/stubs -d build/classes $(find src -name '*.java' | sort)

if D8=$(find_tool d8 2>/dev/null); then
    "$D8" --min-api 28 --lib "$AJ" --output build $(find build/classes -name '*.class')
elif DX=$(find_tool dalvik-exchange 2>/dev/null); then
    "$DX" --dex --output=build/classes.dex build/classes
elif DX=$(find_tool dx 2>/dev/null); then
    "$DX" --dex --output=build/classes.dex build/classes
else
    echo "Error: Need d8, dalvik-exchange, or dx to build classes.dex." >&2
    exit 1
fi

"$AAPT" package -f -M AndroidManifest.xml -A assets -I "$AJ" -0 arsc -F build/u.apk
(cd build && zip -qj u.apk classes.dex)
"$ZIPALIGN" -f -p 4 build/u.apk build/a.apk

if [ ! -f debug.ks ]; then
    keytool -genkeypair -keystore debug.ks -storepass android -keypass android \
        -alias d -keyalg RSA -validity 10000 -dname CN=debug 2>/dev/null
fi

"$APKSIGNER" sign --ks debug.ks --ks-pass pass:android --out "$OUT" build/a.apk
"$APKSIGNER" verify "$OUT"
echo "Built: $OUT"
