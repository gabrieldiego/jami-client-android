#!/usr/bin/env bash
# Install the signed release for the owner on an already adopted primary card.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# != 1 ]]; then echo "Usage: $0 adb-device-serial" >&2; exit 2; fi
device=$1
device_shell() { adb -s "$device" shell "$@" | tr -d '\r'; }
uuid=$(device_shell sm get-primary-storage-uuid)
if [[ ! $uuid =~ ^[a-fA-F0-9-]{36}$ ]] ||
   ! device_shell sm list-volumes private | grep -Eq "^private:[^ ]+ mounted $uuid$"; then
    echo "No mounted primary adopted card. Nothing installed." >&2
    exit 1
fi

apk=jami-android/app/build/outputs/apk/noPush/release/jami-android6.apk
if [[ -d .tools/jdk ]]; then export JAVA_HOME="$PWD/.tools/jdk"; fi
if [[ -d .tools/sdk ]]; then export ANDROID_HOME="$PWD/.tools/sdk"; fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"
"${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/37.0.0/apksigner" verify --min-sdk-version 23 "$apk"
size=$(stat -c %s "$apk")
# On Android 6 only the session API understands --force-uuid. Legacy ADB
# needs a temporary file because the shell uses a terminal for stdin.
remote="/data/local/tmp/jami-release-$$-$RANDOM.apk"
session=""
cleanup() {
    if [[ -n $session ]]; then device_shell pm install-abandon "$session" || true; fi
    device_shell rm -f "$remote"
}
trap cleanup EXIT
adb -s "$device" push "$apk" "$remote"
result=$(device_shell pm install-create --user 0 -r --force-uuid "$uuid" -S "$size")
echo "$result"
if [[ ! $result =~ ^Success:.*\[([0-9]+)\]$ ]]; then exit 1; fi
session=${BASH_REMATCH[1]}
result=$(device_shell pm install-write "$session" base.apk "$remote")
echo "$result"
[[ $result == "Success: streamed $size bytes" ]]
result=$(device_shell pm install-commit "$session")
echo "$result"
[[ $result == "Success" ]]
session=""
paths=$(device_shell dumpsys package cx.ring | grep -E '^[[:space:]]+(codePath|dataDir)=')
echo "$paths"
grep -Fq "codePath=/mnt/expand/$uuid/" <<<"$paths"
grep -Fq "dataDir=/mnt/expand/$uuid/" <<<"$paths"
