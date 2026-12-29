package com.kaleel.earnitv2

/**
 * Websites that are the same product as a phone app. Picking one of these apps in the Rule builder
 * asks whether its website should be included too. Apps without an entry are never asked about.
 *
 * Chrome has its own, shorter list of defaults (`APP_WEB_DOMAINS` in chrome-extension/src/core/rules.js)
 * for Rules where nobody was asked; an answer given here travels with the Rule and overrides it.
 */
object AppWebsites {
    /** Stored when the person chose the app only. */
    const val APP_ONLY = ""

    private val catalog = mapOf(
        "com.instagram.android" to "instagram.com",
        "com.instagram.barcelona" to "threads.com",
        "com.google.android.youtube" to "youtube.com",
        "com.zhiliaoapp.musically" to "tiktok.com",
        "com.ss.android.ugc.trill" to "tiktok.com",
        "com.facebook.katana" to "facebook.com",
        "com.facebook.orca" to "messenger.com",
        "com.twitter.android" to "x.com",
        "com.reddit.frontpage" to "reddit.com",
        "com.snapchat.android" to "snapchat.com",
        "com.netflix.mediaclient" to "netflix.com",
        "com.disney.disneyplus" to "disneyplus.com",
        "com.spotify.music" to "spotify.com",
        "tv.twitch.android.app" to "twitch.tv",
        "com.pinterest" to "pinterest.com",
        "com.linkedin.android" to "linkedin.com",
        "com.discord" to "discord.com",
        "com.tumblr" to "tumblr.com",
        "com.quora.android" to "quora.com",
        "com.whatsapp" to "web.whatsapp.com",
        "org.telegram.messenger" to "web.telegram.org",
        "com.duolingo" to "duolingo.com",
        "org.lichess.mobileV2" to "lichess.org",
        "org.lichess.mobileapp" to "lichess.org",
        "com.chess" to "chess.com",
        "org.khanacademy.android" to "khanacademy.org",
        "org.coursera.android" to "coursera.org",
        "com.udemy.android" to "udemy.com",
        "com.quizlet.quizletandroid" to "quizlet.com",
        "com.ichi2.anki" to "ankiweb.net",
        "notion.id" to "notion.com",
        "com.todoist" to "todoist.com",
        "com.trello" to "trello.com",
        "com.Slack" to "slack.com",
        "com.microsoft.teams" to "teams.microsoft.com",
        "com.google.android.gm" to "mail.google.com",
        "com.google.android.calendar" to "calendar.google.com",
        "com.google.android.apps.docs.editors.docs" to "docs.google.com",
        "com.google.android.apps.docs.editors.sheets" to "docs.google.com",
        "com.github.android" to "github.com",
        "com.leetcode.app" to "leetcode.com",
        "com.openai.chatgpt" to "chatgpt.com",
        "com.anthropic.claude" to "claude.ai",
        "com.amazon.kindle" to "read.amazon.com",
        "com.medium.reader" to "medium.com",
        "com.substack.app" to "substack.com",
        "com.getsomeheadspace.android" to "headspace.com",
        "com.whoop.android" to "whoop.com",
        "com.strava" to "strava.com",
        "com.td" to "td.com"
    )

    fun forPackage(packageName: String): String? = catalog[packageName]

    /**
     * The answers worth saving on a Rule. A website that is blocked is already in the Rule's
     * website list, so for blocked apps only "app only" is kept.
     */
    fun choicesForRule(
        choices: Map<String, String>,
        countedPackages: Set<String>,
        blockedPackages: Set<String>,
        blockedDomains: List<String>
    ): Map<String, String> = choices.filter { (packageName, website) ->
        when (packageName) {
            in countedPackages -> true
            in blockedPackages -> website == APP_ONLY && !isBlocked(blockedDomains, packageName)
            else -> false
        }
    }

