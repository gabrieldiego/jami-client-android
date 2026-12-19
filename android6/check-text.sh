#!/usr/bin/env bash
# Run an offline smoke test under the device's normal ADB shell account.
# No APK install, no credentials, no calls to the daemon.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ $# != 1 ]]; then echo "Usage: $0 adb-device-serial" >&2; exit 2; fi
device=$1
if [[ -d .tools/jdk ]]; then export JAVA_HOME="$PWD/.tools/jdk"; fi
if [[ -d .tools/sdk ]]; then export ANDROID_HOME="$PWD/.tools/sdk"; fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$PATH"
tmp=$(mktemp -d)
remote="/data/local/tmp/jami-text-$$-$RANDOM.jar"
cleanup() {
    if [[ -f "$tmp/pushed" ]]; then adb -s "$device" shell "rm '$remote'" || true; fi
    rm -r -- "$tmp"
}
trap cleanup EXIT
adb -s "$device" get-state
# Use the classpath resolved by this checkout. Keep this test task out of
# the main project configuration and omit unneeded application dependencies.
cat > "$tmp/client.gradle" <<'GRADLE'
allprojects {
    if (path == ':libjamiclient') {
        tasks.register('textCheckClasspath', Copy) {
            dependsOn 'jar'
            from tasks.named('jar')
            from configurations.runtimeClasspath
            include 'libjamiclient*.jar', 'kotlin-stdlib-*.jar', 'gson-*.jar', 'ormlite-core-*.jar',
                    'rxjava-*.jar', 'reactive-streams-*.jar', 'dagger-*.jar', 'javax.inject-*.jar', 'jakarta.inject-api-*.jar'
            into providers.gradleProperty('textCheckDir').get()
        }
    }
}
GRADLE
./build-android6.sh -I "$tmp/client.gradle" -PtextCheckDir="$tmp/jars" :libjamiclient:textCheckClasspath
javac -encoding UTF-8 -cp "$tmp/jars/*" -d "$tmp" android6/TextCheck.java
"$ANDROID_HOME/build-tools/37.0.0/d8" --min-api 23 \
    --lib "$ANDROID_HOME/platforms/android-37.0/android.jar" \
    --output "$tmp/check.jar" "$tmp/TextCheck.class" "$tmp"/jars/*.jar
touch "$tmp/pushed"
adb -s "$device" push "$tmp/check.jar" "$remote"
# Old devices may not propagate remote exit codes. Require the success line.
adb -s "$device" shell "dalvikvm -cp '$remote' TextCheck" | tee "$tmp/result"
grep -q '^PASS: outgoing' "$tmp/result"
grep -q '^PASS: manual downloads' "$tmp/result"
