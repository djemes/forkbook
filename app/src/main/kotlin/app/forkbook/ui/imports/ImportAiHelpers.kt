package app.forkbook.ui.imports

import app.forkbook.core.data.ai.AiRepository
import app.forkbook.core.data.imports.ImportRepository
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch

/** Asking for permission for [profile]'s service, so [jobId] can go on. */
data class ConsentAsk(val jobId: String, val profile: AiProfile)

/** The services a card can offer ("Try with another AI service") and the one-tap backup, as they change. */
@OptIn(ExperimentalCoroutinesApi::class)
fun importAiState(ai: AiRepository, consent: ConsentRepository): Flow<ImportAiState> =
    combine(ai.profiles, consent.aiConsents) { profiles, _ -> profiles }
        .mapLatest { profiles -> ImportAiState(profiles.map { it.profile }.filter { it.enabled }, runCatching { ai.backupOffer() }.getOrNull()) }

/**
 * "Allow and continue" on an import waiting for permission: the permission sheet for the first service that hasn't got
 * it, then the import goes on. Consent stays per recipient and is recorded by [ConsentRepository] (CLAUDE.md rule 4).
 */
class ImportConsent(
    private val ai: AiRepository,
    private val consent: ConsentRepository,
    private val imports: ImportRepository,
    private val scope: CoroutineScope,
) {
    private val asking = MutableStateFlow<ConsentAsk?>(null)

    /** The permission sheet, open for a service. */
    val ask: StateFlow<ConsentAsk?> = asking.asStateFlow()

    fun request(jobId: String) = scope.launch {
        val profile = ai.profilesNow().filter { it.enabled }.firstOrNull { !consent.hasAiConsent(AiRecipient.of(it)) }
        if (profile == null) {
            // Allowed meanwhile, in Settings: nothing to ask.
            imports.retry(jobId)
        } else {
            asking.value = ConsentAsk(jobId, profile)
        }
    }

    fun allow() = scope.launch {
        val pending = asking.value ?: return@launch
        asking.value = null
        consent.allowAi(AiRecipient.of(pending.profile))
        imports.retry(pending.jobId)
    }

    fun dismiss() {
        asking.value = null
    }
}
