package app.forkbook.ui.help

import androidx.annotation.StringRes
import app.forkbook.R

/** Help's groups, in the order the page lists them (HELP-1), as Forkcast's. Updates shows in the github build only. */
enum class HelpTopic(@StringRes val title: Int) {
    GETTING_STARTED(R.string.help_topic_start),
    RECIPES(R.string.help_topic_recipes),
    IMPORTS(R.string.help_topic_imports),
    NUTRITION(R.string.help_topic_nutrition),
    COOKING(R.string.help_topic_cooking),
    PLANNING(R.string.settings_planning),
    AI(R.string.help_topic_ai),
    BACKUP(R.string.help_topic_backup),
    UPDATES(R.string.help_topic_updates),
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
    START_WITHOUT_AI(HelpTopic.GETTING_STARTED, R.string.help_q_without_ai, R.string.help_a_without_ai),

    RECIPE_ADD(HelpTopic.RECIPES, R.string.help_q_recipe_add, R.string.help_a_recipe_add),
    RECIPE_INGREDIENTS(HelpTopic.RECIPES, R.string.help_q_recipe_ingredients, R.string.help_a_recipe_ingredients),
    RECIPE_FIND(HelpTopic.RECIPES, R.string.help_q_recipe_find, R.string.help_a_recipe_find),
    RECIPE_GROUPS(HelpTopic.RECIPES, R.string.help_q_recipe_groups, R.string.help_a_recipe_groups),
    RECIPE_DELETED(HelpTopic.RECIPES, R.string.help_q_recipe_deleted, R.string.help_a_recipe_deleted),
    RECIPE_SELECT(HelpTopic.RECIPES, R.string.help_q_recipe_select, R.string.help_a_recipe_select),
    RECIPE_PIN(HelpTopic.RECIPES, R.string.help_q_recipe_pin, R.string.help_a_recipe_pin),
    RECIPE_RATING(HelpTopic.RECIPES, R.string.help_q_recipe_rating, R.string.help_a_recipe_rating),
    RECIPE_VERSIONS(HelpTopic.RECIPES, R.string.help_q_recipe_versions, R.string.help_a_recipe_versions),
    RECIPE_PHOTO(HelpTopic.RECIPES, R.string.help_q_recipe_photo, R.string.help_a_recipe_photo),
    RECIPE_VIDEO(HelpTopic.RECIPES, R.string.help_q_recipe_video, R.string.help_a_recipe_video),
    RECIPE_SHARE(HelpTopic.RECIPES, R.string.help_q_recipe_share, R.string.help_a_recipe_share),
    RECIPE_FILE(HelpTopic.RECIPES, R.string.help_q_recipe_file, R.string.help_a_recipe_file),

    IMPORT_HOW(HelpTopic.IMPORTS, R.string.help_q_import_how, R.string.help_a_import_how),
    IMPORT_NOTIFICATIONS(HelpTopic.IMPORTS, R.string.help_q_import_notifications, R.string.help_a_import_notifications),
    IMPORT_REFUSED(HelpTopic.IMPORTS, R.string.help_q_import_refused, R.string.help_a_import_refused),
    IMPORT_UNREACHABLE(HelpTopic.IMPORTS, R.string.help_q_import_unreachable, R.string.help_a_import_unreachable),
    IMPORT_NO_RECIPE(HelpTopic.IMPORTS, R.string.help_q_import_no_recipe, R.string.help_a_import_no_recipe),
    IMPORT_COOKBOOK(HelpTopic.IMPORTS, R.string.help_q_import_cookbook, R.string.help_a_import_cookbook),
    IMPORT_BULK(HelpTopic.IMPORTS, R.string.help_q_bulk_import, R.string.help_a_bulk_import),
    IMPORT_PDF(HelpTopic.IMPORTS, R.string.help_q_import_pdf, R.string.help_a_import_pdf),
    IMPORT_PHOTOS(HelpTopic.IMPORTS, R.string.help_q_import_photos, R.string.help_a_import_photos),
    CAMERA(HelpTopic.IMPORTS, R.string.help_q_camera, R.string.help_a_camera),
    IMPORT_INSTAGRAM(HelpTopic.IMPORTS, R.string.help_q_import_instagram, R.string.help_a_import_instagram),
    IMPORT_FULL_RECIPE(HelpTopic.IMPORTS, R.string.help_q_import_full, R.string.help_a_import_full),
    IMPORT_AI(HelpTopic.IMPORTS, R.string.help_q_import_ai, R.string.help_a_import_ai),
    AI_TEMPLATE(HelpTopic.IMPORTS, R.string.help_q_ai_template, R.string.help_a_ai_template),
    IMPORT_PICTURES(HelpTopic.IMPORTS, R.string.help_q_import_pictures, R.string.help_a_import_pictures),
    IMPORT_PDF_PICTURES(HelpTopic.IMPORTS, R.string.help_q_pdf_pictures, R.string.help_a_pdf_pictures),
    IMPORT_STOPPED(HelpTopic.IMPORTS, R.string.help_q_import_stopped, R.string.help_a_import_stopped),

    NUTRITION_WHERE(HelpTopic.NUTRITION, R.string.help_q_nutrition_where, R.string.help_a_nutrition_where),
    NUTRITION_STATUS(HelpTopic.NUTRITION, R.string.help_q_nutrition_status, R.string.help_a_nutrition_status),
    NUTRITION_FIX(HelpTopic.NUTRITION, R.string.help_q_nutrition_fix, R.string.help_a_nutrition_fix),
    NUTRITION_ACCURACY(HelpTopic.NUTRITION, R.string.help_q_nutrition_accuracy, R.string.help_a_nutrition_accuracy),
    FOOD_SEARCH_FAILED(HelpTopic.NUTRITION, R.string.help_q_search_failed, R.string.help_a_search_failed),
    FOOD_USDA_KEY(HelpTopic.NUTRITION, R.string.help_q_usda_key, R.string.help_a_usda_key),

