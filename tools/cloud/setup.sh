#!/usr/bin/env bash
# One-time setup for Claude Code cloud sessions: paste this file into the cloud environment's
# "Setup script" box (planning/CLOUD_SESSIONS.md §1). It installs the Android SDK; no emulator,
# because the container has no KVM. It needs no secrets.
#
# It always exits 0. A failed SDK download must not stop the session from starting: the pure
# Kotlin modules still build and test with -PjvmOnly, and CI checks the rest.
#
# Checked 2026-10-31 on repository2-3.xml. Keep in step with app/build.gradle.kts (compileSdk 37).
# Not the newest build: 16111833's sdkmanager also downloads an Android CLI that collects usage data.
# This build still ships bin/android, a launcher that downloads that CLI the first time it runs
# (checked 2026-10-31 in the first cloud session). Nothing here needs it, so the script deletes it.
CMDLINE_TOOLS_BUILD=15859902
CMDLINE_TOOLS_SHA1=040d3996a65543d22ec4bf73e4c37aa37a8d4af4
SDK_PACKAGES=("platform-tools" "platforms;android-37.0" "build-tools;37.0.0")

ANDROID_HOME="$HOME/android-sdk"
export ANDROID_HOME
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"

warn() { echo "forkbook setup: $*" >&2; }

install_sdk() {
  if [ ! -x "$sdkmanager" ]; then
    mkdir -p "$ANDROID_HOME/cmdline-tools" || return 1
    local zip="/tmp/commandlinetools.zip"
    curl -fsSL -o "$zip" "https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS_BUILD}_latest.zip" || return 1
    echo "$CMDLINE_TOOLS_SHA1  $zip" | sha1sum -c --quiet - || return 1
    rm -rf "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
    unzip -q "$zip" -d "$ANDROID_HOME/cmdline-tools" || return 1
    mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest" || return 1
    rm -f "$zip"
  fi
  rm -f "$ANDROID_HOME/cmdline-tools/latest/bin/android"
  # `yes` stops with SIGPIPE once sdkmanager has its answers, so only sdkmanager's status counts.
  yes 2>/dev/null | "$sdkmanager" --licenses >/dev/null
  yes 2>/dev/null | "$sdkmanager" "${SDK_PACKAGES[@]}" >/dev/null
  [ -d "$ANDROID_HOME/platforms/android-37.0" ]
}

if ! java -version >/dev/null 2>&1; then
  warn "no java on PATH; Gradle needs JDK 17 or newer"
fi

if install_sdk; then
  echo "forkbook setup: Android SDK ready at $ANDROID_HOME"
  # sdk.dir must be in local.properties (git-ignored) in the checkout, wherever that is.
  gradlew="$(find "$PWD" "$HOME" -maxdepth 3 -name gradlew -print -quit 2>/dev/null)"
  if [ -n "$gradlew" ]; then
    echo "sdk.dir=$ANDROID_HOME" > "$(dirname "$gradlew")/local.properties"
  else
    warn "repo not found yet; run: echo sdk.dir=$ANDROID_HOME > local.properties"
  fi
else
  warn "Android SDK install failed. Use: ./gradlew -PjvmOnly :core:model:test :core:domain:test :core:importer:test :core:network:test"
  warn "If it was the network, add dl.google.com to the environment's allowed domains."
fi

# Maven Central answers cloud containers with HTTP 429 (rate limit; seen 2026-10-31). Gradle then
# stops instead of trying the next repository, and Robolectric can't fetch its android-all jars.
# Google's mirror of Central serves the same files, so cloud builds use it. CI and local builds
# don't run this script and still use Central.
gradle_init="${GRADLE_USER_HOME:-$HOME/.gradle}/init.d"
if mkdir -p "$gradle_init"; then
  cat > "$gradle_init/forkbook-central-mirror.init.gradle.kts" <<'EOF'
// Written by forkbook tools/cloud/setup.sh for cloud sessions only: Maven Central rate-limits
// them (HTTP 429), so Central requests go to Google's mirror of it instead.
val mirror = "https://maven-central.storage-download.googleapis.com/maven2/"
fun RepositoryHandler.useMirror() = all {
    if (this is MavenArtifactRepository && url.toString().startsWith("https://repo.maven.apache.org")) {
        setUrl(mirror)
    }
}
beforeSettings {
    pluginManagement.repositories.useMirror()
    dependencyResolutionManagement.repositories.useMirror()
}
// Robolectric downloads its android-all jars itself at test time, also from Central.
gradle.allprojects {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.dependency.repo.url", mirror)
    }
}
EOF
else
  warn "could not write the Gradle init script; Maven Central may answer HTTP 429"
fi

# Later shells find the SDK too.
if ! grep -q 'ANDROID_HOME=' "$HOME/.bashrc" 2>/dev/null; then
  echo "export ANDROID_HOME=\"$ANDROID_HOME\"" >> "$HOME/.bashrc"
fi
[ -n "${CLAUDE_ENV_FILE:-}" ] && echo "export ANDROID_HOME=\"$ANDROID_HOME\"" >> "$CLAUDE_ENV_FILE"

exit 0
