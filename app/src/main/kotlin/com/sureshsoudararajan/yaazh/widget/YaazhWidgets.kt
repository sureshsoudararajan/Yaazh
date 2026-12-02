package com.sureshsoudararajan.yaazh.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.color.ColorProvider as dayNightColorProvider
import androidx.glance.currentState
import androidx.glance.unit.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.sureshsoudararajan.yaazh.MainActivity
import com.sureshsoudararajan.yaazh.R
import com.sureshsoudararajan.yaazh.core.audio.PlaybackController
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import com.sureshsoudararajan.yaazh.domain.repository.PreferencesRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

object WidgetStateKeys {
    val TITLE = stringPreferencesKey("widget_title")
    val ARTIST = stringPreferencesKey("widget_artist")
    val ALBUM = stringPreferencesKey("widget_album")
    val FORMAT_BADGE = stringPreferencesKey("widget_format_badge")
    val ARTWORK_URI = stringPreferencesKey("widget_artwork_uri")
    val IS_PLAYING = booleanPreferencesKey("widget_is_playing")

    val THEME_STYLE = stringPreferencesKey("widget_theme_style")
    val SHOW_ALBUM = booleanPreferencesKey("widget_show_album")
    val SHOW_PREV = booleanPreferencesKey("widget_show_prev")
    val CORNER_RADIUS_DP = intPreferencesKey("widget_corner_radius")
    val TRANSPARENCY_PERCENT = intPreferencesKey("widget_transparency")
    val ACCENT_ARGB = longPreferencesKey("widget_accent_argb")
    val THEME_MODE = stringPreferencesKey("widget_theme_mode")
    val REFRESH_NONCE = longPreferencesKey("widget_refresh_nonce")
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun playbackController(): PlaybackController
    fun preferencesRepository(): PreferencesRepository
}

class WidgetTogglePlayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
                .playbackController().togglePlayPause()
        }
    }
}

class WidgetNextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
                .playbackController().skipToNext()
        }
    }
}

class WidgetPreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
                .playbackController().skipToPrevious()
        }
    }
}

internal data class ResolvedWidgetStyle(
    val background: ColorProvider,
    val cardInner: ColorProvider,
    val controlButtonBg: ColorProvider,
    val titleColor: ColorProvider,
    val subtitleColor: ColorProvider,
    val accentBg: ColorProvider,
    val accentContent: ColorProvider,
    val badgeBg: ColorProvider,
    val badgeContent: ColorProvider,
    val cornerRadius: Dp,
    val showAlbum: Boolean,
    val showPrev: Boolean,
)

