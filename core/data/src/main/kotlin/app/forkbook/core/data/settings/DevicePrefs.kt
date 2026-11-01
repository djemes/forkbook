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
 * the backup rules), so a restored or new phone starts clean. AI consent lives here (Phase 5.1); later phases add the
 * backup folder and dismissed prompts, as in Forkcast.
 */
data class DeviceState(
    /** The Terms of Use and Disclaimer accepted on this phone, null = not yet. */
    val agreement: AgreementAcceptance? = null,
    /** The Ko-fi card was hidden (SET-10): the app's major version then, and when. */
    val supportCardHiddenAtMajor: Int? = null,
    val supportCardHiddenAt: Long? = null,
    /** AI recipient ([app.forkbook.core.model.AiRecipient]) → when the user allowed it to receive recipes (epoch ms). */
    val aiConsents: Map<String, Long> = emptyMap(),
)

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

        /** Between the time and the recipient in [AI_CONSENTS] entries; recipients never contain it. */
        private const val SEP = "|"
    }
}
