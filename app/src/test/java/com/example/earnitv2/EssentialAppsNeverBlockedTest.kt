package com.kaleel.earnitv2

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "All apps" in the picker has one checkbox for everything, the Phone app and its in-call screen included. */
class EssentialAppsNeverBlockedTest {
    private fun evaluate(vararg packages: String) = packages.associateWith { target ->
        val rule = EarnItRuleStore.Rule(
            id = "r", productivePackage = "", productiveName = "",
            blockedApps = packages.map { EarnItRuleStore.RuleApp(it, it) }, rewardSecondsPerProductiveSecond = 1,
            activeDays = EarnItRuleStore.allDays.toSet(), startMinute = 0, endMinute = 1_440,
            type = EarnItRuleStore.RuleType.ScheduledBlock
        )
        RuleAccessEvaluator.evaluate(listOf(rule), target, 1, 600) { RuleAccessEvaluator.RuleRuntimeState() }.allowed
    }

    @Test fun callsAndEmergencyScreensStayOpenEvenWhenARuleListsThem() {
        evaluate(
            "com.google.android.dialer", "com.samsung.android.incallui", "com.android.server.telecom",
            "com.google.android.apps.safetyhub", "com.android.systemui", "com.google.android.permissioncontroller"
        ).forEach { (target, allowed) -> assertTrue(target, allowed) }
    }

    @Test fun appsPickedByHandAreStillBlocked() {
        evaluate("com.instagram.android", "com.android.settings", "com.google.android.apps.maps")
            .forEach { (target, allowed) -> assertFalse(target, allowed) }
    }
}
