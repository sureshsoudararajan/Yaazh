package com.sureshsoudararajan.yaazh.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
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
import kotlin.math.roundToInt

object WidgetActions {
    const val ACTION_REFRESH = "com.sureshsoudararajan.yaazh.ACTION_REFRESH_WIDGETS"
    const val ACTION_TOGGLE_PLAY = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_TOGGLE_PLAY"
    const val ACTION_NEXT = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_NEXT"
    const val ACTION_PREVIOUS = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_PREVIOUS"
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun playbackController(): PlaybackController
    fun preferencesRepository(): PreferencesRepository
}

internal data class ResolvedWidgetColors(
    val surfaceArgb: Int,
    val innerArgb: Int,
    val controlBtnArgb: Int,
    val titleArgb: Int,
    val subtitleArgb: Int,
    val accentArgb: Int,
    val accentContentArgb: Int,
    val badgeBgArgb: Int,
    val badgeContentArgb: Int,
    val cornerRadiusPx: Float,
    val showAlbum: Boolean,
    val showPrev: Boolean,
)

internal fun resolveWidgetColors(
    appearance: AppearancePreferences,
    isSystemNight: Boolean,
): ResolvedWidgetColors {
    val accentArgb = (appearance.customAccentArgb?.toLong() ?: appearance.themePreset.primaryArgb.toLong()).toInt()
    val r = Color.red(accentArgb)
    val g = Color.green(accentArgb)
    val b = Color.blue(accentArgb)
    val badgeBg = Color.argb(56, r, g, b)

    val transparency = appearance.widgetTransparencyPercent.coerceIn(1, 100)
    val opacityScale = if (transparency <= 1) 1f else (100 - transparency) / 99f

    val useDark = when (appearance.themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED_BLACK -> true
        ThemeMode.SYSTEM -> isSystemNight
    }

    val rawSurface: Int
    val rawInner: Int
    val rawCtrl: Int
    val titleColor: Int
    val subColor: Int

    when (appearance.widgetThemeStyle) {
        WidgetThemeStyle.DARK_GLASS -> {
            rawSurface = Color.argb(0xDF, 0x16, 0x19, 0x23)
            rawInner = Color.argb(0x33, 0xFF, 0xFF, 0xFF)
            rawCtrl = Color.argb(0x28, 0xFF, 0xFF, 0xFF)
            titleColor = 0xFFF6F7FB.toInt()
            subColor = 0xFFB8C0D4.toInt()
        }
        WidgetThemeStyle.AMOLED_BLACK -> {
            rawSurface = 0xFF000000.toInt()
            rawInner = 0xFF14151B.toInt()
            rawCtrl = 0xFF1F212B.toInt()
            titleColor = Color.WHITE
            subColor = 0xFFA0A7B8.toInt()
        }
        WidgetThemeStyle.PRIMARY_TINT -> {
            val br = (36 + (r * 0.28f)).roundToInt().coerceIn(0, 255)
            val bg = (38 + (g * 0.28f)).roundToInt().coerceIn(0, 255)
            val bb = (46 + (b * 0.28f)).roundToInt().coerceIn(0, 255)
            rawSurface = Color.argb(0xFF, br, bg, bb)
            rawInner = Color.argb(0x24, 0xFF, 0xFF, 0xFF)
            rawCtrl = Color.argb(0x2E, 0xFF, 0xFF, 0xFF)
            titleColor = Color.WHITE
            subColor = 0xFFE0E5F2.toInt()
        }
        WidgetThemeStyle.THEME_MATCH -> {
            if (useDark) {
                rawSurface = if (appearance.themeMode == ThemeMode.AMOLED_BLACK) 0xFF050507.toInt() else 0xFF191C24.toInt()
                rawInner = 0xFF232734.toInt()
                rawCtrl = 0xFF2A2F3D.toInt()
                titleColor = 0xFFF3F4F8.toInt()
                subColor = 0xFFB0B7C6.toInt()
            } else {
                rawSurface = 0xFFF5F6FA.toInt()
                rawInner = 0xFFE9ECF5.toInt()
                rawCtrl = 0xFFE2E6F2.toInt()
                titleColor = 0xFF151822.toInt()
                subColor = 0xFF555E70.toInt()
            }
        }
    }

    return ResolvedWidgetColors(
        surfaceArgb = scaleAlpha(rawSurface, opacityScale),
        innerArgb = scaleAlpha(rawInner, opacityScale),
        controlBtnArgb = scaleAlpha(rawCtrl, 0.35f + 0.65f * opacityScale),
        titleArgb = titleColor,
        subtitleArgb = subColor,
        accentArgb = accentArgb,
        accentContentArgb = Color.WHITE,
        badgeBgArgb = badgeBg,
        badgeContentArgb = accentArgb,
        cornerRadiusPx = (appearance.widgetCornerRadiusDp.coerceIn(0, 32) * 1.5f),
        showAlbum = appearance.widgetShowAlbum,
        showPrev = appearance.widgetShowPreviousButton,
    )
}

