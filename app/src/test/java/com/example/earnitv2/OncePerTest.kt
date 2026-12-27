package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Test

class OncePerTest {
    @Test fun letsTheFirstThroughAndThenOnePerInterval() {
        val gate = OncePer(1_000)
        assertEquals(listOf(true, false, false, true, false, true), listOf(5L, 6L, 1_004L, 1_005L, 2_000L, 9_000L).map(gate::isDue))
    }
}
