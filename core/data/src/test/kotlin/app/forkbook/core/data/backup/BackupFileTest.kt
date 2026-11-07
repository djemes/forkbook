package app.forkbook.core.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.forkbook.core.data.secrets.SecretName
import app.forkbook.core.data.secrets.SecretStore
import com.google.common.truth.Truth.assertThat
import com.google.crypto.tink.Aead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.ConscryptMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A secret store in [dir] under the app's files; the app's own encryption is Keystore-backed, a pass-through is enough here. */
internal fun testSecretStore(context: Context, dir: String): SecretStore =
    SecretStore(File(context.filesDir, "$dir/store.bin"), { PlainAead }, Dispatchers.Unconfined)

private object PlainAead : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray) = plaintext.reversedArray()

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray) = ciphertext.reversedArray()
}

// As in BackupCryptoTest: the JDK's own AES-GCM, not Robolectric's Conscrypt.
@ConscryptMode(ConscryptMode.Mode.OFF)
@RunWith(AndroidJUnit4::class)
class BackupFileTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val archive = CoverArchive(context)
    private val store = testSecretStore(context, "secrets-file-test")
    private val now = Instant.parse("2026-10-24T10:00:00Z").toEpochMilli()
    private val file = BackupFile(FixedExport, archive, BackupSecrets(store), "1.0.0") { now }.also {
        it.kdf = FAST
        it.zone = ZoneId.of("America/New_York")
    }
    private val password = "a long backup password".toCharArray()
    private val covers get() = File(context.filesDir, "covers")

    @Before fun aCoverOnThisPhone() {
        covers.deleteRecursively()
        File(covers, "aaaa-1111.jpg").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        File(covers, "dddd-4444.jpg").writeBytes(byteArrayOf(4, 5))
    }

    @After fun tearDown() {
        File(context.filesDir, "secrets-file-test").deleteRecursively()
        covers.deleteRecursively()
        runBlocking { archive.discardStaged() }
    }

    private suspend fun backup(pw: CharArray? = null): ByteArray {
        val out = ByteArrayOutputStream()
        val written = file.write(out, pw)
        assertThat(written).isEqualTo(out.size().toLong())
        return out.toByteArray()
    }

    @Test fun plainBackupCarriesManifestJsonCoversAndKeys() = runTest {
        store.setAiKey("p1", "sk-test-key")
        store.set(SecretName.BACKUP_PASSWORD, "never inside")
        // A name no longer used (the updater's token until 8.13) never travels either.
        store.replaceAll(store.exportAll() + ("GITHUB_TOKEN" to "never inside either"))
        val opened = file.open(backup().inputStream(), null) as OpenedBackupFile.Ok
        assertThat(BackupJson.decodeFromString(ForkbookExport.serializer(), opened.json)).isEqualTo(FixedExport.export)
        // The recipe's cover and the picture of the recipe waiting for review.
        assertThat(opened.covers).isEqualTo(2)
        assertThat(opened.encrypted).isFalse()
        // Keys travel with the backup (owner, 2026-10-31), never the backup password or a retired name.
        assertThat(opened.secrets).containsExactly("ai:p1", "sk-test-key")
        assertThat(opened.manifest).isEqualTo(
            BackupManifest(appVersion = "1.0.0", schemaVersion = ForkbookExport.SCHEMA_VERSION, createdAt = "2026-10-24T10:00:00Z", recipes = 1, covers = 2, keys = 1, reviews = 1),
        )
    }

    @Test fun aRestoredCoverJoinsTheCoversOnlyWhenARecipeUsesIt() = runTest {
        val bytes = backup()
        covers.deleteRecursively()
        file.open(bytes.inputStream(), null) as OpenedBackupFile.Ok
        archive.commitStaged(inUse = emptyList())
        assertThat(File(covers, "aaaa-1111.jpg").exists()).isFalse()

        file.open(bytes.inputStream(), null) as OpenedBackupFile.Ok
        archive.commitStaged(inUse = listOf("covers/aaaa-1111.jpg"))
        assertThat(File(covers, "aaaa-1111.jpg").readBytes()).isEqualTo(byteArrayOf(1, 2, 3))
    }

    @Test fun passwordProtectedBackupNeedsTheRightPassword() = runTest {
        val bytes = backup(pw = password)
        assertThat(BackupCrypto.isEncrypted(bytes)).isTrue()
        assertThat(file.open(bytes.inputStream(), null)).isEqualTo(OpenedBackupFile.NeedsPassword)
        assertThat(file.open(bytes.inputStream(), "not it at all".toCharArray())).isEqualTo(OpenedBackupFile.WrongPassword)
        val opened = file.open(bytes.inputStream(), password) as OpenedBackupFile.Ok
        assertThat(opened.covers).isEqualTo(2)
        assertThat(opened.encrypted).isTrue()
    }

    @Test fun aPlainJsonFileIsNotABackup() = runTest {
        assertThrows(IOException::class.java) { runBlocking { file.open("""{"app":"Forkbook"}""".byteInputStream(), null) } }
    }

    @Test fun pathTricksAndOversizedPartsAreRefused() = runTest {
        fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { bytes ->
            ZipOutputStream(bytes).use { z -> entries.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() } }
        }.toByteArray()
        val json = "{}".encodeToByteArray()
        // A name outside images/<uuid>.jpg is skipped, never written.
        val tricked = file.open(zip("forkbook.json" to json, "images/../../shared_prefs/x.xml" to byteArrayOf(1)).inputStream(), null) as OpenedBackupFile.Ok
        assertThat(tricked.covers).isEqualTo(0)
        // No forkbook.json: not a backup.
        assertThrows(IOException::class.java) { runBlocking { file.open(zip("other.txt" to json).inputStream(), null) } }
        // More picture bytes than allowed.
        archive.maxImageBytes = 4
        assertThrows(IOException::class.java) {
            runBlocking { file.open(zip("forkbook.json" to json, "images/aaaa-2222.jpg" to ByteArray(8)).inputStream(), null) }
        }
        archive.maxImageBytes = Long.MAX_VALUE
        archive.maxJsonBytes = 1
        assertThrows(IOException::class.java) { runBlocking { file.open(zip("forkbook.json" to json).inputStream(), null) } }
    }

    @Test fun names() {
        assertThat(file.fileName()).isEqualTo("2026-10-24_0600_forkbook-backup.forkbook")
        assertThat(file.fileName(encrypted = false)).isEqualTo("2026-10-24_0600_forkbook-backup_unencrypted.forkbook")
        assertThat(BackupFile.isBackupName("2026-10-24_0600_forkbook-backup (1).forkbook")).isTrue()
        assertThat(BackupFile.isUnencryptedName("2026-10-24_0600_forkbook-backup_unencrypted.forkbook")).isTrue()
        assertThat(BackupFile.isUnencryptedName("2026-10-24_0600_forkbook-backup.forkbook")).isFalse()
        val zone = ZoneId.of("America/New_York")
        assertThat(BackupFile.createdAt("2026-10-24_0600_forkbook-backup.forkbook", zone)).isEqualTo(Instant.parse("2026-10-24T10:00:00Z"))
        assertThat(BackupFile.isBackupName("2026-10-24_0600_forkcast-backup.forkcast")).isFalse()
        assertThat(BackupFile.isBackupName("holiday.jpg")).isFalse()
    }

    private object FixedExport : BackupRepository {
        val export = ForkbookExport(
            appVersion = "1.0.0",
            exportedAt = "2026-10-24T10:00:00Z",
            timeZone = "UTC",
            recipes = listOf(
                app.forkbook.core.data.db.RecipeEntity(
                    id = "r1", title = "Focaccia", description = null, coverImagePath = "covers/aaaa-1111.jpg", servings = 4.0,
                    yieldText = null, prepMin = null, cookMin = null, totalMin = null, totalMinIsManual = false, cookedWeightG = null,
                    cuisine = null, notes = null, language = null, origin = app.forkbook.core.model.Origin.MANUAL, sourcePlatform = null,
                    sourceUrl = null, sourceName = null, sourceAuthor = null, cookbookTitle = null, cookbookPage = null, parentRecipeId = null,
                    personalOnly = false, statedNutritionJson = null, isFavorite = false, isDraft = false, createdAt = 1, updatedAt = 1,
                    lastCookedAt = null, timesCooked = 0,
                ),
            ),
            imports = listOf(
                ReviewImport(
                    id = "j1", createdAt = 1, kind = "URL", input = "https://example.com/omelette",
                    draft = kotlinx.serialization.json.buildJsonObject {
                        put("title", kotlinx.serialization.json.JsonPrimitive("Omelette"))
                        put("coverPath", kotlinx.serialization.json.JsonPrimitive("covers/dddd-4444.jpg"))
                    },
                ),
            ),
        )

        override suspend fun export() = export

        override fun parse(text: String): ParsedBackup = error("unused")

        override suspend fun import(export: ForkbookExport, mode: ImportMode): ImportSummary = error("unused")

        override suspend fun coversInUse(): List<String> = error("unused")

        override suspend fun readSafetyBackup(): String? = error("unused")
    }

    private companion object {
        /** The smallest Argon2id settings a file may ask for, so the tests stay quick. */
        val FAST = Kdf(memoryKiB = 8 * 1024, iterations = 1, parallelism = 1)
    }
}
