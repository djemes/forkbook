package app.forkbook.core.data.settings

import app.forkbook.core.data.Clock
import app.forkbook.core.domain.SupportCard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Whether the Ko-fi card shows at the top of Settings (SET-10). Kept in [DevicePrefs]: this phone only, never in backups. */
@Singleton
class SupportCardRepository @Inject constructor(
    private val device: DevicePrefs,
    private val clock: Clock,
) {
    /** True while the card shows for the installed [versionName]. */
    fun shown(versionName: String): Flow<Boolean> = device.state.map { isShown(it, versionName) }.distinctUntilChanged()

    /** [shown]'s current value, so the screen opens with the card already in place. */
    fun isShown(versionName: String): Boolean = isShown(device.state.value, versionName)

    private fun isShown(state: DeviceState, versionName: String): Boolean =
        SupportCard.isShown(state.supportCardHiddenAtMajor, state.supportCardHiddenAt, versionName, clock.now())

    /** Hides it for [SupportCard.HIDDEN_FOR], or until a later major version than [versionName] is installed. */
    fun hide(versionName: String) {
        device.update { it.copy(supportCardHiddenAtMajor = SupportCard.major(versionName), supportCardHiddenAt = clock.now()) }
    }

    /** Undo for [hide]. */
    fun show() {
        device.update { it.copy(supportCardHiddenAtMajor = null, supportCardHiddenAt = null) }
    }
}
