package app.forkbook

/**
 * Where this build is distributed, from the `distribution` product flavor.
 * Features that exist only outside Google Play ask here, never [BuildConfig] directly.
 */
enum class Distribution(val id: String) {
    /** Signed APKs from GitHub Releases: the only channel that ships. */
    GITHUB("github"),

    /** Prepared for a later Google Play build: Play updates the app itself. */
    PLAY("play"),
    ;

    /** The in-app updater (Phase 8). */
    val hasUpdater: Boolean get() = this == GITHUB

    /** The Ko-fi card and About's Support Forkbook (SET-10). */
    val hasDonationLink: Boolean get() = this == GITHUB

    companion object {
        val current: Distribution = fromId(BuildConfig.DISTRIBUTION)

        fun fromId(id: String): Distribution = entries.first { it.id == id }
    }
}
