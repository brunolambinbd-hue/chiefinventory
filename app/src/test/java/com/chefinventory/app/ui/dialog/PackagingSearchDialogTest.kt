package com.chefinventory.app.ui.dialog

import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import com.chefinventory.app.R
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.actvity.EditBarcodeProductActivity
import com.google.android.material.textfield.TextInputEditText
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/**
 * Suite de tests unitaires Robolectric vérifiant [PackagingSearchDialog] :
 * ouverture à vide, recherche automatique initiale, sélection d'un produit, élargissement de requête,
 * actions clavier IME, états d'erreur (`RateLimited`, `NetworkError`), annulation et fermeture.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class PackagingSearchDialogTest {

    private lateinit var mockOffRepository: OpenFoodFactsRepository

    @Before
    fun setUp() {
        val mockDb = mock<AppDatabase>()
        val mockOffDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)
        AppDatabase.setInstanceForTesting(mockDb)
        mockOffRepository = mock()
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
        val appContext = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        coil.Coil.imageLoader(appContext).shutdown()
        coil.Coil.reset()
    }

    /**
     * Vérifie qu'une ouverture avec requête et marque vides affiche l'invite de saisie,
     * qu'un clic sur « Rechercher » sans texte conserve cette invite sans appeler le dépôt,
     * et que la fermeture sans recherche active ne lève aucune erreur.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testShow_EmptyInitialQueryAndBlankManualSearch_ShowsPromptWithoutCallingRepository() = runBlocking {
        val controller = Robolectric.buildActivity(EditBarcodeProductActivity::class.java).setup()
        val activity = controller.get()
        try {
            PackagingSearchDialog.show(
                activity = activity,
                offRepository = mockOffRepository,
                initialQuery = "   ",
                onProductSelected = {}
            )

            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            assertThat(dialog.isShowing).isTrue()

            val status = dialog.findViewById<TextView>(R.id.tv_packaging_status)!!
            val progress = dialog.findViewById<ProgressBar>(R.id.progress_packaging_search)!!
            val btnSearch = dialog.findViewById<Button>(R.id.btn_run_packaging_search)!!

            assertThat(status.visibility).isEqualTo(View.VISIBLE)
            assertThat(status.text.toString()).isEqualTo(activity.getString(R.string.packaging_search_empty_prompt))
            assertThat(progress.visibility).isEqualTo(View.GONE)

            // Clic manuel alors que les deux champs sont vides
            btnSearch.performClick()
            assertThat(status.visibility).isEqualTo(View.VISIBLE)
            assertThat(status.text.toString()).isEqualTo(activity.getString(R.string.packaging_search_empty_prompt))
            verify(mockOffRepository, never()).searchProductsWithBrand(any(), any(), any())

            dialog.dismiss()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(dialog.isShowing).isFalse()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    /**
     * Vérifie la recherche automatique initiale sur `initialQuery`, l'affichage des candidats dans la grille
     * et la sélection d'un packaging qui ferme le dialogue et transmet le produit au callback.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testShow_InitialQuerySuccess_DisplaysCandidatesAndSelectsProduct() = runBlocking {
        val product = OpenFoodFactsProduct(
            barcode = "8015602000466",
            productName = "Lasagnes intégrales",
            brand = "La Bio Idea",
            quantityStr = "250 g",
            isOrganic = true
        )
        whenever(mockOffRepository.searchProductsWithBrand("lasagnes", "", 12)).thenReturn(
            OpenFoodFactsApiClient.PackagingSearchResult.Success(listOf(product), relaxedQuery = null)
        )

        val controller = Robolectric.buildActivity(EditBarcodeProductActivity::class.java).setup()
        val activity = controller.get()
        try {
            var chosen: OpenFoodFactsProduct? = null
            PackagingSearchDialog.show(
                activity = activity,
                offRepository = mockOffRepository,
                initialQuery = "  lasagnes  ",
                onProductSelected = { chosen = it }
            )

            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val progress = dialog.findViewById<ProgressBar>(R.id.progress_packaging_search)!!
            val status = dialog.findViewById<TextView>(R.id.tv_packaging_status)!!
            val recyclerView = dialog.findViewById<RecyclerView>(R.id.rv_packaging_candidates)!!

            waitUntilSearchIdle(progress)

            assertThat(status.visibility).isEqualTo(View.GONE)
            assertThat(recyclerView.adapter?.itemCount).isEqualTo(1)

            // Mesure et layout du RecyclerView pour pouvoir cliquer sur la première carte
            recyclerView.measure(
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY)
            )
            recyclerView.layout(0, 0, 800, 1200)
            val holder = recyclerView.findViewHolderForAdapterPosition(0)
            assertThat(holder).isNotNull()
            holder!!.itemView.performClick()

            assertThat(chosen).isEqualTo(product)
            assertThat(dialog.isShowing).isFalse()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    /**
     * Vérifie le lancement initial par marque seule, le bandeau d'élargissement (`relaxedQuery`),
     * les résultats vides, et le déclenchement/filtrage des actions clavier IME (`IME_ACTION_SEARCH` vs autre).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testShow_BrandOnlyRelaxedQueryEmptyResultsAndImeActions() = runBlocking {
        val candidate = OpenFoodFactsProduct(
            barcode = "8005110000105",
            productName = "Pulpe de tomates",
            brand = "Mutti"
        )
        whenever(mockOffRepository.searchProductsWithBrand("", "Mutti", 12)).thenReturn(
            OpenFoodFactsApiClient.PackagingSearchResult.Success(listOf(candidate), relaxedQuery = "Mutti")
        )
        whenever(mockOffRepository.searchProductsWithBrand("coulis", "Mutti", 12)).thenReturn(
            OpenFoodFactsApiClient.PackagingSearchResult.Success(listOf(candidate), relaxedQuery = "   ")
        )
        whenever(mockOffRepository.searchProductsWithBrand("inexistant", "Mutti", 12)).thenReturn(
            OpenFoodFactsApiClient.PackagingSearchResult.Success(emptyList())
        )

        val controller = Robolectric.buildActivity(EditBarcodeProductActivity::class.java).setup()
        val activity = controller.get()
        try {
            PackagingSearchDialog.show(
                activity = activity,
                offRepository = mockOffRepository,
                initialQuery = "",
                initialBrand = "Mutti",
                onProductSelected = {}
            )

            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val progress = dialog.findViewById<ProgressBar>(R.id.progress_packaging_search)!!
            val status = dialog.findViewById<TextView>(R.id.tv_packaging_status)!!
            val etQuery = dialog.findViewById<TextInputEditText>(R.id.et_packaging_query)!!
            val etBrand = dialog.findViewById<TextInputEditText>(R.id.et_packaging_brand)!!

            // 1. Succès avec relaxedQuery non vide -> bandeau informatif visible
            waitUntilSearchIdle(progress)
            assertThat(status.visibility).isEqualTo(View.VISIBLE)
            assertThat(status.text.toString())
                .isEqualTo(activity.getString(R.string.packaging_search_relaxed_notice, "Mutti"))

            // 2. Action IME autre que SEARCH -> ignorée (ne modifie rien)
            etQuery.onEditorAction(EditorInfo.IME_ACTION_DONE)
            assertThat(status.visibility).isEqualTo(View.VISIBLE)

            // 3. Action IME_ACTION_SEARCH sur etQuery avec relaxedQuery blanc -> statut masqué
            etQuery.setText("coulis")
            etQuery.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
            waitUntilSearchIdle(progress)
            assertThat(status.visibility).isEqualTo(View.GONE)

            // 4. Action IME_ACTION_SEARCH sur etBrand avec liste vide -> message aucun résultat
            etQuery.setText("inexistant")
            etBrand.onEditorAction(EditorInfo.IME_ACTION_SEARCH)
            waitUntilSearchIdle(progress)
            assertThat(status.visibility).isEqualTo(View.VISIBLE)
            assertThat(status.text.toString()).isEqualTo(activity.getString(R.string.packaging_search_no_results))

            dialog.dismiss()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    /**
     * Vérifie les états `RateLimited`, `NetworkError`, l'annulation d'une recherche déjà en cours
     * lors d'un nouveau clic et l'annulation propre à la fermeture du dialogue.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testShow_RateLimitedNetworkErrorAndActiveJobCancellation() = runBlocking {
        val pendingFirstSearch = CompletableDeferred<OpenFoodFactsApiClient.PackagingSearchResult>()
        val pendingOnDismiss = CompletableDeferred<OpenFoodFactsApiClient.PackagingSearchResult>()

        whenever(mockOffRepository.searchProductsWithBrand("pending", "", 12)).thenSuspendAnswer {
            pendingFirstSearch.await()
        }
        whenever(mockOffRepository.searchProductsWithBrand("rate", "", 12)).thenReturn(
            OpenFoodFactsApiClient.PackagingSearchResult.RateLimited
        )
        whenever(mockOffRepository.searchProductsWithBrand("offline", "", 12)).thenReturn(
            OpenFoodFactsApiClient.PackagingSearchResult.NetworkError
        )
        whenever(mockOffRepository.searchProductsWithBrand("dismiss_pending", "", 12)).thenSuspendAnswer {
            pendingOnDismiss.await()
        }

        val controller = Robolectric.buildActivity(EditBarcodeProductActivity::class.java).setup()
        val activity = controller.get()
        try {
            PackagingSearchDialog.show(
                activity = activity,
                offRepository = mockOffRepository,
                initialQuery = "pending",
                onProductSelected = {}
            )

            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val progress = dialog.findViewById<ProgressBar>(R.id.progress_packaging_search)!!
            val status = dialog.findViewById<TextView>(R.id.tv_packaging_status)!!
            val etQuery = dialog.findViewById<TextInputEditText>(R.id.et_packaging_query)!!
            val btnSearch = dialog.findViewById<Button>(R.id.btn_run_packaging_search)!!

            // 1. La 1ère recherche est active -> nouvelle recherche "rate" annule l'ancien job et affiche RateLimited
            assertThat(progress.visibility).isEqualTo(View.VISIBLE)
            etQuery.setText("rate")
            btnSearch.performClick()
            waitUntilSearchIdle(progress)
            assertThat(status.visibility).isEqualTo(View.VISIBLE)
            assertThat(status.text.toString()).isEqualTo(activity.getString(R.string.packaging_search_rate_limited))

            // 2. Recherche "offline" -> affiche NetworkError
            etQuery.setText("offline")
            btnSearch.performClick()
            waitUntilSearchIdle(progress)
            assertThat(status.visibility).isEqualTo(View.VISIBLE)
            assertThat(status.text.toString()).isEqualTo(activity.getString(R.string.packaging_search_network_error))

            // 3. Recherche en cours lors du dismiss -> activeSearchJob?.cancel() exécuté
            etQuery.setText("dismiss_pending")
            btnSearch.performClick()
            assertThat(progress.visibility).isEqualTo(View.VISIBLE)
            dialog.dismiss()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(dialog.isShowing).isFalse()
        } finally {
            pendingFirstSearch.cancel()
            pendingOnDismiss.cancel()
            controller.pause().stop().destroy()
        }
    }

    /**
     * Attend que le `ProgressBar` de recherche soit masqué en drainant le `Looper` principal Robolectric.
     */
    private fun waitUntilSearchIdle(progress: ProgressBar) {
        val deadline = System.currentTimeMillis() + 3000L
        while (progress.visibility == View.VISIBLE && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    /**
     * Permet de stubber une méthode `suspend` Mockito avec un bloc `suspend`.
     */
    private fun <T> org.mockito.stubbing.OngoingStubbing<T>.thenSuspendAnswer(
        block: suspend () -> T
    ): org.mockito.stubbing.OngoingStubbing<T> = thenAnswer {
        runBlocking { block() }
    }
}
