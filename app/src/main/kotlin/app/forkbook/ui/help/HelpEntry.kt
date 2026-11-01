package app.forkbook.ui.help

import androidx.annotation.StringRes
import app.forkbook.R

/** Help's groups, in the order the page lists them (HELP-1). Cooking, AI, backups and updates join with their phases. */
enum class HelpTopic(@StringRes val title: Int) {
    GETTING_STARTED(R.string.help_topic_start),
    RECIPES(R.string.help_topic_recipes),
    NUTRITION(R.string.help_topic_nutrition),
    PRIVACY(R.string.help_topic_privacy),
    GLOSSARY(R.string.help_topic_glossary),
}

/**
 * One question and its answer. The names are stable ids: error messages link to them and
 * [app.forkbook.navigation.HelpDestination] carries them, so rename an entry only together with
 * every link (HelpLinksTest catches an error without one).
 */
enum class HelpEntry(val topic: HelpTopic, @StringRes val question: Int, @StringRes val answer: Int) {
    START_FIRST_STEPS(HelpTopic.GETTING_STARTED, R.string.help_q_start, R.string.help_a_start),
    START_OFFLINE(HelpTopic.GETTING_STARTED, R.string.help_q_offline, R.string.help_a_offline),

    RECIPE_ADD(HelpTopic.RECIPES, R.string.help_q_recipe_add, R.string.help_a_recipe_add),
    RECIPE_FIND(HelpTopic.RECIPES, R.string.help_q_recipe_find, R.string.help_a_recipe_find),
    RECIPE_DELETED(HelpTopic.RECIPES, R.string.help_q_recipe_deleted, R.string.help_a_recipe_deleted),
    RECIPE_PHOTO(HelpTopic.RECIPES, R.string.help_q_recipe_photo, R.string.help_a_recipe_photo),

    NUTRITION_WHERE(HelpTopic.NUTRITION, R.string.help_q_nutrition_where, R.string.help_a_nutrition_where),
    NUTRITION_STATUS(HelpTopic.NUTRITION, R.string.help_q_nutrition_status, R.string.help_a_nutrition_status),
    NUTRITION_FIX(HelpTopic.NUTRITION, R.string.help_q_nutrition_fix, R.string.help_a_nutrition_fix),
    NUTRITION_ACCURACY(HelpTopic.NUTRITION, R.string.help_q_nutrition_accuracy, R.string.help_a_nutrition_accuracy),
    FOOD_SEARCH_FAILED(HelpTopic.NUTRITION, R.string.help_q_search_failed, R.string.help_a_search_failed),
    FOOD_USDA_KEY(HelpTopic.NUTRITION, R.string.help_q_usda_key, R.string.help_a_usda_key),

    PRIVACY_DATA(HelpTopic.PRIVACY, R.string.help_q_privacy_data, R.string.help_a_privacy_data),
    PRIVACY_KEYS(HelpTopic.PRIVACY, R.string.help_q_privacy_keys, R.string.help_a_privacy_keys),

    TERM_KCAL(HelpTopic.GLOSSARY, R.string.help_term_kcal, R.string.help_def_kcal),
    TERM_MACROS(HelpTopic.GLOSSARY, R.string.help_term_macros, R.string.help_def_macros),
    TERM_SERVING(HelpTopic.GLOSSARY, R.string.help_term_serving, R.string.help_def_serving),
    TERM_DV(HelpTopic.GLOSSARY, R.string.help_term_dv, R.string.help_def_dv),
    ;

    companion object {
        /** The entry a link or saved navigation names, or null for an id this version doesn't have. */
        fun byId(id: String?): HelpEntry? = entries.firstOrNull { it.name == id }
    }
}
