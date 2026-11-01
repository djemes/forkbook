package app.forkbook.core.data.settings

import app.forkbook.core.data.Clock
import app.forkbook.core.model.AgreementAcceptance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the user agreed to on this phone, kept in [DevicePrefs]: a new phone asks again. The Terms of Use and
 * Disclaimer, and per AI recipient, permission to send it recipes (CLAUDE.md rule 4), as in Forkcast.
 */
@Singleton
class ConsentRepository @Inject constructor(
    private val device: DevicePrefs,
    private val clock: Clock,
) {
    val agreement: Flow<AgreementAcceptance?> = device.state.map { it.agreement }.distinctUntilChanged()

    fun acceptAgreement(version: Int, appVersion: String) {
        device.update { it.copy(agreement = AgreementAcceptance(version, clock.now(), appVersion)) }
    }

    /** Recipient ([app.forkbook.core.model.AiRecipient]) → when it was allowed (epoch ms). */
    val aiConsents: Flow<Map<String, Long>> = device.state.map { it.aiConsents }.distinctUntilChanged()

    fun hasAiConsent(recipient: String): Boolean = recipient in device.state.value.aiConsents

    fun allowAi(recipient: String) {
        device.update { it.copy(aiConsents = it.aiConsents + (recipient to clock.now())) }
    }

    /** Settings › AI services: that recipient's services are skipped until it is allowed again. */
    fun revokeAi(recipient: String) {
        device.update { it.copy(aiConsents = it.aiConsents - recipient) }
    }
}
