package app.forkbook.core.model

/** Where a recipe came from (LIB-3). Stored by enum name, so never rename an entry; add new ones at the end. */
enum class Origin {
    MANUAL,
    IMPORTED_WEB,
    IMPORTED_SOCIAL,
    IMPORTED_COOKBOOK,
    AI_GENERATED,
    AI_ADAPTED,

    /** From a friend's recipe file (IMP-14): their own recipe. One they imported keeps its origin and source. */
    SHARED,

    /** Turned into recipe JSON by an AI chat with the AI template (IMP-14). Labeled as AI output (rule 14). */
    AI_CONVERTED,
}

/** The kind of source a recipe was taken from. Stored by enum name, like [Origin]. */
enum class SourcePlatform {
    WEB,
    INSTAGRAM,
    TIKTOK,
    YOUTUBE,
    PDF,
    TEXT,
    PHOTO,

    /** A Forkbook recipe file from someone else (IMP-14). */
    FILE,
    ;

    /** A cookbook's PDF or page photos: such a recipe is personal-only (LIB-7). */
    val isCookbook: Boolean get() = this == PDF || this == PHOTO
}
