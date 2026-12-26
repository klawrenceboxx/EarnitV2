package com.kaleel.earnitv2

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Chrome removes its address bar when a page is scrolled or full screen. The site used to count as unknown, so it was free. */
class ScrolledPageKeepsItsAddressTest {
    private var address: String? = null
    private var hidden = false
    private val chrome = object : BrowserAdapter {
        override fun supports(packageName: String) = packageName == ChromeBrowserAdapter.CHROME_PACKAGE
        override fun currentPage(root: AccessibilityNodeInfo?) = address?.let { BrowserPage(ChromeBrowserAdapter.CHROME_PACKAGE, it) }
        override fun isAddressHidden(root: AccessibilityNodeInfo?) = hidden
        override fun redirectCurrentPageToPlaceholder(root: AccessibilityNodeInfo?) = false
        override fun isPlaceholderVisible(root: AccessibilityNodeInfo?) = false
    }
    private val observer = CurrentBrowserPageObserver(listOf(chrome))
    private fun look(window: Int = 1) = observer.observe(ChromeBrowserAdapter.CHROME_PACKAGE, null, window)?.normalizedHost

    @Test fun aScrolledPageIsStillTheSamePage() {
        address = "youtube.com"; look()
        address = null; hidden = true
        assertEquals("youtube.com", look())
        // Leaving Chrome and coming back finds the page still scrolled.
        observer.clear()
        assertEquals("youtube.com", look())
        address = "wikipedia.org"; hidden = false
        assertEquals("wikipedia.org", look())
        address = null; hidden = true
        assertEquals("wikipedia.org", look())
    }

    @Test fun noPageOrAnotherWindowIsNotGuessed() {
        address = "youtube.com"; look(window = 1)
        address = null
        assertNull("typing an address, the tab list or a new tab", look(window = 1))
        hidden = true
        assertNull("another Chrome window", look(window = 2))
    }
}
