# Forkcast sync ledger

Forkbook **copies** Forkcast's patterns; it never shares a library with it (`TECHNICAL_DECISIONS.md`, 2026-10-31). A copy costs one thing: a fix in one app has to reach the other. This file is how that stays cheap.

## Rules
- Add a row whenever code comes from Forkcast: what, Forkcast's path, the Forkcast commit, and what changed here.
- After porting a later fix, update the row's commit.
- Rows marked **Planned** aren't copied yet; the phase says when.

## Yearly check
In the yearly session (`MAINTENANCE.md`, written in Phase 8), for each row, from the Forkbook folder:

```
git -C ../forkcast log --oneline <commit>..main -- <Forkcast path>
```

These commands only read Forkcast. Port what matters, especially AI providers, the updater, backup crypto and food clients, which break because of the outside world. If the same fix has to be ported three times or more in a year, or a third app joins the family, reconsider a shared library.

## Copied
| What | Forkcast path | Commit | Changes here |
|---|---|---|---|
| Gradle conventions | `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts` | `27bf4dd` | Renamed; adds Roborazzi and `material3-adaptive` |
| Lint rules | `lint-checks/` | `27bf4dd` | Renamed |
| detekt config | `config/detekt/detekt.yml` | `27bf4dd` | `TooManyFunctions` skips `@Dao` |
| CI | `.github/workflows/ci.yml`, `secret-scan.yml` | `27bf4dd` | Screenshot check; no APK upload; `no-android-sdk` job |
| Licenses | `LICENSE`, `LICENSE-ADDITIONAL-PERMISSION.md` | `27bf4dd` | Renamed |
| Theme | `app/.../ui/theme/` (`Color`, `Type`, `Theme`, `Motion`) | `27bf4dd` | Tomato, wine, pine as secondary |
| Distribution flag | `app/.../Distribution.kt` | `27bf4dd` | `hasDonationLink` is missing (Phase 8) |
| Nutrient model | `core/model/.../NutrientKey.kt`, `Food.kt` | `27bf4dd` | Names identical (shared vocabulary) |
| Unit math | `core/domain/.../UnitConversions.kt` | `27bf4dd` | Extended |
| HTTP | `core/network/.../Http.kt`, `HttpsOnly.kt`, `NetworkWaiter.kt` | `27bf4dd` | Renamed |
| Food clients | `core/network/.../UsdaClient.kt`, `OffClient.kt`, `NutrientMaps.kt` | `27bf4dd` | Renamed |
| Secrets | `core/data/.../secrets/SecretStore.kt` | `27bf4dd` | Renamed |
| Settings pattern | `core/data/.../settings/` | `27bf4dd` | Forkbook's own fields |

VERIFY in Phase 2.5: Phases 0–2 didn't record exact paths, so check these rows against the files and correct them.

## Planned
| What | Forkcast path | Phase |
|---|---|---|
| Navigation transitions | `app/.../navigation/ForkcastNavHost.kt` (`backUnder`, `backAway`) | 2.5 |
| Common UI | `app/.../ui/common/` (`AdvancedSection`, `DeviceAuth`, `Discard`, `Entrance`, `Keyboard`, `LinkOpener`, `SavedKey`, `SecureWindow`, `ToggleRow`) | 2.5 |
| Settings scaffold | `app/.../ui/settings/SettingsScaffold.kt`, `AppearanceScreen.kt`, `AboutScreen.kt`, `LanguageScreen.kt` | 2.5 |
| Language | `app/.../AppLanguage.kt`, `res/xml/locales_config.xml` | 2.5 |
| Per-phone prefs | `core/data/.../DevicePrefs` | 2.5 |
| Agreement and legal screens | `app/.../ui/legal/`, `AgreementScreenTest`, `LegalDocsTest` | 2.5 |
| Onboarding | `app/.../ui/onboarding/` (welcome, extras cards) | 2.5 |
| Help | `app/.../ui/help/`, `HelpLinksTest` | 2.5 |
| Guard tests | `WritingRulesTest`, `ManifestPrivacyTest`, `BackupRulesTest`, `AppLanguageTest`, `KeyProtectionTest`, `NoSecretAnywhereTest` | 2.5, and with each feature |
| Clock format | `app/.../ui/format/ClockFormat.kt` | 3 |
| Notifications | `core/data/.../notify/`, `ui/settings/NotificationsScreen.kt` | 3 |
| Status card | `app/.../ui/photo/EstimateStage.kt` | 4 |
| Add sheet | `app/.../ui/today/LogSheet.kt` | 4 |
| AI layer | `core/network/.../ai/`, `core/data/.../ai/`, `ui/ai/`, `GuideLinks.kt`, `EstimatePolicy` | 5 |
| Backups | `core/data/.../backup/`, `core/domain/.../BackupPassword.kt`, `BackupRetention.kt`, `ui/backup/` | 7 |
| Updater (**with the token**, tag `v1.8.9`) | `core/data/.../update/`, `core/network/.../update/`, `app/.../update/`, `ui/settings/UpdatesScreen.kt` | 8 |
| Crash reports | `app/.../CrashReports.kt`, `ui/today/CrashReportCard.kt` | 8 |
| Ko-fi card | `app/.../ui/settings/SupportCard.kt`, `SupportCard` in `:core:domain` | 8 |
| Release workflow | `.github/workflows/release.yml` | 8 |
| Baseline profile | `baselineprofile/` | 8 |
| Screenshot and seed tools | `tools/screenshots/`, `tools/seed/` | 8 |