    COOKING_MODE(HelpTopic.COOKING, R.string.help_q_cooking_mode, R.string.help_a_cooking_mode),
    COOKING_AMOUNTS(HelpTopic.COOKING, R.string.help_q_cooking_amounts, R.string.help_a_cooking_amounts),
    TIMER_START(HelpTopic.COOKING, R.string.help_q_timer_start, R.string.help_a_timer_start),
    TIMER_RING(HelpTopic.COOKING, R.string.help_q_timer_ring, R.string.help_a_timer_ring),
    TIMER_CLOCK(HelpTopic.COOKING, R.string.help_q_timer_clock, R.string.help_a_timer_clock),
    SHOPPING_MERGE(HelpTopic.COOKING, R.string.help_q_shopping_merge, R.string.help_a_shopping_merge),
    SHOPPING_EXPORT(HelpTopic.COOKING, R.string.help_q_shopping_export, R.string.help_a_shopping_export),
    PANTRY_STAPLES(HelpTopic.COOKING, R.string.help_q_pantry_staples, R.string.help_a_pantry_staples),

    PLAN_HOW(HelpTopic.PLANNING, R.string.help_q_plan, R.string.help_a_plan),
    PLAN_BUDGET(HelpTopic.PLANNING, R.string.help_q_plan_budget, R.string.help_a_plan_budget),
    PLAN_FILL(HelpTopic.PLANNING, R.string.help_q_plan_fill, R.string.help_a_plan_fill),
    PLAN_SWAP(HelpTopic.PLANNING, R.string.help_q_plan_swap, R.string.help_a_plan_swap),
    PLAN_LEAVE_OUT(HelpTopic.PLANNING, R.string.help_q_leave_out, R.string.help_a_leave_out),
    PLAN_TASTE(HelpTopic.PLANNING, R.string.help_q_taste, R.string.help_a_taste),
    PLAN_LEFTOVERS(HelpTopic.PLANNING, R.string.help_q_plan_leftovers, R.string.help_a_plan_leftovers),
    PLAN_PREP(HelpTopic.PLANNING, R.string.help_q_plan_prep, R.string.help_a_plan_prep),
    PLAN_STORAGE(HelpTopic.PLANNING, R.string.help_q_plan_storage, R.string.help_a_plan_storage),
    PLAN_REMINDERS(HelpTopic.PLANNING, R.string.help_q_plan_reminders, R.string.help_a_plan_reminders),
    PLAN_SHOPPING(HelpTopic.PLANNING, R.string.help_q_plan_shopping, R.string.help_a_plan_shopping),

    AI_NOT_SET_UP(HelpTopic.AI, R.string.help_q_ai_not_set_up, R.string.help_a_ai_not_set_up),
    AI_KEY_REJECTED(HelpTopic.AI, R.string.help_q_ai_key, R.string.help_a_ai_key),
    AI_LIMITS(HelpTopic.AI, R.string.help_q_ai_limits, R.string.help_a_ai_limits),
    AI_MODEL(HelpTopic.AI, R.string.help_q_ai_model, R.string.help_a_ai_model),
    AI_CONNECTION(HelpTopic.AI, R.string.help_q_ai_connection, R.string.help_a_ai_connection),
    AI_ODD_ANSWER(HelpTopic.AI, R.string.help_q_ai_odd, R.string.help_a_ai_odd),
    AI_COST(HelpTopic.AI, R.string.help_q_ai_cost, R.string.help_a_ai_cost),
    AI_IDEAS(HelpTopic.AI, R.string.help_q_ai_ideas, R.string.help_a_ai_ideas),
    AI_ADAPT(HelpTopic.AI, R.string.help_q_ai_adapt, R.string.help_a_ai_adapt),

    BACKUP_HOW(HelpTopic.BACKUP, R.string.help_q_backup_how, R.string.help_a_backup_how),
    BACKUP_NEW_PHONE(HelpTopic.BACKUP, R.string.help_q_backup_phone, R.string.help_a_backup_phone),
    BACKUP_RESTORE_FAILED(HelpTopic.BACKUP, R.string.help_q_backup_restore, R.string.help_a_backup_restore),
    BACKUP_PASSWORD(HelpTopic.BACKUP, R.string.help_q_backup_password, R.string.help_a_backup_password),
    BACKUP_AUTO_FAILED(HelpTopic.BACKUP, R.string.help_q_backup_auto, R.string.help_a_backup_auto),
    BACKUP_SAVE_FAILED(HelpTopic.BACKUP, R.string.help_q_backup_save, R.string.help_a_backup_save),

    UPDATE_HOW(HelpTopic.UPDATES, R.string.help_q_update_how, R.string.help_a_update_how),
    UPDATE_CHECK_FAILED(HelpTopic.UPDATES, R.string.help_q_update_check, R.string.help_a_update_check),
    UPDATE_INSTALL_FAILED(HelpTopic.UPDATES, R.string.help_q_update_install, R.string.help_a_update_install),

    PRIVACY_DATA(HelpTopic.PRIVACY, R.string.help_q_privacy_data, R.string.help_a_privacy_data),
    PRIVACY_KEYS(HelpTopic.PRIVACY, R.string.help_q_privacy_keys, R.string.help_a_privacy_keys),
    PRIVACY_AI(HelpTopic.PRIVACY, R.string.help_q_privacy_ai, R.string.help_a_privacy_ai),
    PRIVACY_CRASH(HelpTopic.PRIVACY, R.string.help_q_privacy_crash, R.string.help_a_privacy_crash),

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
