# Local development

Notes for the owner's Windows PC.

## Build
Use `tools/gw.sh` from Git Bash instead of `./gradlew`. It keeps every generated folder outside OneDrive and handles the Claude desktop app's redirected `%LOCALAPPDATA%`. Build output goes to `forkbook-build` in the app's LocalCache.

```
JAVA_HOME="/c/Program Files/Java/jdk-21.0.12" tools/gw.sh assembleDebug testDebugUnitTest lintDebug detekt verifyRoborazziDebug
```

## Emulators
| AVD | Port | Screen | Size |
|---|---|---|---|
| `forkbook_s25` | 5554 | 1080×2340 at 420 dpi | 411×891 dp |
| `forkbook_tablet` | 5556 | 2560×1600 at 320 dpi | 1280×800 dp, 800×1280 dp rotated |
| `forkbook_api29` | 5558 | Pixel 6, Android 10 (Google APIs) | For what older phones do differently, such as reading PDFs by text recognition only |

Both use the Android 37 Play Store image. Start them headless, because the window hangs from the Claude app:

```
"$ANDROID_HOME/emulator/emulator.exe" -avd forkbook_s25 -no-boot-anim -no-snapshot -no-window -port 5554 -gpu swiftshader_indirect
```

- Always pass `adb -s emulator-5554` and set `ANDROID_SERIAL` before `installDebug`. The phone can stay paired over wireless debugging, and Gradle installs on every connected device. The phone only ever gets Forkbook from a signed release.
- `adb -s emulator-5556 shell cmd window user-rotation lock 1` is tablet portrait; `lock 0` is landscape.
- `adb -s <serial> shell cmd uimode night yes` switches to dark theme.

## Signing
`keys/forkbook-release.jks` and `keys/forkbook-release-credentials.txt` are git-ignored and never go to GitHub. The master copy belongs in Vaultwarden, because OneDrive also syncs deletions.

Certificate fingerprints (not secret), alias `forkbook`, RSA 4096, created 2026-10-31, valid until 2054-03-18:
- SHA-1: `BE:F1:FF:C1:CE:31:48:02:05:F2:35:56:E0:AC:B0:C7:B9:9E:D3:DE`
- SHA-256: `9E:AA:F7:8F:68:29:3A:A5:B5:73:1E:C8:E4:04:0E:E5:1B:C6:69:51:55:4D:4F:C1:CF:57:47:79:BB:6C:99:04`
