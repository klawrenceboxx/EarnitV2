package com.kaleel.earnitv2

import java.net.IDN
import java.net.URI

/** A validated, ASCII, privacy-safe hostname stored on a Rule. */
@JvmInline
value class BlockedDomain private constructor(val value: String) {
    companion object {
        fun parse(input: String?): BlockedDomain? = DomainNormalizer.normalize(input)?.let(::BlockedDomain)
    }

    override fun toString(): String = value
}

object DomainNormalizer {
    private val label = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val forbiddenScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

    fun normalize(input: String?): String? {
        val raw = input?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (forbiddenScheme.containsMatchIn(raw) &&
            !raw.startsWith("http://", true) && !raw.startsWith("https://", true)
        ) return null
        if (raw.any { it.isWhitespace() || it.isISOControl() }) return null

        val uri = runCatching { URI(if (raw.contains("://")) raw else "https://$raw") }.getOrNull()
            ?: return null
        if (uri.scheme !in setOf("http", "https") || uri.userInfo != null) return null
        var host = (uri.host ?: uri.rawAuthority?.substringBeforeLast(':')?.takeIf { ':' !in it })
            ?.trimEnd('.') ?: return null
        host = runCatching { IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES) }.getOrNull()
            ?.lowercase() ?: return null
        while (host.startsWith("www.") || host.startsWith("m.")) host = host.substringAfter('.')
        if (host.length !in 1..253 || host.contains("..") || '.' !in host) return null
        val labels = host.split('.')
        if (labels.any { !label.matches(it) } || labels.last().length < 2 || labels.last().all(Char::isDigit)) return null
        return host
    }
}

object DomainMatcher {
    /** Sites that moved to a new address. Either name on a Rule covers both. Keep in step with rules.js. */
    private val renamedSites = listOf(
        setOf("notion.so", "notion.com"),
        setOf("threads.net", "threads.com"),
        setOf("twitter.com", "x.com")
    )

    fun matches(blockedDomain: String, currentHost: String): Boolean {
        val blocked = DomainNormalizer.normalize(blockedDomain) ?: return false
        val current = normalizeObservedHost(currentHost) ?: return false
        // The block screen and the spending tick re-check the Rule's own entry, which for a category is its token.
        if (blocked == current) return true
        WebsiteCategory.fromToken(blocked)?.let { return it.matches(current) }
        val names = renamedSites.firstOrNull { blocked in it } ?: setOf(blocked)
        return names.any { current == it || current.endsWith(".$it") }
    }

    fun normalizeObservedHost(value: String?): String? {
        val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val withScheme = if (raw.contains("://")) raw else "https://$raw"
        val host = runCatching { URI(withScheme).host }.getOrNull() ?: return null
        return runCatching { IDN.toASCII(host.trimEnd('.'), IDN.USE_STD3_ASCII_RULES).lowercase() }.getOrNull()
    }
}

/**
 * A whole kind of website, blocked without listing each site. It is stored on a Rule as a reserved
 * domain token (for example "category-adult.earnit"), so storage and Cloud Sync carry it like any domain.
 */
enum class WebsiteCategory(val token: String, val label: String, val description: String) {
    Adult("category-adult.earnit", "All adult sites", "Porn and other adult sites, found by name, not one by one.");

    fun matches(host: String): Boolean = when (this) {
        Adult -> AdultSites.matches(host)
    }

    companion object {
        fun fromToken(domain: String): WebsiteCategory? = entries.firstOrNull { it.token == domain }
    }
}

/** How a stored website reads in the UI: a category reads as its label, a domain as itself. */
fun websiteLabel(domain: String): String = WebsiteCategory.fromToken(domain)?.label ?: domain

internal object AdultSites {
    private val adultTlds = setOf("xxx", "porn", "adult", "sex", "sexy")
    private val keywords = listOf(
        "porn", "xxx", "xvideo", "xnxx", "hentai", "nsfw", "camgirl", "camsoda", "chaturbate",
        "redtube", "youporn", "spankbang", "xhamster", "brazzers", "onlyfans", "fansly", "rule34",
        "nudes", "milf", "eporner", "tnaflix", "motherless", "stripchat", "bongacams", "livejasmin"
    )
    private val domains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com", "youporn.com",
        "tube8.com", "spankbang.com", "eporner.com", "tnaflix.com", "beeg.com", "porn.com",
        "brazzers.com", "onlyfans.com", "fansly.com", "chaturbate.com", "stripchat.com",
        "bongacams.com", "livejasmin.com", "cam4.com", "camsoda.com", "myfreecams.com",
        "motherless.com", "hqporner.com", "txxx.com", "hclips.com", "porntrex.com", "thisvid.com",
        "rule34.xxx", "e-hentai.org", "nhentai.net", "hanime.tv", "fapello.com", "erome.com",
        "sxyprn.com", "daftsex.com", "ixxx.com", "youjizz.com", "drtuber.com", "sunporno.com",
        "4tube.com", "porntube.com", "pornone.com", "realitykings.com", "bangbros.com",
        "naughtyamerica.com", "mofos.com", "manyvids.com", "clips4sale.com", "iwantclips.com"
    )
    // "sex" alone would catch places like essex.ac.uk, so it only counts as a whole word in the name.
    private val sexWord = Regex("(^|[.-])sex([.-]|$)")

    fun matches(host: String): Boolean {
        val h = host.lowercase()
        if (h.substringAfterLast('.') in adultTlds) return true
        if (domains.any { h == it || h.endsWith(".$it") }) return true
        if (sexWord.containsMatchIn(h)) return true
        return keywords.any { it in h }
    }
}
