package app.forkbook.core.data.secrets

import android.content.Context
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Names of stored secrets. Stored by name, so never rename an entry; add new ones at the end.
 * Values are never logged, put in the JSON export or Android backup (CLAUDE.md rule 6).
 */
enum class SecretName {
    /** FoodData Central, for online search (SET-4). */
    USDA_API_KEY,

    /** YouTube Data API, for video descriptions in imports (SET-4, used from Phase 4). */
    YOUTUBE_API_KEY,

    /**
     * The backup password (Phase 7.2), as in Forkcast: every backup is encrypted with it. Per phone: never inside a
     * backup file (BackupSecrets leaves it out), and never trimmed, so it opens exactly what it locked.
     */
    BACKUP_PASSWORD,
}

/**
 * Names once stored and no longer used, deleted from the store when the app starts. `GITHUB_TOKEN` was Settings › Updates'
 * token while the repository was private (until Phase 8.13); the updater is tokenless now, as Forkcast's.
 */
internal val RETIRED_SECRETS = setOf("GITHUB_TOKEN")

/**
 * API keys at rest, ported from Forkcast: one file, `files/secrets/store.bin`, encrypted with Tink
 * AES-256-GCM whose keyset is itself wrapped by an Android Keystore master key. Both the file and the
 * keyset prefs (`secrets.xml`) are excluded from Android backup, so a restored phone starts with no keys.
 * Forkbook keeps its own keys; it never reads Forkcast's (SET-3).
 */
@Suppress("TooManyFunctions") // One read and one write per kind of secret, plus the whole store for backups.
class SecretStore(
    private val file: File,
    private val aeadProvider: () -> Aead,
    private val io: CoroutineDispatcher,
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = MapSerializer(String.serializer(), String.serializer())
    private val aead by lazy { aeadProvider() }

    private val _present = MutableStateFlow<Set<SecretName>>(emptySet())

    /** Which secrets exist (never their values), for settings screens. */
    val present: StateFlow<Set<SecretName>> = _present.asStateFlow()

    private val _aiKeysPresent = MutableStateFlow<Set<String>>(emptySet())

    /** Profile ids of AI services that have a saved key (never the keys). */
    val aiKeysPresent: StateFlow<Set<String>> = _aiKeysPresent.asStateFlow()

    suspend fun get(name: SecretName): String? = read(name.name)

    suspend fun set(name: SecretName, value: String?) = write(name.name, value)

    /** The key of an AI service (SET-3), stored under `ai:<profileId>` as in Forkcast. */
    suspend fun aiKey(profileId: String): String? = read(AI_PREFIX + profileId)

    suspend fun setAiKey(profileId: String, value: String?) = write(AI_PREFIX + profileId, value)

    private suspend fun read(entry: String): String? = withContext(io) { mutex.withLock { readAll()[entry] } }

    private suspend fun write(entry: String, value: String?) = withContext(io) {
        mutex.withLock {
            val all = readAll().toMutableMap()
            when {
                value.isNullOrBlank() -> all.remove(entry)
                entry == SecretName.BACKUP_PASSWORD.name -> all[entry] = value
                else -> all[entry] = value.trim()
            }
            persist(all)
        }
    }

    /** Every secret by its stored name, for a backup's `secrets.json` ([app.forkbook.core.data.backup.BackupSecrets]). */
    internal suspend fun exportAll(): Map<String, String> = withContext(io) { mutex.withLock { readAll() } }

    /** Replaces every secret (a restore). */
    internal suspend fun replaceAll(values: Map<String, String>) = withContext(io) {
        mutex.withLock { persist(values.filterValues { it.isNotBlank() }) }
    }

    /** Loads presence at startup, and deletes [RETIRED_SECRETS]. */
    suspend fun refresh() = withContext(io) {
        mutex.withLock {
            val all = readAll()
            if (all.keys.any { it in RETIRED_SECRETS }) persist(all - RETIRED_SECRETS) else publish(all)
        }
    }

    private fun persist(all: Map<String, String>) {
        file.parentFile?.mkdirs()
        val bytes = json.encodeToString(serializer, all).encodeToByteArray()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeBytes(aead.encrypt(bytes, ASSOCIATED_DATA))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        publish(all)
    }

    private fun publish(all: Map<String, String>) {
        _present.value = all.keys.mapNotNull { key -> SecretName.entries.firstOrNull { it.name == key } }.toSet()
        _aiKeysPresent.value = all.keys.filter { it.startsWith(AI_PREFIX) }.map { it.removePrefix(AI_PREFIX) }.toSet()
    }

    private fun readAll(): Map<String, String> {
        if (!file.exists()) return emptyMap()
        return try {
            json.decodeFromString(serializer, aead.decrypt(file.readBytes(), ASSOCIATED_DATA).decodeToString())
        } catch (_: java.security.GeneralSecurityException) {
            // Keyset lost (e.g. restored onto a new phone): the old file can't be read. Start clean, but keep
            // the file aside rather than deleting it, in case the Keystore only hiccupped.
            file.renameTo(File(file.parentFile, file.name + ".unreadable"))
            emptyMap()
        }
    }

    companion object {
        private val ASSOCIATED_DATA = "forkbook-secrets-v1".encodeToByteArray()
        private const val KEYSET_NAME = "forkbook_secrets_keyset"
        private const val AI_PREFIX = "ai:"

        /** Must match the exclusion in data_extraction_rules.xml / backup_rules.xml. */
        const val KEYSET_PREFS = "secrets"
        private const val MASTER_KEY_URI = "android-keystore://forkbook_secrets_master"

        fun androidAead(context: Context): Aead {
            AeadConfig.register()
            return AndroidKeysetManager.Builder()
                .withSharedPref(context, KEYSET_NAME, KEYSET_PREFS)
                .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
                .withMasterKeyUri(MASTER_KEY_URI)
                .build()
                .keysetHandle
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
        }

        /** Must match the `secrets/` exclusion in the backup rules. */
        fun secretsFile(context: Context) = File(File(context.filesDir, "secrets"), "store.bin")
    }
}
