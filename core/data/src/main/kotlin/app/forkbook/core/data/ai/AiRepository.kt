package app.forkbook.core.data.ai

import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.AiDao
import app.forkbook.core.data.db.AiProfileEntity
import app.forkbook.core.data.db.UsageRecordEntity
import app.forkbook.core.data.secrets.SecretStore
import app.forkbook.core.data.settings.AiSettings
import app.forkbook.core.data.settings.ConsentRepository
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.model.AiProfile
import app.forkbook.core.model.AiRecipient
import app.forkbook.core.model.ProviderId
import app.forkbook.core.model.TierLabel
import app.forkbook.core.network.ai.AiChain
import app.forkbook.core.network.ai.AiDefaults
import app.forkbook.core.network.ai.AiError
import app.forkbook.core.network.ai.AiProvider
import app.forkbook.core.network.ai.AiProviderFactory
import app.forkbook.core.network.ai.AiRequest
import app.forkbook.core.network.ai.AiResult
import app.forkbook.core.network.ai.ConnectionReport
import app.forkbook.core.network.ai.ModelInfo
import app.forkbook.core.network.ai.Price
import app.forkbook.core.network.ai.QuotaWindows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** A profile as Settings › AI services shows it. */
data class AiProfileStatus(val profile: AiProfile, val hasKey: Boolean, val usedToday: Int)

/** "Add backup model": [model] on the key of [fromProfileName] (Gemini's separate free limit per model). */
data class BackupOffer(val fromProfileId: String, val fromProfileName: String, val model: String, val name: String)

/** What the user enters when adding or editing a profile. */
data class AiProfileDraft(
    val id: String?,
    val name: String,
    val provider: ProviderId,
    val model: String,
    val baseUrl: String?,
    val tierLabel: TierLabel,
)

/**
 * What [AiRepository.deleteProfile] removed, kept by the screen for Undo. The key stays in memory only for the Undo
 * window and never prints ([toString] leaves it out).
 */
class DeletedAiProfile(val id: String, val name: String, val position: Int, val key: String?) {
    override fun toString() = "DeletedAiProfile(id=$id, position=$position)"
}

/** Usage for one model in a month (DSC-11). */
data class ModelUsage(
    val model: String,
    val provider: ProviderId,
    val answers: Int,
    val requests: Int,
    val inputTokens: Long,
    val outputTokens: Long,
    /** Null when no price is known for the model. */
    val costUsd: Double?,
)

data class MonthUsage(val month: YearMonth, val models: List<ModelUsage>) {
    val answers: Int get() = models.sumOf { it.answers }
    val inputTokens: Long get() = models.sumOf { it.inputTokens }
    val outputTokens: Long get() = models.sumOf { it.outputTokens }
    val costUsd: Double get() = models.sumOf { it.costUsd ?: 0.0 }
}

/**
 * Settings › AI services' data, ported from Forkcast's `AiRepository`: the profiles in their order, their keys, tests,
 * the one-tap backup model, and usage with prices. Nothing reaches a service without the user's permission for its
 * recipient (CLAUDE.md rule 4): every network path below checks it here, not in the UI.
 */
