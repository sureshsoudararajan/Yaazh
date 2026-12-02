package com.sureshsoudararajan.yaazh.widget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import com.sureshsoudararajan.yaazh.R
import com.sureshsoudararajan.yaazh.core.model.AppearancePreferences
import com.sureshsoudararajan.yaazh.core.model.WidgetThemeStyle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    @Test
    fun `compact and large Glance widgets compose and inflate RemoteViews without error`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val remoteViews = GlanceRemoteViews()
        val bitmap = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888)

        for (themeStyle in WidgetThemeStyle.entries) {
            val prefs = mutablePreferencesOf(
                WidgetStateKeys.THEME_STYLE to themeStyle.name,
                WidgetStateKeys.TRANSPARENCY_PERCENT to 50,
                WidgetStateKeys.CORNER_RADIUS_DP to 20,
            )
            val style = resolveWidgetStyle(prefs, AppearancePreferences(widgetThemeStyle = themeStyle))

            val compactResult = remoteViews.compose(
                context = context,
                size = DpSize(300.dp, 64.dp),
            ) {
                CompactWidgetContent(
                    style = style,
                    title = "Mannavane Mannavane",
                    artist = "S. P. Balasubrahmanyam",
                    isPlaying = true,
                    thumbBitmap = bitmap,
                )
            }
            val compactView = compactResult.remoteViews.apply(context, FrameLayout(context))
            assertNotNull(compactView)

            val largeResult = remoteViews.compose(
                context = context,
                size = DpSize(300.dp, 150.dp),
            ) {
                LargeWidgetContent(
                    style = style,
                    title = "Mannavane Mannavane",
                    artist = "S. P. Balasubrahmanyam",
                    album = "Thalapathi",
                    badge = "FLAC",
                    isPlaying = false,
                    artBitmap = null,
                )
            }
            val largeView = largeResult.remoteViews.apply(context, FrameLayout(context))
            assertNotNull(largeView)
        }

        // Verify empty-prefs default path also inflates without crash
        val defaultStyle = resolveWidgetStyle(emptyPreferences(), AppearancePreferences())
        val fallbackCompact = remoteViews.compose(context, DpSize(280.dp, 60.dp)) {
            CompactWidgetContent(defaultStyle, "Yaazh Music", "Tap to open library", false, null)
        }
        assertNotNull(fallbackCompact.remoteViews.apply(context, FrameLayout(context)))
    }
}
