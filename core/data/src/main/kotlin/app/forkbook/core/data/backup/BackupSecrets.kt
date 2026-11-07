package app.forkbook.core.data.backup

import app.forkbook.core.data.secrets.RETIRED_SECRETS
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The saved keys inside a backup (owner, 2026-10-31, as Forkcast; CLAUDE.md rule 6): the AI services' keys, the USDA
 * key and the YouTube key, in the backup's `secrets.json`. Never the backup password itself (it opens the file), the
 * GitHub token (CLAUDE.md rule 6), or anything else per phone.
 */
@Singleton
class BackupSecrets @Inject constructor(private val store: SecretStore) {

    suspend fun forBackup(): Map<String, String> = store.exportAll().filterKeys { it !in perPhone }

    /**
     * After a restore: [REPLACE][ImportMode.REPLACE] makes the file's keys this phone's (keeping the backup password);
     * [MERGE][ImportMode.MERGE] adds only keys this phone doesn't have.
     */
    suspend fun restore(keys: Map<String, String>, mode: ImportMode) {
        val incoming = keys.filterKeys { it !in perPhone }
        if (incoming.isEmpty() && mode == ImportMode.MERGE) return
        val local = store.exportAll()
        val result = when (mode) {
            ImportMode.REPLACE -> local.filterKeys { it in perPhone } + incoming
            ImportMode.MERGE -> incoming + local
        }
        if (result != local) store.replaceAll(result)
    }

    companion object {
        /** Never inside a backup or taken from one: the backup password, and names no longer used. */
        private val perPhone = setOf(SecretName.BACKUP_PASSWORD.name) + RETIRED_SECRETS
        private val serializer = MapSerializer(String.serializer(), String.serializer())

        fun encode(keys: Map<String, String>): String = BackupJson.encodeToString(serializer, keys)

        /** An unreadable or missing `secrets.json` restores no keys rather than failing the restore. */
        fun decode(text: String?): Map<String, String> =
            text?.let { runCatching { BackupJson.decodeFromString(serializer, it) }.getOrNull() }.orEmpty()
    }
}
