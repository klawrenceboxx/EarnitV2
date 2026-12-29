package com.kaleel.earnitv2

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The PIN hash is tied to a Keystore key that never leaves the phone. Restoring it makes the right PIN fail forever,
 * so the PIN and the Strict Mode state must both stay out of every backup.
 */
class StrictModeBackupTest {
    @Test fun strictModeStateAndPinAreNotBackedUp() {
        val module = if (File("src/main").exists()) File(".") else File("app")
        val rules = File(module, "src/main/res/xml/data_extraction_rules.xml").readText()
        val sections = mapOf(
            "cloud-backup" to rules.substringAfter("<cloud-backup").substringBefore("</cloud-backup>"),
            "device-transfer" to rules.substringAfter("<device-transfer").substringBefore("</device-transfer>"),
            "backup_rules (Android 11 and older)" to File(module, "src/main/res/xml/backup_rules.xml").readText()
        )
        val files = listOf("earnit_strict_mode_pin_v1.xml", "earnit_rule_strict_mode_v2.xml", "earnit_strict_mode.xml")
        sections.forEach { (name, xml) -> files.forEach { assertTrue("$it missing from $name", xml.contains("path=\"$it\"")) } }
    }
}
