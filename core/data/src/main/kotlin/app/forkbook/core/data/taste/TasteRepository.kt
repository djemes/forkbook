package app.forkbook.core.data.taste

import androidx.room.withTransaction
import app.forkbook.core.data.Clock
import app.forkbook.core.data.db.ForkbookDatabase
import app.forkbook.core.data.db.TasteRuleEntity
import app.forkbook.core.data.db.TasteSignalEntity
import app.forkbook.core.data.settings.SettingsRepository
import app.forkbook.core.domain.plan.SwapWhy
import app.forkbook.core.domain.taste.FoodTerm
import app.forkbook.core.domain.taste.TasteLearner
import app.forkbook.core.domain.taste.TasteProfile
import app.forkbook.core.model.SwapReason
import app.forkbook.core.model.TasteOrigin
import app.forkbook.core.model.TasteRule
import app.forkbook.core.model.TasteSignalKind
import app.forkbook.core.model.TasteState
import app.forkbook.core.model.TasteSubject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What [TasteRepository.forget] took away, for its Undo. */
class Forgotten internal constructor(internal val rules: List<TasteRuleEntity>, internal val signals: List<TasteSignalEntity>)

/**
 * What's known about the user's taste (PLAN-15, PLAN-16, PLAN-19): what they set, and what they said yes to. It stays on
 * the phone and in backups. An allergy is never told apart from a dislike: there's only "never use".
 */
@Singleton
class TasteRepository @Inject constructor(private val db: ForkbookDatabase, settings: SettingsRepository, private val clock: Clock) {
    private val dao = db.tasteDao()

    /** Everything set and everything asked, in the order it came. An answered No stays out: there's nothing to do about it. */
    val rules: Flow<List<TasteRule>> = dao.observeRules().map { rows -> rows.map { it.toModel() }.filter { it.state != TasteState.DISMISSED } }.distinctUntilChanged()

    /** All of it, as suggestions go by it. */
    val profile: Flow<TasteProfile> = combine(rules, dao.observePlanSignals(), settings.settings) { rules, signals, set ->
        val planning = set.planning
        TasteProfile(
            rules = rules,
            diet = planning.dietRule,
            focus = planning.dietFocus,
            missing = planning.missingEquipment,
            weekdayMinutes = planning.weekdayMinutes,
            weekendMinutes = planning.weekendMinutes,
            skips = signals.filter { it.kind == TasteSignalKind.SKIPPED }.mapNotNull { it.recipeId }.groupingBy { it }.eachCount(),
            swappedAt = signals.filter { it.kind == TasteSignalKind.SWAPPED }.mapNotNull { s -> s.recipeId?.let { it to s.at } }.toMap(),
        )
    }.distinctUntilChanged()

    /** The user's own word on a food, cuisine or type; it replaces what was there. A typed "peanuts" is the quick pick. */
    suspend fun set(rule: TasteRule) = db.withTransaction {
        val typed = rule.subject == TasteSubject.FOOD && rule.foodGroup == null
        val value = if (typed) FoodTerm.groupNamed(rule.value)?.let(TasteRule::groupValue) ?: rule.value.trim() else rule.value
        if (value.isEmpty()) return@withTransaction
        dao.upsertRules(listOf(rule.copy(value = value).toEntity(clock.now())))
        learn()
    }

    /** Takes [rule] off. One the user said yes to is remembered as a No, or it would be asked again at once. */
    suspend fun remove(rule: TasteRule) = db.withTransaction {
        if (rule.origin == TasteOrigin.LEARNED) dao.upsertRules(listOf(rule.copy(state = TasteState.DISMISSED).toEntity(clock.now()))) else dao.deleteRules(listOf(rule.id))
    }

    /** "Suggest it less?": Yes or No. */
    suspend fun answer(rule: TasteRule, yes: Boolean) =
        dao.upsertRules(listOf(rule.copy(state = if (yes) TasteState.ACTIVE else TasteState.DISMISSED).toEntity(clock.now())))

    /** Takes back an [answer]: the question is there again. */
    suspend fun ask(rule: TasteRule) = dao.upsertRules(listOf(rule.copy(state = TasteState.SUGGESTED).toEntity(clock.now())))

    /** "Forget what Forkbook noticed": swaps, skips and what came of them. What the user set and ratings stay. */
    suspend fun forget(): Forgotten = db.withTransaction {
        val gone = Forgotten(dao.rules().filter { it.origin == TasteOrigin.LEARNED }, dao.planSignals())
        dao.deleteRules(gone.rules.map { it.id })
        gone.signals.map { it.id }.chunked(CHUNK).forEach { dao.deleteSignals(it) }
        gone
    }

    suspend fun restore(gone: Forgotten) = db.withTransaction {
        dao.upsertRules(gone.rules)
        dao.upsertSignals(gone.signals)
    }

    internal suspend fun swapped(recipeId: String, title: String, why: SwapWhy) {
        val food = why.food.takeIf { why.reason == SwapReason.INGREDIENT }
        dao.upsertSignals(listOf(TasteSignalEntity(UUID.randomUUID().toString(), recipeId, title, TasteSignalKind.SWAPPED, food, why.reason?.name, clock.now())))
        learn()
    }

    internal suspend fun chosen(recipeId: String, title: String) =
        dao.upsertSignals(listOf(TasteSignalEntity(UUID.randomUUID().toString(), recipeId, title, TasteSignalKind.CHOSEN, null, null, clock.now())))

    /** One for each planned meal, so skipping it twice counts once and putting it back takes it away. */
    internal suspend fun skipped(entryId: String, recipeId: String, title: String, skipped: Boolean) {
        val id = "skipped:$entryId"
        if (skipped) dao.upsertSignals(listOf(TasteSignalEntity(id, recipeId, title, TasteSignalKind.SKIPPED, null, null, clock.now()))) else dao.deleteSignals(listOf(id))
    }

    /** Asks what there is to ask now, and takes back questions whose reason is gone. */
    internal suspend fun learn() {
        val rows = dao.rules()
        val disliked = dao.planSignals().filter { it.kind == TasteSignalKind.SWAPPED && it.reason == SwapReason.INGREDIENT.name }.mapNotNull { it.value }
        val asked = TasteLearner.suggestions(disliked, rows.map { it.toModel() })
        val open = rows.filter { it.state == TasteState.SUGGESTED }.associateBy { it.id }
        dao.deleteRules((open.keys - asked.map { it.id }.toSet()).toList())
        dao.upsertRules(asked.filter { open[it.id]?.evidence != it.evidence }.map { it.toEntity(clock.now()) })
    }

    private companion object {
        /** SQLite caps the number of bound arguments. */
        const val CHUNK = 500
    }
}

internal fun TasteRuleEntity.toModel() = TasteRule(kind, subject, value, origin, state, evidence)

internal fun TasteRule.toEntity(now: Long) = TasteRuleEntity(id, kind, subject, value, origin, state, evidence, now)
