package app.forkbook.core.data.imports

import app.forkbook.core.model.RecipeDraft
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** How `import_job`'s JSON columns are written: drafts, candidates and attempts. Unknown keys are ignored on read. */
internal val DraftJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/** A draft as a JSON object, for a backup's recipes waiting for review (Phase 8.12). */
internal fun draftToJson(draft: RecipeDraft): JsonObject = DraftJson.encodeToJsonElement(RecipeDraft.serializer(), draft).jsonObject

/** A backup's draft; null when it can't be read (a newer app's value this one doesn't know). */
internal fun draftFromJson(json: JsonObject): RecipeDraft? = runCatching { DraftJson.decodeFromJsonElement(RecipeDraft.serializer(), json) }.getOrNull()

/** A stored draft, or null when there's none or it can't be read. */
internal fun decodeDraft(json: String?): RecipeDraft? = json?.let { runCatching { DraftJson.decodeFromString(RecipeDraft.serializer(), it) }.getOrNull() }
