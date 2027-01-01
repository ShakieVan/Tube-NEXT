package de.shakie.tubenext.tabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewTabOpeningModeTest {

    @Test
    fun missingPreferenceKeepsPreviousForegroundBehaviour() {
        assertEquals(NewTabOpeningMode.FOREGROUND, NewTabOpeningMode.fromPreference(null))
        assertEquals(NewTabOpeningMode.FOREGROUND, NewTabOpeningMode.DEFAULT)
    }

    @Test
    fun unknownPreferenceFallsBackToForeground() {
        assertEquals(NewTabOpeningMode.FOREGROUND, NewTabOpeningMode.fromPreference(""))
        assertEquals(NewTabOpeningMode.FOREGROUND, NewTabOpeningMode.fromPreference("BACKGROUND"))
        assertEquals(NewTabOpeningMode.FOREGROUND, NewTabOpeningMode.fromPreference("later"))
    }

    @Test
    fun storedValuesRoundTrip() {
        NewTabOpeningMode.entries.forEach { mode ->
            assertEquals(mode, NewTabOpeningMode.fromPreference(mode.preferenceValue))
        }
        assertEquals("foreground", NewTabOpeningMode.FOREGROUND.preferenceValue)
        assertEquals("background", NewTabOpeningMode.BACKGROUND.preferenceValue)
    }

    @Test
    fun backgroundOnlyWhenAVisibleTabRemains() {
        assertTrue(NewTabOpeningMode.BACKGROUND.opensInBackground(hasSelectedTab = true))
        assertFalse(NewTabOpeningMode.BACKGROUND.opensInBackground(hasSelectedTab = false))
        assertFalse(NewTabOpeningMode.FOREGROUND.opensInBackground(hasSelectedTab = true))
        assertFalse(NewTabOpeningMode.FOREGROUND.opensInBackground(hasSelectedTab = false))
    }
}
