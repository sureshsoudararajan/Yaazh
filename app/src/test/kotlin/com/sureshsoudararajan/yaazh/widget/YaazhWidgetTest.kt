package com.sureshsoudararajan.yaazh.widget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.sureshsoudararajan.yaazh.R
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.AudioFormat
import com.sureshsoudararajan.yaazh.core.model.PlaybackState
import com.sureshsoudararajan.yaazh.core.model.Song
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = Application::class)
class YaazhWidgetTest {

    @Test
    fun `initial widget XML layouts declare valid initialLayout and inflate cleanly`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val xmlPairs = listOf(
            R.xml.yaazh_compact_widget_info to R.layout.widget_initial_compact,
            R.xml.yaazh_large_widget_info to R.layout.widget_initial_large,
        )

        for ((providerXmlRes, expectedLayoutRes) in xmlPairs) {
            var resolvedInitialLayout = 0
            context.resources.getXml(providerXmlRes).use { parser ->
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "appwidget-provider") {
                        for (i in 0 until parser.attributeCount) {
                            if (parser.getAttributeName(i) == "initialLayout") {
                                resolvedInitialLayout = parser.getAttributeResourceValue(i, 0)
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            assertTrue("initialLayout missing in widget provider XML", resolvedInitialLayout != 0)
            assertEquals(expectedLayoutRes, resolvedInitialLayout)

            val rv = RemoteViews(context.packageName, resolvedInitialLayout)
            val inflated = rv.apply(context, FrameLayout(context))
            assertNotNull(inflated)
        }
    }

    @Test
    fun `live compact and large RemoteViews reflect playback state, transparency, and styles`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val art = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val playingState = PlaybackState(
            currentSong = Song(
                id = 10L,
                title = "Mannavane Mannavane",
                artist = "S. P. Balasubrahmanyam",
                album = "Thalapathi",
                durationMs = 240_000L,
                contentUri = "content://media/10",
                audioFormat = AudioFormat.FLAC,
            ),
            isPlaying = true,
        )

        for (style in WidgetThemeStyle.entries) {
            val appearance = AppearancePreferences(
                widgetThemeStyle = style,
                widgetTransparencyPercent = 45,
                widgetCornerRadiusDp = 24,
                widgetShowAlbum = true,
                widgetShowPreviousButton = true,
            )

            val compactRv = YaazhWidgetUpdater.buildCompactRemoteViews(context, playingState, appearance, art)
            val compactView = compactRv.apply(context, FrameLayout(context))
            assertEquals("Mannavane Mannavane", compactView.findViewById<TextView>(R.id.widget_title).text.toString())
            assertEquals("S. P. Balasubrahmanyam", compactView.findViewById<TextView>(R.id.widget_subtitle).text.toString())
            assertEquals(View.VISIBLE, compactView.findViewById<View>(R.id.widget_btn_prev).visibility)
            assertEquals(View.GONE, compactView.findViewById<ImageView>(R.id.widget_thumb_icon).visibility)

            val largeRv = YaazhWidgetUpdater.buildLargeRemoteViews(context, playingState, appearance, null)
            val largeView = largeRv.apply(context, FrameLayout(context))
            assertEquals("FLAC", largeView.findViewById<TextView>(R.id.widget_badge).text.toString())
            assertEquals("Mannavane Mannavane", largeView.findViewById<TextView>(R.id.widget_title).text.toString())
            assertEquals("S. P. Balasubrahmanyam • Thalapathi", largeView.findViewById<TextView>(R.id.widget_subtitle).text.toString())
            assertEquals("Pause", largeView.findViewById<TextView>(R.id.widget_play_label).text.toString())
            assertEquals(View.VISIBLE, largeView.findViewById<ImageView>(R.id.widget_thumb_icon).visibility)
        }

        // Verify empty / idle state and hidden previous button
        val hiddenPrevAppearance = AppearancePreferences(widgetShowPreviousButton = false, widgetTransparencyPercent = 100)
        val idleLarge = YaazhWidgetUpdater.buildLargeRemoteViews(context, PlaybackState(), hiddenPrevAppearance, null)
        val idleView = idleLarge.apply(context, FrameLayout(context))
        assertEquals("Yaazh Music", idleView.findViewById<TextView>(R.id.widget_title).text.toString())
        assertEquals(View.GONE, idleView.findViewById<View>(R.id.widget_btn_prev).visibility)
        assertEquals("Play", idleView.findViewById<TextView>(R.id.widget_play_label).text.toString())
    }

    @Test
    fun `widget play opens app when stopped or on android 12+ pause and uses broadcast when playing`() {
        val song = Song(id = 5L, title = "Song", artist = "Artist", album = "Album", durationMs = 100_000L, contentUri = "content://5")
        val playing = PlaybackState(currentSong = song, isPlaying = true)
        val paused = PlaybackState(currentSong = song, isPlaying = false)
        val empty = PlaybackState(currentSong = null, isPlaying = false)

        // Actively playing -> broadcast Pause without opening app
        assertFalse(shouldOpenAppForWidgetPlay(playing, isServiceActive = true, sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
        assertFalse(shouldOpenAppForWidgetPlay(playing, isServiceActive = false, sdkInt = Build.VERSION_CODES.Q))

        // App/service not running or nothing played before -> always open app
        assertTrue(shouldOpenAppForWidgetPlay(empty, isServiceActive = false, sdkInt = Build.VERSION_CODES.Q))
        assertTrue(shouldOpenAppForWidgetPlay(empty, isServiceActive = true, sdkInt = Build.VERSION_CODES.Q))
        assertTrue(shouldOpenAppForWidgetPlay(paused, isServiceActive = false, sdkInt = Build.VERSION_CODES.Q))
        assertTrue(shouldOpenAppForWidgetPlay(paused, isServiceActive = false, sdkInt = Build.VERSION_CODES.S))

        // Android 12+ paused in background must launch activity rather than risking background FGS start
        assertTrue(shouldOpenAppForWidgetPlay(paused, isServiceActive = true, sdkInt = Build.VERSION_CODES.S))
        assertFalse(shouldOpenAppForWidgetPlay(paused, isServiceActive = true, sdkInt = Build.VERSION_CODES.Q))
    }

    @Test
    fun `widgets disable and grey out previous and next skip buttons according to playback bounds`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val song = Song(id = 9L, title = "Solo Track", artist = "Artist", album = "Album", durationMs = 120_000L, contentUri = "content://9")
        val singleSongState = PlaybackState(
            currentSong = song,
            queue = listOf(song),
            currentIndex = 0,
            isPlaying = true,
            canSkipPrevious = false,
            canSkipNext = false,
        )
        val appearance = AppearancePreferences(widgetShowPreviousButton = true)

        val compactDisabled = YaazhWidgetUpdater.buildCompactRemoteViews(context, singleSongState, appearance, null, isServiceActive = true)
            .apply(context, FrameLayout(context))
        assertFalse(compactDisabled.findViewById<View>(R.id.widget_btn_prev).isEnabled)
        assertFalse(compactDisabled.findViewById<View>(R.id.widget_btn_next).isEnabled)

        val largeDisabled = YaazhWidgetUpdater.buildLargeRemoteViews(context, singleSongState, appearance, null, isServiceActive = true)
            .apply(context, FrameLayout(context))
        assertFalse(largeDisabled.findViewById<View>(R.id.widget_btn_prev).isEnabled)
        assertFalse(largeDisabled.findViewById<View>(R.id.widget_btn_next).isEnabled)

        val enabledState = singleSongState.copy(canSkipPrevious = true, canSkipNext = true)
        val compactEnabled = YaazhWidgetUpdater.buildCompactRemoteViews(context, enabledState, appearance, null, isServiceActive = true)
            .apply(context, FrameLayout(context))
        assertTrue(compactEnabled.findViewById<View>(R.id.widget_btn_prev).isEnabled)
        assertTrue(compactEnabled.findViewById<View>(R.id.widget_btn_next).isEnabled)

        val largeEnabled = YaazhWidgetUpdater.buildLargeRemoteViews(context, enabledState, appearance, null, isServiceActive = true)
            .apply(context, FrameLayout(context))
        assertTrue(largeEnabled.findViewById<View>(R.id.widget_btn_prev).isEnabled)
        assertTrue(largeEnabled.findViewById<View>(R.id.widget_btn_next).isEnabled)
    }

    @Test
    fun `center crop bounds preserve 1to1 square aspect ratio and recycle source bitmap`() {
        assertEquals(CropBounds(350, 0, 1250, 900), computeCenterCropBounds(1600, 900))
        assertEquals(CropBounds(0, 350, 900, 1250), computeCenterCropBounds(900, 1600))
        assertEquals(CropBounds(0, 0, 500, 500), computeCenterCropBounds(500, 500))

        val wideSource = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888)
        val cropped = cropRoundedSquareBitmap(wideSource, sizePx = 48, radiusPx = 12f)
        assertEquals(48, cropped.width)
        assertEquals(48, cropped.height)
        assertTrue(wideSource.isRecycled)
        assertFalse(cropped.isRecycled)
        cropped.recycle()
    }

    @Test
    fun `only primary compact receiver processes refresh broadcasts to avoid duplicate updates`() {
        assertTrue(shouldProcessWidgetBroadcast(handlesRefreshBroadcast = true, WidgetActions.ACTION_REFRESH))
        assertFalse(shouldProcessWidgetBroadcast(handlesRefreshBroadcast = false, WidgetActions.ACTION_REFRESH))
        assertTrue(shouldProcessWidgetBroadcast(handlesRefreshBroadcast = false, WidgetActions.ACTION_TOGGLE_PLAY))
        assertTrue(shouldProcessWidgetBroadcast(handlesRefreshBroadcast = false, WidgetActions.ACTION_NEXT))
        assertTrue(shouldProcessWidgetBroadcast(handlesRefreshBroadcast = false, WidgetActions.ACTION_PREVIOUS))
    }
}
