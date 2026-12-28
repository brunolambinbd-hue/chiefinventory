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
        assertThat(overrides.enrichExisting).hasSize(22)
        assertThat(overrides.addEntries).hasSize(21)

        val baseCanonicalIds = baseItems.mapNotNull { it.canonicalId?.lowercase() }.toSet()
        val baseCleanNames = baseItems.map { it.cleanName.lowercase() }.toSet()
        val validParentIds = baseCanonicalIds + overrides.addEntries.mapNotNull { it.canonicalId?.lowercase() }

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
                assertThat(validParentIds).contains(parent)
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
            "mozzarella di buffala",
            "poudre d'amandes",
            "poudre de noisettes",
            "oeuf",
            "jaune d'oeuf",
            "blanc d'oeuf"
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

    /**
     * Étape 7 : vérifie la montée automatique de version (`TAXONOMY_SEED_VERSION`) sur une base
     * déjà peuplée (simulation smartphone existant en v1), l'idempotence au 2e appel, la recherche
     * DAO par synonyme FR (`searchTaxonomy`, `searchTaxonomyPaged`) et la robustesse des helpers.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStep7_VersionUpgradeReseedsExistingDb_SynonymDaoSearchAndHelperBranches() = runBlocking {
        // 1. Seeding initial v2 -> puis on force la version stockée à 1 pour simuler un smartphone en v1.2.1
        val initialInserted = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)
        assertThat(initialInserted).isGreaterThan(0)
        assertThat(OpenFoodFactsTaxonomyLoader.getStoredSeedVersion(context))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION)

        // Idempotence immédiate quand déjà en version courante
        assertThat(OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)).isEqualTo(0)

        // Simulation d'un smartphone en v1 : la base est déjà pleine mais storedVersion < CURRENT_TAXONOMY_SEED_VERSION
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(context, 1)
        val reseededCount = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)
        assertThat(reseededCount).isEqualTo(initialInserted)
        assertThat(OpenFoodFactsTaxonomyLoader.getStoredSeedVersion(context))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION)

        // 2. Recherche DAO par synonyme FR (searchTaxonomy & searchTaxonomyPaged)
        val dao = database.openFoodFactsDao()
        assertThat(dao.searchTaxonomy("%sucre roux%").first().canonicalId).isEqualTo("en:brown-sugar")
        assertThat(dao.searchTaxonomy("%poudre d'amandes%").first().canonicalId).isEqualTo("en:powdered-almonds")
        assertThat(dao.searchTaxonomy("%jambon fumé%").first().canonicalId).isEqualTo("en:smoked-cured-ham")
        assertThat(dao.searchTaxonomy("%fécule de maïs%").first().canonicalId).isEqualTo("en:corn-starch")
        assertThat(dao.searchTaxonomy("%bicarbonate de soude%").first().canonicalId).isEqualTo("en:sodium-bicarbonate")
        assertThat(dao.searchTaxonomyPaged("%sucre roux%", 20, 0).map { it.canonicalId })
            .contains("en:brown-sugar")
        assertThat(dao.searchTaxonomyPaged("%poudre d'amandes%", 20, 0).map { it.canonicalId })
            .contains("en:powdered-almonds")

        // 3. Branches d'erreur/repli des helpers SharedPreferences, assets et cache invalidation
        val throwingContext = mock<Context>()
        whenever(throwingContext.getSharedPreferences(
            OpenFoodFactsTaxonomyLoader.TAXONOMY_SEED_PREFS_NAME,
            Context.MODE_PRIVATE
        )).thenThrow(RuntimeException("Prefs unavailable"))
        whenever(throwingContext.assets).thenThrow(RuntimeException("Assets unavailable"))
        whenever(throwingContext.applicationContext).thenThrow(RuntimeException("App unavailable"))

        assertThat(OpenFoodFactsTaxonomyLoader.getStoredSeedVersion(throwingContext)).isEqualTo(0)
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(throwingContext, 2)
        assertThat(OpenFoodFactsTaxonomyLoader.loadOverridesFromAssets(throwingContext))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides())
        OpenFoodFactsTaxonomyLoader.invalidateTaxonomyCaches(throwingContext)

        val nullAssetsContext = mock<Context>()
        assertThat(OpenFoodFactsTaxonomyLoader.loadOverridesFromAssets(nullAssetsContext))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides())
    }

    /**
     * Étape 7 (bilan bout-en-bout des 39 remarques terrain Wikibooks) : vérifie après seeding Room
     * complet (`off_french_taxonomy.json` + `custom_taxonomy_overrides.json`) que les liens cliquables
     * (`IngredientParser.findCoreIngredientSpans` alimenté par `OpenFoodFactsRepository.getAllCleanNames()`),
     * la résolution canonique (`CanonicalIngredientResolver`) et la recherche produit (`searchTaxonomy`)
     * reconnaissent exactement chaque ingrédient attendu.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStep7_EndToEnd_AllWikibooksRemarks_SpansCanonicalAndSearch() = runBlocking {
        val inMemoryDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(context, 0)
            val inserted = OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, inMemoryDb)
            assertThat(inserted).isGreaterThan(0)

            val offRepo = com.chefinventory.app.repository.OpenFoodFactsRepository(inMemoryDb.openFoodFactsDao())
            val offTaxonomyList = offRepo.getAllCleanNames()
            val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
                inMemoryDb.openFoodFactsDao().getAllTaxonomyItems()
            )
            val vocab = OcrVocabularyLoader.loadFromProjectResources()

            fun spansOf(line: String): List<String> =
                com.chefinventory.app.utils.IngredientParser.findCoreIngredientSpans(line, vocab, offTaxonomyList)
                    .map { range -> line.substring(range.first, range.last).trim() }

            // 1. Liens cliquables exacts (1 seul lien par ingrédient composé / overlay)
            val expectedSingleSpans = mapOf(
                "500 g poudre d'amandes" to "poudre d'amandes",
                "8 jaunes d’œuf" to "jaunes d’œuf",
                "50 g de sucre roux" to "sucre roux",
                "500 g de sucre gélifiant" to "sucre gélifiant",
                "1 cuillerée à café de sucre cristallisé" to "sucre cristallisé",
                "farine de froment" to "farine de froment",
                "500 g de farine de blé noir" to "farine de blé noir",
                "1 cuillère à café de menthe verte séchée" to "menthe verte séchée",
                "3 douzaines de fleurs de courgettes" to "fleurs de courgettes",
                "1 litre de lait de coco" to "lait de coco",
                "150 g de petits pois" to "petits pois",
                "100 g de petits pois écossés" to "petits pois",
                "150 g de haricots blancs secs" to "haricots blancs secs",
                "200 g de haricots secs" to "haricots secs",
                "2 pommes de terre" to "pommes de terre",
                "2L de Bouillon de légumes" to "Bouillon de légumes",
                "Noix muscade" to "Noix muscade",
                "200 g de fromage mozzarella égoutté" to "fromage mozzarella",
                "400 g de concassé de tomates" to "concassé de tomates",
                "4 tranches fines de jambon blanc" to "jambon blanc",
                "3 tranches de jambon fumé" to "jambon fumé",
                "200 g de fromage râpé" to "fromage râpé",
                "Tranches de pain rassis" to "pain rassis",
                "une boule de mozzarella di buffala" to "mozzarella di buffala",
                "2/3 d’un sachet de levure boulangère" to "levure boulangère",
                "3 cl de liqueur d'anis" to "liqueur d'anis",
                "13 g de levure sèche de boulanger" to "levure sèche de boulanger",
                "50 g fécule de maïs" to "fécule de maïs",
                "¼ c. à café de bicarbonate de soude" to "bicarbonate de soude",
                "200 g de poitrine de lard" to "poitrine de lard",
                "baies de genévrier" to "baies de genévrier",
                "1 sachet de gelée au madère" to "gelée au madère",
                "250 g de hachis de porc" to "hachis de porc",
                "Levure de vin" to "Levure de vin",
                "50ml d'alcool de fraise" to "alcool de fraise",
                "1 petite tranche de lard cru" to "lard cru",
                "Une noisette de curry en pot" to "curry",
                "10 noisettes toastées" to "noisettes",
                "colorant alimentaire" to "colorant alimentaire",
                "colorant alimentaire (rouge ou autre)" to "colorant alimentaire",
                "un peu de colorant alimentaire vert (facultatif)" to "colorant alimentaire",
                "colorant alimentaire rouge (facultatif)" to "colorant alimentaire"
            )
            for ((line, expectedSpan) in expectedSingleSpans) {
                assertWithMessage("Lien cliquable attendu sur '$line'")
                    .that(spansOf(line))
                    .containsExactly(expectedSpan)
            }
            assertThat(spansOf("sucre complet ou miel (facultatif)")).containsExactly("sucre complet", "miel").inOrder()
            assertThat(spansOf("6 tranches de jambon italien tranché fin (prosciutto cotto)"))
                .containsExactly("jambon", "prosciutto cotto")
                .inOrder()

            // 2. Non-ingrédients & ustensiles : 0 lien cliquable
            for (nonIng in listOf(
                "Un pot en grès",
                "1 grande bouteille en verre ou un pot en terre",
                "Un linge propre",
                "Un verre doseur",
                "Une casserole",
                "selon goût"
            )) {
                assertWithMessage("Aucun lien cliquable attendu sur '$nonIng'")
                    .that(spansOf(nonIng))
                    .isEmpty()
            }

            // 3. Résolution canonique & recherche produit sur les liens cliqués
            assertThat(resolver.resolve("poudre d'amandes")?.canonicalId).isEqualTo("en:powdered-almonds")
            assertThat(resolver.resolve("sucre complet")?.canonicalId).isEqualTo("en:whole-cane-sugar")
            assertThat(resolver.resolve("haricots secs")?.canonicalId).isEqualTo("fr:haricots-secs")
            assertThat(resolver.areEquivalent("haricots blancs secs", "haricots secs")).isTrue()
            assertThat(resolver.areEquivalent("haricot", "haricots secs")).isFalse()
            assertThat(resolver.areEquivalent("sucre", "sucre gélifiant")).isFalse()
            assertThat(resolver.areEquivalent("jambon blanc", "jambon cuit")).isTrue()
            assertThat(resolver.areEquivalent("prosciutto cotto", "jambon blanc")).isTrue()
            assertThat(resolver.areEquivalent("jambon blanc", "jambon fumé")).isFalse()
            assertThat(resolver.resolve("colorant alimentaire")?.canonicalId).isEqualTo("en:colour")
            assertThat(resolver.areEquivalent("colorant alimentaire", "colorant")).isTrue()
            assertThat(offRepo.searchTaxonomy("poudre d'amandes")).isNotEmpty()
            assertThat(offRepo.searchTaxonomy("sucre roux")).isNotEmpty()
            assertThat(offRepo.searchTaxonomy("jambon fumé")).isNotEmpty()
            assertThat(offRepo.searchTaxonomy("haricots secs")).isNotEmpty()
            assertThat(offRepo.searchTaxonomy("prosciutto cotto").first().canonicalId).isEqualTo("en:cooked-ham")
            assertThat(offRepo.searchTaxonomy("colorant alimentaire").first().canonicalId).isEqualTo("en:colour")
        } finally {
            inMemoryDb.close()
        }
    }
}
