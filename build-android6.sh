#!/usr/bin/env bash
# Default to the shrunk ARM64 release without vendor push services.
set -euo pipefail
cd "$(dirname "$0")"
root=$PWD
if [[ -d "$root/.tools/jdk" ]]; then export JAVA_HOME="$root/.tools/jdk"; fi
if [[ -d "$root/.tools/sdk" ]]; then export ANDROID_HOME="$root/.tools/sdk"; fi
: "${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}"
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
export RUSTUP_TOOLCHAIN="${RUSTUP_TOOLCHAIN:-1.97.1}"
export CARGO_BUILD_JOBS=2 CMAKE_BUILD_PARALLEL_LEVEL=2
if [[ ! -f daemon/bin/jni/make-swig.sh ]]; then
    echo "Initialize the daemon submodule first (git submodule update --init --recursive)." >&2
    exit 1
fi
(cd daemon/bin/jni && PACKAGEDIR="$root/jami-android/libjamiclient/src/main/java" ./make-swig.sh)
cd jami-android
if [[ $# == 0 ]]; then set -- :app:assembleNoPushRelease; fi
exec ./gradlew --max-workers=2 -Pandroid6=true -Parchs=arm64-v8a \
    '-Dorg.gradle.jvmargs=-Xmx2304m -Dfile.encoding=UTF-8' "$@"
