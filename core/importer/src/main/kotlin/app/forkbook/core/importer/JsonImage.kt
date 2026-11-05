package app.forkbook.core.importer

import java.util.Base64

/**
 * A recipe JSON's `image` (Phase 8.8): a link to fetch, the picture itself as a data URI or plain base64, or the name of
 * a file beside the JSON in a zip. The bytes are only checked here; Android decodes and saves them again later, as it
 * does every picture, so nothing from the file is kept as it came.
 */
sealed interface JsonImage {
    data class Web(val url: String) : JsonImage

    /** JPEG, PNG or WebP bytes, at most [MAX_BYTES]. */
    class Inline(val bytes: ByteArray) : JsonImage

    /** A file's name in the zip it came in, as written. */
    data class Named(val name: String) : JsonImage

    /** Picture data that can't be used: broken base64, too big, or not a JPEG, PNG or WebP. */
    data object Broken : JsonImage

    companion object {
        /** A photo from a phone is a few MB; past this a picture isn't read (owner, 2026-11-05). */
        const val MAX_BYTES = 15 * 1024 * 1024

        /** Base64 for [MAX_BYTES], with room for line breaks. */
        private const val MAX_BASE64_CHARS = MAX_BYTES / 3 * 4 + 1_000_000

        /** Shorter than this, a string without a scheme is a name, not base64. */
        private const val MIN_BASE64_CHARS = 200

        private val DATA_URI = Regex("^data:([a-z0-9.+/-]*)(;[a-z0-9=._-]+)*;base64,", RegexOption.IGNORE_CASE)
        private val FILE_NAME = Regex("(?i)^[^:?*\"<>|]{1,255}\\.(jpe?g|png|webp)$")

        /** What [value] is; null when it's none of these (an empty field, a relative link, a word). */
        fun of(value: String?): JsonImage? {
            val text = value?.trim().orEmpty()
            return when {
                text.isEmpty() -> null
                text.startsWith("https://", ignoreCase = true) || text.startsWith("http://", ignoreCase = true) -> Web(text)
                text.startsWith("data:", ignoreCase = true) -> dataUri(text)
                text.length >= MIN_BASE64_CHARS && text.all(::isBase64) -> decode(text)
                FILE_NAME.matches(text) && !text.contains("://") -> Named(text)
                else -> null
            }
        }

        /** A character base64 may hold, in its plain or URL-safe alphabet, or a line break. Checked one by one: a picture is millions. */
        private fun isBase64(c: Char): Boolean = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "+/=_-" || c.isWhitespace()

        private fun dataUri(text: String): JsonImage {
            val head = DATA_URI.find(text) ?: return Broken
            return decode(text.substring(head.range.last + 1))
        }

        private fun decode(base64: String): JsonImage {
            if (base64.length > MAX_BASE64_CHARS) return Broken
            val clean = base64.filterNot { it.isWhitespace() }
            val bytes = runCatching {
                if (clean.contains('-') || clean.contains('_')) Base64.getUrlDecoder().decode(clean) else Base64.getDecoder().decode(clean)
            }.getOrNull() ?: return Broken
            return if (bytes.size <= MAX_BYTES && ImageType.of(bytes) != null) Inline(bytes) else Broken
        }
    }
}

/** The picture types a recipe file's pictures may be, known by their first bytes, never by a name or a declared type. */
enum class ImageType {
    JPEG,
    PNG,
    WEBP,
    ;

    companion object {
        private const val WEBP_HEAD = 12

        fun of(bytes: ByteArray): ImageType? = when {
            bytes.startsWith(0xFF, 0xD8, 0xFF) -> JPEG
            bytes.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
            bytes.size >= WEBP_HEAD && bytes.startsWith(0x52, 0x49, 0x46, 0x46) && bytes.copyOfRange(8, WEBP_HEAD).decodeToString() == "WEBP" -> WEBP
            else -> null
        }

        private fun ByteArray.startsWith(vararg head: Int): Boolean = size >= head.size && head.indices.all { this[it] == head[it].toByte() }
    }
}
