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
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.core.graphics.ColorUtils
import com.sureshsoudararajan.yaazh.MainActivity
import com.sureshsoudararajan.yaazh.R
import com.sureshsoudararajan.yaazh.core.audio.PlaybackController
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.ThemeMode
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import com.sureshsoudararajan.yaazh.domain.repository.LibraryRepository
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
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.roundToInt
import kotlin.math.sqrt

object WidgetActions {
    const val ACTION_REFRESH = "com.sureshsoudararajan.yaazh.ACTION_REFRESH_WIDGETS"
    const val ACTION_TOGGLE_PLAY = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_TOGGLE_PLAY"
    const val ACTION_NEXT = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_NEXT"
    const val ACTION_PREVIOUS = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_PREVIOUS"
    const val ACTION_DISABLED_NOOP = "com.sureshsoudararajan.yaazh.ACTION_WIDGET_DISABLED_NOOP"
    const val ACTION_PLAY_FROM_WIDGET = "com.sureshsoudararajan.yaazh.ACTION_PLAY_FROM_WIDGET"
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun playbackController(): PlaybackController
    fun preferencesRepository(): PreferencesRepository
    fun libraryRepository(): LibraryRepository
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
    val cornerRadiusDp: Float,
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
    val accentContentArgb = if (ColorUtils.calculateLuminance(accentArgb) > 0.52) {
        0xFF14151A.toInt()
    } else {
        Color.WHITE
    }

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
            rawSurface = Color.argb(0xE2, 0x16, 0x19, 0x23)
            rawInner = Color.argb(0x2E, 0xFF, 0xFF, 0xFF)
            rawCtrl = Color.argb(0x28, 0xFF, 0xFF, 0xFF)
            titleColor = 0xFFF6F7FB.toInt()
            subColor = 0xFFB8C0D4.toInt()
        }
        WidgetThemeStyle.AMOLED_BLACK -> {
            rawSurface = 0xFF000000.toInt()
            rawInner = 0xFF14151B.toInt()
            rawCtrl = 0xFF222530.toInt()
            titleColor = Color.WHITE
            subColor = 0xFFA4ABBC.toInt()
        }
        WidgetThemeStyle.PRIMARY_TINT -> {
            val br = (36 + (r * 0.28f)).roundToInt().coerceIn(0, 255)
            val bg = (38 + (g * 0.28f)).roundToInt().coerceIn(0, 255)
            val bb = (46 + (b * 0.28f)).roundToInt().coerceIn(0, 255)
            rawSurface = Color.argb(0xFF, br, bg, bb)
            rawInner = Color.argb(0x24, 0xFF, 0xFF, 0xFF)
            rawCtrl = Color.argb(0x32, 0xFF, 0xFF, 0xFF)
            titleColor = Color.WHITE
            subColor = 0xFFE0E5F2.toInt()
        }
        WidgetThemeStyle.THEME_MATCH -> {
            if (useDark) {
                rawSurface = if (appearance.themeMode == ThemeMode.AMOLED_BLACK) 0xFF050507.toInt() else 0xFF191C24.toInt()
                rawInner = 0xFF232734.toInt()
                rawCtrl = 0xFF2E3444.toInt()
                titleColor = 0xFFF3F4F8.toInt()
                subColor = 0xFFB0B7C6.toInt()
            } else {
                rawSurface = 0xFFF5F6FA.toInt()
                rawInner = 0xFFE9ECF5.toInt()
                rawCtrl = 0xFFDCE1EF.toInt()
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
        accentContentArgb = accentContentArgb,
        badgeBgArgb = badgeBg,
        badgeContentArgb = accentArgb,
        cornerRadiusDp = appearance.widgetCornerRadiusDp.coerceIn(0, 32).toFloat(),
        showAlbum = appearance.widgetShowAlbum,
        showPrev = appearance.widgetShowPreviousButton,
    )
}

private fun scaleAlpha(argb: Int, scale: Float): Int {
    val a = (Color.alpha(argb) * scale).roundToInt().coerceIn(0, 255)
    return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
}

