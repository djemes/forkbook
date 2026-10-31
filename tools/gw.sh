#!/usr/bin/env bash
# Runs Gradle on the owner's PC with every generated folder outside OneDrive.
# Usage: tools/gw.sh <tasks>     (from Git Bash, at the repo root)
#
# Inside the Claude desktop app, %LOCALAPPDATA% is redirected to the app's LocalCache. Using that
# real path avoids two known failures: new folders failing through the redirect, and Kotlin
# hanging on its session file. Elsewhere it uses %LOCALAPPDATA% as it is.
set -euo pipefail

cd "$(dirname "$0")/.."

real_local='C:\Users\gabri\AppData\Local\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local'
if [ -d "$real_local" ]; then
  export LOCALAPPDATA="$real_local"
fi
build_root="$LOCALAPPDATA\\forkbook-build"

exec ./gradlew \
  --project-cache-dir "$build_root\\dot-gradle" \
  -Pkotlin.project.persistent.dir="$build_root\\dot-kotlin" \
  --console=plain "$@"
