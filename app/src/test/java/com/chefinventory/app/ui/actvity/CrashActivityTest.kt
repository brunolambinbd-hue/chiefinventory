package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Tests unitaires vérifiant le respect des barres système (Edge-to-Edge),
 * l'externalisation FR/EN et les actions de [CrashActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class CrashActivityTest {

    @Test
    fun testCrashLayout_RespectsSystemBarsInsetsAndDisplaysLocalizedFrenchButton() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_crash, null, false)

        assertWithMessage("La racine de activity_crash doit activer fitsSystemWindows pour garder visibles les barres système haut et bas")
            .that(root.fitsSystemWindows)
            .isTrue()

        val btnCopy = root.findViewById<Button>(R.id.btn_copy)
        assertWithMessage("Libellé FR attendu pour le bouton copier")
            .that(btnCopy.text.toString())
            .isEqualTo("Copier l'erreur")
    }

    @Test
    @Config(qualifiers = "en")
    fun testCrashLayout_EnglishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_crash, null, false)

        val btnCopy = root.findViewById<Button>(R.id.btn_copy)
        assertWithMessage("Le bouton copier ne doit pas rester hardcodé en français en locale EN")
            .that(btnCopy.text.toString())
            .isEqualTo("Copy error")
    }

    @Test
    fun testCrashActivity_DisplaysTraceAndRestartsMainActivity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val launchIntent = Intent(context, CrashActivity::class.java).apply {
            putExtra(CrashActivity.EXTRA_CRASH_INFO, "java.lang.RuntimeException: Test Crash")
        }
        val activity = Robolectric.buildActivity(CrashActivity::class.java, launchIntent)
            .create()
            .start()
            .resume()
            .get()

        val tvDetails = activity.findViewById<TextView>(R.id.tv_error_details)
        assertWithMessage("La trace d'erreur doit être affichée")
            .that(tvDetails.text.toString())
            .contains("Test Crash")

        val insetsController = androidx.core.view.WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertWithMessage("En thème clair sur fond blanc, les icônes de la barre d'état doivent être sombres pour rester lisibles")
            .that(insetsController.isAppearanceLightStatusBars)
            .isTrue()
        assertWithMessage("En thème clair sur fond blanc, la barre de navigation doit utiliser des icônes sombres")
            .that(insetsController.isAppearanceLightNavigationBars)
            .isTrue()

        activity.findViewById<Button>(R.id.btn_restart).performClick()
        val nextIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertWithMessage("Le bouton redémarrer doit relancer MainActivity")
            .that(nextIntent?.component?.className)
            .isEqualTo(MainActivity::class.java.name)
    }
}
