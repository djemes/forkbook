package app.forkbook.core.data.settings

import app.forkbook.core.data.Clock
import app.forkbook.core.model.AgreementAcceptance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** What the user agreed to on this phone, kept in [DevicePrefs]: a new phone asks again. */
@Singleton
class ConsentRepository @Inject constructor(
    private val device: DevicePrefs,
    private val clock: Clock,
) {
    val agreement: Flow<AgreementAcceptance?> = device.state.map { it.agreement }.distinctUntilChanged()

    fun acceptAgreement(version: Int, appVersion: String) {
        device.update { it.copy(agreement = AgreementAcceptance(version, clock.now(), appVersion)) }
    }
}
