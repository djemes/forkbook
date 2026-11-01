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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.forkbook.R

/** Where each settings entry leads. */
data class SettingsActions(
    val units: () -> Unit = {},
    val cooking: () -> Unit = {},
    val notifications: () -> Unit = {},
    val foodDatabases: () -> Unit = {},
    val appearance: () -> Unit = {},
    val language: () -> Unit = {},
    val help: () -> Unit = {},
    val about: () -> Unit = {},
)

/**
 * Settings (SET-0), Forkcast's structure: a full page from the Library's gear, with rows that each open their
 * own screen and say what's inside. Nothing is set here. Entries join with the phase that builds them.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, actions: SettingsActions) {
    SettingsScaffold(title = stringResource(R.string.nav_settings), onBack = onBack) {
        Group(R.string.settings_group_cooking, divider = false)
        Item(R.string.settings_units, R.string.settings_units_summary, actions.units)
        Item(R.string.settings_cooking, R.string.settings_cooking_summary, actions.cooking)

        Group(R.string.settings_group_connections)
        Item(R.string.settings_food_databases, R.string.settings_food_databases_summary, actions.foodDatabases)

        Group(R.string.settings_group_app)
        Item(R.string.settings_notifications, R.string.settings_notifications_summary, actions.notifications)
        Item(R.string.settings_appearance, R.string.settings_appearance_summary, actions.appearance)
        Item(R.string.settings_language, R.string.settings_language_summary, actions.language)
        Item(R.string.settings_help, R.string.settings_help_summary, actions.help)
        Item(R.string.settings_about, R.string.settings_about_summary, actions.about)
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