internal fun resolveWidgetStyle(
    prefs: Preferences,
    fallbackAppearance: AppearancePreferences,
): ResolvedWidgetStyle {
    val themeStyle = prefs[WidgetStateKeys.THEME_STYLE]
        ?.let { name -> WidgetThemeStyle.entries.firstOrNull { it.name == name } }
        ?: fallbackAppearance.widgetThemeStyle
    val themeMode = prefs[WidgetStateKeys.THEME_MODE]
        ?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } }
        ?: fallbackAppearance.themeMode
    val showAlbum = prefs[WidgetStateKeys.SHOW_ALBUM] ?: fallbackAppearance.widgetShowAlbum
    val showPrev = prefs[WidgetStateKeys.SHOW_PREV] ?: fallbackAppearance.widgetShowPreviousButton
    val cornerDp = (prefs[WidgetStateKeys.CORNER_RADIUS_DP] ?: fallbackAppearance.widgetCornerRadiusDp)
        .coerceIn(0, 32).dp
    val transparencyPercent = (prefs[WidgetStateKeys.TRANSPARENCY_PERCENT] ?: fallbackAppearance.widgetTransparencyPercent)
        .coerceIn(1, 100)
    // Scale existing theme surface alpha smoothly: 1% transparency keeps solid feel; 100% makes container transparent
    val opacityScale = if (transparencyPercent <= 1) 1f else (100 - transparencyPercent) / 99f
    val accentInt = (prefs[WidgetStateKeys.ACCENT_ARGB]
        ?: fallbackAppearance.customAccentArgb?.toLong()
        ?: fallbackAppearance.themePreset.primaryArgb.toLong()).toInt()
    val accent = Color(accentInt)
    val accentSoft = Color(
        red = accent.red,
        green = accent.green,
        blue = accent.blue,
        alpha = 0.22f,
    )

    val daySurface: Color
    val nightSurface: Color
    val dayInner: Color
    val nightInner: Color
    val dayCtrl: Color
    val nightCtrl: Color
    val dayTitle: Color
    val nightTitle: Color
    val daySub: Color
    val nightSub: Color

    when (themeStyle) {
        WidgetThemeStyle.DARK_GLASS -> {
            daySurface = Color(0xDF161923)
            nightSurface = Color(0xDF12151E)
            dayInner = Color(0x33FFFFFF)
            nightInner = Color(0x22FFFFFF)
            dayCtrl = Color(0x28FFFFFF)
            nightCtrl = Color(0x28FFFFFF)
            dayTitle = Color(0xFFF6F7FB)
            nightTitle = Color(0xFFF6F7FB)
            daySub = Color(0xFFB8C0D4)
            nightSub = Color(0xFFB8C0D4)
        }
        WidgetThemeStyle.AMOLED_BLACK -> {
            daySurface = Color(0xFF000000)
            nightSurface = Color(0xFF000000)
            dayInner = Color(0xFF14151B)
            nightInner = Color(0xFF14151B)
            dayCtrl = Color(0xFF1F212B)
            nightCtrl = Color(0xFF1F212B)
            dayTitle = Color.White
            nightTitle = Color.White
            daySub = Color(0xFFA0A7B8)
            nightSub = Color(0xFFA0A7B8)
        }
        WidgetThemeStyle.PRIMARY_TINT -> {
            val blendedDay = Color(
                red = (0.14f + accent.red * 0.28f).coerceIn(0f, 1f),
                green = (0.15f + accent.green * 0.28f).coerceIn(0f, 1f),
                blue = (0.18f + accent.blue * 0.28f).coerceIn(0f, 1f),
                alpha = 1f,
            )
            daySurface = blendedDay
            nightSurface = blendedDay
            dayInner = Color(0x24FFFFFF)
            nightInner = Color(0x24FFFFFF)
            dayCtrl = Color(0x2EFFFFFF)
            nightCtrl = Color(0x2EFFFFFF)
            dayTitle = Color.White
            nightTitle = Color.White
            daySub = Color(0xFFE0E5F2)
            nightSub = Color(0xFFE0E5F2)
        }
        WidgetThemeStyle.THEME_MATCH -> {
            val forceDark = themeMode == ThemeMode.DARK || themeMode == ThemeMode.AMOLED_BLACK
            val darkSurface = if (themeMode == ThemeMode.AMOLED_BLACK) Color(0xFF050507) else Color(0xFF191C24)
            val lightSurface = if (forceDark) darkSurface else Color(0xFFF5F6FA)
            val darkTitle = Color(0xFFF3F4F8)
            val lightTitle = if (forceDark) darkTitle else Color(0xFF151822)
            val darkSub = Color(0xFFB0B7C6)
            val lightSub = if (forceDark) darkSub else Color(0xFF555E70)

            daySurface = if (themeMode == ThemeMode.LIGHT) Color(0xFFF5F6FA) else lightSurface
            nightSurface = darkSurface
            dayInner = if (themeMode == ThemeMode.LIGHT) Color(0xFFE9ECF5) else if (forceDark) Color(0xFF232734) else Color(0xFFE9ECF5)
            nightInner = Color(0xFF232734)
            dayCtrl = if (themeMode == ThemeMode.LIGHT) Color(0xFFE2E6F2) else if (forceDark) Color(0xFF2A2F3D) else Color(0xFFE2E6F2)
            nightCtrl = Color(0xFF2A2F3D)
            dayTitle = lightTitle
            nightTitle = darkTitle
            daySub = lightSub
            nightSub = darkSub
        }
    }

    return ResolvedWidgetStyle(
        background = dayNightColorProvider(
            day = daySurface.copy(alpha = (daySurface.alpha * opacityScale).coerceIn(0f, 1f)),
            night = nightSurface.copy(alpha = (nightSurface.alpha * opacityScale).coerceIn(0f, 1f)),
        ),
        cardInner = dayNightColorProvider(
            day = dayInner.copy(alpha = (dayInner.alpha * opacityScale).coerceIn(0f, 1f)),
            night = nightInner.copy(alpha = (nightInner.alpha * opacityScale).coerceIn(0f, 1f)),
        ),
        controlButtonBg = dayNightColorProvider(
            day = dayCtrl.copy(alpha = (dayCtrl.alpha * (0.35f + 0.65f * opacityScale)).coerceIn(0f, 1f)),
            night = nightCtrl.copy(alpha = (nightCtrl.alpha * (0.35f + 0.65f * opacityScale)).coerceIn(0f, 1f)),
        ),
        titleColor = dayNightColorProvider(day = dayTitle, night = nightTitle),
        subtitleColor = dayNightColorProvider(day = daySub, night = nightSub),
        accentBg = dayNightColorProvider(day = accent, night = accent),
        accentContent = dayNightColorProvider(day = Color.White, night = Color.White),
        badgeBg = dayNightColorProvider(day = accentSoft, night = accentSoft),
        badgeContent = dayNightColorProvider(day = accent, night = accent),
        cornerRadius = cornerDp,
        showAlbum = showAlbum,
        showPrev = showPrev,
    )
}

