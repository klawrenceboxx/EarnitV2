package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundChecksTest {
    @Test fun aBlockHeldBackSaysWhenToTryAgain() {
        val gate = BlockLaunchGate(quietMillis = 2_000L)
        assertEquals(0L, gate.waitMillis(5_000L))
        gate.launched(5_000L)
        assertEquals(1_500L, gate.waitMillis(5_500L))
        assertEquals(0L, gate.waitMillis(7_000L))
    }

    /** The old check used the phone's clock, so setting the date back switched app blocking off for days. */
    @Test fun theWaitCanNeverBeLongerThanTheQuietTime() {
        val gate = BlockLaunchGate(quietMillis = 2_000L)
        gate.launched(86_400_000L)
        assertEquals(2_000L, gate.waitMillis(0L))
    }

    @Test fun anAppThatSentNoEventIsStillChecked() {
        val check = FrontAppCheck()
        assertTrue(check.isDue("com.instagram.android"))
        check.checked("com.instagram.android")
        assertFalse(check.isDue("com.instagram.android"))
        assertFalse(check.isDue(null))
        // A keyboard opened and closed on top: its event was the last one seen.
        check.checked("com.google.android.inputmethod.latin")
        assertTrue(check.isDue("com.instagram.android"))
        // Service restarted, phone unlocked or a block held back.
        check.checked("com.instagram.android")
        check.forget()
        assertTrue(check.isDue("com.instagram.android"))
    }
}
