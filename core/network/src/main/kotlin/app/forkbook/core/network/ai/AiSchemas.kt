package app.forkbook.core.network.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Each task's answer schema in its canonical form is what Gemini gets; Claude and OpenAI's strict mode need small,
 * mechanical changes. Forkcast's `MealSchema` transform, made to work on any task's schema.
 */
object AiSchemas {

    /** Claude structured outputs: no numeric bounds; `additionalProperties: false` on every object. */
    fun claude(canonical: JsonObject): JsonObject = transform(canonical, requireAll = false)

    /** OpenAI strict json_schema: also every property required (optional ones become nullable). */
    fun openAiStrict(canonical: JsonObject): JsonObject = transform(canonical, requireAll = true)

    private fun transform(node: JsonElement, requireAll: Boolean): JsonObject {
        val obj = node.jsonObject
        val props = obj["properties"]?.jsonObject
        val required = (obj["required"] as? JsonArray)?.map { (it as JsonPrimitive).content }?.toSet().orEmpty()
        return buildJsonObject {
            for ((key, value) in obj) {
                when {
                    key == "minimum" || key == "maximum" -> Unit
                    key == "properties" && props != null -> put("properties", properties(props, required, requireAll))
                    key == "required" && requireAll && props != null -> put("required", buildJsonArray { props.keys.forEach { add(JsonPrimitive(it)) } })
                    key == "items" && value is JsonObject -> put("items", transform(value, requireAll))
                    else -> put(key, value)
                }
            }
            if (obj["type"] == JsonPrimitive("object")) put("additionalProperties", false)
        }
    }

    private fun properties(props: JsonObject, required: Set<String>, requireAll: Boolean): JsonObject = buildJsonObject {
        for ((name, schema) in props) {
            val child = transform(schema, requireAll)
            put(name, if (requireAll && name !in required) nullable(child) else child)
        }
    }

    private fun nullable(schema: JsonObject): JsonObject = buildJsonObject {
        for ((k, v) in schema) {
            if (k == "type" && v is JsonPrimitive) put("type", buildJsonArray { add(v); add(JsonPrimitive("null")) }) else put(k, v)
        }
    }
}
