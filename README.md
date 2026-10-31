# Forkbook

A personal recipe and cooking companion for Android: a recipe library, import from websites, social posts and PDF cookbooks, a kitchen-ready cooking mode, nutrition from real food databases, and AI help that works within a meal's calorie and protein target.

Forkbook is in early development. It's a separate app from [Forkcast](https://github.com/djemes/forkcast), in the same family.

## Build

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

Project rules are in [CLAUDE.md](CLAUDE.md); plans are in [planning/](planning/).

## License

GPL-3.0 with an additional permission for ML Kit and Play services: see [LICENSE](LICENSE) and [LICENSE-ADDITIONAL-PERMISSION.md](LICENSE-ADDITIONAL-PERMISSION.md).

The bundled Manrope font is under the SIL Open Font License.