private const val MAX_SHAPE_PIXELS = 48_000L

private fun renderRoundedRectBitmap(
    widthPx: Int,
    heightPx: Int,
    colorArgb: Int,
    cornerRadiusPx: Float,
): Bitmap {
    var w = widthPx.coerceAtLeast(2)
    var h = heightPx.coerceAtLeast(2)
    var radius = cornerRadiusPx
    val totalPixels = w.toLong() * h.toLong()
    if (totalPixels > MAX_SHAPE_PIXELS) {
        val scale = sqrt(MAX_SHAPE_PIXELS.toDouble() / totalPixels.toDouble())
        w = (w * scale).roundToInt().coerceAtLeast(2)
        h = (h * scale).roundToInt().coerceAtLeast(2)
        radius = (cornerRadiusPx * scale).toFloat()
    }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (Color.alpha(colorArgb) > 0) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            color = colorArgb
            style = Paint.Style.FILL
        }
        val maxRadius = minOf(w, h) / 2f
        val safeRadius = radius.coerceIn(0f, maxRadius)
        canvas.drawRoundRect(
            RectF(0f, 0f, w.toFloat(), h.toFloat()),
            safeRadius,
            safeRadius,
            paint,
        )
    }
    return bmp
}

private fun renderCircleBitmap(
    sizePx: Int,
    colorArgb: Int,
): Bitmap {
    val s = sizePx.coerceIn(2, 128)
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    if (Color.alpha(colorArgb) > 0) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            color = colorArgb
            style = Paint.Style.FILL
        }
        val radius = s / 2f
        canvas.drawCircle(radius, radius, radius, paint)
    }
    return bmp
}

private fun setCrispVectorIcon(
    rv: RemoteViews,
    @IdRes viewId: Int,
    @DrawableRes iconRes: Int,
    tintArgb: Int,
) {
    rv.setImageViewResource(viewId, iconRes)
    val opaque = Color.rgb(Color.red(tintArgb), Color.green(tintArgb), Color.blue(tintArgb))
    rv.setInt(viewId, "setColorFilter", opaque)
    rv.setInt(viewId, "setImageAlpha", Color.alpha(tintArgb))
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
                val parsedUri = Uri.parse(artworkUri)
                decodeSampledContentUri(context, parsedUri, sizePx)
            }
        } ?: return@runCatching null

        if (raw.width <= 0 || raw.height <= 0 || sizePx <= 0) {
            if (!raw.isRecycled) raw.recycle()
            return@runCatching null
        }
        cropRoundedSquareBitmap(raw, sizePx, radiusPx)
    }.getOrNull()
}

internal data class CropBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

internal fun computeCenterCropBounds(srcWidth: Int, srcHeight: Int): CropBounds {
    val w = srcWidth.coerceAtLeast(1)
    val h = srcHeight.coerceAtLeast(1)
    val side = minOf(w, h)
    val left = (w - side) / 2
    val top = (h - side) / 2
    return CropBounds(left = left, top = top, right = left + side, bottom = top + side)
}

internal fun cropRoundedSquareBitmap(
    source: Bitmap,
    sizePx: Int,
    radiusPx: Float,
): Bitmap {
    val target = sizePx.coerceAtLeast(1)
    val output = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val dstRect = Rect(0, 0, target, target)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawRoundRect(RectF(dstRect), radiusPx, radiusPx, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val crop = computeCenterCropBounds(source.width, source.height)
        val srcRect = Rect(crop.left, crop.top, crop.right, crop.bottom)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return output
    } finally {
        if (source !== output && !source.isRecycled) {
            source.recycle()
        }
    }
}

private fun decodeSampledContentUri(context: Context, uri: Uri, targetSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, bounds)
    }
    var sample = 1
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        while (bounds.outWidth / sample > targetSize * 2 || bounds.outHeight / sample > targetSize * 2) {
            sample *= 2
        }
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, opts)
    }
}

