package app.forkbook.core.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.forkbook.core.model.AgreementAcceptance
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * State that belongs to this phone only: never in backups or Android backup (`device.xml` is excluded in
 * the backup rules), so a restored or new phone starts clean. AI consent lives here (Phase 5.1), the last backup
 * (Phase 7.2), the backup folder and dismissed prompts (Phase 7.3), and the last update notified (Phase 8), as in Forkcast.
 */
data class DeviceState(
    /** The Terms of Use and Disclaimer accepted on this phone, null = not yet. */
    val agreement: AgreementAcceptance? = null,
    /** The Ko-fi card was hidden (SET-10): the app's major version then, and when. */
    val supportCardHiddenAtMajor: Int? = null,
    val supportCardHiddenAt: Long? = null,
    /** AI recipient ([app.forkbook.core.model.AiRecipient]) → when the user allowed it to receive recipes (epoch ms). */
    val aiConsents: Map<String, Long> = emptyMap(),
    /** The last backup this phone made or saved, for Backup & data's status line. */
    val lastBackup: LastBackup? = null,
    /** The folder automatic backups go to (a document-tree uri this phone has access to), and its name. */
    val backupFolder: String? = null,
    val backupFolderName: String? = null,
    /** The last folder backup's problem (`FolderProblem` name) until one works; and how many failed in a row. */
    val lastBackupError: String? = null,
    val backupFailures: Int = 0,
    /** When Forkbook first ran on this phone: "Time for a backup" counts from here before any backup. */
    val firstSeenAt: Long? = null,
    /** "Time for a backup" was put off with Not now. */
    val backupReminderDismissedAt: Long? = null,
    /** "Add your API keys again" was put off for these keys ("usda", "youtube", "ai:<profileId>"). */
    val dismissedMissingKeys: Set<String> = emptySet(),
    /** The release tag the daily update check last notified about (Phase 8), so each version notifies once. */
    val notifiedUpdate: String? = null,
    /**
     * Ingredient lines kept as lines with Keep on the heading hint (Phase 8.8), as "recipeId/ingredientId". The one item
     * here that backups carry (Phase 8.12): it belongs to recipes, not to the phone.
     */
    val keptHeadings: Set<String> = emptySet(),
    /** Cooking mode's "Hold and drag to move" was shown on this phone (owner, 2026-11-14): it never shows again. */
    val videoMoveHintShown: Boolean = false,
    /** The plan's reminders that had their turn today, as "kind:2027-01-03", so each comes once a day (Phase 10.3). */
    val remindersFired: Set<String> = emptySet(),
)

/** When a backup was made, its file name, where it went (a folder's name, from Phase 7.3) and its size, if known. */
data class LastBackup(val at: Long, val name: String, val place: String?, val sizeBytes: Long?)

