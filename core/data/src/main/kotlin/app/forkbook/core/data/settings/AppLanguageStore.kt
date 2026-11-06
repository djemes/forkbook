package app.forkbook.core.data.settings

/**
 * Settings › Language, which lives in Android's per-app language (Android 13+) or the app's own preference (10–12),
 * not in [AppSettings]. The app module provides it; backups carry it and a Replace applies it (Phase 8.12).
 */
interface AppLanguageStore {
    /** The chosen language tag ("pt-BR"), or null to follow the device. */
    fun current(): String?

    /** Sets it; null follows the device. Before Android 13 the screen showing then has to be recreated. */
    fun set(tag: String?)
}
