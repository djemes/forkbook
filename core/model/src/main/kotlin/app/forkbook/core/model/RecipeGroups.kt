package app.forkbook.core.model

/**
 * A recipe's cuisine group (LIB-12). Worked out by rules every time, never stored; only a user's correction is stored,
 * by [id]. The order here is only for code: the Library shows cuisines A to Z in the app's language, Other last.
 */
enum class CuisineGroup {
    BRAZILIAN,
    PORTUGUESE,
    ITALIAN,
    FRENCH,
    SPANISH,
    MEDITERRANEAN,
    MIDDLE_EASTERN,
    INDIAN,
    ASIAN,
    MEXICAN,
    LATIN_AMERICAN,
    AMERICAN,
    OTHER,
    ;

    /** What a correction is stored as. Never change one: backups and recipe files carry it. */
    val id: String get() = name.lowercase()

    companion object {
        /** Null for null, and for an id this version doesn't know (a newer app's group): the recipe goes back to Automatic. */
        fun fromId(id: String?): CuisineGroup? = entries.firstOrNull { it.id == id }
    }
}

/** A recipe's type group (LIB-12), as [CuisineGroup]. The Library shows types in this order, Other last. */
enum class TypeGroup {
    BREAKFAST,
    MAINS,
    SOUPS,
    SALADS,
    SIDES,
    SNACKS,
    DESSERTS,
    BREAD,
    DRINKS,
    SAUCES,
    OTHER,
    ;

    /** What a correction is stored as. Never change one: backups and recipe files carry it. */
    val id: String get() = name.lowercase()

    companion object {
        fun fromId(id: String?): TypeGroup? = entries.firstOrNull { it.id == id }
    }
}

/** Where a recipe sits in the Library's groups: one cuisine and one type, either of them Other. */
data class RecipeGroups(val cuisine: CuisineGroup = CuisineGroup.OTHER, val type: TypeGroup = TypeGroup.OTHER)

/** What the user chose on "Change group": null is Automatic. */
data class GroupCorrection(val cuisine: CuisineGroup? = null, val type: TypeGroup? = null) {
    val isAutomatic: Boolean get() = cuisine == null && type == null
}

/** The Library's "Group by" (LIB-12). */
enum class LibraryGrouping { NONE, CUISINE, TYPE }
