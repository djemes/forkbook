package app.forkbook.ui.shopping

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.forkbook.R
import app.forkbook.core.data.Clock
import app.forkbook.core.data.plan.PlanRepository
import app.forkbook.core.data.plan.PlanShoppingRepository
import app.forkbook.core.data.plan.ShoppingUndo
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.data.today
import app.forkbook.core.domain.plan.FIRST_DAY
import app.forkbook.core.domain.plan.PlanShopping
import app.forkbook.core.domain.plan.PlanShoppingChanges
import app.forkbook.core.domain.plan.PlanWeeks
import app.forkbook.ui.library.NoticeCard
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** "Your plan changed" on the shopping list (PLAN-7): the list never follows the plan without asking. */
@HiltViewModel
class PlanNoticeViewModel @Inject constructor(
    plan: PlanRepository,
    private val shopping: PlanShoppingRepository,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {
    /** Every cook, however old: one left out would look as if it had been taken off the plan. */
    val changes: StateFlow<PlanShoppingChanges> = combine(plan.observe(FIRST_DAY), shopping.onList) { data, onList ->
        PlanShopping.changes(data.shoppedCooks, onList, clock.today()) { PlanWeeks.start(it, Locale.getDefault()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), PlanShoppingChanges())

    private val updates = Channel<ShoppingUndo>(Channel.BUFFERED)
    val updated: Flow<ShoppingUndo> = updates.receiveAsFlow()

    fun update() {
        val now = changes.value.takeIf { !it.isEmpty } ?: return
        viewModelScope.launch { updates.send(shopping.apply(now, settings.settings.first().pantry.hidden)) }
    }

    fun dismiss() = viewModelScope.launch { shopping.dismiss(changes.value) }

    fun undo(undo: ShoppingUndo) = viewModelScope.launch { shopping.undo(undo) }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}

/** Names what would change, a line for each kind. */
@Composable
internal fun PlanNotice(changes: PlanShoppingChanges, onUpdate: () -> Unit, onNotNow: () -> Unit) {
    val formatter = android.icu.text.ListFormatter.getInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0])
    val lines = listOfNotNull(
        changes.add.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.plan_change_add, formatter.format(it.map { cook -> cook.title })) },
        changes.resize.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.plan_change_servings, formatter.format(it.map { cook -> cook.title })) },
        changes.remove.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.plan_change_remove, formatter.format(it.map { cook -> cook.title })) },
    )
    NoticeCard(
        title = stringResource(R.string.plan_change_title),
        body = lines.joinToString("\n"),
        container = MaterialTheme.colorScheme.secondaryContainer,
        content = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        TextButton(onClick = onNotNow) { Text(stringResource(R.string.backup_notice_not_now)) }
        TextButton(onClick = onUpdate) { Text(stringResource(R.string.plan_change_update)) }
    }
}
