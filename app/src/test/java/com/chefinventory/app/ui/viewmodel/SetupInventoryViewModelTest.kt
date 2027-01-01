package com.chefinventory.app.ui.viewmodel

import android.app.Application
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.model.StandardCatalogItem
import com.chefinventory.app.ui.adapter.SelectedCatalogEntry
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetupInventoryViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var app: Application
    private lateinit var mockIngrDao: IngredientDao
    private lateinit var mockLocDao: LocationDao
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        mockIngrDao = mock()
        mockLocDao = mock()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testDefaultConstructor_InstantiatesWithDefaultParameters() {
        val defaultVm = SetupInventoryViewModel(app)
        assertThat(defaultVm.catalogEntries.value).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadCatalog_WithEmptyAndExistingIngredientsAndForceSelectAll() = runTest(testDispatcher) {
        val existingIngr = Ingredient(id = 1L, name = "beurre", quantity = null, locationId = 10L)
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(existingIngr))

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        val res = app.resources

        // Force select all = false on existing BDD
        viewModel.loadCatalog(res, forceSelectAll = false).join()
        assertThat(viewModel.catalogEntries.value).isNotNull()

        // Force select all = true
        viewModel.loadCatalog(res, forceSelectAll = true).join()
        assertThat(viewModel.catalogEntries.value).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveSelectedIngredients_EmptyList_ReturnsNull() {
        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        val job = viewModel.saveSelectedIngredients(emptyList())
        assertThat(job).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveSelectedIngredients_WithEmptyLocationsAndDuplicates() = runTest(testDispatcher) {
        // Location Dao initially returns empty, then populates locations
        val locFrigo = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
        whenever(mockLocDao.getAllSync()).thenReturn(emptyList(), listOf(locFrigo))

        val duplicate1 = Ingredient(id = 10L, name = "Beurre", quantity = 1.0, locationId = 1L)
        val duplicate2 = Ingredient(id = 20L, name = "Beurre", quantity = 2.0, locationId = 1L)
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(duplicate1, duplicate2))

        val catItem = StandardCatalogItem(name = "Beurre", defaultUnit = "g", category = "Crémerie", defaultLocationName = "Frigo", stockPolicy = StockPolicy.PERMANENT, defaultQuantity = 250.0)
        val selectedEntry = SelectedCatalogEntry(catItem, isSelected = true, currentQuantity = 250.0)

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        val job = viewModel.saveSelectedIngredients(listOf(selectedEntry))
        job?.join()

        // Verify default locations created
        verify(mockLocDao).insert(Location(name = "Frigo", parentId = null, type = LocationType.INGREDIENT))
        verify(mockIngrDao).update(any())
        verify(mockIngrDao).delete(duplicate2)
        assertThat(viewModel.saveStatus.value).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveSelectedIngredients_UpdateWithNullLocationAndInsertWithNullLocation() = runTest(testDispatcher) {
        // Locations list does NOT contain any location matching "Inconnue"
        val locCave = Location(id = 1L, name = "Cave", parentId = null, type = LocationType.INGREDIENT)
        whenever(mockLocDao.getAllSync()).thenReturn(listOf(locCave))

        // Existing ingredient with primary location ID = 99L
        val existingIngr = Ingredient(id = 50L, name = "Lait", quantity = 1.0, locationId = 99L)
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(existingIngr))

        // 1. Item matching existing "Lait", but with defaultLocationName = "Inconnue" (loc will be null -> falls back to primary.locationId 99L)
        val item1 = StandardCatalogItem(name = "Lait", defaultUnit = "L", category = "Crémerie", defaultLocationName = "Inconnue", stockPolicy = StockPolicy.PERMANENT, defaultQuantity = 1.0)
        val entry1 = SelectedCatalogEntry(item1, isSelected = true, currentQuantity = 1.0)

        // 2. New Item "Écrevisses", defaultLocationName = "Inconnue" (loc will be null -> targetLocationId = null)
        val item2 = StandardCatalogItem(name = "Écrevisses", defaultUnit = "g", category = "Poissonnerie", defaultLocationName = "Inconnue", stockPolicy = StockPolicy.ON_DEMAND, defaultQuantity = 200.0)
        val entry2 = SelectedCatalogEntry(item2, isSelected = true, currentQuantity = 200.0)

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        viewModel.saveSelectedIngredients(listOf(entry1, entry2))?.join()

        verify(mockIngrDao).update(any())
        verify(mockIngrDao).insert(any())
        assertThat(viewModel.saveStatus.value).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveSelectedIngredients_NewIngredientWithTargetQuantity() = runTest(testDispatcher) {
        val locPlacard = Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT)
        whenever(mockLocDao.getAllSync()).thenReturn(listOf(locPlacard))
        whenever(mockIngrDao.getAllSync()).thenReturn(emptyList())

        val catItem = StandardCatalogItem(name = "Farine", defaultUnit = "kg", category = "Épicerie", defaultLocationName = "Placard", stockPolicy = StockPolicy.PERMANENT, defaultQuantity = 1.0)
        val selectedEntry = SelectedCatalogEntry(catItem, isSelected = true, currentQuantity = 1.0)

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        viewModel.saveSelectedIngredients(listOf(selectedEntry))?.join()

        verify(mockIngrDao).insert(any())
        assertThat(viewModel.saveStatus.value).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCompanionHelpers_DetermineEntrySelectionAndQuantityAndTarget() {
        // determineEntrySelection
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = true, stockPolicy = StockPolicy.PERMANENT, hasMatch = false, matchQuantity = null)).isTrue()
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = true, stockPolicy = StockPolicy.GARDEN, hasMatch = false, matchQuantity = null)).isTrue()
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = true, stockPolicy = StockPolicy.ON_DEMAND, hasMatch = false, matchQuantity = null)).isFalse()
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = false, stockPolicy = StockPolicy.PERMANENT, hasMatch = true, matchQuantity = 5.0)).isTrue()
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = false, stockPolicy = StockPolicy.PERMANENT, hasMatch = true, matchQuantity = null)).isFalse()
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = false, stockPolicy = StockPolicy.PERMANENT, hasMatch = true, matchQuantity = 0.0)).isFalse()
        assertThat(SetupInventoryViewModel.determineEntrySelection(isFreshSetup = false, stockPolicy = StockPolicy.PERMANENT, hasMatch = false, matchQuantity = null)).isFalse()

        // determineEntryQuantity
        assertThat(SetupInventoryViewModel.determineEntryQuantity(matchQuantity = 10.0, defaultQuantity = 1.0)).isEqualTo(10.0)
        assertThat(SetupInventoryViewModel.determineEntryQuantity(matchQuantity = 0.0, defaultQuantity = 2.0)).isEqualTo(2.0)
        assertThat(SetupInventoryViewModel.determineEntryQuantity(matchQuantity = null, defaultQuantity = 2.0)).isEqualTo(2.0)

        // calculateTargetQuantity
        assertThat(SetupInventoryViewModel.calculateTargetQuantity(isSelected = true, currentQuantity = 5.0)).isEqualTo(5.0)
        assertThat(SetupInventoryViewModel.calculateTargetQuantity(isSelected = false, currentQuantity = 5.0)).isEqualTo(0.0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveSelectedIngredients_PersistsGardenPolicyWithZeroThresholdAndPermanentWithCatalogThreshold() = runTest(testDispatcher) {
        val locSurgele = Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT)
        val locFrigo = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
        whenever(mockLocDao.getAllSync()).thenReturn(listOf(locFrigo, locSurgele))
        whenever(mockIngrDao.getAllSync()).thenReturn(emptyList())

        val gardenItem = StandardCatalogItem(
            name = "Haricots verts du jardin",
            defaultQuantity = 4.0,
            defaultUnit = "sachets",
            category = "Potager",
            defaultLocationName = "Surgélateur",
            stockPolicy = StockPolicy.GARDEN,
            minThreshold = 2.0,
            packSize = 6.0
        )
        val permanentItem = StandardCatalogItem(
            name = "Lait",
            defaultQuantity = 6.0,
            defaultUnit = "L",
            category = "Crémerie",
            defaultLocationName = "Frigo",
            stockPolicy = StockPolicy.PERMANENT,
            minThreshold = 2.0,
            packSize = 6.0
        )

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        viewModel.saveSelectedIngredients(
            listOf(
                SelectedCatalogEntry(gardenItem, isSelected = true, currentQuantity = 4.0),
                SelectedCatalogEntry(permanentItem, isSelected = true, currentQuantity = 6.0)
            )
        )?.join()

        val captor = org.mockito.kotlin.argumentCaptor<Ingredient>()
        verify(mockIngrDao, org.mockito.kotlin.times(2)).insert(captor.capture())
        val savedGarden = captor.firstValue
        val savedPermanent = captor.secondValue

        assertThat(savedGarden.stockPolicy).isEqualTo(StockPolicy.GARDEN)
        assertThat(savedGarden.locationId).isEqualTo(3L)
        assertThat(savedGarden.minThreshold).isEqualTo(0.0)
        assertThat(savedGarden.packSize).isEqualTo(1.0)

        assertThat(savedPermanent.stockPolicy).isEqualTo(StockPolicy.PERMANENT)
        assertThat(savedPermanent.locationId).isEqualTo(1L)
        assertThat(savedPermanent.minThreshold).isEqualTo(2.0)
        assertThat(savedPermanent.packSize).isEqualTo(6.0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportExternalXml_AdditiveOnlySkipsExistingAndPreservesOtherSegments() = runTest(testDispatcher) {
        val locFrigo = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
        val locSurgele = Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT)
        whenever(mockLocDao.getAllSync()).thenReturn(listOf(locFrigo, locSurgele))

        val alreadyInStock = Ingredient(id = 5L, name = "Haricots verts du jardin", quantity = 2.0, locationId = 3L, stockPolicy = StockPolicy.GARDEN)
        val otherSegment = Ingredient(id = 6L, name = "Beurre", quantity = 250.0, locationId = 1L, stockPolicy = StockPolicy.PERMANENT)
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(alreadyInStock, otherSegment))

        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array name="catalog_surgeles">
                    <item>Haricots verts du jardin|9|sachets|Potager|GARDEN|0|1</item>
                    <item>Courgettes du jardin|5|sachets|Potager|GARDEN|2|4</item>
                    <item>Courgettes du jardin|1|sachet|Potager|GARDEN|0|1</item>
                </string-array>
            </resources>
        """.trimIndent()

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)
        viewModel.importExternalXml(xml.byteInputStream(Charsets.UTF_8)).join()

        val captor = org.mockito.kotlin.argumentCaptor<Ingredient>()
        verify(mockIngrDao, org.mockito.kotlin.times(1)).insert(captor.capture())
        verify(mockIngrDao, org.mockito.kotlin.never()).update(any())
        verify(mockIngrDao, org.mockito.kotlin.never()).delete(any())

        val inserted = captor.firstValue
        assertThat(inserted.name).isEqualTo("Courgettes du jardin")
        assertThat(inserted.quantity).isEqualTo(5.0)
        assertThat(inserted.locationId).isEqualTo(3L)
        assertThat(inserted.stockPolicy).isEqualTo(StockPolicy.GARDEN)
        assertThat(inserted.minThreshold).isEqualTo(0.0)
        assertThat(inserted.packSize).isEqualTo(1.0)

        val result = viewModel.xmlImportResult.value
        assertThat(result).isNotNull()
        assertThat(result?.errorMessage).isNull()
        assertThat(result?.addedCount).isEqualTo(1)
        assertThat(result?.skippedCount).isEqualTo(2)

        viewModel.clearXmlImportResult()
        assertThat(viewModel.xmlImportResult.value).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportExternalXml_EmptyOrMalformedXmlReportsErrorWithoutTouchingDb() = runTest(testDispatcher) {
        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)

        // 1. Empty valid XML
        val emptyXml = """<?xml version="1.0" encoding="utf-8"?><resources></resources>"""
        viewModel.importExternalXml(emptyXml.byteInputStream(Charsets.UTF_8)).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage).isNotNull()

        // 2. Malformed / truncated XML
        viewModel.importExternalXml("<resources><string-array name=\"catalog_congelateur\"><item>Cassé".byteInputStream(Charsets.UTF_8)).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage).isNotNull()
        assertThat(viewModel.xmlImportResult.value?.addedCount).isEqualTo(0)

        // 3. JSON content disguised as XML file
        val jsonPayload = """{"ingredients":[{"name":"Test JSON","quantity":5}]}"""
        viewModel.importExternalXml(jsonPayload.byteInputStream(Charsets.UTF_8)).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage).isNotNull()
        assertThat(viewModel.xmlImportResult.value?.addedCount).isEqualTo(0)

        // 4. Valid XML but wrong schema (no <string-array>)
        val wrongSchemaXml = """<?xml version="1.0" encoding="utf-8"?><catalog><produit>Riz</produit></catalog>"""
        viewModel.importExternalXml(wrongSchemaXml.byteInputStream(Charsets.UTF_8)).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage).isNotNull()
        assertThat(viewModel.xmlImportResult.value?.addedCount).isEqualTo(0)

        verify(mockIngrDao, org.mockito.kotlin.never()).insert(any())
        verify(mockIngrDao, org.mockito.kotlin.never()).update(any())
        verify(mockIngrDao, org.mockito.kotlin.never()).delete(any())
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testImportExternalXml_InvalidFilesIncludeOffendingLineInErrorMessage() = runTest(testDispatcher) {
        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)

        // 1. JSON content -> must report line 1 and offending content
        val jsonContent = "{\n  \"ingredients\": []\n}"
        viewModel.importExternalXml(jsonContent.byteInputStream(Charsets.UTF_8)).join()
        val jsonErr = viewModel.xmlImportResult.value?.errorMessage
        assertThat(jsonErr).isNotNull()
        assertThat(jsonErr).contains("ligne 1")
        assertThat(jsonErr).contains("{")

        // 2. Wrong XML schema (no <string-array>) -> must report missing <string-array> and show offending tag
        val wrongSchema = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<catalog>\n  <produit nom=\"Test\"/>\n</catalog>"
        viewModel.importExternalXml(wrongSchema.byteInputStream(Charsets.UTF_8)).join()
        val schemaErr = viewModel.xmlImportResult.value?.errorMessage
        assertThat(schemaErr).isNotNull()
        assertThat(schemaErr).contains("<string-array>")
        assertThat(schemaErr).contains("ligne 2")
        assertThat(schemaErr).contains("<catalog>")

        // 3. <string-array> present but only invalid <item> -> must show offending item line
        val invalidItemXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array name="catalog_congelateur">
                    <item>   | 100 | g</item>
                </string-array>
            </resources>
        """.trimIndent()
        viewModel.importExternalXml(invalidItemXml.byteInputStream(Charsets.UTF_8)).join()
        val itemErr = viewModel.xmlImportResult.value?.errorMessage
        assertThat(itemErr).isNotNull()
        assertThat(itemErr).contains("ligne 4")
        assertThat(itemErr).contains("| 100 | g")

        verify(mockIngrDao, org.mockito.kotlin.never()).insert(any())
    }

    /**
     * Vérifie les branches restantes de [SetupInventoryViewModel.importExternalXml] et
     * [SetupInventoryViewModel.saveSelectedIngredients] :
     * - item `PERMANENT` (`requiresRestock == true` : seuil et pack conservés) ;
     * - emplacements `RECIPE`, emplacements `INGREDIENT` non correspondants et repli `locationId = null` ;
     * - `IOException` pendant la lecture du flux (couvre `.use` + `catch` avec message et message nul).
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testImportExternalXmlAndSave_PermanentUnmatchedLocationsAndStreamExceptions() = runTest(testDispatcher) {
        val locations = listOf(
            Location(id = 1L, name = "Recettes d'été", parentId = null, type = LocationType.RECIPE),
            Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT)
        )
        whenever(mockLocDao.getAllSync()).thenReturn(locations)
        whenever(mockIngrDao.getAllSync()).thenReturn(emptyList())

        val viewModel = SetupInventoryViewModel(app, mockIngrDao, mockLocDao, testDispatcher)

        // 1. Import XML contenant un item PERMANENT dont l'emplacement cible ("Frigo") est absent
        val permanentXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array name="catalog_cremerie">
                    <item>Lait entier|6|L|Crémerie|PERMANENT|2|6</item>
                </string-array>
            </resources>
        """.trimIndent()
        viewModel.importExternalXml(permanentXml.byteInputStream(Charsets.UTF_8)).join()

        val captor = org.mockito.kotlin.argumentCaptor<Ingredient>()
        verify(mockIngrDao, org.mockito.kotlin.times(1)).insert(captor.capture())
        val inserted = captor.firstValue
        assertThat(inserted.name).isEqualTo("Lait entier")
        assertThat(inserted.stockPolicy).isEqualTo(StockPolicy.PERMANENT)
        assertThat(inserted.minThreshold).isEqualTo(2.0)
        assertThat(inserted.packSize).isEqualTo(6.0)
        assertThat(inserted.locationId).isNull()

        // 2. saveSelectedIngredients avec un emplacement INGREDIENT existant ne correspondant pas à "Frigo" (ligne 167)
        val unmatchedEntry = SelectedCatalogEntry(
            item = StandardCatalogItem(
                name = "Yaourt",
                defaultQuantity = 4.0,
                defaultUnit = "pots",
                category = "Crémerie",
                defaultLocationName = "Frigo"
            ),
            isSelected = true,
            currentQuantity = 4.0
        )
        viewModel.saveSelectedIngredients(listOf(unmatchedEntry))?.join()

        // 3. Exception I/O avec message explicite lors de la lecture du flux -> .use + catch (lignes 88, 134-136)
        val failingStreamWithMessage = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("Flux illisible")
        }
        viewModel.importExternalXml(failingStreamWithMessage).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage).isEqualTo("Flux illisible")

        // 4. Exception I/O avec message nul -> message de repli par défaut via StandardCatalogLoader
        val failingStreamNullMessage = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException(null as String?)
        }
        viewModel.importExternalXml(failingStreamNullMessage).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage)
            .isEqualTo("Erreur lors de la lecture du fichier XML.")

        // 5. Exception Room/DAO après parsing XML réussi -> couvre le catch de importExternalXml (L165-167, message présent & nul)
        whenever(mockIngrDao.getAllSync()).thenThrow(
            RuntimeException("Erreur base de données"),
            RuntimeException(null as String?)
        )
        viewModel.importExternalXml(permanentXml.byteInputStream(Charsets.UTF_8)).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage)
            .isEqualTo("Erreur base de données")

        viewModel.importExternalXml(permanentXml.byteInputStream(Charsets.UTF_8)).join()
        assertThat(viewModel.xmlImportResult.value?.errorMessage)
            .isEqualTo("Erreur lors de la lecture du fichier XML.")
    }
}
