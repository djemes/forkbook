package app.forkbook.ui.legal

import androidx.annotation.StringRes
import app.forkbook.R

/** The Terms of Use and Disclaimer's version (FIRST-1). */
object Agreement {
    /**
     * Bump only when the meaning changes (never for typos or translations), and add the new
     * version's note to [changes]: everyone who accepted an older version sees it again with that note.
     */
    const val VERSION = 2

    /** "What changed" for each version after the first. */
    val changes: Map<Int, Int> = mapOf(2 to R.string.agreement_changes_2)

    /** Shown at start-up until this version is accepted on this phone. */
    fun needsAcceptance(acceptedVersion: Int?, current: Int = VERSION): Boolean = acceptedVersion == null || acceptedVersion < current
}

/** A heading and its paragraphs; paragraph lines that start with "• " are bullets. */
class LegalSection(@StringRes val heading: Int, @StringRes val body: List<Int>)

/** A legal text as the app shows it and TERMS.md / PRIVACY.md print it. */
class LegalDocument(@StringRes val title: Int, @StringRes val effective: Int, val sections: List<LegalSection>)

object LegalTexts {
    val terms = LegalDocument(
        R.string.terms_title,
        R.string.terms_effective,
        listOf(
            LegalSection(R.string.terms_short_heading, listOf(R.string.terms_short_body)),
            LegalSection(R.string.terms_what_heading, listOf(R.string.terms_what_body)),
            LegalSection(R.string.terms_not_heading, listOf(R.string.terms_not_body)),
            LegalSection(R.string.terms_recipes_heading, listOf(R.string.terms_recipes_body)),
            LegalSection(R.string.terms_yours_heading, listOf(R.string.terms_yours_body)),
            LegalSection(R.string.terms_services_heading, listOf(R.string.terms_services_body)),
            LegalSection(R.string.terms_data_heading, listOf(R.string.terms_data_body)),
            LegalSection(R.string.terms_warranty_heading, listOf(R.string.terms_warranty_body)),
            LegalSection(R.string.terms_liability_heading, listOf(R.string.terms_liability_body)),
            LegalSection(R.string.terms_donations_heading, listOf(R.string.terms_donations_body)),
            LegalSection(R.string.terms_changes_heading, listOf(R.string.terms_changes_body)),
            LegalSection(R.string.terms_general_heading, listOf(R.string.terms_general_body)),
        ),
    )

    /**
     * Each Android permission the app asks for, by the policy line that explains it. A test fails
     * when the merged manifest asks for one that isn't here (LEGAL-2).
     */
    val permissions: Map<Int, List<String>> = mapOf(
        R.string.privacy_permission_internet to listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE"),
        R.string.privacy_permission_biometric to listOf("android.permission.USE_BIOMETRIC"),
        R.string.privacy_permission_notifications to listOf("android.permission.POST_NOTIFICATIONS", "android.permission.POST_PROMOTED_NOTIFICATIONS"),
        R.string.privacy_permission_alarms to listOf(
            "android.permission.USE_EXACT_ALARM",
            "android.permission.SCHEDULE_EXACT_ALARM",
            "android.permission.RECEIVE_BOOT_COMPLETED",
        ),
        R.string.privacy_permission_background to listOf("android.permission.WAKE_LOCK", "android.permission.FOREGROUND_SERVICE"),
        R.string.privacy_permission_clock to listOf("com.android.alarm.permission.SET_ALARM"),
        R.string.privacy_permission_camera to listOf("android.permission.CAMERA"),
        // The github build's updater (SET-7); the play build doesn't ask for these.
        R.string.privacy_permission_install to listOf(
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
        ),
    )

    val privacy = LegalDocument(
        R.string.privacy_title,
        R.string.privacy_effective,
        listOf(
            LegalSection(R.string.privacy_summary_heading, listOf(R.string.privacy_summary_body)),
            LegalSection(R.string.privacy_stored_heading, listOf(R.string.privacy_stored_body)),
            LegalSection(R.string.privacy_leaves_heading, listOf(R.string.privacy_leaves_body)),
            LegalSection(R.string.privacy_permissions_heading, permissions.keys.toList()),
            LegalSection(R.string.privacy_children_heading, listOf(R.string.privacy_children_body)),
            LegalSection(R.string.privacy_security_heading, listOf(R.string.privacy_security_body)),
            LegalSection(R.string.privacy_choices_heading, listOf(R.string.privacy_choices_body)),
            LegalSection(R.string.privacy_changes_heading, listOf(R.string.privacy_changes_body)),
            LegalSection(R.string.privacy_contact_heading, listOf(R.string.privacy_contact_body)),
        ),
    )
}