    /**
     * Answers after the website list was edited by hand: taking a selected app's website off the
     * list means "app only", and putting it back undoes that.
     */
    fun choicesAfterDomainEdit(
        choices: Map<String, String>,
        blockedPackages: Set<String>,
        before: List<String>,
        after: List<String>
    ): Map<String, String> {
        val updated = choices.toMutableMap()
        blockedPackages.forEach { packageName ->
            val wasBlocked = isBlocked(before, packageName)
            val nowBlocked = isBlocked(after, packageName)
            if (wasBlocked && !nowBlocked) updated[packageName] = APP_ONLY
            if (!wasBlocked && nowBlocked) updated.remove(packageName)
        }
        return updated
    }

    fun isBlocked(domains: List<String>, packageName: String): Boolean {
        val website = forPackage(packageName) ?: return false
        return domains.any { DomainMatcher.matches(it, website) }
    }
}

/** What the builder is asking about after an app was ticked or unticked. */
data class WebsitePrompt(
    val kind: Kind,
    val packageName: String,
    val appName: String,
    val website: String
) {
    enum class Kind { Count, Block, StopBlocking }

    val title: String
        get() = when (kind) {
            Kind.Count -> "Count $website too?"
            Kind.Block -> "Include $website too?"
            Kind.StopBlocking -> "Remove $website too?"
        }

    val message: String
        get() = when (kind) {
            Kind.Count -> "Time on the $appName website in Chrome will count the same as time in the app."
            Kind.Block -> "Without it, $appName still opens in your browser when the app is blocked."
            Kind.StopBlocking -> "$appName is off this Rule, but its website is still on it."
        }

    val confirmLabel: String
        get() = if (kind == Kind.StopBlocking) "Remove website" else "Include website"

    val dismissLabel: String
        get() = if (kind == Kind.StopBlocking) "Keep website" else "App only"

    companion object {
        fun forCountedApp(packageName: String, appName: String): WebsitePrompt? =
            AppWebsites.forPackage(packageName)?.let { WebsitePrompt(Kind.Count, packageName, appName, it) }

        /** Null when there is nothing to ask: no known website, or it is already on the list. */
        fun forBlockedApp(packageName: String, appName: String, domains: List<String>): WebsitePrompt? =
            AppWebsites.forPackage(packageName)
                ?.takeUnless { AppWebsites.isBlocked(domains, packageName) }
                ?.let { WebsitePrompt(Kind.Block, packageName, appName, it) }

        /** Asks only when the exact website is listed and no other selected app shares it. */
        fun forUnblockedApp(
            packageName: String,
            appName: String,
            domains: List<String>,
            remainingPackages: Set<String>
        ): WebsitePrompt? {
            val website = AppWebsites.forPackage(packageName) ?: return null
            if (website !in domains || remainingPackages.any { AppWebsites.forPackage(it) == website }) return null
            return WebsitePrompt(Kind.StopBlocking, packageName, appName, website)
        }
    }
}

/** Counts foreground time on an included website, in whole seconds, so it can be credited to its app. */
class CountedWebsiteSession(private val maxGapMillis: Long) {
    data class Credit(val host: String, val startedAtMillis: Long, val endedAtMillis: Long)

    private var host: String? = null
    private var accountedAtMillis = 0L

    val isActive: Boolean get() = host != null

    /**
     * Call on every sighting. [currentHost] null means the page could not be read (Chrome hides its
     * address bar while scrolling), which keeps the current page going.
     */
    fun observe(currentHost: String?, nowMillis: Long): Credit? {
        val credit = advance(nowMillis)
        if (currentHost != null && currentHost != host) {
            host = currentHost
            accountedAtMillis = nowMillis
        }
        return credit
    }

    fun stop(nowMillis: Long): Credit? {
        val credit = advance(nowMillis)
        host = null
        return credit
    }

    private fun advance(nowMillis: Long): Credit? {
        val activeHost = host ?: return null
        val elapsed = nowMillis - accountedAtMillis
        // A long gap means the phone slept or the clock moved: don't count time nobody saw.
        if (elapsed < 0L || elapsed > maxGapMillis) {
            accountedAtMillis = nowMillis
            return null
        }
        val wholeMillis = elapsed / 1_000L * 1_000L
        if (wholeMillis == 0L) return null
        val startedAt = accountedAtMillis
        accountedAtMillis += wholeMillis
        return Credit(activeHost, startedAt, accountedAtMillis)
    }
}