private suspend fun loadRoundedArtworkBitmap(
    context: Context,
    artworkUri: String?,
    sizePx: Int,
    radiusPx: Float,
): Bitmap? = withContext(Dispatchers.IO) {
    if (artworkUri.isNullOrBlank()) return@withContext null
    runCatching {
        val raw = when {
            artworkUri.startsWith("file://") -> {
                val path = Uri.parse(artworkUri).path
                if (path != null && File(path).exists()) decodeSampledFile(path, sizePx) else null
            }
            artworkUri.startsWith("/") -> {
                if (File(artworkUri).exists()) decodeSampledFile(artworkUri, sizePx) else null
            }
            else -> {
                context.contentResolver.openInputStream(Uri.parse(artworkUri))?.use { stream ->
                    val opts = BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }
        } ?: return@runCatching null

        val scaled = Bitmap.createScaledBitmap(raw, sizePx, sizePx, true)
        if (scaled !== raw) raw.recycle()
        val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, sizePx, sizePx)
        val rectF = RectF(rect)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(rectF, radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, rect, rect, paint)
        scaled.recycle()
        output
    }.getOrNull()
}

private fun decodeSampledFile(path: String, targetSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > targetSize * 2 || bounds.outHeight / sample > targetSize * 2) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, opts)
}

@Composable
private fun WidgetThumbnail(
    bitmap: Bitmap?,
    style: ResolvedWidgetStyle,
    size: Dp,
    cornerRadius: Dp,
) {
    if (bitmap != null) {
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = "Album art",
            contentScale = ContentScale.Crop,
            modifier = GlanceModifier.size(size),
        )
    } else {
        Box(
            modifier = GlanceModifier
                .size(size)
                .cornerRadius(cornerRadius)
                .background(style.badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_music),
                contentDescription = "Album art",
                colorFilter = ColorFilter.tint(style.badgeContent),
                modifier = GlanceModifier.size(size * 0.48f),
            )
        }
    }
}

class YaazhCompactWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Single

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        Log.e("YaazhWidget", "Compact widget composition error; pushing fallback layout", throwable)
        pushFallbackRemoteViews(context, appWidgetId, R.layout.widget_initial_compact)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        }.getOrNull()
        val appearance = runCatching {
            entry?.preferencesRepository()?.appearancePreferences?.first()
        }.getOrNull() ?: AppearancePreferences()
        val currentPlayback = runCatching {
            entry?.playbackController()?.playbackState?.value
        }.getOrNull()

        val initialArtUri = currentPlayback?.currentSong?.artworkUri.orEmpty()
        val initialBitmap = loadRoundedArtworkBitmap(context, initialArtUri, sizePx = 112, radiusPx = 22f)

        provideContent {
            val prefs = currentState<Preferences>()
            val style = resolveWidgetStyle(prefs, appearance)
            val title = prefs[WidgetStateKeys.TITLE] ?: currentPlayback?.currentSong?.title ?: "Yaazh Music"
            val artist = prefs[WidgetStateKeys.ARTIST] ?: currentPlayback?.currentSong?.artist ?: "Tap to open library"
            val isPlaying = prefs[WidgetStateKeys.IS_PLAYING] ?: currentPlayback?.isPlaying ?: false
            val artUri = prefs[WidgetStateKeys.ARTWORK_URI] ?: initialArtUri

            val thumbBitmap by produceState<Bitmap?>(initialValue = initialBitmap, key1 = artUri) {
                value = if (artUri == initialArtUri) {
                    initialBitmap
                } else {
                    loadRoundedArtworkBitmap(context, artUri, sizePx = 112, radiusPx = 22f)
                }
            }

            CompactWidgetContent(
                style = style,
                title = title,
                artist = artist,
                isPlaying = isPlaying,
                thumbBitmap = thumbBitmap,
            )
        }
    }
}

@Composable
internal fun CompactWidgetContent(
    style: ResolvedWidgetStyle,
    title: String,
    artist: String,
    isPlaying: Boolean,
    thumbBitmap: Bitmap?,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(style.cornerRadius)
            .background(style.background)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WidgetThumbnail(
            bitmap = thumbBitmap,
            style = style,
            size = 46.dp,
            cornerRadius = 12.dp,
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = title,
                style = TextStyle(
                    color = style.titleColor,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Text(
                text = artist,
                style = TextStyle(
                    color = style.subtitleColor,
                    fontSize = 12.sp,
                ),
                maxLines = 1,
            )
        }
        Spacer(modifier = GlanceModifier.width(6.dp))
        if (style.showPrev) {
            Box(
                modifier = GlanceModifier
                    .size(34.dp)
                    .cornerRadius(17.dp)
                    .background(style.controlButtonBg)
                    .clickable(actionRunCallback<WidgetPreviousAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_prev),
                    contentDescription = "Previous",
                    colorFilter = ColorFilter.tint(style.titleColor),
                    modifier = GlanceModifier.size(18.dp),
                )
            }
            Spacer(modifier = GlanceModifier.width(6.dp))
        }
        Box(
            modifier = GlanceModifier
                .size(40.dp)
                .cornerRadius(20.dp)
                .background(style.accentBg)
                .clickable(actionRunCallback<WidgetTogglePlayAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play),
                contentDescription = if (isPlaying) "Pause" else "Play",
                colorFilter = ColorFilter.tint(style.accentContent),
                modifier = GlanceModifier.size(22.dp),
            )
        }
        Spacer(modifier = GlanceModifier.width(6.dp))
        Box(
            modifier = GlanceModifier
                .size(34.dp)
                .cornerRadius(17.dp)
                .background(style.controlButtonBg)
                .clickable(actionRunCallback<WidgetNextAction>()),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_next),
                contentDescription = "Next",
                colorFilter = ColorFilter.tint(style.titleColor),
                modifier = GlanceModifier.size(18.dp),
            )
        }
    }
}

class YaazhLargeWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode: SizeMode = SizeMode.Single

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        Log.e("YaazhWidget", "Large widget composition error; pushing fallback layout", throwable)
        pushFallbackRemoteViews(context, appWidgetId, R.layout.widget_initial_large)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val entry = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        }.getOrNull()
        val appearance = runCatching {
            entry?.preferencesRepository()?.appearancePreferences?.first()
        }.getOrNull() ?: AppearancePreferences()
        val currentPlayback = runCatching {
            entry?.playbackController()?.playbackState?.value
        }.getOrNull()

        val initialArtUri = currentPlayback?.currentSong?.artworkUri.orEmpty()
        val initialBitmap = loadRoundedArtworkBitmap(context, initialArtUri, sizePx = 160, radiusPx = 28f)

        provideContent {
            val prefs = currentState<Preferences>()
            val style = resolveWidgetStyle(prefs, appearance)
            val title = prefs[WidgetStateKeys.TITLE] ?: currentPlayback?.currentSong?.title ?: "Yaazh Offline Music"
            val artist = prefs[WidgetStateKeys.ARTIST] ?: currentPlayback?.currentSong?.artist ?: "Tap to choose music"
            val album = prefs[WidgetStateKeys.ALBUM] ?: currentPlayback?.currentSong?.album.orEmpty()
            val badge = prefs[WidgetStateKeys.FORMAT_BADGE]
                ?: currentPlayback?.currentSong?.audioFormat?.displayName
                ?: "OFFLINE AUDIO"
            val isPlaying = prefs[WidgetStateKeys.IS_PLAYING] ?: currentPlayback?.isPlaying ?: false
            val artUri = prefs[WidgetStateKeys.ARTWORK_URI] ?: initialArtUri

            val artBitmap by produceState<Bitmap?>(initialValue = initialBitmap, key1 = artUri) {
                value = if (artUri == initialArtUri) {
                    initialBitmap
                } else {
                    loadRoundedArtworkBitmap(context, artUri, sizePx = 160, radiusPx = 28f)
                }
            }

            LargeWidgetContent(
                style = style,
                title = title,
                artist = artist,
                album = album,
                badge = badge,
                isPlaying = isPlaying,
                artBitmap = artBitmap,
            )
        }
    }
}

@Composable
internal fun LargeWidgetContent(
    style: ResolvedWidgetStyle,
    title: String,
    artist: String,
    album: String,
    badge: String,
    isPlaying: Boolean,
    artBitmap: Bitmap?,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(style.cornerRadius)
            .background(style.background)
            .padding(14.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetThumbnail(
                bitmap = artBitmap,
                style = style,
                size = 76.dp,
                cornerRadius = 18.dp,
            )
            Spacer(modifier = GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Box(
                    modifier = GlanceModifier
                        .cornerRadius(8.dp)
                        .background(style.badgeBg)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge,
                        style = TextStyle(
                            color = style.badgeContent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = title,
                    style = TextStyle(
                        color = style.titleColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = if (style.showAlbum && album.isNotBlank()) "$artist • $album" else artist,
                    style = TextStyle(
                        color = style.subtitleColor,
                        fontSize = 13.sp,
                    ),
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(10.dp))

        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(22.dp)
                .background(style.cardInner)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (style.showPrev) {
                Box(
                    modifier = GlanceModifier
                        .size(40.dp)
                        .cornerRadius(20.dp)
                        .background(style.controlButtonBg)
                        .clickable(actionRunCallback<WidgetPreviousAction>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_prev),
                        contentDescription = "Previous",
                        colorFilter = ColorFilter.tint(style.titleColor),
                        modifier = GlanceModifier.size(22.dp),
                    )
                }
                Spacer(modifier = GlanceModifier.width(14.dp))
            }

            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(42.dp)
                    .cornerRadius(21.dp)
                    .background(style.accentBg)
                    .clickable(actionRunCallback<WidgetTogglePlayAction>()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play),
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    colorFilter = ColorFilter.tint(style.accentContent),
                    modifier = GlanceModifier.size(22.dp),
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = if (isPlaying) "Pause" else "Play",
                    style = TextStyle(
                        color = style.accentContent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            }

            Spacer(modifier = GlanceModifier.width(14.dp))
            Box(
                modifier = GlanceModifier
                    .size(40.dp)
                    .cornerRadius(20.dp)
                    .background(style.controlButtonBg)
                    .clickable(actionRunCallback<WidgetNextAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_next),
                    contentDescription = "Next",
                    colorFilter = ColorFilter.tint(style.titleColor),
                    modifier = GlanceModifier.size(22.dp),
                )
            }
        }
    }
}

private fun pushFallbackRemoteViews(
    context: Context,
    appWidgetId: Int,
    @LayoutRes layoutRes: Int,
) {
    runCatching {
        val rv = RemoteViews(context.packageName, layoutRes)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            appWidgetId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        rv.setOnClickPendingIntent(R.id.widget_root, pi)
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, rv)
    }
}

class YaazhCompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YaazhCompactWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.sureshsoudararajan.yaazh.ACTION_REFRESH_WIDGETS") {
            refreshFromEntryPoint(context)
        }
    }
}

class YaazhLargeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = YaazhLargeWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.sureshsoudararajan.yaazh.ACTION_REFRESH_WIDGETS") {
            refreshFromEntryPoint(context)
        }
    }
}

private fun refreshFromEntryPoint(context: Context) {
    YaazhWidgetUpdater.refreshFromEntryPoint(context)
}

object YaazhWidgetUpdater {
    private val updaterScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateMutex = Mutex()

    fun refreshFromEntryPoint(context: Context) {
        updaterScope.launch {
            runCatching {
                val appCtx = context.applicationContext
                val entry = EntryPointAccessors.fromApplication(appCtx, WidgetEntryPoint::class.java)
                val state = entry.playbackController().playbackState.value
                val appearance = entry.preferencesRepository().appearancePreferences.first()
                updateAllNow(appCtx, state, appearance)
            }
        }
    }

    fun updateAll(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences? = null,
    ) {
        updaterScope.launch {
            runCatching {
                val appCtx = context.applicationContext
                val resolvedAppearance = appearance
                    ?: EntryPointAccessors.fromApplication(appCtx, WidgetEntryPoint::class.java)
                        .preferencesRepository().appearancePreferences.first()
                updateAllNow(appCtx, state, resolvedAppearance)
            }
        }
    }

    suspend fun updateAllNow(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences,
    ) = updateMutex.withLock {
        val appCtx = context.applicationContext
        val manager = GlanceAppWidgetManager(appCtx)
        val compactIds = manager.getGlanceIds(YaazhCompactWidget::class.java)
        val largeIds = manager.getGlanceIds(YaazhLargeWidget::class.java)
        if (compactIds.isEmpty() && largeIds.isEmpty()) return@withLock

        val nonce = System.currentTimeMillis()
        val accentArg = appearance.customAccentArgb?.toLong() ?: appearance.themePreset.primaryArgb.toLong()

        suspend fun applyState(widget: GlanceAppWidget, ids: List<GlanceId>) {
            ids.forEach { glanceId ->
                runCatching {
                    updateAppWidgetState(appCtx, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                        prefs.toMutablePreferences().apply {
                            val song = state.currentSong
                            if (song != null) {
                                this[WidgetStateKeys.TITLE] = song.title
                                this[WidgetStateKeys.ARTIST] = song.artist
                                this[WidgetStateKeys.ALBUM] = song.album
                                this[WidgetStateKeys.FORMAT_BADGE] = song.audioFormat.displayName
                                this[WidgetStateKeys.ARTWORK_URI] = song.artworkUri.orEmpty()
                            } else {
                                this[WidgetStateKeys.TITLE] = "Yaazh Music"
                                this[WidgetStateKeys.ARTIST] = "Tap to play local music"
                                this[WidgetStateKeys.ALBUM] = ""
                                this[WidgetStateKeys.FORMAT_BADGE] = "OFFLINE AUDIO"
                                this[WidgetStateKeys.ARTWORK_URI] = ""
                            }
                            this[WidgetStateKeys.IS_PLAYING] = state.isPlaying
                            this[WidgetStateKeys.THEME_STYLE] = appearance.widgetThemeStyle.name
                            this[WidgetStateKeys.SHOW_ALBUM] = appearance.widgetShowAlbum
                            this[WidgetStateKeys.SHOW_PREV] = appearance.widgetShowPreviousButton
                            this[WidgetStateKeys.CORNER_RADIUS_DP] = appearance.widgetCornerRadiusDp
                            this[WidgetStateKeys.TRANSPARENCY_PERCENT] = appearance.widgetTransparencyPercent
                            this[WidgetStateKeys.ACCENT_ARGB] = accentArg
                            this[WidgetStateKeys.THEME_MODE] = appearance.themeMode.name
                            this[WidgetStateKeys.REFRESH_NONCE] = nonce
                        }
                    }
                    widget.update(appCtx, glanceId)
                }
            }
        }

        applyState(YaazhCompactWidget(), compactIds)
        applyState(YaazhLargeWidget(), largeIds)
    }
}
