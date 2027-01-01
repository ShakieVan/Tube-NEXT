package de.shakie.tubenext.tabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TabManagerTest {

    private class FakeTabStore(
        private val restored: RestoredTabs = RestoredTabs(emptyList(), null)
    ) : TabStore {
        var savedSessions: List<TabSession> = emptyList()
        var savedSelectedId: String? = null
        var saveCount = 0

        override fun save(sessions: List<TabSession>, selectedTabId: String?) {
            savedSessions = sessions.toList()
            savedSelectedId = selectedTabId
            saveCount += 1
        }

        override fun load(): RestoredTabs = restored
    }

    @Test
    fun createSelectsNewTabByDefault() {
        val store = FakeTabStore()
        val manager = TabManager(store)
        val first = manager.create("https://www.youtube.com/")
        val second = manager.create("https://www.youtube.com/watch?v=abc")

        assertEquals(second.id, manager.selectedTabId())
        assertEquals(second.id, store.savedSelectedId)
        assertEquals(listOf(first.id, second.id), manager.all().map { it.id })
    }

    @Test
    fun backgroundCreateAppendsAtEndAndKeepsSelection() {
        val store = FakeTabStore()
        val manager = TabManager(store)
        val first = manager.create("https://www.youtube.com/")
        val second = manager.create("https://www.youtube.com/feed/subscriptions")
        manager.select(first.id)

        val background = manager.create(
            "https://www.youtube.com/watch?v=abc",
            select = false
        )

        assertEquals(first.id, manager.selectedTabId())
        assertEquals(listOf(first.id, second.id, background.id), manager.all().map { it.id })
        // The unchanged selection is persisted together with the new tab, so a restart
        // restores the foreground tab and keeps the background tab unloaded.
        assertEquals(first.id, store.savedSelectedId)
        assertEquals(background.id, store.savedSessions.last().id)
        assertEquals("https://www.youtube.com/watch?v=abc", store.savedSessions.last().url)
    }

    @Test
    fun backgroundCreateWithoutAnyTabStillSelectsIt() {
        val manager = TabManager(FakeTabStore())

        val created = manager.create("https://www.youtube.com/watch?v=abc", select = false)

        assertEquals(created.id, manager.selectedTabId())
    }

    @Test
    fun multipleBackgroundTabsKeepTheirOpeningOrder() {
        val manager = TabManager(FakeTabStore())
        val foreground = manager.create("https://www.youtube.com/")
        val a = manager.create("https://www.youtube.com/watch?v=a", select = false)
        val b = manager.create("https://www.youtube.com/watch?v=b", select = false)

        assertEquals(listOf(foreground.id, a.id, b.id), manager.all().map { it.id })
        assertEquals(foreground.id, manager.selectedTabId())
    }

    @Test
    fun closingBackgroundTabKeepsForegroundSelected() {
        val manager = TabManager(FakeTabStore())
        val foreground = manager.create("https://www.youtube.com/")
        val background = manager.create("https://www.youtube.com/watch?v=a", select = false)

        val next = manager.close(background.id)

        assertEquals(foreground.id, next)
        assertEquals(listOf(foreground.id), manager.all().map { it.id })
    }

    @Test
    fun closingForegroundAfterBackgroundCreateSelectsNeighbour() {
        val manager = TabManager(FakeTabStore())
        val foreground = manager.create("https://www.youtube.com/")
        val background = manager.create("https://www.youtube.com/watch?v=a", select = false)

        val next = manager.close(foreground.id)

        assertEquals(background.id, next)
        assertEquals(background.id, manager.selectedTabId())
    }

    @Test
    fun restoreKeepsPersistedSelectionOverBackgroundTab() {
        val foreground = TabSession(id = "fg", url = "https://www.youtube.com/", title = "Start")
        val background = TabSession(
            id = "bg",
            url = "https://www.youtube.com/watch?v=abc",
            title = ""
        )
        val manager = TabManager(
            FakeTabStore(RestoredTabs(listOf(foreground, background), selectedTabId = "fg"))
        )

        manager.restore()

        assertEquals("fg", manager.selectedTabId())
        assertEquals("https://www.youtube.com/watch?v=abc", manager.restoreUrl("bg"))
        assertNull(manager.restoreUrl("missing"))
    }
}