private fun decodeSampledFile(path: String, targetSize: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        while (bounds.outWidth / sample > targetSize * 2 || bounds.outHeight / sample > targetSize * 2) {
            sample *= 2
        }
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, opts)
}

abstract class BaseYaazhWidgetReceiver : AppWidgetProvider() {

    protected open val handlesRefreshBroadcast: Boolean = false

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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = runCatching { goAsync() }.getOrNull()
        YaazhWidgetUpdater.refreshFromEntryPoint(context) {
            runCatching { pendingResult?.finish() }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (shouldProcessWidgetBroadcast(handlesRefreshBroadcast, action)) {
            val pendingResult = runCatching { goAsync() }.getOrNull()
            YaazhWidgetUpdater.handleBroadcastAction(context, action) {
                runCatching { pendingResult?.finish() }
            }
        }
    }
}

class YaazhCompactWidgetReceiver : BaseYaazhWidgetReceiver() {
    override val handlesRefreshBroadcast: Boolean = true
}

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
                val beforeState = controller.playbackState.value
                if (action == WidgetActions.ACTION_TOGGLE_PLAY &&
                    beforeState.queue.isEmpty() &&
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                ) {
                    entry.libraryRepository().restoreLastPlayback(autoPlayOverride = true)
                } else {
                    withContext(Dispatchers.Main) {
                        when (action) {
                            WidgetActions.ACTION_TOGGLE_PLAY -> controller.togglePlayPause()
                            WidgetActions.ACTION_NEXT -> controller.skipToNext()
                            WidgetActions.ACTION_PREVIOUS -> controller.skipToPrevious()
                        }
                    }
                }
                val isPlaybackCommand = action == WidgetActions.ACTION_TOGGLE_PLAY ||
                    action == WidgetActions.ACTION_NEXT ||
                    action == WidgetActions.ACTION_PREVIOUS
                val state = if (isPlaybackCommand && beforeState.queue.isNotEmpty()) {
                    withTimeoutOrNull(450L) {
                        controller.playbackState.first {
                            it.isPlaying != beforeState.isPlaying ||
                                it.currentIndex != beforeState.currentIndex ||
                                it.currentSong?.id != beforeState.currentSong?.id
                        }
                    } ?: controller.playbackState.value
                } else {
                    controller.playbackState.value
                }
                val appearance = entry.preferencesRepository().appearancePreferences.first()
                updateAllNow(appCtx, state, appearance, controller.isServiceActive)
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
                val controller = entry.playbackController()
                val state = controller.playbackState.value
                val appearance = entry.preferencesRepository().appearancePreferences.first()
                updateAllNow(appCtx, state, appearance, controller.isServiceActive)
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
        isServiceActive: Boolean? = null,
    ) {
        updaterScope.launch {
            runCatching {
                val appCtx = context.applicationContext
                val entry = EntryPointAccessors.fromApplication(appCtx, WidgetEntryPoint::class.java)
                val resolvedAppearance = appearance
                    ?: entry.preferencesRepository().appearancePreferences.first()
                val resolvedServiceActive = isServiceActive ?: entry.playbackController().isServiceActive
                updateAllNow(appCtx, state, resolvedAppearance, resolvedServiceActive)
            }
        }
    }

    suspend fun updateAllNow(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences,
        isServiceActive: Boolean = false,
    ) = updateMutex.withLock {
        val appCtx = context.applicationContext
        val manager = AppWidgetManager.getInstance(appCtx)
        val compactIds = manager.getAppWidgetIds(ComponentName(appCtx, YaazhCompactWidgetReceiver::class.java))
        val largeIds = manager.getAppWidgetIds(ComponentName(appCtx, YaazhLargeWidgetReceiver::class.java))
        if (compactIds.isEmpty() && largeIds.isEmpty()) return@withLock

        val artDensity = appCtx.resources.displayMetrics.density.coerceIn(1.5f, 2.5f)
        val artworkUri = state.currentSong?.artworkUri
        val thumbCompact = if (compactIds.isNotEmpty()) {
            loadRoundedArtworkBitmap(
                context = appCtx,
                artworkUri = artworkUri,
                sizePx = (48f * artDensity).roundToInt(),
                radiusPx = 14f * artDensity,
            )
        } else {
            null
        }
        val thumbLarge = if (largeIds.isNotEmpty()) {
            loadRoundedArtworkBitmap(
                context = appCtx,
                artworkUri = artworkUri,
                sizePx = (76f * artDensity).roundToInt(),
                radiusPx = 18f * artDensity,
            )
        } else {
            null
        }

        val sharedShapes = HashMap<ShapeBitmapKey, Bitmap>()
        try {
            if (compactIds.isNotEmpty()) {
                compactIds.forEach { id ->
                    val opts = manager.getAppWidgetOptions(id)
                    val widthDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320).coerceAtLeast(200)
                    val heightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 72).coerceAtLeast(56)
                    val compactRv = buildCompactRemoteViews(
                        context = appCtx,
                        state = state,
                        appearance = appearance,
                        artBitmap = thumbCompact,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        isServiceActive = isServiceActive,
                        shapeCache = sharedShapes,
                    )
                    runCatching { manager.updateAppWidget(id, compactRv) }
                }
            }
            if (largeIds.isNotEmpty()) {
                largeIds.forEach { id ->
                    val opts = manager.getAppWidgetOptions(id)
                    val widthDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320).coerceAtLeast(220)
                    val heightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 164).coerceAtLeast(110)
                    val largeRv = buildLargeRemoteViews(
                        context = appCtx,
                        state = state,
                        appearance = appearance,
                        artBitmap = thumbLarge,
                        widthDp = widthDp,
                        heightDp = heightDp,
                        isServiceActive = isServiceActive,
                        shapeCache = sharedShapes,
                    )
                    runCatching { manager.updateAppWidget(id, largeRv) }
                }
            }
        } finally {
            thumbCompact?.recycle()
            thumbLarge?.recycle()
            sharedShapes.values.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    internal data class ShapeBitmapKey(
        val isCircle: Boolean,
        val widthPx: Int,
        val heightPx: Int,
        val colorArgb: Int,
        val cornerRadiusTenths: Int,
    )

    private fun obtainRoundedRectBitmap(
        shapeCache: MutableMap<ShapeBitmapKey, Bitmap>?,
        widthPx: Int,
        heightPx: Int,
        colorArgb: Int,
        cornerRadiusPx: Float,
    ): Bitmap {
        if (shapeCache == null) {
            return renderRoundedRectBitmap(widthPx, heightPx, colorArgb, cornerRadiusPx)
        }
        val key = ShapeBitmapKey(
            isCircle = false,
            widthPx = widthPx.coerceAtLeast(2),
            heightPx = heightPx.coerceAtLeast(2),
            colorArgb = colorArgb,
            cornerRadiusTenths = (cornerRadiusPx * 10f).roundToInt(),
        )
        return shapeCache.getOrPut(key) {
            renderRoundedRectBitmap(widthPx, heightPx, colorArgb, cornerRadiusPx)
        }
    }

    private fun obtainCircleBitmap(
        shapeCache: MutableMap<ShapeBitmapKey, Bitmap>?,
        sizePx: Int,
        colorArgb: Int,
    ): Bitmap {
        if (shapeCache == null) {
            return renderCircleBitmap(sizePx, colorArgb)
        }
        val s = sizePx.coerceIn(2, 128)
        val key = ShapeBitmapKey(
            isCircle = true,
            widthPx = s,
            heightPx = s,
            colorArgb = colorArgb,
            cornerRadiusTenths = 0,
        )
        return shapeCache.getOrPut(key) {
            renderCircleBitmap(s, colorArgb)
        }
    }

    internal fun buildCompactRemoteViews(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences,
        artBitmap: Bitmap?,
        widthDp: Int = 320,
        heightDp: Int = 72,
        isServiceActive: Boolean = false,
        shapeCache: MutableMap<ShapeBitmapKey, Bitmap>? = null,
    ): RemoteViews {
        val density = context.resources.displayMetrics.density.coerceIn(1f, 2f)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val style = resolveWidgetColors(appearance, isNight)
        val song = state.currentSong

        val rv = RemoteViews(context.packageName, R.layout.widget_live_compact)
        rv.setImageViewBitmap(
            R.id.widget_bg,
            obtainRoundedRectBitmap(
                shapeCache = shapeCache,
                widthPx = (widthDp * density).roundToInt(),
                heightPx = (heightDp * density).roundToInt(),
                colorArgb = style.surfaceArgb,
                cornerRadiusPx = style.cornerRadiusDp * density,
            ),
        )

        val thumbPx = (48f * density).roundToInt()
        if (artBitmap != null) {
            rv.setImageViewBitmap(R.id.widget_thumb, artBitmap)
            rv.setViewVisibility(R.id.widget_thumb_icon, View.GONE)
        } else {
            rv.setImageViewBitmap(
                R.id.widget_thumb,
                obtainRoundedRectBitmap(shapeCache, thumbPx, thumbPx, style.badgeBgArgb, 14f * density),
            )
            rv.setViewVisibility(R.id.widget_thumb_icon, View.VISIBLE)
            setCrispVectorIcon(rv, R.id.widget_thumb_icon, R.drawable.ic_widget_music, style.badgeContentArgb)
        }

        rv.setTextViewText(R.id.widget_title, song?.title ?: "Yaazh Music")
        rv.setTextColor(R.id.widget_title, style.titleArgb)
        rv.setTextViewText(R.id.widget_subtitle, song?.artist ?: "Tap to open library")
        rv.setTextColor(R.id.widget_subtitle, style.subtitleArgb)

        val prevSizePx = (36f * density).roundToInt()
        rv.setViewVisibility(R.id.widget_btn_prev, if (style.showPrev) View.VISIBLE else View.GONE)
        if (style.showPrev) {
            bindWidgetSkipButton(
                context = context,
                rv = rv,
                buttonId = R.id.widget_btn_prev,
                bgId = R.id.widget_btn_prev_bg,
                iconId = R.id.widget_btn_prev_icon,
                iconRes = R.drawable.ic_widget_prev,
                sizePx = prevSizePx,
                style = style,
                enabled = state.canSkipPrevious,
                receiverClass = YaazhCompactWidgetReceiver::class.java,
                action = WidgetActions.ACTION_PREVIOUS,
                requestCode = 101,
                shapeCache = shapeCache,
            )
        }

        val playSizePx = (42f * density).roundToInt()
        rv.setImageViewBitmap(
            R.id.widget_btn_play_bg,
            obtainCircleBitmap(shapeCache, playSizePx, style.accentArgb),
        )
        setCrispVectorIcon(
            rv = rv,
            viewId = R.id.widget_btn_play_icon,
            iconRes = if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            tintArgb = style.accentContentArgb,
        )
        rv.setOnClickPendingIntent(
            R.id.widget_btn_play,
            if (shouldOpenAppForWidgetPlay(state, isServiceActive)) {
                launchPlayFromWidgetIntent(context, 102)
            } else {
                broadcastIntent(context, YaazhCompactWidgetReceiver::class.java, WidgetActions.ACTION_TOGGLE_PLAY, 102)
            },
        )

        bindWidgetSkipButton(
            context = context,
            rv = rv,
            buttonId = R.id.widget_btn_next,
            bgId = R.id.widget_btn_next_bg,
            iconId = R.id.widget_btn_next_icon,
            iconRes = R.drawable.ic_widget_next,
            sizePx = prevSizePx,
            style = style,
            enabled = state.canSkipNext,
            receiverClass = YaazhCompactWidgetReceiver::class.java,
            action = WidgetActions.ACTION_NEXT,
            requestCode = 103,
            shapeCache = shapeCache,
        )

        rv.setOnClickPendingIntent(R.id.widget_root, launchAppIntent(context, 100))
        return rv
    }

    internal fun buildLargeRemoteViews(
        context: Context,
        state: PlaybackState,
        appearance: AppearancePreferences,
        artBitmap: Bitmap?,
        widthDp: Int = 320,
        heightDp: Int = 164,
        isServiceActive: Boolean = false,
        shapeCache: MutableMap<ShapeBitmapKey, Bitmap>? = null,
    ): RemoteViews {
        val density = context.resources.displayMetrics.density.coerceIn(1f, 2f)
        val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val style = resolveWidgetColors(appearance, isNight)
        val song = state.currentSong

        val rv = RemoteViews(context.packageName, R.layout.widget_live_large)
        rv.setImageViewBitmap(
            R.id.widget_bg,
            obtainRoundedRectBitmap(
                shapeCache = shapeCache,
                widthPx = (widthDp * density).roundToInt(),
                heightPx = (heightDp * density).roundToInt(),
                colorArgb = style.surfaceArgb,
                cornerRadiusPx = style.cornerRadiusDp * density,
            ),
        )

        val thumbPx = (76f * density).roundToInt()
        if (artBitmap != null) {
            rv.setImageViewBitmap(R.id.widget_thumb, artBitmap)
            rv.setViewVisibility(R.id.widget_thumb_icon, View.GONE)
        } else {
            rv.setImageViewBitmap(
                R.id.widget_thumb,
                obtainRoundedRectBitmap(shapeCache, thumbPx, thumbPx, style.badgeBgArgb, 18f * density),
            )
            rv.setViewVisibility(R.id.widget_thumb_icon, View.VISIBLE)
            setCrispVectorIcon(rv, R.id.widget_thumb_icon, R.drawable.ic_widget_music, style.badgeContentArgb)
        }

        rv.setImageViewBitmap(
            R.id.widget_badge_bg,
            obtainRoundedRectBitmap(
                shapeCache = shapeCache,
                widthPx = (96f * density).roundToInt(),
                heightPx = (20f * density).roundToInt(),
                colorArgb = style.badgeBgArgb,
                cornerRadiusPx = 10f * density,
            ),
        )
        rv.setTextViewText(R.id.widget_badge, song?.audioFormat?.displayName ?: "OFFLINE AUDIO")
        rv.setTextColor(R.id.widget_badge, style.badgeContentArgb)

        rv.setTextViewText(R.id.widget_title, song?.title ?: "Yaazh Music")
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

        val innerWidthDp = (widthDp - 28).coerceAtLeast(180)
        rv.setImageViewBitmap(
            R.id.widget_inner_bg,
            obtainRoundedRectBitmap(
                shapeCache = shapeCache,
                widthPx = (innerWidthDp * density).roundToInt(),
                heightPx = (56f * density).roundToInt(),
                colorArgb = style.innerArgb,
                cornerRadiusPx = 18f * density,
            ),
        )

        val ctrlSizePx = (40f * density).roundToInt()
        rv.setViewVisibility(R.id.widget_btn_prev, if (style.showPrev) View.VISIBLE else View.GONE)
        if (style.showPrev) {
            bindWidgetSkipButton(
                context = context,
                rv = rv,
                buttonId = R.id.widget_btn_prev,
                bgId = R.id.widget_btn_prev_bg,
                iconId = R.id.widget_btn_prev_icon,
                iconRes = R.drawable.ic_widget_prev,
                sizePx = ctrlSizePx,
                style = style,
                enabled = state.canSkipPrevious,
                receiverClass = YaazhLargeWidgetReceiver::class.java,
                action = WidgetActions.ACTION_PREVIOUS,
                requestCode = 201,
                shapeCache = shapeCache,
            )
        }

        val pillWidthDp = (innerWidthDp - (if (style.showPrev) 124 else 72)).coerceAtLeast(110)
        val pillHeightPx = (42f * density).roundToInt()
        rv.setImageViewBitmap(
            R.id.widget_play_pill_bg,
            obtainRoundedRectBitmap(
                shapeCache = shapeCache,
                widthPx = (pillWidthDp * density).roundToInt(),
                heightPx = pillHeightPx,
                colorArgb = style.accentArgb,
                cornerRadiusPx = pillHeightPx / 2f,
            ),
        )
        setCrispVectorIcon(
            rv = rv,
            viewId = R.id.widget_play_icon,
            iconRes = if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            tintArgb = style.accentContentArgb,
        )
        rv.setTextViewText(R.id.widget_play_label, if (state.isPlaying) "Pause" else "Play")
        rv.setTextColor(R.id.widget_play_label, style.accentContentArgb)
        rv.setOnClickPendingIntent(
            R.id.widget_btn_play,
            if (shouldOpenAppForWidgetPlay(state, isServiceActive)) {
                launchPlayFromWidgetIntent(context, 202)
            } else {
                broadcastIntent(context, YaazhLargeWidgetReceiver::class.java, WidgetActions.ACTION_TOGGLE_PLAY, 202)
            },
        )

        bindWidgetSkipButton(
            context = context,
            rv = rv,
            buttonId = R.id.widget_btn_next,
            bgId = R.id.widget_btn_next_bg,
            iconId = R.id.widget_btn_next_icon,
            iconRes = R.drawable.ic_widget_next,
            sizePx = ctrlSizePx,
            style = style,
            enabled = state.canSkipNext,
            receiverClass = YaazhLargeWidgetReceiver::class.java,
            action = WidgetActions.ACTION_NEXT,
            requestCode = 203,
            shapeCache = shapeCache,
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

    private fun launchPlayFromWidgetIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = WidgetActions.ACTION_PLAY_FROM_WIDGET
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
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

    private fun bindWidgetSkipButton(
        context: Context,
        rv: RemoteViews,
        @IdRes buttonId: Int,
        @IdRes bgId: Int,
        @IdRes iconId: Int,
        @DrawableRes iconRes: Int,
        sizePx: Int,
        style: ResolvedWidgetColors,
        enabled: Boolean,
        receiverClass: Class<*>,
        action: String,
        requestCode: Int,
        shapeCache: MutableMap<ShapeBitmapKey, Bitmap>? = null,
    ) {
        val bgArgb = if (enabled) {
            style.controlBtnArgb
        } else {
            ColorUtils.setAlphaComponent(
                style.controlBtnArgb,
                (Color.alpha(style.controlBtnArgb) * 0.45f).roundToInt().coerceIn(0, 255),
            )
        }
        val iconTint = if (enabled) {
            style.titleArgb
        } else {
            ColorUtils.setAlphaComponent(style.titleArgb, 97)
        }
        rv.setImageViewBitmap(bgId, obtainCircleBitmap(shapeCache, sizePx, bgArgb))
        setCrispVectorIcon(rv, iconId, iconRes, iconTint)
        rv.setBoolean(buttonId, "setEnabled", enabled)
        rv.setOnClickPendingIntent(
            buttonId,
            if (enabled) {
                broadcastIntent(context, receiverClass, action, requestCode)
            } else {
                broadcastIntent(context, receiverClass, WidgetActions.ACTION_DISABLED_NOOP, requestCode)
            },
        )
    }
}

internal fun shouldProcessWidgetBroadcast(
    handlesRefreshBroadcast: Boolean,
    action: String,
): Boolean = when (action) {
    WidgetActions.ACTION_REFRESH -> handlesRefreshBroadcast
    WidgetActions.ACTION_TOGGLE_PLAY,
    WidgetActions.ACTION_NEXT,
    WidgetActions.ACTION_PREVIOUS,
    -> true
    else -> false
}

internal fun shouldOpenAppForWidgetPlay(
    state: PlaybackState,
    isServiceActive: Boolean,
    sdkInt: Int = Build.VERSION.SDK_INT,
): Boolean {
    if (state.isPlaying) return false
    if (!isServiceActive || state.currentSong == null) return true
    return sdkInt >= Build.VERSION_CODES.S
}
