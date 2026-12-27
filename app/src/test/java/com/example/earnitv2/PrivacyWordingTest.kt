package com.kaleel.earnitv2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What people are told has to match what the app does. */
class PrivacyWordingTest {
    private fun read(path: String) = listOf(File(path), File("../$path")).first { it.exists() }.readText()

    @Test fun theAccessibilityPageSaysWhatIsRead() {
        val strings = read("app/src/main/res/values/strings.xml")
        assertFalse("EarnIt watches every app, not one", strings.contains("Instagram"))
        assertTrue(strings.substringAfter("accessibility_service_description").substringBefore("</string>").contains("website"))
    }

    @Test fun thePolicyNamesEverythingCloudSyncUploads() {
        val sync = read("docs/PRIVACY_POLICY.md").substringAfter("### 1.6").substringBefore("\n---")
        val uploaded = sync.substringBefore("does **not** upload")
        for (item in listOf("email address", "Rules", "Reward Time", "daily commitment", "Strict Mode")) {
            assertTrue("$item is uploaded", uploaded.contains(item))
        }
        assertFalse("commitments are uploaded", sync.substringAfter("does **not** upload").substringBefore("\n").contains("commitment"))
    }
}
