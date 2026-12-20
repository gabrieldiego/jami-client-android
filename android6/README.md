# Jami on Android 6

This branch targets the Verizon QTASUN2 (Android 6.0.1, API 23, arm64-v8a).
The opt-in build keeps the upstream target and compile SDK at 37. It uses
the existing cx.ring package name. Local builds have a different signing
key from upstream. Keep an account backup before switching signing keys.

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
./android6/sign-release.sh
```

The helper generates SWIG bindings and asks the Gradle wrapper for
`:app:assembleNoPushRelease`. The release uses R8, resource shrinking and
size-optimized native code. The signing script verifies the signed APK
at `jami-android/app/build/outputs/apk/noPush/release/jami-android6.apk`.
On first use it creates a private keystore and password file under
`${XDG_DATA_HOME:-$HOME/.local/share}/jami-android6/`. Keep both files
private and backed up together to sign future updates with the same key.

To include more UI languages, run
`./build-android6.sh :app:assembleNoPushRelease -Pandroid6Locales=en,fr`
and sign again. For a debuggable APK, explicitly select
`./build-android6.sh :app:assembleNoPushDebug` and use a separate test device.
A cold native build can take hours on two cores. For faster checks, run
`./build-android6.sh :app:processNoPushDebugMainManifest :app:compileNoPushDebugKotlin`.
These checks alone do not produce a usable APK. Run one build at a time per
checkout. The daemon caches native dependencies by ABI, shared across build
types. Use a separate checkout for builds targeting a newer Android baseline.

## Installing on the adopted card

With the tablet connected, run `adb devices -l`, then
`./android6/install-adopted.sh SERIAL`. The helper verifies the signed
release, selects the mounted primary adopted volume and installs for the
owner (user 0). The installer needs room for a temporary APK on internal
storage. The script removes it and checks that the installed code and data
paths are on the card. It never formats media or changes global defaults.

Keep the card inserted. Test incoming messages after reboot because the
card may mount after startup. The daemon uses the app's private directory
for account data. Its built-in ringtone fallback still refers to the
original internal path, so check ringtone playback on the adopted volume.

## QTASUN2 test results

Release 509 (20261218-01) built from the Android client at `28cee5b` on
December 19, 2026. The signed ARM64 APK was 37 MiB. After the first launch,
the installed code and private data used about 69.5 MiB together on the
adopted card. That measurement excludes account history and attachments.

- Android 6.0.1 loaded the native library and launched the account wizard.
  The daemon started and Android scheduled its 12-hour refresh job.
- Device checks passed for offline message and reply data, manual downloads,
  IPv4 interface discovery, silent playback and the service counter.
- With no account linked, startup logged an empty configuration warning
  and the SIP event loop logged interrupted system calls. The daemon kept
  running. Recheck after linking and restarting before relying on calls.
- Real message delivery, post-reboot startup, camera and calls remain untested.

## Tablet controller

The original design lives on `tablet-interface`. The portable
`agent-controller` branch adds the live client and Linux bridge on top of
it. Use `android-6-agents` for the QTASUN2. It combines those changes with
the Android 6 backport. Keep new portable commits on `agent-controller`.

The **Agents** tab uses the paired host. See the [bridge guide](../bridge/README.md)
for device linking, authorization, revocation and ongoing tests. Run
`bridge/tests/tablet.sh SERIAL` after an in-place update. It restarts the
app and checks both the UI and the connection with a temporary test APK.

### Controller verification on the QTASUN2

The signed release installed over the preview on December 19, 2026.
Both the private data and the APK stayed on the adopted card. The existing
Jami account linked to the bridge as a second endpoint. The live check
loaded 17 message types, opened Agents, chose the default project, sent
a synthetic prompt, received the expected Codex reply, and returned to
the inbox. Both the 320 dp and 640 dp measurements passed on this tablet.
The activity ran behind the keyguard. Physical touch, live approvals,
legacy-client notifications and newer Android releases remain untested.

## Disabled features and compatibility inventory

| Feature | What changes for this build | Follow-up or restoration check |
|---|---|---|
| Agent controls | Text prompts, session history, interruption and scoped one-time reviews use a linked Jami device. Session icons are bundled. | Custom icon sync, background notifications, media and additional permission prompts remain deferred. Use the host for requests without full review details. |
| Interface languages | Only English UI resources are included by default. Text and emoji content remain multilingual. | Override `android6Locales` when building for another locale. |
| Attachment downloads | On API 23, new accounts default to manual downloads, including files with an unknown size. | Confirm a tap still downloads a file and that no file transfers start before the tap. The per-account size slider remains available. |
| Push providers | The helper selects upstream noPush. No Firebase, Huawei or UnifiedPush delivery. | Check locked-screen delivery and battery use with Jami's background service. Test a provider build before enabling it. |
| Picture-in-picture | Calls stay in the normal UI on API 23. Phone PiP requires 26, TV PiP requires 24. | Check minimizing and returning to a call. Preserve the feature checks on newer systems. |
| Message and thread transitions | Skip optional transitions below 26 and draw the final layout directly. | Test opening a thread and returning to the same scroll position. A future fallback can read the system animation scale. |
| Return-to-call icon | API 23 rotates a solid arc because Android 6 cannot load a gradient stroke in a vector drawable. API 24 and above keep the sweep gradient. | Open a conversation with and without an active call. Check that the icon animates during a call. |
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
timestamp, reply metadata and the manual download rule for attachments.
It does not check glyph rendering or delivery.

For end-to-end verification after installing the APK, link a test account,
check delivery and replies in both directions with a consenting contact,
then repeat after Wi-Fi reconnection and with the screen off. Verify the
notification opens the correct conversation. Defer camera and call
permissions until testing those features.
