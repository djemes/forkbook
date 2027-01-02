package app.forkbook.core.data.settings

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.Serializer
import app.forkbook.core.model.BackupSettings
import app.forkbook.core.model.DietFocus
import app.forkbook.core.model.DietRule
import app.forkbook.core.model.EnergyUnit
import app.forkbook.core.model.Equipment
import app.forkbook.core.model.LibraryGrouping
import app.forkbook.core.model.LibraryLayout
import app.forkbook.core.model.LibrarySort
import app.forkbook.core.model.MealTargetWords
import app.forkbook.core.model.PantryMode
import app.forkbook.core.model.ShoppingView
import app.forkbook.core.model.UnitSystem
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Settings, stored as JSON in DataStore like Forkcast's `AppSettings` (planning/ARCHITECTURE.md §3.3).
 * Unknown keys are ignored and missing keys take their defaults, so any older or newer file still reads.
 * Secrets never go here.
 */
@Serializable
data class AppSettings(
    val appearance: Appearance = Appearance(),
    val foodDatabases: FoodDatabaseSettings = FoodDatabaseSettings(),
    /** Null until first run asks (FIRST-2). That question is the last step, so null also means first run isn't finished. */
    val units: UnitSystem? = null,
    /** Only how energy is shown: everything is stored in kcal (CLAUDE.md rule 13). */
    val energy: EnergyUnit = EnergyUnit.KCAL,
    val cooking: CookingSettings = CookingSettings(),
    val notifications: NotificationSettings = NotificationSettings(),
    val ai: AiSettings = AiSettings(),
    /** Settings › Meal targets (SET-5): what Ask's words mean without a number. */
    val mealTargets: MealTargetWords = MealTargetWords(),
    /** How the shopping list is organized: the last view picked (By aisle or A to Z since Phase 8.17). */
    val shoppingView: ShoppingView = ShoppingView.BY_AISLE,
    /** The shopping list's "In cart" section is collapsed (Phase 8.17). */
    val shoppingCartCollapsed: Boolean = false,
    /** Settings › Cooking › Pantry staples (Phase 8.17). */
    val pantry: PantrySettings = PantrySettings(),
    /** The Library's list or grid, sort and Group by: the last ones picked (8.14). Filters are never kept. */
    val library: LibraryView = LibraryView(),
    /** Settings › Backup & data's automatic backup and the Library's reminder (Phase 7.3). */
    val backup: BackupSettings = BackupSettings(),
    /** Which keys were saved, never the keys: after Android restores the app, the Library asks for them again. */
    val keyNotes: KeyNotes = KeyNotes(),
    /** Settings › Updates (SET-7, github build). */
    val updates: UpdateSettings = UpdateSettings(),
    /** Settings › Imports (SET-12, Phase 8.10). */
    val imports: ImportSettings = ImportSettings(),
    /** Settings › Meal planning (PLAN-1, Phase 10.2). Meals and fixed meals are in the database. */
    val planning: PlanningSettings = PlanningSettings(),
)

/** What a plan is compared with. Both numbers are optional, and stay on this phone. */
@Serializable
data class PlanningSettings(
    /** The first-use steps were finished or skipped. */
    val setUp: Boolean = false,
    val budgetKcal: Double? = null,
    val proteinG: Double? = null,
    /** The weekdays usually cooked ahead on, as [app.forkbook.core.model.WeekDays] bits (PLAN-12). */
    val prepDays: Int = 0,
    /** A diet style that filters, and one that only ranks (PLAN-15). */
    val dietRule: DietRule? = null,
    val dietFocus: DietFocus? = null,
    /** What the kitchen doesn't have: recipes that need it aren't suggested. */
    val missingEquipment: Set<Equipment> = emptySet(),
    /** The longest cooking time to suggest, in minutes. */
    val weekdayMinutes: Int? = null,
    val weekendMinutes: Int? = null,
    /** "Cook once, eat twice" on Fill my week, as it was last left. */
    val cookTwice: Boolean = true,
)

/**
 * Pantry staples (Phase 8.17): what the owner usually has. Off by default. [names] is null until the page is first
 * used, and the page shows the app's suggestions in its language until then; turning a mode on saves the list shown.
 */
@Serializable
data class PantrySettings(
    val mode: PantryMode = PantryMode.OFF,
    val names: List<String>? = null,
) {
    /** The staples that start unticked when adding from a recipe. */
    val hidden: List<String> get() = if (mode == PantryMode.HIDE) names.orEmpty() else emptyList()

    /** The staples shown in "Probably have". */
    val collapsed: List<String> get() = if (mode == PantryMode.COLLAPSE) names.orEmpty() else emptyList()
}

/** How the Library shows its recipes (LIB-4, LIB-12), kept like the shopping list's view. */
@Serializable
data class LibraryView(
    val layout: LibraryLayout = LibraryLayout.LIST,
    val sort: LibrarySort = LibrarySort.RECENTLY_ADDED,
    val grouping: LibraryGrouping = LibraryGrouping.NONE,
)

