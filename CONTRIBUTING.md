# Contributing

Thanks for wanting to help. Forkbook is maintained by one person, so the most useful contributions are small and focused.

- **Bug reports are very welcome.** See [SUPPORT.md](SUPPORT.md) for what to include.
- **Feature ideas** are welcome as issues. Forkbook stays deliberately simple, so many ideas won't be built; please don't take it personally.
- **Pull requests** are accepted at the maintainer's discretion. Open an issue first to ask whether a change is wanted, so you don't spend time on something that can't be merged.
- **Translations:** see [LOCALIZATION.md](LOCALIZATION.md). A new language is a files-only change.
- **Security problems:** report them privately, as [SECURITY.md](SECURITY.md) explains, not in an issue.

## Ground rules for code

Forkbook's promises shape what can be merged:
- No analytics, tracking, ads, accounts or servers. The only network calls go to services the user turned on or asked for (food databases, recipe sites they import from, video sites, their own AI provider, GitHub for updates).
- Nutrition is always calculated from food databases, never by AI. AI is optional, runs only when the user asks, and its output is labeled.
- Everything works offline; network features degrade gracefully.
- No medical claims, and no food or recipe is called good or bad.
- Every user-facing text is a string resource, in English and Portuguese (Brazil).
- Database changes come with a Room migration and a migration test.

## Building

You need JDK 21 and the Android SDK (platform 37; Android Studio works).

```
./gradlew assembleDebug                                    # debug APK
./gradlew assembleDebug testDebugUnitTest lintDebug detekt # what CI runs
./gradlew verifyRoborazziDebug                             # screenshot tests, against app/src/test/screenshots/
```

The pure Kotlin modules need no Android SDK:

```
./gradlew -PjvmOnly :core:model:test :core:domain:test :core:importer:test :core:network:test
```

The code is Kotlin with Jetpack Compose, in the modules `:app`, `:core:model`, `:core:domain`, `:core:importer`, `:core:network` and `:core:data`. Parsing, unit math, scaling and nutrition math live in the pure Kotlin modules with unit tests. The importer's test pages are made-up text in real sites' markup (`tools/importer-fixtures/`).

The README's screenshots come from `tools/screenshots/capture.py`, run against an emulator with a debug build installed. It clears the app's data, so never point it at a phone.

## License

Forkbook is licensed under the [GNU GPL, version 3](LICENSE) with an [additional permission](LICENSE-ADDITIONAL-PERMISSION.md) for ML Kit and Play services. By sending a contribution, you agree that it's licensed the same way. The bundled Manrope font is under the SIL Open Font License.
