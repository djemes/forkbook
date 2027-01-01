package app.forkbook.ui.settings

// One term per concept, in every screen and both languages (planning/DESIGN.md §16; WritingRulesTest checks them):
// - "recipe", "ingredient", "step" (receita, ingrediente, passo). Not "dish" or "instruction".
// - "Library" (Biblioteca): the app's list. "Cookbook" only for a printed book.
// - "import" (importar), "Imports" (Importações). Not "queue" or "inbox".
// - "review" (revisar). Not "verify" or "approve".
// - "serving" (porção). Not "portion" in English.
// - "meal target" (meta da refeição), "daily budget" (orçamento diário). Not "goal".
// - "estimate" (estimativa): anything AI guessed. Not "result" or "analysis".
// - "AI service" (serviço de IA); the screen is "AI services". Not "profile" or "provider".
// - "key" or "API key" (chave, chave de API); "token" only for GitHub's.
// - "limit" (limite). Not "quota".
// - "backup" (backup): a .forkbook file. Not "export".
// - Calculated, Partial, Stated by source, Unavailable (Calculado, Parcial, Informado pela fonte, Indisponível).
// - Paths: "Settings › Food databases" (Configurações › Bancos de alimentos), with › and the screen's title.

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.forkbook.Distribution
import app.forkbook.GuideLinks
import app.forkbook.R
import app.forkbook.ui.common.AdvancedSection
import kotlinx.coroutines.launch

/** Where each settings entry leads. */
data class SettingsActions(
    val units: () -> Unit = {},
    val cooking: () -> Unit = {},
    val mealTargets: () -> Unit = {},
    val mealPlanning: () -> Unit = {},
    val notifications: () -> Unit = {},
    /** Null in builds without the updater (the play build). */
    val updates: (() -> Unit)? = null,
    val ai: () -> Unit = {},
    val imports: () -> Unit = {},
    val foodDatabases: () -> Unit = {},
    val backup: () -> Unit = {},
    val appearance: () -> Unit = {},
    val language: () -> Unit = {},
    val help: () -> Unit = {},
    val about: () -> Unit = {},
    /** Debug builds' developer tools ("Load demo data"); empty in release builds. */
    val debugTools: List<DebugTool> = emptyList(),
)

@Composable
fun SettingsRoute(onBack: () -> Unit, actions: SettingsActions) {
    val debug: DebugToolsViewModel = hiltViewModel()
    val debugState by debug.state.collectAsStateWithLifecycle()
    val support: SupportCardViewModel = hiltViewModel()
    val supportShown by support.shown.collectAsStateWithLifecycle()
    SettingsScreen(
        onBack = onBack,
        actions = actions.copy(debugTools = debugState.tools.map { tool -> DebugTool(tool.label, tool.summary) { debug.run(tool) } }),
        message = debugState.message,
        onMessageShown = debug::messageShown,
        supportCard = SupportCardState(
            shown = supportShown,
            url = GuideLinks.DONATION,
            onHide = support::hide,
            onUndoHide = support::undoHide,
        ).takeIf { Distribution.current.hasDonationLink },
    )
}

/**
 * Settings (SET-0), Forkcast's structure: a full page from the Library's gear, with rows that each open their
 * own screen and say what's inside. Nothing is set here. Entries join with the phase that builds them. Debug builds
 * add their developer tools under a collapsed Advanced. The github build starts with the Ko-fi card ([supportCard]) until it's hidden.
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    actions: SettingsActions,
    @StringRes message: Int? = null,
    onMessageShown: () -> Unit = {},
    supportCard: SupportCardState? = null,
) {
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(message) {
        val shown = message ?: return@LaunchedEffect
        onMessageShown()
        // Not in this effect: clearing the message ends it, and the snackbar with it.
        scope.launch { snackbar.showSnackbar(resources.getString(shown)) }
    }
    SettingsScaffold(title = stringResource(R.string.nav_settings), onBack = onBack, snackbarHostState = snackbar) {
        if (supportCard != null) {
            val uri = LocalUriHandler.current
            AnimatedVisibility(visible = supportCard.shown) {
                SupportCard(
                    onOpen = { uri.openUri(supportCard.url) },
                    onHide = {
                        supportCard.onHide()
                        scope.launch {
                            val result = snackbar.showSnackbar(
                                resources.getString(R.string.support_card_hidden),
                                actionLabel = resources.getString(R.string.action_undo),
                            )
                            if (result == SnackbarResult.ActionPerformed) supportCard.onUndoHide()
                        }
                    },
                )
            }
        }
        Group(R.string.settings_group_cooking, divider = false)
        Item(R.string.settings_units, R.string.settings_units_summary, actions.units)
        Item(R.string.settings_cooking, R.string.settings_cooking_summary, actions.cooking)
        Item(R.string.settings_planning, R.string.settings_planning_summary, actions.mealPlanning)
        Item(R.string.settings_meal_targets, R.string.settings_meal_targets_summary, actions.mealTargets)

        Group(R.string.settings_group_connections)
        Item(R.string.settings_ai, R.string.settings_ai_summary, actions.ai)
        Item(R.string.settings_imports, R.string.settings_imports_summary, actions.imports)
        Item(R.string.settings_food_databases, R.string.settings_food_databases_summary, actions.foodDatabases)
        Item(R.string.settings_backup_data, R.string.settings_backup_data_summary, actions.backup)

        Group(R.string.settings_group_app)
        Item(R.string.settings_notifications, R.string.settings_notifications_summary, actions.notifications)
        actions.updates?.let { Item(R.string.settings_updates, R.string.settings_updates_summary, it) }
        Item(R.string.settings_appearance, R.string.settings_appearance_summary, actions.appearance)
        Item(R.string.settings_language, R.string.settings_language_summary, actions.language)
        Item(R.string.settings_help, R.string.settings_help_summary, actions.help)
        Item(R.string.settings_about, R.string.settings_about_summary, actions.about)

        if (actions.debugTools.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            AdvancedSection(Modifier.padding(top = 4.dp)) {
                actions.debugTools.forEach { Item(it.label, it.summary, it.run) }
            }
        }
    }
}

@Composable
private fun Group(@StringRes title: Int, divider: Boolean = true) {
    if (divider) HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun Item(@StringRes title: Int, @StringRes summary: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(stringResource(title)) },
        supportingContent = { Text(stringResource(summary)) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
