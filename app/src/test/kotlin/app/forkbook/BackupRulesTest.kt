package app.forkbook

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Android Auto Backup, as Forkcast's: keys and per-phone state never leave the phone through Google's backup (CLAUDE.md
 * rule 6), and neither do pictures, cookbooks being read or the safety copy (planning/ARCHITECTURE.md §10).
 */
class BackupRulesTest {

    private fun excludes(file: String, section: String? = null): Set<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$file"))
        val root = section?.let { doc.getElementsByTagName(it).item(0) as Element } ?: doc.documentElement
        val nodes = root.getElementsByTagName("exclude")
        return (0 until nodes.length).map { nodes.item(it) as Element }.map { "${it.getAttribute("domain")}:${it.getAttribute("path")}" }.toSet()
    }

    private val required = setOf("file:secrets/", "sharedpref:secrets.xml", "sharedpref:device.xml")

    private val files = setOf("file:covers/", "file:cookbooks/", "file:safety-backups/", "file:legacy/")

    @Test fun cloudBackupLeavesOutKeysPicturesAndPhoneState() {
        assertThat(excludes("data_extraction_rules.xml", "cloud-backup")).containsAtLeastElementsIn(required + files)
        assertThat(excludes("backup_rules.xml")).containsAtLeastElementsIn(required + files)
    }

    @Test fun deviceTransferLeavesOutKeysAndPhoneState() {
        assertThat(excludes("data_extraction_rules.xml", "device-transfer")).containsAtLeastElementsIn(required)
    }
}
