package com.kaleel.earnitv2

import org.junit.Assert.assertEquals
import org.junit.Test

class PlainWordsExchangeTest {
    @Test
    fun plainWordsFollowTheSelectedRatio() {
        assertEquals(
            "every 10 min in Duolingo earns 1 min in the apps you lock.",
            plainWordsExchange(listOf("Duolingo"), 1)
        )
        assertEquals(
            "every 10 min in Duolingo earns 5 min in the apps you lock.",
            plainWordsExchange(listOf("Duolingo"), 5)
        )
    }

    @Test
    fun plainWordsNameSeveralEarnApps() {
        assertEquals(
            "every 10 min in Duolingo or Kindle earns 2 min in the apps you lock.",
            plainWordsExchange(listOf("Duolingo", "Kindle"), 2)
        )
        assertEquals(
            "every 10 min in your earn apps earns 2 min in the apps you lock.",
            plainWordsExchange(emptyList(), 2)
        )
    }
}
