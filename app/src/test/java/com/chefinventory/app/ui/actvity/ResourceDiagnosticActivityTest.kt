package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.LayoutInflater
import android.widget.Button
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires vérifiant le respect des barres système (Edge-to-Edge) et la localisation FR/EN
 * de [ResourceDiagnosticActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ResourceDiagnosticActivityTest {

    @Test
    fun testDiagnosticLayout_RespectsSystemBarsInsetsAndFrenchStrings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_diagnostic, null, false)

        assertWithMessage("La racine de activity_diagnostic doit activer fitsSystemWindows pour afficher les barres système haut et bas")
            .that(root.fitsSystemWindows)
            .isTrue()

        val btnCopy = root.findViewById<Button>(R.id.btnCopyReport)
        assertWithMessage("Libellé FR attendu pour le bouton copier")
            .that(btnCopy.text.toString())
            .isEqualTo("Copier le Rapport de Diagnostic")
    }

    @Test
    @Config(qualifiers = "en")
    fun testDiagnosticLayout_EnglishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_diagnostic, null, false)

        val btnCopy = root.findViewById<Button>(R.id.btnCopyReport)
        assertWithMessage("Le bouton copier ne doit pas rester hardcodé en français en locale EN")
            .that(btnCopy.text.toString())
            .isEqualTo("Copy Diagnostic Report")
    }

    @Test
    fun testResourceDiagnosticActivity_ConfiguresLightNavigationBarInLightTheme() {
        val activity = Robolectric.buildActivity(ResourceDiagnosticActivity::class.java)
            .create()
            .start()
            .resume()
            .get()

        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertWithMessage("En thème clair, la barre d'état du haut doit être lisible (icônes sombres)")
            .that(controller.isAppearanceLightStatusBars)
            .isTrue()
        assertWithMessage("En thème clair, la barre de navigation du bas doit être lisible (icônes sombres)")
            .that(controller.isAppearanceLightNavigationBars)
            .isTrue()
    }
}
