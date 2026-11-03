package app.forkbook.core.model

import kotlinx.serialization.Serializable

/**
 * Settings › Backup & data's automatic backup (SET-6, Phase 7.3), Forkcast's `BackupSettings`. The folder itself is
 * per phone (DevicePrefs); these choices travel with the settings.
 */
@Serializable
data class BackupSettings(
    /** Back up automatically to the chosen folder; runs only while a backup password is set. */
    val auto: Boolean = true,
    /** Days of the week, ISO (1 = Monday). Never empty: deselecting the last day turns [auto] off instead. */
    val days: Set<Int> = setOf(1),
    /** Around this time, minutes after midnight. */
    val minute: Int = DEFAULT_MINUTE,
    val retention: RetentionPreset = RetentionPreset.BALANCED,
    /** [RetentionPreset.CUSTOM]: newest backups kept, and one a month and one a year for how many. */
    val customRecent: Int = 7,
    val customMonths: Int = 6,
    val customYears: Int = 0,
    /** The Library reminds when there's been no backup for [REMINDER_DAYS] days. */
    val reminder: Boolean = true,
) {
    companion object {
        /** 3 am. */
        const val DEFAULT_MINUTE = 3 * 60
        const val REMINDER_DAYS = 14
    }
}

/** How many old backups the folder keeps; the rules are in `BackupRetention`. */
@Serializable
enum class RetentionPreset { SIMPLE, BALANCED, LONG_TERM, CUSTOM }
