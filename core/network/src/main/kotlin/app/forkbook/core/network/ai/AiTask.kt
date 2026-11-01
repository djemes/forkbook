package app.forkbook.core.network.ai

import kotlinx.serialization.json.JsonObject

/**
 * One kind of AI request (planning/ARCHITECTURE.md §6): its instructions, the schema its answer must follow, the
 * text it builds from its input, and how it reads the answer. Each task keeps a prompt [version] that is recorded
 * with every result and is part of the cache key, so a new prompt never reuses an old answer.
 *
 * What a task may put in its text is limited by CLAUDE.md rule 4: recipe text, ingredients, the user's request and
 * a meal's targets. Never body or health data.
 */
interface AiTask<I, O> {
    /** Stable id, e.g. "parse_recipe". */
    val id: String

    /** e.g. "parse-recipe-v1". */
    val version: String

    val system: String

    val schema: JsonObject

    fun userText(input: I): String

    /** A smaller answer cap than the default, for a task whose answer is short. Never above the default. */
    val maxOutputTokens: Int? get() = null

    /** Reads the model's JSON; throws [AiError.BadResponse] when the answer can't be used, never anything else. */
    fun parse(json: String): AiParsed<O>
}

/** The request a provider sends for [input] to [model]. */
fun <I, O> AiTask<I, O>.request(input: I, model: String, onSent: (() -> Unit)? = null): AiRequest<O> =
    AiRequest(id, system, userText(input), schema, model, ::parse, onSent, maxOutputTokens)

/** The words of the tiny request Test sends: no recipe, nothing about the user. */
const val TEST_TEXT = "Reply with the single word: ok"
