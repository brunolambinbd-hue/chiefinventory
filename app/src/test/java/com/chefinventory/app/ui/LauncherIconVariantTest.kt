package com.chefinventory.app.ui

import android.content.Context
import android.content.res.XmlResourceParser
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.BuildConfig
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * Vérifie que la variante Debug utilise une icône lanceur rouge distincte (fond #D32F2F + bordure/bandeau #FF0000)
 * tandis que la variante Release utilise l'icône de production Vert Forêt (#2F7C32) avec son visuel métier,
 * sur le même modèle que ParaBDCollector.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LauncherIconVariantTest {

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        private const val COLOR_PROD_FOREST_GREEN = 0xFF2F7C32.toInt()
        private const val COLOR_DEBUG_RED_BG = 0xFFD32F2F.toInt()
        private const val COLOR_DEBUG_RED_ACCENT = 0xFFFF0000.toInt()
    }

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `ic_launcher et ic_launcher_round se chargent comme AdaptiveIconDrawable complets`() {
        val launcher = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
        val launcherRound = ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round)

        assertThat(launcher).isInstanceOf(AdaptiveIconDrawable::class.java)
        assertThat(launcherRound).isInstanceOf(AdaptiveIconDrawable::class.java)

        val adaptive = launcher as AdaptiveIconDrawable
        assertThat(adaptive.background).isNotNull()
        assertThat(adaptive.foreground).isNotNull()

        val adaptiveRound = launcherRound as AdaptiveIconDrawable
        assertThat(adaptiveRound.background).isNotNull()
        assertThat(adaptiveRound.foreground).isNotNull()
    }

    @Test
    fun `ic_launcher_background utilise la couleur rouge en Debug et Vert Foret en Release`() {
        val fillColors = extractColorAttributes(R.drawable.ic_launcher_background, "fillColor")

        if (BuildConfig.DEBUG) {
            assertThat(fillColors).contains(COLOR_DEBUG_RED_BG)
            assertThat(fillColors).doesNotContain(COLOR_PROD_FOREST_GREEN)
        } else {
            assertThat(fillColors).contains(COLOR_PROD_FOREST_GREEN)
            assertThat(fillColors).doesNotContain(COLOR_DEBUG_RED_BG)
        }
    }

    @Test
    fun `ic_launcher_foreground comporte la bordure et le bandeau DEV rouges uniquement en Debug`() {
        val fillColors = extractColorAttributes(R.drawable.ic_launcher_foreground, "fillColor")
        val strokeColors = extractColorAttributes(R.drawable.ic_launcher_foreground, "strokeColor")

        if (BuildConfig.DEBUG) {
            assertThat(strokeColors).contains(COLOR_DEBUG_RED_ACCENT)
            assertThat(fillColors).contains(COLOR_DEBUG_RED_ACCENT)
        } else {
            assertThat(strokeColors).doesNotContain(COLOR_DEBUG_RED_ACCENT)
            assertThat(fillColors).doesNotContain(COLOR_DEBUG_RED_ACCENT)
            assertThat(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_foreground)).isNotNull()
        }
    }

    private fun extractColorAttributes(drawableResId: Int, attrName: String): Set<Int> {
        val colors = mutableSetOf<Int>()
        context.resources.getXml(drawableResId).use { parser ->
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    parseColorAttr(parser, attrName)?.let { colors.add(it) }
                }
                eventType = parser.next()
            }
        }
        return colors
    }

    private fun parseColorAttr(parser: XmlResourceParser, attrName: String): Int? {
        val intVal = parser.getAttributeIntValue(ANDROID_NS, attrName, Int.MIN_VALUE)
        if (intVal != Int.MIN_VALUE) return intVal
        val raw = parser.getAttributeValue(ANDROID_NS, attrName) ?: return null
        return runCatching { Color.parseColor(raw) }.getOrNull()
    }
}
