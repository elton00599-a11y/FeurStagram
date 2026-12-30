#!/usr/bin/env bash
# Put this repository's extension (PIN lock, decoy forum, renamed UI) into an
# already patched APK, replacing the extension classes compiled into it.
#
# Usage: swap_extension.sh <apk> <build-tools-dir> <android.jar> <work-dir> [<old-package> <new-package>]
# With the last two, the package name is also replaced in the app's string constants.
# The APK is updated in place; it must be aligned and signed afterwards.
set -euo pipefail

APK=$(realpath "$1"); BT=$2; JAR=$3; WORK=$4
ROOT=$(cd "$(dirname "$0")/../.." && pwd)
SRC="$ROOT/extensions/extension/src/main/java"
JARS="$WORK/jars"

mkdir -p "$JARS"
fetch() { [ -f "$JARS/$(basename "$1")" ] || curl -sSfL -o "$JARS/$(basename "$1")" "$1"; }
fetch https://dl.google.com/dl/android/maven2/com/android/tools/smali/smali-dexlib2/3.0.10/smali-dexlib2-3.0.10.jar
fetch https://repo.maven.apache.org/maven2/com/google/guava/guava/31.1-android/guava-31.1-android.jar
fetch https://repo.maven.apache.org/maven2/com/google/guava/failureaccess/1.0.1/failureaccess-1.0.1.jar

# Compile the extension to dex, for the APK's own minimum Android version.
MIN=$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" \
    | grep -o 'minSdkVersion(0x0101020c)=[0-9]*' | head -1 | grep -o '[0-9]*$' || true)
MIN=${MIN:-28}
rm -rf "$WORK/classes" "$WORK/extdex" "$WORK/dex"
mkdir -p "$WORK/classes" "$WORK/extdex" "$WORK/dex"
javac -nowarn -source 11 -target 11 -cp "$JAR" -d "$WORK/classes" $(find "$SRC" -name '*.java')
"$BT/d8" --release --min-api "$MIN" --lib "$JAR" --output "$WORK/extdex" $(find "$WORK/classes" -name '*.class')

# Swap the classes, then write the changed and added dex files back.
(cd "$WORK/dex" && unzip -q "$APK" 'classes*.dex')
BEFORE=$(ls "$WORK/dex" | sort)
for f in $BEFORE; do md5sum "$WORK/dex/$f"; done > "$WORK/before.md5"
java -Xmx6g -cp "$JARS/*" "$ROOT/.github/extension/SwapExtension.java" \
    "$WORK/dex" "$WORK/extdex/classes.dex" com.feurstagram.extension "${@:5:2}"
CHANGED=()
for f in $(ls "$WORK/dex"); do
    if ! grep -q "$(md5sum "$WORK/dex/$f" | cut -d' ' -f1)" "$WORK/before.md5"; then CHANGED+=("$f"); fi
done
(cd "$WORK/dex" && zip -q "$APK" "${CHANGED[@]}")
echo "updated ${CHANGED[*]} in $(basename "$APK")"