private fun scaleAlpha(argb: Int, scale: Float): Int {
    val a = (Color.alpha(argb) * scale).roundToInt().coerceIn(0, 255)
    return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
}

private fun renderRoundedRectBitmap(
    widthPx: Int,
    heightPx: Int,
    colorArgb: Int,
    cornerRadiusPx: Float,
): Bitmap {
    val bmp = Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (Color.alpha(colorArgb) > 0) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colorArgb }
        canvas.drawRoundRect(
            RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat()),
            cornerRadiusPx,
            cornerRadiusPx,
            paint,
        )
    }
    return bmp
}

private fun renderRoundedIconBitmap(
    context: Context,
    sizePx: Int,
    cornerRadiusPx: Float,
    bgArgb: Int,
    @DrawableRes iconRes: Int,
    iconTintArgb: Int,
    iconPaddingPx: Int,
): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgArgb }
    canvas.drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), cornerRadiusPx, cornerRadiusPx, paint)

    ContextCompat.getDrawable(context, iconRes)?.mutate()?.let { rawDrawable ->
        val wrapped = DrawableCompat.wrap(rawDrawable)
        DrawableCompat.setTint(wrapped, iconTintArgb)
        wrapped.setBounds(iconPaddingPx, iconPaddingPx, sizePx - iconPaddingPx, sizePx - iconPaddingPx)
        wrapped.draw(canvas)
    }
    return bmp
}

private fun renderTintedVectorBitmap(
    context: Context,
    sizePx: Int,
    @DrawableRes iconRes: Int,
    iconTintArgb: Int,
): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    ContextCompat.getDrawable(context, iconRes)?.mutate()?.let { rawDrawable ->
        val wrapped = DrawableCompat.wrap(rawDrawable)
        DrawableCompat.setTint(wrapped, iconTintArgb)
        wrapped.setBounds(0, 0, sizePx, sizePx)
        wrapped.draw(canvas)
    }
    return bmp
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

abstract class BaseYaazhWidgetReceiver : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        val pendingResult = runCatching { goAsync() }.getOrNull()
        YaazhWidgetUpdater.refreshFromEntryPoint(context) {
            runCatching { pendingResult?.finish() }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action in setOf(
                WidgetActions.ACTION_REFRESH,
                WidgetActions.ACTION_TOGGLE_PLAY,
                WidgetActions.ACTION_NEXT,
                WidgetActions.ACTION_PREVIOUS,
            )
        ) {
            val pendingResult = runCatching { goAsync() }.getOrNull()
            YaazhWidgetUpdater.handleBroadcastAction(context, action) {
                runCatching { pendingResult?.finish() }
            }
        }
    }
}

class YaazhCompactWidgetReceiver : BaseYaazhWidgetReceiver()

class YaazhLargeWidgetReceiver : BaseYaazhWidgetReceiver()

object YaazhWidgetUpdater {
    private val updaterScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateMutex = Mutex()

    fun handleBroadcastAction(
        context: Context,
        action: String,
        onComplete: (() -> Unit)? = null,
    ) {
        updaterScope.launch {
            try {
                val appCtx = context.applicationContext
                val entry = EntryPointAccessors.fromApplication(appCtx, WidgetEntryPoint::class.java)
                val controller = entry.playbackController()
                when (action) {
                    WidgetActions.ACTION_TOGGLE_PLAY -> controller.togglePlayPause()
                    WidgetActions.ACTION_NEXT -> controller.skipToNext()
                    WidgetActions.ACTION_PREVIOUS -> controller.skipToPrevious()
                }
                val state = controller.playbackState.value
                val appearance = entry.preferencesRepository().appearancePreferences.first()
                updateAllNow(appCtx, state, appearance)
            } catch (t: Throwable) {
                Log.e("YaazhWidget", "Broadcast action $action failed", t)
            } finally {
                onComplete?.invoke()
            }
        }
    }

