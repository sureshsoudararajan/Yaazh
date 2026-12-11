package com.sureshsoudararajan.yaazh.feature.settings

internal object SettingsSectionDefaults {
    const val SUPPORT_DEVELOPER = "support_developer"

    const val PLAYBACK_ENGINE = "playback_engine"
    const val LYRICS_LRCLIB = "lyrics_lrclib"
    const val LIBRARY_STORAGE = "library_storage"
    const val DIAGNOSTICS_RESET_ABOUT = "diagnostics_reset_about"

    const val APPEARANCE_THEME_MODE = "appearance_theme_mode"
    const val APPEARANCE_COLOR_PRESETS = "appearance_color_presets"
    const val APPEARANCE_LAYOUT = "appearance_layout"
    const val APPEARANCE_VISUALS = "appearance_visuals"
    const val APPEARANCE_WIDGETS = "appearance_widgets"

    const val ABOUT_BUILD_METADATA = "about_build_metadata"
    const val ABOUT_PRIVACY_CHANGELOG = "about_privacy_changelog"
    const val ABOUT_LINKS = "about_links"
    const val ABOUT_LICENSES = "about_licenses"

    val allSectionKeys = listOf(
        SUPPORT_DEVELOPER,
        PLAYBACK_ENGINE,
        LYRICS_LRCLIB,
        LIBRARY_STORAGE,
        DIAGNOSTICS_RESET_ABOUT,
        APPEARANCE_THEME_MODE,
        APPEARANCE_COLOR_PRESETS,
        APPEARANCE_LAYOUT,
        APPEARANCE_VISUALS,
        APPEARANCE_WIDGETS,
        ABOUT_BUILD_METADATA,
        ABOUT_PRIVACY_CHANGELOG,
        ABOUT_LINKS,
        ABOUT_LICENSES,
    )

    fun defaultExpanded(sectionKey: String): Boolean = sectionKey == SUPPORT_DEVELOPER
}
