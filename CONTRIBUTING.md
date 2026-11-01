# Building Forkbook

Forkbook is in development and the repository isn't open to contributions yet. These notes are for building it.

You need JDK 21 and the Android SDK (platform 37).

```
./gradlew assembleDebug testDebugUnitTest lintDebug detekt
```

The pure Kotlin modules need no Android SDK:

```
./gradlew -PjvmOnly :core:model:test :core:domain:test :core:importer:test :core:network:test
```

On the owner's PC, where the project sits in OneDrive, use `tools/gw.sh` instead of `./gradlew`.

Screenshot tests compare against `app/src/test/screenshots/`:

```
./gradlew verifyRoborazziDebug
```

The README's screenshots come from `tools/screenshots/capture.py`, run against an emulator with a debug build installed. It clears the app's data, so never point it at a phone.

## License

GPL-3.0 with an additional permission for ML Kit and Play services: see [LICENSE](LICENSE) and [LICENSE-ADDITIONAL-PERMISSION.md](LICENSE-ADDITIONAL-PERMISSION.md).

The bundled Manrope font is under the SIL Open Font License.
