package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.View
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenuItem

/**
 * Tests UI locaux (Robolectric) de [FullScreenImageActivity] :
 * affichage complet des informations produit dans le bandeau inférieur (FR/EN),
 * masquage des champs absents, bascule immersive au tap, bouton retour et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class FullScreenImageActivityUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory_FullScreen)
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun fullProductInfo_displaysAllBottomOverlayFieldsAndTogglesImmersiveMode() {
        val intent = FullScreenImageActivity.createProductIntent(
            context = context,
            imageUri = "file:///android_asset/sample.jpg",
            title = "Lait demi-écrémé",
            brand = "Lactel",
            quantity = "6 L",
            location = "Frigo",
            category = "Crémerie",
            stockPolicy = "Stock permanent",
            thresholdPack = "Seuil : 2 L • Pack : 6 L",
            expiration = "15/06/2027",
            barcode = "3596200056116",
            nutriScore = "b",
            isOrganic = true,
            supplementalInfo = "Bouteille 1 L",
            description = "Lait demi-écrémé pasteurisé"
        )

        val activity = Robolectric.buildActivity(FullScreenImageActivity::class.java, intent)
            .create()
            .start()
            .resume()
            .get()

        assertThat(activity.findViewById<ScrollView>(R.id.info_scroll_view).visibility).isEqualTo(View.VISIBLE)
        assertThat(activity.findViewById<TextView>(R.id.image_info_title).text.toString())
            .isEqualTo("Lait demi-écrémé")
        assertThat(activity.findViewById<TextView>(R.id.image_info_organic).visibility).isEqualTo(View.VISIBLE)
        assertThat(activity.findViewById<TextView>(R.id.image_info_brand).text.toString())
            .isEqualTo("Marque: Lactel")
        assertThat(activity.findViewById<TextView>(R.id.image_info_quantity).text.toString())
            .isEqualTo("Quantité: 6 L")
        assertThat(activity.findViewById<TextView>(R.id.image_info_location).text.toString())
            .isEqualTo("Emplacement: Frigo")
        assertThat(activity.findViewById<TextView>(R.id.image_info_category).text.toString())
            .isEqualTo("Catégorie: Crémerie")
        assertThat(activity.findViewById<TextView>(R.id.image_info_stock_policy).text.toString())
            .isEqualTo("Politique de stock: Stock permanent")
        assertThat(activity.findViewById<TextView>(R.id.image_info_threshold_pack).text.toString())
            .isEqualTo("Réassort: Seuil : 2 L • Pack : 6 L")
        assertThat(activity.findViewById<TextView>(R.id.image_info_expiration).text.toString())
            .isEqualTo("DLC: 15/06/2027")
        assertThat(activity.findViewById<TextView>(R.id.image_info_barcode).text.toString())
            .isEqualTo("Code-barres: 3596200056116")
        assertThat(activity.findViewById<TextView>(R.id.image_info_nutriscore).text.toString())
            .isEqualTo("Nutri-Score: B")
        assertThat(activity.findViewById<TextView>(R.id.image_info_supplemental).text.toString())
            .isEqualTo("Infos: Bouteille 1 L")
        assertThat(activity.findViewById<TextView>(R.id.image_info_description).text.toString())
            .isEqualTo("Lait demi-écrémé pasteurisé")

        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.FullScreenImage.screenOpened(hasTitle = true, visibleFieldsCount = 13)
        )

        // Tap sur l'image -> masque la toolbar et le bandeau d'infos
        BreadcrumbManager.clear()
        val imageView = activity.findViewById<ImageView>(R.id.full_screen_image_view)
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar)
        val infoScroll = activity.findViewById<ScrollView>(R.id.info_scroll_view)

        imageView.performClick()
        assertThat(activity.areSystemBarsVisible).isFalse()
        assertThat(toolbar.visibility).isEqualTo(View.GONE)
        assertThat(infoScroll.visibility).isEqualTo(View.GONE)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.FullScreenImage.overlayToggled(visible = false)
        )

        // Second tap -> réaffiche la toolbar et le bandeau d'infos
        BreadcrumbManager.clear()
        imageView.performClick()
        assertThat(activity.areSystemBarsVisible).isTrue()
        assertThat(toolbar.visibility).isEqualTo(View.VISIBLE)
        assertThat(infoScroll.visibility).isEqualTo(View.VISIBLE)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.FullScreenImage.overlayToggled(visible = true)
        )

        // Flèche retour toolbar -> ferme l'activité ; autre item -> délégué à super
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(-999))).isFalse()
        assertThat(activity.isFinishing).isFalse()
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(android.R.id.home))).isTrue()
        assertThat(activity.isFinishing).isTrue()
    }

    @Test
    @Config(qualifiers = "en")
    fun fullProductInfo_englishLocalizationUsesEnglishLabels() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        val intent = FullScreenImageActivity.createProductIntent(
            context = enContext,
            imageUri = "file:///android_asset/sample.jpg",
            title = "Oat Milk",
            brand = "Oatly",
            quantity = "1 L",
            isOrganic = true
        )

        val activity = Robolectric.buildActivity(FullScreenImageActivity::class.java, intent)
            .create()
            .start()
            .resume()
            .get()

        assertThat(activity.findViewById<TextView>(R.id.image_info_organic).text.toString())
            .isEqualTo("🌱 Organic")
        assertThat(activity.findViewById<TextView>(R.id.image_info_brand).text.toString())
            .isEqualTo("Brand: Oatly")
        assertThat(activity.findViewById<TextView>(R.id.image_info_quantity).text.toString())
            .isEqualTo("Quantity: 1 L")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun missingImageUriAndEmptyMetadata_hidesOverlayContainerAndEmitsBranchAlt() {
        val activity = Robolectric.buildActivity(FullScreenImageActivity::class.java)
            .create()
            .start()
            .resume()
            .get()

        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            TraceMessages.FullScreenImage.MISSING_IMAGE_URI
        )
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.FullScreenImage.screenOpened(hasTitle = false, visibleFieldsCount = 0)
        )

        val infoScroll = activity.findViewById<ScrollView>(R.id.info_scroll_view)
        assertThat(infoScroll.visibility).isEqualTo(View.GONE)
        assertThat(activity.findViewById<TextView>(R.id.image_info_title).visibility).isEqualTo(View.GONE)
        assertThat(activity.findViewById<TextView>(R.id.image_info_description).visibility).isEqualTo(View.GONE)

        // Même après deux taps, infoScroll reste caché puisqu'il n'y a aucune métadonnée
        activity.toggleSystemUI()
        activity.toggleSystemUI()
        assertThat(infoScroll.visibility).isEqualTo(View.GONE)
    }
}
