package com.kaleel.earnitv2

import android.os.Bundle
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo

data class BrowserPage(val browserPackage: String, val normalizedHost: String)

interface BrowserAdapter {
    fun supports(packageName: String): Boolean
    fun currentPage(root: AccessibilityNodeInfo?): BrowserPage?
    /** A page is showing but its address isn't: scrolled down, or full screen. */
    fun isAddressHidden(root: AccessibilityNodeInfo?): Boolean = false
    /** Whether [redirectCurrentPageToPlaceholder] can work here. An in-app tab's address can't be edited. */
    fun canRedirect(root: AccessibilityNodeInfo?): Boolean = true
    fun redirectCurrentPageToPlaceholder(root: AccessibilityNodeInfo?): Boolean
    fun isPlaceholderVisible(root: AccessibilityNodeInfo?): Boolean
}

class ChromeBrowserAdapter : BrowserAdapter {
    override fun supports(packageName: String): Boolean = packageName == CHROME_PACKAGE

    override fun currentPage(root: AccessibilityNodeInfo?): BrowserPage? {
        root ?: return null
        addressBarIds.forEach { id ->
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            // While the address bar has focus the person is still typing, and Chrome's autocomplete
            // fills in a whole site name after one letter. Only judge the page once they have gone to it.
            if (nodes.any { it.isFocused }) return null
            nodes.firstNotNullOfOrNull { node ->
                parseAddressBarText(node.text?.toString() ?: node.contentDescription?.toString())
            }?.let { return BrowserPage(CHROME_PACKAGE, it) }
        }
        return boundedBreadthFirst(root)?.let { BrowserPage(CHROME_PACKAGE, it) }
    }

    override fun isAddressHidden(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        if (addressBarIds.any { root.findAccessibilityNodeInfosByViewId(it).isNotEmpty() }) return false
        return breadthFirst(root).any { it.isWebPage() }
    }

    override fun canRedirect(root: AccessibilityNodeInfo?): Boolean =
        root?.findAccessibilityNodeInfosByViewId(addressBarIds.first())?.any { it.isEditable } == true

    override fun redirectCurrentPageToPlaceholder(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        val urlBar = addressBarIds.asSequence()
            .flatMap { root.findAccessibilityNodeInfosByViewId(it).asSequence() }
            .firstOrNull { it.viewIdResourceName?.endsWith(":id/url_bar") == true }
            ?: return false
        val arguments = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                LOCAL_PLACEHOLDER
            )
        }
        urlBar.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        urlBar.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val replaced = urlBar.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        val submitted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            urlBar.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        } else {
            false
        }
        return replaced && submitted
    }

    override fun isPlaceholderVisible(root: AccessibilityNodeInfo?): Boolean {
        root ?: return false
        return addressBarIds.asSequence()
            .flatMap { root.findAccessibilityNodeInfosByViewId(it).asSequence() }
            .any { it.viewIdResourceName?.endsWith(":id/url_bar") == true && it.text?.toString() == LOCAL_PLACEHOLDER }
    }

    private fun boundedBreadthFirst(root: AccessibilityNodeInfo): String? {
        breadthFirst(root).forEach { node ->
            val likelyAddressBar = node.isEditable || node.viewIdResourceName?.contains("url_bar") == true
            if (likelyAddressBar && node.isFocused) return null
            if (likelyAddressBar) {
                parseAddressBarText(node.text?.toString() ?: node.contentDescription?.toString())?.let { return it }
            }
        }
        return null
    }

    /** Chrome's own views. The page itself is not searched: a text box on it is not the address bar. */
    private fun breadthFirst(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited++ < MAX_FALLBACK_NODES) {
            val node = queue.removeFirst()
            yield(node)
            if (!node.isWebPage()) repeat(node.childCount) { index -> node.getChild(index)?.let(queue::addLast) }
        }
    }

    private fun AccessibilityNodeInfo.isWebPage() = className?.toString() == "android.webkit.WebView"

    companion object {
        const val CHROME_PACKAGE = "com.android.chrome"
        private const val MAX_FALLBACK_NODES = 80
        const val LOCAL_PLACEHOLDER = "about:blank"
        private val addressBarIds = listOf(
            "$CHROME_PACKAGE:id/url_bar",
            "$CHROME_PACKAGE:id/location_bar_status"
        )

        fun parseAddressBarText(text: String?): String? = DomainNormalizer.normalize(text)
    }
}

/** The page in front, cleared when Chrome is left. */
class CurrentBrowserPageObserver(
    private val adapters: List<BrowserAdapter> = listOf(ChromeBrowserAdapter())
) {
    private var page: BrowserPage? = null
    private var lastRead: BrowserPage? = null
    private var lastReadWindowId = -1

    /**
     * Scrolling hides the address, and going to another site or tab shows it again. So while it is
     * hidden, the page is still the one last read in that window.
     */
    fun observe(packageName: String, root: AccessibilityNodeInfo?, windowId: Int = root?.windowId ?: -1): BrowserPage? {
        val adapter = adapters.firstOrNull { it.supports(packageName) }
        val read = adapter?.currentPage(root)
        if (read != null) {
            lastRead = read
            lastReadWindowId = windowId
        }
        page = read ?: lastRead?.takeIf { windowId == lastReadWindowId && adapter?.isAddressHidden(root) == true }
        return page
    }

    fun clear() { page = null }
    fun current(): BrowserPage? = page
    fun isSupportedBrowser(packageName: String): Boolean = adapters.any { it.supports(packageName) }
    fun canRedirect(packageName: String, root: AccessibilityNodeInfo?): Boolean =
        adapters.firstOrNull { it.supports(packageName) }?.canRedirect(root) == true
    fun redirectCurrentPageToPlaceholder(packageName: String, root: AccessibilityNodeInfo?): Boolean =
        adapters.firstOrNull { it.supports(packageName) }
            ?.redirectCurrentPageToPlaceholder(root) == true
    fun isPlaceholderVisible(packageName: String, root: AccessibilityNodeInfo?): Boolean =
        adapters.firstOrNull { it.supports(packageName) }
            ?.isPlaceholderVisible(root) == true
}

class WebsiteRedirectGate {
    private var pendingKey: String? = null

    fun begin(ruleId: String, domain: String): Boolean {
        val key = "$ruleId|$domain"
        if (pendingKey == key) return false
        pendingKey = key
        return true
    }

    fun complete() { pendingKey = null }
    fun clear() { pendingKey = null }
    fun isPending(): Boolean = pendingKey != null
}