/** Settings › Imports (SET-12). */
@Serializable
data class ImportSettings(
    /**
     * "Download recipe pictures": a recipe's picture is downloaded from its link when it's imported, from a page or a
     * file. Off, recipes come in without the pictures their links point to; pictures inside a file still come in.
     */
    val downloadPictures: Boolean = true,
    /**
     * "Show video previews" (Phase 8.15): a recipe's video card loads the video's picture and checks that it can play
     * here, from YouTube or Vimeo. Off, nothing loads until Play is tapped.
     */
    val videoPreviews: Boolean = true,
)

/** Settings › Updates, Forkcast's `UpdateSettings`. */
@Serializable
data class UpdateSettings(
    /** "Check automatically": at most once a day, a notification when a new version is out. Nothing installs by itself. */
    val auto: Boolean = true,
    /** "Beta updates": pre-releases are offered too. */
    val beta: Boolean = false,
)

/**
 * Forkcast's `KeyNotes`: only that a key was saved, so the Library can name what a restored phone is missing (Phase 7.3).
 * Dismissed prompts are per phone, in DevicePrefs.
 */
@Serializable
data class KeyNotes(
    val usdaKeySaved: Boolean = false,
    val youtubeKeySaved: Boolean = false,
)

/** Settings › AI services (SET-3), as in Forkcast. Profiles live in the database; keys in the encrypted store. */
@Serializable
data class AiSettings(
    /** Off turns AI help off entirely: nothing is sent, and nothing mentions AI except Settings. */
    val enabled: Boolean = true,
    /** User-edited prices per 1M tokens, keyed by model id; overrides the defaults file. */
    val priceOverrides: Map<String, ModelPrice> = emptyMap(),
    /** The last connection test per profile id, so "does it work?" survives a restart. No secrets. */
    val lastChecks: Map<String, ProfileCheck> = emptyMap(),
)

/** Outcome of a profile's last connection test. */
@Serializable
data class ProfileCheck(
    val ok: Boolean,
    val atMillis: Long,
    val latencyMs: Long? = null,
    /** Why it failed, coarse (no service text: it can echo request details). */
    val failure: CheckFailure? = null,
)

@Serializable
enum class CheckFailure { KEY, QUOTA, MODEL, NETWORK, OTHER }

@Serializable
data class ModelPrice(val inputPerM: Double, val outputPerM: Double)

/** Settings › Cooking (SET-2). */
@Serializable
data class CookingSettings(
    /** Only while cooking mode is open (CK-9). */
    val keepScreenOn: Boolean = true,
    /** Tapping a duration hands the timer to the phone's clock (CK-6). */
    val useClockApp: Boolean = false,
    /** "Unpin after cooking" (LIB-13): Done cooking takes a pinned recipe off the top of the Library, with Undo. */
    val unpinAfterCooking: Boolean = false,
)

/** Settings › Notifications (SET-9). */
@Serializable
data class NotificationSettings(
    /** Android's prompt was shown once, in context; after that only Android's settings can change the answer. */
    val permissionAsked: Boolean = false,
    /** The ongoing countdown. A timer still rings with this off, and a finished timer still says so. */
    val timerCountdownEnabled: Boolean = true,
    /** "Ready to review" and "Needs a hand", when Forkbook isn't open. */
    val importsEnabled: Boolean = true,
    /** "Backup problems": a lost folder or a missing password at once, a failed write on the second in a row (Phase 7.3). */
    val backupFailedEnabled: Boolean = true,
    /** The meal plan's reminders (Phase 10.3), off until turned on. Times are minutes after midnight. */
    val prepEnabled: Boolean = false,
    val prepMinute: Int = DEFAULT_PREP_MINUTE,
    /** The evening before a meal that's in the freezer. */
    val freezerEnabled: Boolean = false,
    val freezerMinute: Int = DEFAULT_FREEZER_MINUTE,
) {
    private companion object {
        const val DEFAULT_PREP_MINUTE = 10 * 60
        const val DEFAULT_FREEZER_MINUTE = 20 * 60
    }
}

/**
 * Settings › Food databases (SET-4). The keys themselves are secrets and live in SecretStore; only
 * the switches are here. The bundled USDA database always works, offline and with no key.
 */
@Serializable
data class FoodDatabaseSettings(
    /** Search Open Food Facts for packaged products in the match picker. */
    val openFoodFacts: Boolean = true,
    /** Search FoodData Central online (Branded foods) in the match picker; works with DEMO_KEY when no key is set. */
    val usdaOnline: Boolean = true,
)

@Serializable
data class Appearance(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
)

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

object AppSettingsSerializer : Serializer<AppSettings> {
    internal val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    override val defaultValue = AppSettings()

    override suspend fun readFrom(input: InputStream): AppSettings = try {
        json.decodeFromString(AppSettings.serializer(), input.readBytes().decodeToString())
    } catch (e: SerializationException) {
        throw CorruptionException("Settings file can't be read", e)
    } catch (e: IllegalArgumentException) {
        throw CorruptionException("Settings file can't be read", e)
    }

    override suspend fun writeTo(t: AppSettings, output: OutputStream) {
        output.write(json.encodeToString(AppSettings.serializer(), t).encodeToByteArray())
    }
}

@Singleton
class SettingsRepository @Inject constructor(
    private val store: DataStore<AppSettings>,
) {
    val settings: Flow<AppSettings> = store.data

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        store.updateData(transform)
    }
}
