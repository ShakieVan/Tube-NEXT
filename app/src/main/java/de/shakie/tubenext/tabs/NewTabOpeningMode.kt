package de.shakie.tubenext.tabs

/**
 * User setting for links opened "in a new tab" from inside Tube NEXT (link hold slider to the
 * right, link menu entry, contextmenu fallback). Links from other apps, the "+" button and
 * "duplicate tab" always open in the foreground and do not consult this setting.
 */
enum class NewTabOpeningMode(val preferenceValue: String) {
    FOREGROUND("foreground"),
    BACKGROUND("background");

    /**
     * A background tab needs a visible tab to stay on; without one the link opens in the
     * foreground so the app never ends up without a selected tab.
     */
    fun opensInBackground(hasSelectedTab: Boolean): Boolean =
        this == BACKGROUND && hasSelectedTab

    companion object {
        val DEFAULT = FOREGROUND

        /** Unknown or missing values fall back to the pre-setting behaviour (foreground). */
        fun fromPreference(value: String?): NewTabOpeningMode =
            entries.firstOrNull { it.preferenceValue == value } ?: DEFAULT
    }
}
