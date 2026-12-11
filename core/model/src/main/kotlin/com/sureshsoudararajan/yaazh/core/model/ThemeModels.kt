package com.sureshsoudararajan.yaazh.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class ThemeMode(val displayName: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED_BLACK("AMOLED Black"),
}

@Serializable
enum class ThemePreset(
    val displayName: String,
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val tertiaryArgb: Long,
) {
    MATERIAL_YOU("Material You", 0xFF6750A4, 0xFF625B71, 0xFF7D5260),
    OCEAN_BLUE("Ocean Blue", 0xFF0061A4, 0xFF535F70, 0xFF6B5778),
    PURPLE_DREAM("Purple Dream", 0xFF7B4DFF, 0xFF67587A, 0xFF8C4A60),
    FOREST_GREEN("Forest Green", 0xFF2E6B3E, 0xFF506351, 0xFF39656C),
    SUNSET_ORANGE("Sunset Orange", 0xFFBF4900, 0xFF775748, 0xFF6A5E2F),
    ROSE_PINK("Rose Pink", 0xFFB8295E, 0xFF75565F, 0xFF7B5733),
    CRIMSON_RED("Crimson Red", 0xFFBA1A1A, 0xFF775652, 0xFF715B2E),
    EMERALD_GREEN("Emerald Green", 0xFF006C4C, 0xFF4C6358, 0xFF3D6373),
    MIDNIGHT_BLUE("Midnight Blue", 0xFF1F4E8C, 0xFF545E71, 0xFF6E5676),
    MONOCHROME("Monochrome", 0xFF4A4A4A, 0xFF5E5E5E, 0xFF727272),
    LAVENDER("Lavender", 0xFF6E56CF, 0xFF615B71, 0xFF7D5260),
    TEAL("Teal", 0xFF006A6A, 0xFF4A6363, 0xFF4B607C),
}

@Serializable
enum class NowPlayingLayout(val displayName: String) {
    STANDARD("Standard"),
    MINIMAL("Minimal"),
}

@Serializable
enum class ArtworkShape(val displayName: String, val cornerPercent: Int) {
    ROUNDED("Rounded", 12),
    SQUARE("Square", 0),
    CIRCLE("Circle", 50),
}

@Serializable
enum class ArtworkPlayerStyle(val displayName: String) {
    VINYL_ROTATING("Vinyl Disc"),
    CD_DISC("Holographic CD"),
    CASSETTE_TAPE("Cassette Reels"),
    CIRCLE_PULSE("Pulsing Halo"),
    VINYL_SLEEVE("Vinyl + Sleeve"),
    ORBIT_RINGS("Orbit Rings"),
    ROUNDED_CARD("Material Card"),
    POLAROID_FRAME("Polaroid Frame"),
    HEXAGON_BADGE("Hexagon Badge"),
    AURORA_GLOW("Aurora Glow"),
    BREATHING_SQUARE("Breathing Cover"),
    ROTATING_SQUARE("Spinning Tile"),
}

@Serializable
enum class ProgressBarStyle(val displayName: String) {
    WAVY_SQUIGGLE("Wavy Squiggle"),
    EQUALIZER_BARS("Equalizer Bars"),
    CLASSIC_SLIDER("Classic Slider"),
    CAPSULE_PILL("Capsule Pill"),
    DOTTED_STEP("Dotted Track"),
    MIRROR_WAVEFORM("Mirror Waveform"),
}

@Serializable
enum class WidgetThemeStyle(val displayName: String) {
    THEME_MATCH("Match App Theme"),
    DARK_GLASS("Dark Glass"),
    AMOLED_BLACK("AMOLED Black"),
    PRIMARY_TINT("Accent Tint"),
}

@Serializable
enum class ListDensity(val displayName: String) {
    COMPACT("Compact"),
    STANDARD("Standard"),
    COMFORTABLE("Comfortable"),
}

@Serializable
enum class HomeSection(val displayName: String) {
    RECENTLY_PLAYED("Recently Played"),
    RECENTLY_ADDED("Recently Added"),
    MOST_PLAYED("Frequently Played"),
    FAVORITES("Favorite Songs"),
    RECENT_PLAYLISTS("Recently Created Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
}

@Serializable
enum class LibraryCategory(val displayName: String) {
    ALL_SONGS("All Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    ALBUMS_BY_ARTIST("Albums by Artist"),
    GENRES("Genres"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists"),
    RECENTLY_ADDED("Recently Added"),
    RECENTLY_PLAYED("Recently Played"),
    MOST_PLAYED("Most Played"),
    FAVORITES("Favorites"),
    DOWNLOADS("Downloads"),
    LARGE_FILES("Large Audio Files"),
}

@Serializable
data class AppearancePreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePreset: ThemePreset = ThemePreset.MATERIAL_YOU,
    val dynamicColorEnabled: Boolean = true,
    val customAccentArgb: Long? = null,
    val customBackgroundArgb: Long? = null,
    val nowPlayingLayout: NowPlayingLayout = NowPlayingLayout.STANDARD,
    val artworkShape: ArtworkShape = ArtworkShape.ROUNDED,
    val artworkPlayerStyle: ArtworkPlayerStyle = ArtworkPlayerStyle.VINYL_ROTATING,
    val progressBarStyle: ProgressBarStyle = ProgressBarStyle.WAVY_SQUIGGLE,
    val widgetThemeStyle: WidgetThemeStyle = WidgetThemeStyle.PRIMARY_TINT,
    val widgetShowAlbum: Boolean = true,
    val widgetShowPreviousButton: Boolean = true,
    val widgetCornerRadiusDp: Int = 20,
    val widgetTransparencyPercent: Int = 1,
    val miniPlayerCompact: Boolean = false,
    val animationsEnabled: Boolean = true,
    val blurEffectsEnabled: Boolean = true,
    val gridColumns: Int = 2,
    val listDensity: ListDensity = ListDensity.STANDARD,
    val visibleHomeSections: List<HomeSection> = HomeSection.entries,
    val hiddenLibraryCategories: Set<LibraryCategory> = emptySet(),
)
