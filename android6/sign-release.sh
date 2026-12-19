#!/usr/bin/env bash
# Sign only the locally built ARM64 release. Keep the update key outside Git.
set -euo pipefail
umask 077
cd "$(dirname "$0")/.."
if [[ -d .tools/jdk ]]; then export JAVA_HOME="$PWD/.tools/jdk"; fi
if [[ -d .tools/sdk ]]; then export ANDROID_HOME="$PWD/.tools/sdk"; fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"
signer="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/37.0.0/apksigner"
dir=jami-android/app/build/outputs/apk/noPush/release
apk="$dir/app-noPush-release-unsigned.apk"
out="$dir/jami-android6.apk"
if [[ ! -f "$apk" ]]; then
    echo "Missing $apk. Run ./build-android6.sh first." >&2
    exit 1
fi

keys="${XDG_DATA_HOME:-$HOME/.local/share}/jami-android6"
store="$keys/signing.p12"
pass="$keys/signing.pass"
if [[ ! -e "$store" && ! -e "$pass" ]]; then
    mkdir -p "$keys"
    (set -C; head -c 32 /dev/urandom | base64 > "$pass")
    keytool -genkeypair -keystore "$store" -storetype PKCS12 -storepass:file "$pass" \
        -alias jami-local -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Local Jami Android 6"
fi
"$signer" sign --ks "$store" --ks-pass "file:$pass" --ks-key-alias jami-local \
    --min-sdk-version 23 --v4-signing-enabled false --out "$out" "$apk"
"$signer" verify --min-sdk-version 23 --verbose "$out"
du -h "$out"
