#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
sdk=${ANDROID_HOME:-"$HOME/Library/Android/sdk"}
bt="$sdk/build-tools/${BUILD_TOOLS:-36.1.0}"
android="$sdk/platforms/android-36.1/android.jar"
variant=${1:-app}
case "$variant" in app|verify|fixture|labapp) ;; *) exit 2;; esac
mkdir -p build
# Only the application can be signed with the private distribution key.
if [ -n "${KEYSTORE:-}" ]; then
    [ "$variant" = app ] || { echo 'Test packages require debug signing.' >&2; exit 1; }
    : "${KEYSTORE_PASS:?Supply the release key password in KEYSTORE_PASS}"
else
    export KEYSTORE_PASS=android
    KEYSTORE="$PWD/build/debug.p12"
    if [ ! -f "$KEYSTORE" ]; then
        keytool -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias debug -keyalg RSA \
          -keysize 2048 -validity 3650 -dname "CN=Android Debug" -storepass:env KEYSTORE_PASS </dev/null
    fi
fi
d="$(mktemp -d "$PWD/build/$variant.XXXXXXXX")"
trap 'rm -rf "$d"' EXIT
mkdir -p "$d"/{classes,dex}
src="$variant"
common="shared"
if [ "$variant" = labapp ]; then
    cp -R app "$d/labapp"
    cp -R shared "$d/shared"
    common="$d/shared"
    src="$d/labapp"
    for f in "$common/Book.java" "$src/AndroidManifest.xml"; do
        sed 's/com\.barnabas\.absorb/io.github.etiennebbeaulac.indexkey.fixture/g' "$f" > "$f.new"
        mv "$f.new" "$f"
    done
fi
if [ "$variant" = verify ]; then
    mkdir -p "$d/target"
    javac --release 17 -cp "$android" -d "$d/target" shared/*.java app/*.java
    javac --release 17 -cp "$android:$d/target" -d "$d/classes" verify/*.java
else
    javac --release 17 -cp "$android" -d "$d/classes" "$common"/*.java "$src"/*.java
fi
jar cf "$d/src.jar" -C "$d/classes" .
"$bt/d8" --min-api 34 --lib "$android" --output "$d/dex" "$d/src.jar"
link=(link -I "$android" --manifest "$src/AndroidManifest.xml" -o "$d/pkg.apk")
if [ -d "$src/res" ]; then
    "$bt/aapt2" compile --dir "$src/res" -o "$d/res.zip"
    link+=("$d/res.zip")
fi
"$bt/aapt2" "${link[@]}"
(cd "$d/dex" && zip -q -X -0 ../pkg.apk classes.dex)
"$bt/zipalign" -f -p 4 "$d/pkg.apk" "$d/aligned.apk"
"$bt/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KEYSTORE_PASS --out "build/$variant.apk" "$d/aligned.apk"
"$bt/apksigner" verify "build/$variant.apk"
