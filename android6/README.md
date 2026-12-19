# Jami on Android 6

This branch targets the Verizon QTASUN2 (Android 6.0.1, API 23, arm64-v8a).
The opt-in build keeps the upstream target and compile SDK at 37. It uses
the existing cx.ring package name. A debug build uses the local signing
key, so keep an account backup before switching to another signing key.

## Build on Debian 13

Install host tools once.

```sh
sudo apt install build-essential git curl wget unzip zip ca-certificates openjdk-21-jdk-headless \
    cmake ninja-build meson swig yasm m4 autoconf automake autotools-dev autopoint \
    libtool libtool-bin pkg-config gettext rustup nodejs npm patch python3 adb
rustup toolchain install 1.97.1 --profile minimal --target aarch64-linux-android
```

Use the Android SDK command-line tools to install the pinned packages.
Set ANDROID_HOME and JAVA_HOME in your shell or place the SDK and JDK in
`.tools/sdk` and `.tools/jdk` at the repository root. The build script
prefers those local directories. From the root of the Android client checkout run

```sh
git submodule update --init --recursive
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'platforms;android-37.0' \
    'build-tools;37.0.0' 'ndk;30.0.16248370' 'cmake;4.1.2' 'platform-tools'
./build-android6.sh
```

The helper generates SWIG bindings and asks the Gradle wrapper for
`:app:assembleNoPushDebug`. Look under `jami-android/app/build/outputs/apk/noPush/debug/`.
A cold native build can take hours on two cores. For faster checks, run
`./build-android6.sh :app:processNoPushDebugMainManifest :app:compileNoPushDebugKotlin`.
These checks alone do not produce a usable APK. Run one build at a time per
checkout. The daemon caches native dependencies by ABI, shared across build
types. Use a separate checkout for builds targeting a newer Android baseline.

## Disabled features and compatibility inventory

| Feature | What changes for this build | Follow-up or restoration check |
|---|---|---|
| Push providers | The helper selects upstream noPush. No Firebase, Huawei or UnifiedPush delivery. | Check locked-screen delivery and battery use with Jami's background service. Test a provider build before enabling it. |
| Picture-in-picture | Calls stay in the normal UI on API 23. Phone PiP requires 26, TV PiP requires 24. | Check minimizing and returning to a call. Preserve the feature checks on newer systems. |
| Message and thread transitions | Skip optional transitions below 26 and draw the final layout directly. | Test opening a thread and returning to the same scroll position. A future fallback can read the system animation scale. |
| Attachments | On API 23, file and audio bubbles keep their default rounded corners when grouped. AndroidX reads photo orientation from streams. | Check grouped attachments, padding and rotated photos. |
| Periodic refresh | API 23 keeps the 12-hour refresh interval. The system chooses the scheduling window because the one-hour flex setting requires API 24. | Check background refresh and reconnection after sleep. |
| Notification channels | Below 26 Android has no per-channel controls. Regular notifications and foreground services still use AndroidX. | Check incoming calls, messages and the persistent-service notification on device. |
| Network callbacks | Below 26 use the existing connectivity broadcast instead of the handler-based callback. | Test Wi-Fi loss, reconnection and active-call handover. Address-only changes may go unnoticed. |
| Native audio | Use Oboe over OpenSL ES for this APK. The original daemon stays pinned. | Test microphone, speaker, mute, ringtone routing and reconnection. Keep the normal AAudio build for modern devices. |
| Emoji and camera | Both remain enabled. Select Emoji2 1.6.0 and CameraX 1.6.2 for API 23. | Exercise emoji input, QR scanning, preview and video before updating pins. Check merged minimum SDK. |
| Location durations | API 23 uses elapsed clock time instead of ICU unit labels. | Check the duration picker and countdown. |
| File, date, locale and biometric APIs | Backport Java time and NIO via desugaring, use AndroidX locale lookup and clear legacy preferences on key removal. | Check file sharing, backup and restore on a throwaway account. Check biometric behavior only on supported hardware. |

## Rebasing

The base is `origin/master` in the Android client. With a clean worktree,
create a backup branch and rebase the focused commits, then update the
pinned daemon and rebuild.

```sh
git switch android-6
git branch "backup/android6-$(date +%Y%m%d-%H%M%S)"
git fetch origin master
git rebase origin/master
git submodule update --init --recursive
./build-android6.sh
```

Review the version catalog, the daemon's AAudio call sites and the Android
API guards after each rebase. The separate CMake project adapts only the
build-directory copy of the native audio source. A changed optional symbol
lookup should cause configuration to fail for review. No patch needs to
be applied to the daemon worktree.

## Standalone audio smoke test

From the repository root, with ANDROID_HOME pointing to the SDK, build
the adapter without compiling Jami. Run the pieces below on an authorized
test device. The executable plays 600 ms of silence and reports the number
of output callbacks. It never opens the microphone.

```sh
cm="$ANDROID_HOME/cmake/4.1.2/bin/cmake"
"$cm" -S android6 -B .tools/audio -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$ANDROID_HOME/ndk/30.0.16248370/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-23 \
    -DJAMI_AUDIO_CHECK=ON -DCMAKE_BUILD_TYPE=Debug
"$cm" --build .tools/audio -j2
adb devices -l
adb push .tools/audio/audio-check /data/local/tmp/jami-audio-check
adb shell 'chmod 700 /data/local/tmp/jami-audio-check && /data/local/tmp/jami-audio-check'
adb shell 'rm /data/local/tmp/jami-audio-check'
```

Expected result is a successful start and a positive callback count.
This checks only the playback transport. It cannot validate Jami's full
audio pipeline, call signaling or contact synchronization.

### Native interface discovery

Android 6 lacks libc getifaddrs. The opt-in build supplies a private
IPv4-only implementation for dependency builds. OpenDHT uses it to choose
a multicast interface. DHTnet and pupnp use it to match addresses to
interfaces. IPv6 interface discovery through this fallback is unavailable.
Revisit it for IPv6-only networks. Check reconnection and local discovery
again after changes to the daemon's contrib makefile.

## Offline texting check

With an authorized tablet connected, run `adb devices -l` and pass its
serial to `./android6/check-text.sh SERIAL`. The script builds libjamiclient,
packages the test with its Java dependencies and runs it with dalvikvm on
the tablet. It removes its temporary file afterward. The test uses synthetic
data only and checks text and emoji preservation, direction, message ID,
timestamp and reply metadata. It does not check glyph rendering or delivery.

For end-to-end verification after installing the APK, link a test account,
check delivery and replies in both directions with a consenting contact,
then repeat after Wi-Fi reconnection and with the screen off. Verify the
notification opens the correct conversation. Defer camera and call
permissions until testing those features.
