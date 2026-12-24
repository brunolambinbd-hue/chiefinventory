package com.chefinventory.app.data

import android.content.Context
import android.content.res.AssetManager
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.utils.OcrLevenshteinUtils
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.IOException

/**
 * Suite de tests unitaires de Type B vérifiant le comportement et l'exhaustivité de [OpenFoodFactsTaxonomyLoader].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsTaxonomyLoaderTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = AppDatabase.getDatabase(context)
    }

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseTaxonomyJson_ValidAndInvalidJson() {
        // 1. Valid JSON
        val validJson = """
            [
              {"cleanName": "haricots verts", "category": "Légumes", "synonyms": "princesses"},
              {"cleanName": "pommes de terre", "category": "", "synonyms": ""}
            ]
        """.trimIndent()
        val items = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(validJson)
        assertThat(items).hasSize(2)
        assertThat(items[0].cleanName).isEqualTo("haricots verts")
        assertThat(items[0].category).isEqualTo("Légumes")
        assertThat(items[1].category).isNull()

        // 2. Blank or empty JSON
        assertThat(OpenFoodFactsTaxonomyLoader.parseTaxonomyJson("")).isEmpty()
        assertThat(OpenFoodFactsTaxonomyLoader.parseTaxonomyJson("   ")).isEmpty()

        // 3. Malformed JSON -> catches exception gracefully
        assertThat(OpenFoodFactsTaxonomyLoader.parseTaxonomyJson("{ invalid json }")).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseTaxonomyJson_BlankItemAndNullCategoryAndSynonyms() {
        val json = """
            [
              {"cleanName": "   "},
              {"cleanName": "sucre", "category": null, "categoryCode": null, "synonyms": null},
              {"cleanName": "sel"}
            ]
        """.trimIndent()
        val items = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(json)
        assertThat(items).hasSize(2)
        assertWithMessage("Le mot 'sucre' doit être extrait sans catégorie")
            .that(items[0].cleanName).isEqualTo("sucre")
        assertThat(items[0].category).isNull()
        assertThat(items[0].categoryCode).isEqualTo(10)
        assertThat(items[0].synonyms).isNull()
        assertThat(items[1].cleanName).isEqualTo("sel")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseTaxonomyJson_MissingKeys_DefaultValuesReturned() {
        val jsonMissingKeys = """
            [
              {
                "cleanName": "farine"
              }
            ]
        """.trimIndent()
        val items = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(jsonMissingKeys)
        assertThat(items).hasSize(1)
        assertThat(items[0].cleanName).isEqualTo("farine")
        assertThat(items[0].categoryCode).isEqualTo(10)
        assertThat(items[0].category).isNull()
        assertThat(items[0].synonyms).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseTaxonomyJson_FullFieldsAndObjectCoverage() {
        assertWithMessage("OpenFoodFactsTaxonomyLoader doit générer une représentation textuelle valide")
            .that(OpenFoodFactsTaxonomyLoader.toString())
            .contains("OpenFoodFactsTaxonomyLoader")

        val fullJson = """
            [
              {
                "cleanName": "pomme",
                "category": "Fruits",
                "categoryCode": 1,
                "synonyms": "pommes",
                "averageWeightStr": "150 g",
                "seasonStr": "Automne",
                "carbonFootprintStr": "0.2 kg",
                "ciqualName": "Pomme fraiche",
                "ecobalyseCategory": "fruits",
                "parentsStr": "fruits",
                "childrenStr": "pomme rouge",
                "canonicalId": "en:apple",
                "multilingualNames": "apple, appel, manzana"
              }
            ]
        """.trimIndent()

        val items = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(fullJson)
        assertThat(items).hasSize(1)
        assertThat(items[0].cleanName).isEqualTo("pomme")
        assertThat(items[0].categoryCode).isEqualTo(1)
        assertThat(items[0].averageWeightStr).isEqualTo("150 g")
        assertThat(items[0].seasonStr).isEqualTo("Automne")
        assertThat(items[0].carbonFootprintStr).isEqualTo("0.2 kg")
        assertThat(items[0].ciqualName).isEqualTo("Pomme fraiche")
        assertThat(items[0].ecobalyseCategory).isEqualTo("fruits")
        assertThat(items[0].parentsStr).isEqualTo("fruits")
        assertThat(items[0].childrenStr).isEqualTo("pomme rouge")
        assertThat(items[0].canonicalId).isEqualTo("en:apple")
        assertThat(items[0].multilingualNames).isEqualTo("apple, appel, manzana")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_FullFlowAndAlreadySeeded() = runBlocking {
        val insertedCount = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)
        assertThat(insertedCount).isGreaterThan(0)

        val countInDb = database.openFoodFactsDao().getTaxonomyCount()
        assertThat(countInDb).isEqualTo(insertedCount)
        assertThat(database.openFoodFactsDao().getCanonicalIdCount()).isGreaterThan(1000)

        // Second call should return 0 because count > 0, synonymsCount >= 100 and canonicalIdCount >= 100
        val secondCallCount = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)
        assertThat(secondCallCount).isEqualTo(0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_ReseedsWhenCanonicalIdsMissing() = runBlocking {
        val mockContext = mock<Context>()
        val mockAssets = mock<AssetManager>()
        whenever(mockContext.assets).thenReturn(mockAssets)
        whenever(mockAssets.open("off_french_taxonomy.json")).thenReturn("[]".byteInputStream())

        val mockDb = mock<AppDatabase>()
        val mockDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockDao)
        whenever(mockDao.getTaxonomyCount()).thenReturn(5000)
        whenever(mockDao.getSynonymsCount()).thenReturn(4500)
        whenever(mockDao.getCanonicalIdCount()).thenReturn(0)

        val result = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(mockContext, mockDb)
        assertThat(result).isEqualTo(0)
        org.mockito.kotlin.verify(mockDao).clearTaxonomy()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_ReseedsWhenLegumesCodeLow() = runBlocking {
        val mockContext = mock<Context>()
        val mockAssets = mock<AssetManager>()
        whenever(mockContext.assets).thenReturn(mockAssets)
        whenever(mockAssets.open("off_french_taxonomy.json")).thenReturn("[]".byteInputStream())

        val mockDb = mock<AppDatabase>()
        val mockDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockDao)
        whenever(mockDao.getTaxonomyCount()).thenReturn(5000)
        whenever(mockDao.getSynonymsCount()).thenReturn(0)

        val result = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(mockContext, mockDb)
        assertThat(result).isEqualTo(0)
        org.mockito.kotlin.verify(mockDao).clearTaxonomy()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_AssetNotFoundException_CatchesExceptionAndReturnsZero() = runBlocking {
        val mockContext = mock<Context>()
        val mockAssets = mock<AssetManager>()
        whenever(mockContext.assets).thenReturn(mockAssets)
        whenever(mockAssets.open("off_french_taxonomy.json")).thenThrow(IOException("Asset not found"))

        val mockDb = mock<AppDatabase>()
        val mockDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockDao)
        whenever(mockDao.getTaxonomyCount()).thenReturn(0)
        whenever(mockDao.getSynonymsCount()).thenReturn(0)

        val result = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(mockContext, mockDb)
        assertThat(result).isEqualTo(0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_EmptyItemsParsed_ReturnsZero() = runBlocking {
        val mockContext = mock<Context>()
        val mockAssets = mock<AssetManager>()
        whenever(mockContext.assets).thenReturn(mockAssets)
        whenever(mockAssets.open("off_french_taxonomy.json")).thenReturn("[]".byteInputStream())

        val mockDb = mock<AppDatabase>()
        val mockDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockDao)
        whenever(mockDao.getTaxonomyCount()).thenReturn(0)
        whenever(mockDao.getSynonymsCount()).thenReturn(0)

        val result = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(mockContext, mockDb)
        assertThat(result).isEqualTo(0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_InputStreamCloseException_CatchesException() = runBlocking {
        val mockContext = mock<Context>()
        val mockAssets = mock<AssetManager>()
        whenever(mockContext.assets).thenReturn(mockAssets)

        val failingCloseInputStream = object : ByteArrayInputStream("[]".toByteArray()) {
            override fun close() {
                throw IOException("Close failed")
            }
        }
        whenever(mockAssets.open("off_french_taxonomy.json")).thenReturn(failingCloseInputStream)

        val mockDb = mock<AppDatabase>()
        val mockDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockDao)
        whenever(mockDao.getTaxonomyCount()).thenReturn(0)
        whenever(mockDao.getSynonymsCount()).thenReturn(0)

        val result = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(mockContext, mockDb)
        assertThat(result).isEqualTo(0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromProjectResources_WithContextAndDatabase_PopulatesOffTaxonomyListFromRoomDb() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)

        val vocabulary = OcrVocabularyLoader.loadFromProjectResources(context, database)

        assertThat(vocabulary.offTaxonomyList).isNotEmpty()
        assertThat(vocabulary.offTaxonomyList.map { OcrLevenshteinUtils.stripAccents(it) }).contains("VINAIGRE DE VIN BLANC")

        database.close()
    }

    /**
     * Vérifie que [OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty] ferme proprement le flux
     * et retourne `0` lorsqu'une [IOException] survient pendant la lecture du flux JSON (`.use`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSeedTaxonomyIfEmpty_InputStreamReadException_CatchesException() = runBlocking {
        val mockContext = mock<Context>()
        val mockAssets = mock<AssetManager>()
        whenever(mockContext.assets).thenReturn(mockAssets)

        val failingReadInputStream = object : java.io.InputStream() {
            override fun read(): Int {
                throw IOException("Read failed")
            }
        }
        whenever(mockAssets.open("off_french_taxonomy.json")).thenReturn(failingReadInputStream)

        val mockDb = mock<AppDatabase>()
        val mockDao = mock<OpenFoodFactsDao>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockDao)
        whenever(mockDao.getTaxonomyCount()).thenReturn(0)
        whenever(mockDao.getSynonymsCount()).thenReturn(0)

        val result = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(mockContext, mockDb)
        assertThat(result).isEqualTo(0)
    }
}