@Singleton
class DevicePrefs @Inject constructor(@ApplicationContext context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<DeviceState> = _state.asStateFlow()

    @Synchronized
    fun update(transform: (DeviceState) -> DeviceState) {
        val next = transform(_state.value)
        prefs.edit {
            putOrRemove(AGREEMENT_VERSION, next.agreement?.version?.toLong())
            putOrRemove(AGREEMENT_AT, next.agreement?.acceptedAt)
            putOrRemove(AGREEMENT_APP, next.agreement?.appVersion)
            putOrRemove(SUPPORT_HIDDEN_MAJOR, next.supportCardHiddenAtMajor?.toLong())
            putOrRemove(SUPPORT_HIDDEN_AT, next.supportCardHiddenAt)
            putStringSet(AI_CONSENTS, next.aiConsents.map { (recipient, at) -> "$at$SEP$recipient" }.toSet())
            putOrRemove(LAST_AT, next.lastBackup?.at)
            putOrRemove(LAST_NAME, next.lastBackup?.name)
            putOrRemove(LAST_PLACE, next.lastBackup?.place)
            putOrRemove(LAST_SIZE, next.lastBackup?.sizeBytes)
            putOrRemove(FOLDER, next.backupFolder)
            putOrRemove(FOLDER_NAME, next.backupFolderName)
            putOrRemove(LAST_ERROR, next.lastBackupError)
            putInt(FAILURES, next.backupFailures)
            putOrRemove(FIRST_SEEN, next.firstSeenAt)
            putOrRemove(REMINDER_DISMISSED, next.backupReminderDismissedAt)
            putStringSet(DISMISSED_KEYS, next.dismissedMissingKeys)
            putOrRemove(NOTIFIED_UPDATE, next.notifiedUpdate)
            putStringSet(KEPT_HEADINGS, next.keptHeadings)
            putBoolean(VIDEO_MOVE_HINT, next.videoMoveHintShown)
            putStringSet(REMINDERS_FIRED, next.remindersFired)
        }
        _state.value = next
    }

    private fun SharedPreferences.Editor.putOrRemove(key: String, value: String?) {
        if (value != null) putString(key, value) else remove(key)
    }

    private fun SharedPreferences.Editor.putOrRemove(key: String, value: Long?) {
        if (value != null) putLong(key, value) else remove(key)
    }

    private fun long(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0) else null

    private fun read() = DeviceState(
        agreement = long(AGREEMENT_VERSION)?.let { v ->
            AgreementAcceptance(v.toInt(), long(AGREEMENT_AT) ?: 0, prefs.getString(AGREEMENT_APP, null).orEmpty())
        },
        supportCardHiddenAtMajor = long(SUPPORT_HIDDEN_MAJOR)?.toInt(),
        supportCardHiddenAt = long(SUPPORT_HIDDEN_AT),
        aiConsents = prefs.getStringSet(AI_CONSENTS, null).orEmpty().mapNotNull { entry ->
            val at = entry.substringBefore(SEP).toLongOrNull() ?: return@mapNotNull null
            entry.substringAfter(SEP) to at
        }.toMap(),
        lastBackup = long(LAST_AT)?.let { at ->
            LastBackup(at, prefs.getString(LAST_NAME, null).orEmpty(), prefs.getString(LAST_PLACE, null), long(LAST_SIZE))
        },
        backupFolder = prefs.getString(FOLDER, null),
        backupFolderName = prefs.getString(FOLDER_NAME, null),
        lastBackupError = prefs.getString(LAST_ERROR, null),
        backupFailures = prefs.getInt(FAILURES, 0),
        firstSeenAt = long(FIRST_SEEN),
        backupReminderDismissedAt = long(REMINDER_DISMISSED),
        dismissedMissingKeys = prefs.getStringSet(DISMISSED_KEYS, null).orEmpty().toSet(),
        notifiedUpdate = prefs.getString(NOTIFIED_UPDATE, null),
        keptHeadings = prefs.getStringSet(KEPT_HEADINGS, null).orEmpty().toSet(),
        videoMoveHintShown = prefs.getBoolean(VIDEO_MOVE_HINT, false),
        remindersFired = prefs.getStringSet(REMINDERS_FIRED, null).orEmpty().toSet(),
    )

    companion object {
        /** Excluded from Android backup in data_extraction_rules.xml and backup_rules.xml. */
        const val FILE = "device"
        private const val AGREEMENT_VERSION = "agreementVersion"
        private const val AGREEMENT_AT = "agreementAt"
        private const val AGREEMENT_APP = "agreementApp"
        private const val SUPPORT_HIDDEN_MAJOR = "supportCardHiddenAtMajor"
        private const val SUPPORT_HIDDEN_AT = "supportCardHiddenAt"
        private const val AI_CONSENTS = "aiConsents"
        private const val LAST_AT = "lastBackupAt"
        private const val LAST_NAME = "lastBackupName"
        private const val LAST_PLACE = "lastBackupPlace"
        private const val LAST_SIZE = "lastBackupSize"
        private const val FOLDER = "backupFolder"
        private const val FOLDER_NAME = "backupFolderName"
        private const val LAST_ERROR = "lastBackupError"
        private const val FAILURES = "backupFailures"
        private const val FIRST_SEEN = "firstSeenAt"
        private const val KEPT_HEADINGS = "keptHeadings"
        private const val VIDEO_MOVE_HINT = "videoMoveHintShown"
        private const val REMINDERS_FIRED = "remindersFired"
        private const val REMINDER_DISMISSED = "backupReminderDismissedAt"
        private const val DISMISSED_KEYS = "dismissedMissingKeys"
        private const val NOTIFIED_UPDATE = "notifiedUpdate"

        /** Between the time and the recipient in [AI_CONSENTS] entries; recipients never contain it. */
        private const val SEP = "|"
    }
}