@Singleton
@Suppress("TooManyFunctions") // Forkcast's AiRepository, one function per action on the settings screens.
class AiRepository @Inject constructor(
    private val dao: AiDao,
    private val secrets: SecretStore,
    private val factory: AiProviderFactory,
    val defaults: AiDefaults,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val consent: ConsentRepository,
) {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private fun allowed(provider: ProviderId, baseUrl: String?): Boolean = consent.hasAiConsent(AiRecipient.of(provider, baseUrl))

    /** Deferred so the usage window is worked out when a screen subscribes, not once per process. */
    val profiles: Flow<List<AiProfileStatus>> = flow {
        // Which keys exist is only known after the encrypted file was read once (Forkcast, 2026-10-19).
        secrets.refresh()
        val today = now().atZone(zone).toLocalDate()
        val usage = dao.observeUsage(today.minusDays(2).toString(), today.plusDays(2).toString())
        emitAll(
            combine(dao.observeProfiles(), secrets.aiKeysPresent, usage) { rows, keys, records ->
                rows.map { row ->
                    val p = row.toModel()
                    val day = quotaDay(p.provider).toString()
                    val used = records.filter { it.profileId == p.id && it.day == day }.sumOf { it.requests }
                    AiProfileStatus(p, row.id in keys, used)
                }
            },
        )
    }

    suspend fun profilesNow(): List<AiProfile> = dao.profiles().map { it.toModel() }

    suspend fun profile(id: String): AiProfile? = dao.profile(id)?.takeIf { it.deletedAt == null }?.toModel()

    /** Creates or updates; [key] null leaves the stored key unchanged, blank clears it. */
    suspend fun saveProfile(draft: AiProfileDraft, key: String?): String {
        val now = clock.now()
        val existing = draft.id?.let { dao.profile(it) }
        val id = existing?.id ?: UUID.randomUUID().toString()
        val order = existing?.sortOrder ?: ((dao.profiles().maxOfOrNull { it.sortOrder } ?: -1) + 1)
        // A new key, or a changed model, gets a fresh start.
        val fresh = key != null || existing?.model != draft.model
        dao.upsertProfile(
            AiProfileEntity(
                id = id,
                name = draft.name.trim().ifBlank { defaults.displayName(draft.model) },
                provider = draft.provider,
                model = draft.model.trim(),
                baseUrl = draft.baseUrl?.trim()?.takeIf { it.isNotBlank() && draft.provider == ProviderId.OPENAI_COMPAT },
                tierLabel = draft.tierLabel,
                sortOrder = order,
                enabled = existing?.enabled ?: true,
                needsAttention = !fresh && existing?.needsAttention == true,
                cooldownUntil = if (fresh) null else existing?.cooldownUntil,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
            ),
        )
        if (key != null) secrets.setAiKey(id, key)
        return id
    }

    /**
     * Deletes the profile and its key. The profiles after it move up one place, so the order stays 1, 2, 3…
     * Returns what [restoreProfile] needs for Undo.
     */
    suspend fun deleteProfile(id: String): DeletedAiProfile? {
        val p = dao.profile(id)?.takeIf { it.deletedAt == null } ?: return null
        val now = clock.now()
        val position = dao.profiles().indexOfFirst { it.id == id }
        val deleted = DeletedAiProfile(id, p.name, position, secrets.aiKey(id))
        dao.upsertProfile(p.copy(deletedAt = now, updatedAt = now))
        secrets.setAiKey(id, null)
        renumber(dao.profiles(), now)
        return deleted
    }

    /** Undo for [deleteProfile]: back at its old place, with its key. */
    suspend fun restoreProfile(deleted: DeletedAiProfile) {
        val p = dao.profile(deleted.id) ?: return
        val now = clock.now()
        val others = dao.profiles().filterNot { it.id == deleted.id }.toMutableList()
        others.add(deleted.position.coerceIn(0, others.size), p.copy(deletedAt = null, updatedAt = now))
        renumber(others, now)
        if (deleted.key != null) secrets.setAiKey(deleted.id, deleted.key)
    }

    /** The saved key, for the show and copy buttons on the profile screen. Never log it. */
    suspend fun savedKey(id: String): String? = secrets.aiKey(id)

    /** Writes sortOrder 0, 1, 2… in list order (no gaps after a delete or restore). */
    private suspend fun renumber(inOrder: List<AiProfileEntity>, now: Long) {
        dao.upsertProfiles(inOrder.mapIndexed { i, row -> if (row.sortOrder == i) row else row.copy(sortOrder = i, updatedAt = now) })
    }

    suspend fun reorder(idsInOrder: List<String>) {
        val now = clock.now()
        val byId = dao.profiles().associateBy { it.id }
        dao.upsertProfiles(idsInOrder.mapIndexedNotNull { i, id -> byId[id]?.copy(sortOrder = i, updatedAt = now) })
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        val p = dao.profile(id) ?: return
        dao.upsertProfile(p.copy(enabled = enabled, updatedAt = clock.now()))
    }

    /** The same key in another profile (e.g. Flash on the free Gemini key). */
    suspend fun copyKey(fromId: String, toId: String) {
        secrets.setAiKey(toId, secrets.aiKey(fromId))
        dao.setNeedsAttention(toId, false, clock.now())
    }

    suspend fun test(id: String): Result<ConnectionReport> {
        val profile = profile(id) ?: return Result.failure(AiError.InvalidRequest("profile not found"))
        if (!allowed(profile.provider, profile.baseUrl)) return Result.failure(AiError.NoConsent())
        val result = factory.create(profile).testConnection()
        val error = result.exceptionOrNull() as? AiError
        val now = clock.now()
        when (error) {
            null -> {
                dao.setNeedsAttention(id, false, now)
                dao.setCooldown(id, null, now)
            }
            is AiError.InvalidKey -> dao.setNeedsAttention(id, true, now)
            else -> Unit
        }
        recordUsage(profile, profile.model, error, answered = false, inputTokens = 0, outputTokens = 0)
        return result
    }

    /** Tests a key before anything is saved (the setup guide): nothing is stored or counted. */
    suspend fun testKey(provider: ProviderId, model: String, key: String): Result<ConnectionReport> {
        if (!allowed(provider, null)) return Result.failure(AiError.NoConsent())
        return factory.create(draftProfile(provider, null, null).copy(model = model), keyOverride = key).testConnection()
    }

    /** Lists models with a saved profile's key, or with a key typed but not saved yet. */
    suspend fun listModels(provider: ProviderId, baseUrl: String?, profileId: String?, draftKey: String?): Result<List<ModelInfo>> {
        if (!allowed(provider, baseUrl)) return Result.failure(AiError.NoConsent())
        val temp = draftProfile(provider, baseUrl, profileId)
        val p = if (draftKey != null) factory.create(temp, keyOverride = draftKey) else factory.create(temp)
        return p.listModels().map { list -> list.sortedBy { it.displayName } }
    }

    private fun draftProfile(provider: ProviderId, baseUrl: String?, profileId: String?) = AiProfile(
        id = profileId ?: "draft", name = "", provider = provider, model = "", baseUrl = baseUrl,
        tierLabel = TierLabel.UNKNOWN, order = 0, enabled = true, needsAttention = false, cooldownUntil = null,
    )

    /** Without the user's permission for the profile's recipient, every call fails with [AiError.NoConsent] and sends nothing. */
    fun providerFor(profile: AiProfile): AiProvider = if (allowed(profile.provider, profile.baseUrl)) factory.create(profile) else NotAllowed(profile.provider)

    /**
     * The one-tap backup (Forkcast, 2026-10-23): with exactly one Gemini profile and no profile on its backup model,
     * the backup model on the same key, second in the order. Null when not offered.
     */
    suspend fun backupOffer(): BackupOffer? {
        val gemini = dao.profiles().filter { it.provider == ProviderId.GEMINI }
        val backup = defaults.provider(ProviderId.GEMINI).backupModel ?: return null
        val source = gemini.singleOrNull()?.takeIf { it.model != backup } ?: return null
        if (secrets.aiKey(source.id).isNullOrBlank()) return null
        return BackupOffer(source.id, source.name, backup, defaults.displayName(backup))
    }

    /** Creates the [backupOffer] profile; returns its id, or null if it isn't offered any more. */
    suspend fun addBackupModel(): String? {
        val offer = backupOffer() ?: return null
        val source = dao.profile(offer.fromProfileId) ?: return null
        val id = saveProfile(AiProfileDraft(null, offer.name, ProviderId.GEMINI, offer.model, null, source.tierLabel), key = null)
        copyKey(source.id, id)
        // Right after the profile it backs up.
        val order = dao.profiles().map { it.id }.filterNot { it == id }.toMutableList()
        order.add((order.indexOf(source.id) + 1).coerceIn(0, order.size), id)
        reorder(order)
        return id
    }

    /** Persists what a chain run learned: cooldowns, rejected keys, usage. */
    suspend fun recordAttempts(attempts: List<AiChain.Attempt>) {
        val now = clock.now()
        for (a in attempts) {
            if (a.needsAttention) dao.setNeedsAttention(a.profile.id, true, now)
            if (a.cooldownUntil != null) dao.setCooldown(a.profile.id, a.cooldownUntil, now)
            recordUsage(
                a.profile, a.usage?.model ?: a.profile.model, a.error, answered = a.error == null,
                inputTokens = a.usage?.inputTokens?.toLong() ?: 0, outputTokens = a.usage?.outputTokens?.toLong() ?: 0,
            )
        }
    }

    fun monthUsage(month: YearMonth): Flow<MonthUsage> = combine(
        dao.observeUsage(month.atDay(1).toString(), month.atEndOfMonth().toString()),
        dao.observeProfiles(),
        settings.settings.map { it.ai.priceOverrides },
    ) { rows, profiles, overrides ->
        val freeProfiles = profiles.filter { it.tierLabel == TierLabel.FREE }.map { it.id }.toSet()
        val priceDay = minOf(month.atEndOfMonth(), now().atZone(zone).toLocalDate())
        val models = rows.groupBy { it.model }.map { (model, list) ->
            val price = overrides[model]?.let { Price(it.inputPerM, it.outputPerM) } ?: defaults.price(model, priceDay)
            // Free-tier Gemini usage costs nothing; only paid (or unknown) keys are priced.
            val paid = list.filterNot { it.profileId in freeProfiles }
            val cost = price?.cost(paid.sumOf { it.inputTokens }, paid.sumOf { it.outputTokens })
            ModelUsage(model, list.first().provider, list.sumOf { it.answers }, list.sumOf { it.requests }, list.sumOf { it.inputTokens }, list.sumOf { it.outputTokens }, cost)
        }.sortedByDescending { it.requests }
        MonthUsage(month, models)
    }

    private suspend fun recordUsage(profile: AiProfile, model: String, error: AiError?, answered: Boolean, inputTokens: Long, outputTokens: Long) {
        val day = quotaDay(profile.provider).toString()
        val now = clock.now()
        val old = dao.usage(day, profile.id, model)
        val limited = error is AiError.RateLimited || error is AiError.QuotaExhausted
        dao.upsertUsage(
            UsageRecordEntity(
                id = old?.id ?: "$day|${profile.id}|$model",
                day = day,
                profileId = profile.id,
                provider = profile.provider,
                model = model,
                requests = (old?.requests ?: 0) + 1,
                answers = (old?.answers ?: 0) + if (answered) 1 else 0,
                rateLimited = (old?.rateLimited ?: 0) + if (limited) 1 else 0,
                failures = (old?.failures ?: 0) + if (error != null && !limited) 1 else 0,
                inputTokens = (old?.inputTokens ?: 0) + inputTokens,
                outputTokens = (old?.outputTokens ?: 0) + outputTokens,
                createdAt = old?.createdAt ?: now,
                updatedAt = now,
            ),
        )
    }

    /** "Used today" follows the service's quota day: Pacific for Gemini, local otherwise. */
    private fun quotaDay(provider: ProviderId): LocalDate =
        if (provider == ProviderId.GEMINI) QuotaWindows.pacificDay(now()) else now().atZone(zone).toLocalDate()

    private fun now(): Instant = Instant.ofEpochMilli(clock.now())
}

/** Settings › AI services' switches and remembered tests, written through [SettingsRepository]. */
suspend fun SettingsRepository.updateAi(transform: (AiSettings) -> AiSettings) = update { it.copy(ai = transform(it.ai)) }

/** Stands in for a service the user hasn't allowed: answers every call without sending anything. */
private class NotAllowed(override val providerId: ProviderId) : AiProvider {
    override suspend fun listModels(): Result<List<ModelInfo>> = Result.failure(AiError.NoConsent())

    override suspend fun testConnection(): Result<ConnectionReport> = Result.failure(AiError.NoConsent())

    override suspend fun <O> run(request: AiRequest<O>): Result<AiResult<O>> = Result.failure(AiError.NoConsent())
}

internal fun AiProfileEntity.toModel() = AiProfile(
    id = id, name = name, provider = provider, model = model, baseUrl = baseUrl, tierLabel = tierLabel,
    order = sortOrder, enabled = enabled, needsAttention = needsAttention, cooldownUntil = cooldownUntil,
)
