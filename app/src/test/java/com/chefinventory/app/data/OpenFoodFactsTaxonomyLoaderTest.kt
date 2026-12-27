package com.chefinventory.app.data

import android.content.Context
import android.content.res.AssetManager
import androidx.test.core.app.ApplicationProvider
import androidx.room.Room
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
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

    /**
     * Étape 6 : vérifie l'intégrité complète de l'asset réel `custom_taxonomy_overrides.json`
     * face à `off_french_taxonomy.json` :
     * - version >= 1, 16 enrichissements et 20 nouveaux taxons,
     * - chaque `canonicalId` de `enrichExisting` existe dans OFF,
     * - chaque parent dans `parentsStr` de `addEntries` existe dans OFF,
     * - aucune collision de `canonicalId` ni de `cleanName` dans `addEntries`,
     * - la fusion [OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides] conserve tous les taxons OFF
     *   et expose les termes FR attendus via [OpenFoodFactsTaxonomyLoader.extractOverlayFrenchTerms].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCustomTaxonomyOverridesAsset_IntegrityAndMergeAgainstOffTaxonomy() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val baseJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val overridesJson = context.assets.open(OpenFoodFactsTaxonomyLoader.OVERRIDES_ASSET_FILE_NAME)
            .use { it.readBytes().toString(Charsets.UTF_8) }

        val baseItems = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(baseJson)
        val overrides = OpenFoodFactsTaxonomyLoader.parseOverridesJson(overridesJson)

        assertThat(overrides.version).isAtLeast(1)
        assertThat(overrides.enrichExisting).hasSize(16)
        assertThat(overrides.addEntries).hasSize(20)

        val baseCanonicalIds = baseItems.mapNotNull { it.canonicalId?.lowercase() }.toSet()
        val baseCleanNames = baseItems.map { it.cleanName.lowercase() }.toSet()

        // Chaque canonicalId enrichi doit exister dans off_french_taxonomy.json
        for (enrichment in overrides.enrichExisting) {
            assertThat(baseCanonicalIds).contains(enrichment.canonicalId.lowercase())
            assertThat(enrichment.addSynonyms).isNotEmpty()
        }

        // Chaque nouvelle entrée ne doit entrer en collision ni par ID ni par cleanName, et ses parents doivent exister
        val seenNewIds = mutableSetOf<String>()
        val seenNewNames = mutableSetOf<String>()
        for (entry in overrides.addEntries) {
            val idLower = entry.canonicalId!!.lowercase()
            val nameLower = entry.cleanName.lowercase()
            assertThat(baseCanonicalIds).doesNotContain(idLower)
            assertThat(baseCleanNames).doesNotContain(nameLower)
            assertThat(seenNewIds.add(idLower)).isTrue()
            assertThat(seenNewNames.add(nameLower)).isTrue()
            entry.parentsStr?.split(",")?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.forEach { parent ->
                assertThat(baseCanonicalIds).contains(parent)
            }
        }

        val merged = OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(baseItems, overrides)
        assertThat(merged).hasSize(baseItems.size + overrides.addEntries.size)

        val brownSugar = merged.first { it.canonicalId == "en:brown-sugar" }
        assertThat(brownSugar.synonyms).contains("sucre roux")
        assertThat(brownSugar.synonyms).contains("cassonade")

        val smokedHam = merged.first { it.canonicalId == "en:smoked-cured-ham" }
        assertThat(smokedHam.synonyms).contains("jambon fumé")

        val frenchTerms = OpenFoodFactsTaxonomyLoader.extractOverlayFrenchTerms(overrides)
        assertThat(frenchTerms).containsAtLeast(
            "sucre roux",
            "sucre complet",
            "sucre cristallisé",
            "sucre gélifiant",
            "farine de froment",
            "farine de blé noir",
            "fécule de maïs",
            "jambon fumé",
            "jambon blanc",
            "bicarbonate de soude",
            "lait de coco",
            "bouillon de légumes",
            "mozzarella di bufala",
            "mozzarella di buffala"
        )
    }

    /**
     * Couvre toutes les branches limites de [OpenFoodFactsTaxonomyLoader.parseOverridesJson],
     * [OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides] et
     * [OpenFoodFactsTaxonomyLoader.extractOverlayFrenchTerms].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseOverridesAndMerge_EdgeCasesAndBranchCoverage() {
        // 1. JSON vide, blanc, malformé ou sans sections
        assertThat(OpenFoodFactsTaxonomyLoader.parseOverridesJson("   "))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides())
        assertThat(OpenFoodFactsTaxonomyLoader.parseOverridesJson("{not-json"))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides())
        assertThat(OpenFoodFactsTaxonomyLoader.parseOverridesJson("{}"))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides(version = 0))

        // 2. Entrées invalides/partielles filtrées proprement
        val partialJson = """
            {
              "version": 2,
              "enrichExisting": [
                {"canonicalId": "", "addSynonyms": ["ignored"]},
                {"canonicalId": "en:no-syns"},
                {"canonicalId": "en:blank-syns", "addSynonyms": ["   ", ""]},
                {"canonicalId": "en:sugar", "addSynonyms": ["sucre roux", "  ", "SUCRE ROUX"]},
                {"canonicalId": "en:sugar", "addSynonyms": ["cassonade"]}
              ],
              "addEntries": [
                {"cleanName": "   ", "canonicalId": "fr:blank"},
                {"cleanName": "sucre gélifiant", "canonicalId": "fr:sucre-gelifiant", "synonyms": "sucre à confiture,  , sucre gélifiant"},
                {"cleanName": "doublon id", "canonicalId": "fr:sucre-gelifiant"},
                {"cleanName": "Sucre Gélifiant", "canonicalId": "fr:autre-id"},
                {"cleanName": "entree sans id ni synonyme", "canonicalId": null, "synonyms": null}
              ]
            }
        """.trimIndent()
        val parsed = OpenFoodFactsTaxonomyLoader.parseOverridesJson(partialJson)
        assertThat(parsed.version).isEqualTo(2)
        assertThat(parsed.enrichExisting).hasSize(2)
        assertThat(parsed.addEntries).hasSize(4)

        val base = listOf(
            OpenFoodFactsTaxonomy(cleanName = "sucre", canonicalId = "en:sugar", synonyms = "sucre, , cassonade"),
            OpenFoodFactsTaxonomy(cleanName = "sel", canonicalId = "en:salt", synonyms = null),
            OpenFoodFactsTaxonomy(cleanName = "eau", canonicalId = null, synonyms = null)
        )

        // 3. Overrides vides -> retourne baseItems inchangé
        assertThat(OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(base, OpenFoodFactsTaxonomyLoader.TaxonomyOverrides()))
            .isSameInstanceAs(base)

        // 4. Fusion avec enrichissements + collisions ID/nom + entrée sans canonicalId + enrichissement avec existingSynonyms == null
        val merged = OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(
            base,
            parsed.copy(
                enrichExisting = parsed.enrichExisting + listOf(
                    OpenFoodFactsTaxonomyLoader.TaxonomyEnrichment("en:salt", listOf("sel fin", "   ", "sel"))
                )
            )
        )
        assertThat(merged.map { it.cleanName }).containsExactly(
            "sucre",
            "sel",
            "eau",
            "sucre gélifiant",
            "entree sans id ni synonyme"
        ).inOrder()
        assertThat(merged.first { it.cleanName == "sucre" }.synonyms).isEqualTo("cassonade, sucre roux")
        assertThat(merged.first { it.cleanName == "sel" }.synonyms).isEqualTo("sel fin")

        // 5. Fusion avec addEntries seul (enrichExisting vide) et enrichExisting seul (addEntries vide)
        val onlyEnrich = OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(
            base,
            OpenFoodFactsTaxonomyLoader.TaxonomyOverrides(
                enrichExisting = listOf(OpenFoodFactsTaxonomyLoader.TaxonomyEnrichment("en:salt", listOf("fleur de sel")))
            )
        )
        assertThat(onlyEnrich.first { it.cleanName == "sel" }.synonyms).isEqualTo("fleur de sel")

        val onlyAdd = OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(
            base,
            OpenFoodFactsTaxonomyLoader.TaxonomyOverrides(
                addEntries = listOf(OpenFoodFactsTaxonomy(cleanName = "lard cru", canonicalId = "fr:lard-cru"))
            )
        )
        assertThat(onlyAdd).hasSize(base.size + 1)

        // 6. Extraction des termes FR dédupliqués (y compris entrée avec synonyms == null et espaces)
        val extracted = OpenFoodFactsTaxonomyLoader.extractOverlayFrenchTerms(parsed)
        assertThat(extracted).containsAtLeast(
            "sucre roux",
            "cassonade",
            "sucre gélifiant",
            "sucre à confiture",
            "entree sans id ni synonyme"
        )
    }
}