    fun refreshFromEntryPoint(
        context: Context,
        onComplete: (() -> Unit)? = null,
    ) {
        updaterScope.launch {
            try {
                val appCtx = context.applicationContext
                val entry = EntryPointAccessors.fromApplication(appCtx, WidgetEntryPoint::class.java)
                val state = entry.playbackController().playbackState.value
                val appearance = entry.preferencesRepository().appearancePreferences.first()
                updateAllNow(appCtx, state, appearance)
            } catch (t: Throwable) {
                Log.e("YaazhWidget", "Widget refresh failed", t)
            } finally {
                onComplete?.invoke()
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
        val manager = AppWidgetManager.getInstance(appCtx)
        val compactIds = manager.getAppWidgetIds(ComponentName(appCtx, YaazhCompactWidgetReceiver::class.java))
        val largeIds = manager.getAppWidgetIds(ComponentName(appCtx, YaazhLargeWidgetReceiver::class.java))
        if (compactIds.isEmpty() && largeIds.isEmpty()) return@withLock

        val artworkUri = state.currentSong?.artworkUri
        val thumbCompact = loadRoundedArtworkBitmap(appCtx, artworkUri, sizePx = 96, radiusPx = 22f)
        val thumbLarge = if (largeIds.isNotEmpty()) {
            loadRoundedArtworkBitmap(appCtx, artworkUri, sizePx = 144, radiusPx = 30f)
        } else {
            null
        }

        if (compactIds.isNotEmpty()) {
            val compactRv = buildCompactRemoteViews(appCtx, state, appearance, thumbCompact)
            compactIds.forEach { id ->
                runCatching { manager.updateAppWidget(id, compactRv) }
            }
        }
        if (largeIds.isNotEmpty()) {
            val largeRv = buildLargeRemoteViews(appCtx, state, appearance, thumbLarge)
            largeIds.forEach { id ->
                runCatching { manager.updateAppWidget(id, largeRv) }
            }
        }
    }

    internal fun buildCompactRemoteViews(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences,
        artBitmap: Bitmap?,
    ): RemoteViews {
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val style = resolveWidgetColors(appearance, isNight)
        val song = state.currentSong

        val rv = RemoteViews(context.packageName, R.layout.widget_live_compact)
        rv.setImageViewBitmap(
            R.id.widget_bg,
            renderRoundedRectBitmap(280, 76, style.surfaceArgb, style.cornerRadiusPx),
        )

        val thumb = artBitmap ?: renderRoundedIconBitmap(
            context = context,
            sizePx = 96,
            cornerRadiusPx = 22f,
            bgArgb = style.badgeBgArgb,
            iconRes = R.drawable.ic_widget_music,
            iconTintArgb = style.badgeContentArgb,
            iconPaddingPx = 22,
        )
        rv.setImageViewBitmap(R.id.widget_thumb, thumb)

        rv.setTextViewText(R.id.widget_title, song?.title ?: "Yaazh Music")
        rv.setTextColor(R.id.widget_title, style.titleArgb)
        rv.setTextViewText(R.id.widget_subtitle, song?.artist ?: "Tap to open library")
        rv.setTextColor(R.id.widget_subtitle, style.subtitleArgb)

        rv.setViewVisibility(R.id.widget_btn_prev, if (style.showPrev) View.VISIBLE else View.GONE)
        if (style.showPrev) {
            rv.setImageViewBitmap(
                R.id.widget_btn_prev,
                renderRoundedIconBitmap(
                    context = context,
                    sizePx = 68,
                    cornerRadiusPx = 34f,
                    bgArgb = style.controlBtnArgb,
                    iconRes = R.drawable.ic_widget_prev,
                    iconTintArgb = style.titleArgb,
                    iconPaddingPx = 16,
                ),
            )
            rv.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                broadcastIntent(context, YaazhCompactWidgetReceiver::class.java, WidgetActions.ACTION_PREVIOUS, 101),
            )
        }

        rv.setImageViewBitmap(
            R.id.widget_btn_play,
            renderRoundedIconBitmap(
                context = context,
                sizePx = 80,
                cornerRadiusPx = 40f,
                bgArgb = style.accentArgb,
                iconRes = if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                iconTintArgb = style.accentContentArgb,
                iconPaddingPx = 18,
            ),
        )
        rv.setOnClickPendingIntent(
            R.id.widget_btn_play,
            broadcastIntent(context, YaazhCompactWidgetReceiver::class.java, WidgetActions.ACTION_TOGGLE_PLAY, 102),
        )

        rv.setImageViewBitmap(
            R.id.widget_btn_next,
            renderRoundedIconBitmap(
                context = context,
                sizePx = 68,
                cornerRadiusPx = 34f,
                bgArgb = style.controlBtnArgb,
                iconRes = R.drawable.ic_widget_next,
                iconTintArgb = style.titleArgb,
                iconPaddingPx = 16,
            ),
        )
        rv.setOnClickPendingIntent(
            R.id.widget_btn_next,
            broadcastIntent(context, YaazhCompactWidgetReceiver::class.java, WidgetActions.ACTION_NEXT, 103),
        )

        rv.setOnClickPendingIntent(R.id.widget_root, launchAppIntent(context, 100))
        return rv
    }

    internal fun buildLargeRemoteViews(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences,
        artBitmap: Bitmap?,
    ): RemoteViews {
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val style = resolveWidgetColors(appearance, isNight)
        val song = state.currentSong

        val rv = RemoteViews(context.packageName, R.layout.widget_live_large)
        rv.setImageViewBitmap(
            R.id.widget_bg,
            renderRoundedRectBitmap(280, 150, style.surfaceArgb, style.cornerRadiusPx),
        )

        val thumb = artBitmap ?: renderRoundedIconBitmap(
            context = context,
            sizePx = 144,
            cornerRadiusPx = 32f,
            bgArgb = style.badgeBgArgb,
            iconRes = R.drawable.ic_widget_music,
            iconTintArgb = style.badgeContentArgb,
            iconPaddingPx = 34,
        )
        rv.setImageViewBitmap(R.id.widget_thumb, thumb)

        rv.setImageViewBitmap(
            R.id.widget_badge_bg,
            renderRoundedRectBitmap(96, 28, style.badgeBgArgb, 10f),
        )
        rv.setTextViewText(R.id.widget_badge, song?.audioFormat?.displayName ?: "OFFLINE AUDIO")
        rv.setTextColor(R.id.widget_badge, style.badgeContentArgb)

        rv.setTextViewText(R.id.widget_title, song?.title ?: "Yaazh Offline Music")
        rv.setTextColor(R.id.widget_title, style.titleArgb)

        val subText = if (song == null) {
            "Tap to choose music"
        } else if (style.showAlbum && song.album.isNotBlank()) {
            "${song.artist} • ${song.album}"
        } else {
            song.artist
        }
        rv.setTextViewText(R.id.widget_subtitle, subText)
        rv.setTextColor(R.id.widget_subtitle, style.subtitleArgb)

        rv.setImageViewBitmap(
            R.id.widget_inner_bg,
            renderRoundedRectBitmap(240, 56, style.innerArgb, 22f),
        )

        rv.setViewVisibility(R.id.widget_btn_prev, if (style.showPrev) View.VISIBLE else View.GONE)
        if (style.showPrev) {
            rv.setImageViewBitmap(
                R.id.widget_btn_prev,
                renderRoundedIconBitmap(
                    context = context,
                    sizePx = 80,
                    cornerRadiusPx = 40f,
                    bgArgb = style.controlBtnArgb,
                    iconRes = R.drawable.ic_widget_prev,
                    iconTintArgb = style.titleArgb,
                    iconPaddingPx = 18,
                ),
            )
            rv.setOnClickPendingIntent(
                R.id.widget_btn_prev,
                broadcastIntent(context, YaazhLargeWidgetReceiver::class.java, WidgetActions.ACTION_PREVIOUS, 201),
            )
        }

        rv.setImageViewBitmap(
            R.id.widget_play_pill_bg,
            renderRoundedRectBitmap(140, 48, style.accentArgb, 24f),
        )
        rv.setImageViewBitmap(
            R.id.widget_play_icon,
            renderTintedVectorBitmap(
                context = context,
                sizePx = 44,
                iconRes = if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                iconTintArgb = style.accentContentArgb,
            ),
        )
        rv.setTextViewText(R.id.widget_play_label, if (state.isPlaying) "Pause" else "Play")
        rv.setTextColor(R.id.widget_play_label, style.accentContentArgb)
        rv.setOnClickPendingIntent(
            R.id.widget_btn_play,
            broadcastIntent(context, YaazhLargeWidgetReceiver::class.java, WidgetActions.ACTION_TOGGLE_PLAY, 202),
        )

        rv.setImageViewBitmap(
            R.id.widget_btn_next,
            renderRoundedIconBitmap(
                context = context,
                sizePx = 80,
                cornerRadiusPx = 40f,
                bgArgb = style.controlBtnArgb,
                iconRes = R.drawable.ic_widget_next,
                iconTintArgb = style.titleArgb,
                iconPaddingPx = 18,
            ),
        )
        rv.setOnClickPendingIntent(
            R.id.widget_btn_next,
            broadcastIntent(context, YaazhLargeWidgetReceiver::class.java, WidgetActions.ACTION_NEXT, 203),
        )

        rv.setOnClickPendingIntent(R.id.widget_root, launchAppIntent(context, 200))
        return rv
    }

    private fun launchAppIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun broadcastIntent(
        context: Context,
        receiverClass: Class<*>,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, receiverClass).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
