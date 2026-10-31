package app.forkbook.core.model

/** The Terms of Use and Disclaimer as accepted on this phone. Never in backups. */
data class AgreementAcceptance(val version: Int, val acceptedAt: Long, val appVersion: String)
