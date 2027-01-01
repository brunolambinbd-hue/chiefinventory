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
        assertThat(overrides.enrichExisting).hasSize(70)
        assertThat(overrides.addEntries).hasSize(116)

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
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(nullAssetsContext, 2)
        assertThat(OpenFoodFactsTaxonomyLoader.loadOverridesFromAssets(nullAssetsContext))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides())

        // Flux d'overlay qui échoue pendant la lecture à l'intérieur de stream.use -> fermeture garantie + repli vide
        var streamClosed = false
        val failingStream = object : java.io.InputStream() {
            override fun read(): Int = throw IOException("Simulated overrides read failure")
            override fun close() {
                streamClosed = true
            }
        }
        val failingStreamContext = mock<Context>()
        val failingAssets = mock<AssetManager>()
        whenever(failingStreamContext.assets).thenReturn(failingAssets)
        whenever(failingAssets.open(OpenFoodFactsTaxonomyLoader.OVERRIDES_ASSET_FILE_NAME))
            .thenReturn(failingStream)

        assertThat(OpenFoodFactsTaxonomyLoader.loadOverridesFromAssets(failingStreamContext))
            .isEqualTo(OpenFoodFactsTaxonomyLoader.TaxonomyOverrides())
        assertThat(streamClosed).isTrue()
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

            // 4. Audit Wikibooks Étape 2 : les 22 taxons OFF enrichis résolvent canoniquement
            val expectedStep2Canonical = mapOf(
                "pignons de pins" to "en:pine-nuts",
                "pignons" to "en:pine-nuts",
                "gélatine" to "en:e428",
                "agar-agar" to "en:e406",
                "crème de tartre" to "en:e336",
                "boulgour" to "en:bulgur",
                "sauce de soja" to "en:soy-sauce",
                "fécule" to "en:starch",
                "maïzena" to "en:corn-starch",
                "morue" to "en:cod",
                "calmars" to "en:squid",
                "langoustines" to "en:norway-lobster",
                "échalottes" to "en:shallot",
                "chartreuse verte" to "en:chartreuse-liqueur",
                "scotch" to "en:scotch-whisky",
                "glaçons" to "en:ice",
                "guanciale" to "en:pig-cheek",
                "magret séché" to "en:duck-breast",
                "palette fumée" to "fr:palette-de-porc",
                "sainte-maure de touraine" to "en:sainte-maure-cheese",
                "pressure" to "en:rennet",
                "canelle" to "en:cinnamon",
                "consommé blanc" to "en:broth"
            )
            for ((term, expectedId) in expectedStep2Canonical) {
                assertWithMessage("Résolution canonique attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("100 g Maïzena®")).containsExactly("Maïzena")
            assertThat(spansOf("6 langoustines (belles)")).containsExactly("langoustines")
            assertThat(spansOf("200 g guanciale")).containsExactly("guanciale")
            assertThat(spansOf("130 g boulgour")).containsExactly("boulgour")
            assertThat(spansOf("0.5 cuillères à café crème de tartre")).containsExactly("crème de tartre")
            assertThat(offRepo.searchTaxonomy("guanciale").first().canonicalId).isEqualTo("en:pig-cheek")
            assertThat(offRepo.searchTaxonomy("boulgour").first().canonicalId).isEqualTo("en:bulgur")
            assertThat(offRepo.searchTaxonomy("crème de tartre").first().canonicalId).isEqualTo("en:e336")

            // 5. Audit Wikibooks Étape 3 : les 20 nouveaux taxons culinaires courants + hiérarchie vins
            val expectedStep3Canonical = mapOf(
                "bouquet garni" to "fr:bouquet-garni",
                "safran" to "fr:safran",
                "saucisses" to "fr:saucisse",
                "saucisses blanches" to "fr:saucisse-blanche",
                "saucisses de montbéliard" to "en:montbeliard-sausage",
                "saucisses de strasbourg" to "fr:saucisse-de-strasbourg",
                "knacks" to "fr:saucisse-de-strasbourg",
                "saucisses de morteau" to "en:morteaux-sausage",
                "saucisse de toulouse" to "fr:saucisses-de-toulouse",
                "saucisse de francfort" to "en:frankfurter-sausages",
                "gendarmes" to "fr:gendarme",
                "chair à saucisse" to "fr:chair-a-saucisse",
                "polenta" to "fr:polenta",
                "bucatini" to "fr:bucatini",
                "cannelloni" to "fr:cannelloni",
                "brocciu" to "fr:brocciu",
                "feuilles de brick" to "fr:feuille-de-brick",
                "gelée de groseille" to "fr:gelee-de-groseille",
                "coulis de fruits rouges" to "fr:coulis-de-fruits-rouges",
                "mousse au chocolat" to "fr:mousse-au-chocolat",
                "pépites de chocolat" to "fr:pepites-de-chocolat",
                "purée de haricots rouges" to "fr:puree-de-haricots-rouges",
                "pastis" to "fr:pastis",
                "curaçao" to "fr:curacao",
                "crème de menthe" to "fr:creme-de-menthe",
                "fondant" to "fr:fondant-patissier",
                "vin paillé" to "fr:vin-paille",
                "vin de paille" to "fr:vin-paille",
                "vin blanc d'alsace" to "fr:vin-blanc-d-alsace",
                "blanc d'alsace" to "fr:vin-blanc-d-alsace"
            )
            for ((term, expectedId) in expectedStep3Canonical) {
                assertWithMessage("Résolution canonique Étape 3 attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("1 dl vin paillé")).containsExactly("vin paillé")
            assertThat(spansOf("20 cl blanc d'Alsace")).containsExactly("blanc d'Alsace")
            assertThat(spansOf("1 bouquet garni")).containsExactly("bouquet garni")
            assertThat(spansOf("2 dose de safran")).containsExactly("safran")
            assertThat(spansOf("250 g chair à saucisse")).containsExactly("chair à saucisse")
            assertThat(spansOf("180 g purée de haricots rouges")).containsExactly("purée de haricots rouges")
            assertThat(spansOf("4 saucisses de Montbéliard, ou 4 gendarmes"))
                .containsExactly("saucisses de Montbéliard", "gendarmes").inOrder()
            assertThat(resolver.resolve("vin paillé")?.parentIds).contains("en:sweet-wine")
            assertThat(resolver.resolve("vin blanc d'alsace")?.parentIds).contains("en:white-wine")
            assertThat(resolver.areEquivalent("vin paillé", "vin doux")).isTrue()
            assertThat(resolver.areEquivalent("vin paillé", "vin rouge")).isFalse()
            assertThat(resolver.areEquivalent("vin blanc d'alsace", "vin blanc")).isTrue()
            assertThat(resolver.areEquivalent("vin blanc d'alsace", "vin rouge")).isFalse()
            assertThat(resolver.areEquivalent("saucisses blanches", "saucisse")).isTrue()
            assertThat(resolver.areEquivalent("saucisses de montbéliard", "saucisse de porc")).isTrue()
            assertThat(resolver.areEquivalent("gendarmes", "saucisses fumées")).isTrue()
            assertThat(resolver.areEquivalent("saucisses de montbéliard", "saucisses blanches")).isFalse()
            assertThat(offRepo.searchTaxonomy("bouquet garni").first().canonicalId).isEqualTo("fr:bouquet-garni")
            assertThat(offRepo.searchTaxonomy("vin paillé").first().canonicalId).isEqualTo("fr:vin-paille")
            assertThat(offRepo.searchTaxonomy("blanc d'alsace").first().canonicalId).isEqualTo("fr:vin-blanc-d-alsace")
            assertThat(offRepo.searchTaxonomy("saucisses de montbéliard").first().canonicalId).isEqualTo("en:montbeliard-sausage")
            assertThat(offRepo.searchTaxonomy("gendarmes").first().canonicalId).isEqualTo("fr:gendarme")

            // 6. Étape 3ter : spécialités saucissons/charcuteries, huîtres et moules en arbre parent -> enfant
            val expectedStep3TerCanonical = mapOf(
                "chorizo" to "fr:chorizo",
                "chorizo fort" to "fr:chorizo",
                "saucisson sec" to "fr:saucisson-sec",
                "saucisson à cuire" to "fr:saucisson-a-cuire",
                "rosette de lyon" to "fr:rosette",
                "saucissons à l'ail" to "en:garlic-sausage",
                "saucissons de porc" to "fr:saucisson-de-porc",
                "boudin noir" to "fr:boudin-noir",
                "boudin blanc" to "fr:boudin-blanc",
                "andouille de guémené" to "fr:andouille",
                "andouillettes" to "fr:andouillette",
                "huîtres creuses" to "fr:huitres-creuses",
                "fines de claire" to "fr:fines-de-claire",
                "huîtres géantes du pacifique" to "en:pacific-oyster",
                "moules de bouchot" to "fr:moules-de-bouchot",
                "moules de zélande" to "fr:moules-de-zelande"
            )
            for ((term, expectedId) in expectedStep3TerCanonical) {
                assertWithMessage("Résolution canonique Étape 3ter attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("100 g de chorizo")).containsExactly("chorizo")
            assertThat(spansOf("1 kg de moules de bouchot")).containsExactly("moules de bouchot")
            assertThat(spansOf("12 huîtres creuses")).containsExactly("huîtres creuses")
            assertThat(resolver.resolve("chorizo")?.parentIds).contains("en:cured-sausage")
            assertThat(resolver.areEquivalent("chorizo", "saucisson")).isTrue()
            assertThat(resolver.areEquivalent("boudin noir", "boudin blanc")).isFalse()
            assertThat(resolver.areEquivalent("huîtres creuses", "huîtres")).isTrue()
            assertThat(resolver.areEquivalent("huîtres creuses", "huîtres plates")).isFalse()
            assertThat(resolver.areEquivalent("moules de bouchot", "moules")).isTrue()
            assertThat(resolver.areEquivalent("moules de bouchot", "moules de zélande")).isFalse()
            assertThat(offRepo.searchTaxonomy("chorizo").first().canonicalId).isEqualTo("fr:chorizo")
            assertThat(offRepo.searchTaxonomy("moules de bouchot").first().canonicalId).isEqualTo("fr:moules-de-bouchot")
            assertThat(offRepo.searchTaxonomy("huîtres creuses").first().canonicalId).isEqualTo("fr:huitres-creuses")

            // 7. Étape 4A : gibiers à poil, gibiers à plumes & volailles festives
            val expectedStep4ACanonical = mapOf(
                "cerf" to "en:venison",
                "venaison" to "en:venison",
                "filet de biche" to "en:deer",
                "perdreaux" to "en:partridge",
                "chevreuil" to "fr:chevreuil",
                "râble de chevreuil" to "fr:chevreuil",
                "lièvre" to "fr:lievre",
                "marcassin" to "fr:marcassin",
                "daim" to "fr:daim",
                "lapin de garenne" to "fr:lapin-de-garenne",
                "faisans" to "fr:faisan",
                "pigeons ramiers" to "fr:pigeon",
                "palombes" to "fr:pigeon",
                "bécasses" to "fr:becasse",
                "canard colvert" to "fr:canard-colvert",
                "pintade" to "fr:pintade",
                "chapon" to "fr:chapon",
                "poularde" to "fr:poularde",
                "coq" to "fr:coq",
                "poule" to "fr:poule",
                "coucou de malines" to "fr:coucou-de-malines",
                "poulet de bresse" to "fr:poulet-de-bresse",
                "volaille de bresse" to "fr:poulet-de-bresse"
            )
            for ((term, expectedId) in expectedStep4ACanonical) {
                assertWithMessage("Résolution canonique Étape 4A attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("2 faisans (beaux)")).containsExactly("faisans")
            assertThat(spansOf("2 pigeons ramiers (ou palombes)")).containsExactly("pigeons ramiers", "palombes").inOrder()
            assertThat(spansOf("2 bécasses (idéalement)")).containsExactly("bécasses")
            assertThat(spansOf("4 pigeons")).containsExactly("pigeons")
            assertThat(spansOf("1 coq coupé en morceaux")).containsExactly("coq")
            assertThat(spansOf("1 coucou de Malines")).containsExactly("coucou de Malines")
            assertThat(spansOf("1 poulet de Bresse")).containsExactly("poulet de Bresse")
            assertThat(resolver.areEquivalent("marcassin", "sanglier")).isTrue()
            assertThat(resolver.areEquivalent("lapin de garenne", "lapin")).isTrue()
            assertThat(resolver.areEquivalent("canard colvert", "canard")).isTrue()
            assertThat(resolver.areEquivalent("chapon", "poulet")).isTrue()
            assertThat(resolver.areEquivalent("coucou de malines", "poulet")).isTrue()
            assertThat(resolver.areEquivalent("poulet de bresse", "poulet")).isTrue()
            assertThat(resolver.areEquivalent("poule", "poulet")).isTrue()
            assertThat(resolver.areEquivalent("chevreuil", "sanglier")).isFalse()
            assertThat(resolver.areEquivalent("faisan", "bécasse")).isFalse()
            assertThat(resolver.areEquivalent("pintade", "canard")).isFalse()
            assertThat(offRepo.searchTaxonomy("chevreuil").first().canonicalId).isEqualTo("fr:chevreuil")
            assertThat(offRepo.searchTaxonomy("faisan").first().canonicalId).isEqualTo("fr:faisan")
            assertThat(offRepo.searchTaxonomy("pintade").first().canonicalId).isEqualTo("fr:pintade")
            assertThat(offRepo.searchTaxonomy("coucou de malines").first().canonicalId).isEqualTo("fr:coucou-de-malines")
            assertThat(offRepo.searchTaxonomy("poulet de bresse").first().canonicalId).isEqualTo("fr:poulet-de-bresse")

            // 8. Étape 4B : 8 spécialités régionales & cocktails (hors infusion au jasmin)
            val expectedStep4BCanonical = mapOf(
                "ventrèche" to "fr:ventreche",
                "pissala" to "fr:pissala",
                "brèdes mafanes" to "fr:bredes-mafanes",
                "masteilles" to "fr:masteilles",
                "cremovo" to "fr:cremovo",
                "hollande" to "fr:fromage-de-hollande",
                "schnaps" to "fr:schnaps",
                "aperol" to "fr:aperol",
                "aperol spritz" to "fr:aperol"
            )
            for ((term, expectedId) in expectedStep4BCanonical) {
                assertWithMessage("Résolution canonique Étape 4B attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("350 g ventrèche")).containsExactly("ventrèche")
            assertThat(spansOf("50 g brèdes mafanes")).containsExactly("brèdes mafanes")
            assertThat(spansOf("6 masteilles")).containsExactly("masteilles")
            assertThat(spansOf("2 verres schnaps (env. 20 cl)")).containsExactly("schnaps")
            assertThat(spansOf("1 Aperol Spritz")).containsExactly("Aperol Spritz")
            assertThat(offRepo.searchTaxonomy("ventrèche").first().canonicalId).isEqualTo("fr:ventreche")
            assertThat(offRepo.searchTaxonomy("aperol").first().canonicalId).isEqualTo("fr:aperol")

            // 9. Infusions & tisanes : lien cliquable composé + résolution canonique portée par la plante
            assertThat(spansOf("2 sachets d’infusion au jasmin")).containsExactly("infusion au jasmin")
            assertThat(spansOf("1 sachet d'infusion à la camomille")).containsExactly("infusion à la camomille")
            assertThat(spansOf("2 sachets de tisane de verveine")).containsExactly("tisane de verveine")
            assertThat(spansOf("1 sachet de tisane à l'anis")).containsExactly("tisane à l'anis")
            assertThat(resolver.resolve("infusion au jasmin")?.canonicalId).isEqualTo("en:jasmine-petals")
            assertThat(resolver.resolve("infusion à la camomille")?.canonicalId).isEqualTo("en:camomile")
            assertThat(resolver.resolve("tisane de verveine")?.canonicalId).isEqualTo("en:verbena")
            assertThat(resolver.resolve("tisane à l'anis")?.canonicalId).isEqualTo("en:aniseed")
            assertThat(resolver.areEquivalent("infusion au jasmin", "pétales de jasmin")).isTrue()
            assertThat(resolver.areEquivalent("infusion au jasmin", "infusion à la camomille")).isFalse()
            assertThat(resolver.areEquivalent("tisane de verveine", "infusion à la camomille")).isFalse()

            // 10. Étape 4C : Bacardi -> rhum + dé-aplatissement des 9 alcools/liqueurs OFF
            val expectedStep4CCanonical = mapOf(
                "bacardi" to "en:rum",
                "bacardi 151" to "en:rum",
                "kirsch" to "en:kirsch",
                "eau-de-vie de cerise" to "en:kirsch",
                "cerises" to "en:cherry",
                "calvados" to "en:calvados",
                "armagnac" to "en:armagnac",
                "vodka" to "en:vodka",
                "campari" to "en:campari",
                "cointreau" to "en:cointreau",
                "triple sec" to "en:cointreau",
                "vermouth" to "en:vermouth",
                "vermouth rouge" to "en:vermouth",
                "vermouth italien" to "en:vermouth",
                "amaretto" to "en:amaretto",
                "limoncello" to "en:limoncello"
            )
            for ((term, expectedId) in expectedStep4CCanonical) {
                assertWithMessage("Résolution canonique Étape 4C attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("1.5 cl Bacardi 151")).containsExactly("Bacardi 151")
            assertThat(spansOf("50 ml Kirsch")).containsExactly("Kirsch")
            assertThat(spansOf("10 cl calvados")).containsExactly("calvados")
            assertThat(spansOf("5 cl Campari soit 7/10")).containsExactly("Campari")
            assertThat(spansOf("2 cl vermouth rouge soit 3/10 (Martini, Cinzano)")).containsExactly("vermouth rouge")
            assertThat(spansOf("3 cl vermouth Italien")).containsExactly("vermouth Italien")
            // Non-équivalences croisées strictes + liens parents conservés
            assertThat(resolver.areEquivalent("bacardi 151", "rhum")).isTrue()
            assertThat(resolver.areEquivalent("kirsch", "cerise")).isFalse()
            assertThat(resolver.areEquivalent("kirsch", "eau-de-vie")).isTrue()
            assertThat(resolver.areEquivalent("kirsch", "alcool")).isTrue()
            assertThat(resolver.areEquivalent("calvados", "vodka")).isFalse()
            assertThat(resolver.areEquivalent("calvados", "campari")).isFalse()
            assertThat(resolver.areEquivalent("calvados", "cointreau")).isFalse()
            assertThat(resolver.areEquivalent("calvados", "vermouth")).isFalse()
            assertThat(resolver.areEquivalent("campari", "vermouth")).isFalse()
            assertThat(resolver.areEquivalent("amaretto", "limoncello")).isFalse()
            assertThat(resolver.areEquivalent("campari", "liqueur")).isTrue()
            assertThat(resolver.areEquivalent("calvados", "eau-de-vie")).isTrue()
            assertThat(offRepo.searchTaxonomy("kirsch").first().canonicalId).isEqualTo("en:kirsch")
            assertThat(offRepo.searchTaxonomy("calvados").first().canonicalId).isEqualTo("en:calvados")
            assertThat(offRepo.searchTaxonomy("campari").first().canonicalId).isEqualTo("en:campari")
            assertThat(offRepo.searchTaxonomy("bacardi 151").first().canonicalId).isEqualTo("en:rum")

            // 11. Tamarin (synonyme régional tommy/tomi)
            assertThat(resolver.resolve("tommy")?.canonicalId).isEqualTo("en:tamarind")
            assertThat(resolver.resolve("tomi")?.canonicalId).isEqualTo("en:tamarind")
            assertThat(resolver.areEquivalent("tommy", "tamarin")).isTrue()
            assertThat(spansOf("4 bonnes poignées de tommy")).containsExactly("tommy")
            assertThat(offRepo.searchTaxonomy("tommy").first().canonicalId).isEqualTo("en:tamarind")

            // 12. Chawanmushi / graines & poudres (ginkgo, poudre de bonite/katsuobushi, dashi, nigelle, poudre d'oignon)
            val expectedSeedsPowdersCanonical = mapOf(
                "graines de ginkgo" to "en:ginkgo-nuts",
                "noix de ginkgo" to "en:ginkgo-nuts",
                "poudre de bonite" to "en:katsuobushi",
                "bonite séchée" to "en:katsuobushi",
                "dashi" to "fr:dashi",
                "bouillon dashi" to "fr:dashi",
                "graines de nigelle" to "en:black-cumin",
                "poudre d'oignon" to "en:onion-powder"
            )
            for ((term, expectedId) in expectedSeedsPowdersCanonical) {
                assertWithMessage("Résolution canonique attendue pour '$term'")
                    .that(resolver.resolve(term)?.canonicalId)
                    .isEqualTo(expectedId)
            }
            assertThat(spansOf("graines de ginkgo (peut être omis)")).containsExactly("graines de ginkgo")
            assertThat(spansOf("4 g dashi (poudre de bonite)")).containsExactly("dashi", "poudre de bonite").inOrder()
            assertThat(spansOf("2 cuillerées à thé graines de nigelle")).containsExactly("graines de nigelle")
            assertThat(spansOf("6 g poudre d'oignon")).containsExactly("poudre d'oignon")
            assertThat(resolver.areEquivalent("dashi", "bouillon")).isTrue()
            assertThat(resolver.areEquivalent("poudre de bonite", "katsuobushi")).isTrue()
            assertThat(resolver.areEquivalent("graines de ginkgo", "graines de nigelle")).isFalse()
            assertThat(offRepo.searchTaxonomy("graines de ginkgo").first().canonicalId).isEqualTo("en:ginkgo-nuts")
            assertThat(offRepo.searchTaxonomy("poudre de bonite").first().canonicalId).isEqualTo("en:katsuobushi")
            assertThat(offRepo.searchTaxonomy("dashi").first().canonicalId).isEqualTo("fr:dashi")

            // 13. Anis vert & anis étoilé (en:aniseed vs en:star-anise, aucune collision sur graines d'anis étoilé)
            assertThat(resolver.resolve("anis vert")?.canonicalId).isEqualTo("en:aniseed")
            assertThat(resolver.resolve("anis vert en poudre")?.canonicalId).isEqualTo("en:aniseed")
            assertThat(resolver.resolve("graines d'anis vert")?.canonicalId).isEqualTo("en:aniseed")
            assertThat(resolver.resolve("graines d'anis étoilé")?.canonicalId).isEqualTo("en:star-anise")
            assertThat(resolver.resolve("badiane")?.canonicalId).isEqualTo("en:star-anise")
            assertThat(spansOf("1 cuillère à café d'anis vert en poudre")).containsExactly("anis vert en poudre")
            assertThat(spansOf("10 graines d'anis étoilé")).containsExactly("graines d'anis étoilé")
            assertThat(resolver.areEquivalent("anis vert en poudre", "anis")).isTrue()
            assertThat(resolver.areEquivalent("anis vert", "anis étoilé")).isFalse()
            assertThat(resolver.areEquivalent("graines d'anis étoilé", "graines d'anis vert")).isFalse()
            assertThat(offRepo.searchTaxonomy("anis vert").first().canonicalId).isEqualTo("en:aniseed")
            assertThat(offRepo.searchTaxonomy("badiane").first().canonicalId).isEqualTo("en:star-anise")

            // 14. Poudre à crème anglaise / poudre à pudding (distincte de la crème anglaise liquide et de la Maïzena)
            assertThat(resolver.resolve("poudre à crème anglaise")?.canonicalId).isEqualTo("fr:poudre-a-creme")
            assertThat(resolver.resolve("poudre à pudding")?.canonicalId).isEqualTo("fr:poudre-a-creme")
            assertThat(resolver.resolve("poudre à flan")?.canonicalId).isEqualTo("fr:poudre-a-creme")
            assertThat(spansOf("1 sachet de poudre à crème anglaise")).containsExactly("poudre à crème anglaise")
            assertThat(resolver.areEquivalent("poudre à crème anglaise", "crème anglaise")).isFalse()
            assertThat(resolver.areEquivalent("poudre à crème anglaise", "fécule de maïs")).isFalse()
            assertThat(offRepo.searchTaxonomy("poudre à pudding").first().canonicalId).isEqualTo("fr:poudre-a-creme")

            // 15. Sucre cassonade & variantes blonde/brune (en:brown-sugar, 1 seul lien au lieu de sucre + cassonade)
            assertThat(resolver.resolve("sucre cassonade")?.canonicalId).isEqualTo("en:brown-sugar")
            assertThat(resolver.resolve("cassonade blonde")?.canonicalId).isEqualTo("en:brown-sugar")
            assertThat(resolver.resolve("cassonade brune")?.canonicalId).isEqualTo("en:brown-sugar")
            assertThat(spansOf("4 cuillères à soupe de sucre cassonade")).containsExactly("sucre cassonade")
            assertThat(spansOf("100 g de cassonade blonde")).containsExactly("cassonade blonde")
            assertThat(spansOf("100 g de cassonade brune")).containsExactly("cassonade brune")
            assertThat(resolver.areEquivalent("sucre cassonade", "cassonade")).isTrue()
            assertThat(resolver.areEquivalent("sucre cassonade", "sucre roux")).isTrue()
            assertThat(resolver.areEquivalent("cassonade blonde", "cassonade brune")).isTrue()
            assertThat(resolver.resolve("sucre cassonade")?.parentIds).contains("en:sugar")
            assertThat(resolver.areEquivalent("sucre cassonade", "sucre blanc")).isFalse()
            assertThat(offRepo.searchTaxonomy("sucre cassonade").first().canonicalId).isEqualTo("en:brown-sugar")

            // 16. Cacao en poudre (en:cocoa-powder, évite la retombée vers le parent générique en:cocoa)
            assertThat(resolver.resolve("cacao en poudre")?.canonicalId).isEqualTo("en:cocoa-powder")
            assertThat(resolver.resolve("cacao amer en poudre")?.canonicalId).isEqualTo("en:cocoa-powder")
            assertThat(resolver.resolve("cacao non sucré en poudre")?.canonicalId).isEqualTo("en:cocoa-powder")
            assertThat(spansOf("2 cuillerées de cacao en poudre")).containsExactly("cacao en poudre")
            assertThat(resolver.areEquivalent("cacao en poudre", "poudre de cacao")).isTrue()
            assertThat(resolver.areEquivalent("poudre de cacao", "cacao en poudre")).isTrue()
            assertThat(resolver.areEquivalent("beurre de cacao", "cacao en poudre")).isFalse()
            assertThat(offRepo.searchTaxonomy("cacao en poudre").first().canonicalId).isEqualTo("en:cocoa-powder")

            // 17. Petit salé (viande de porc demi-sel -> fr:petit-sale sous en:pork-meat, jamais en:salt ni en:bone)
            assertThat(resolver.resolve("petit salé")?.canonicalId).isEqualTo("fr:petit-sale")
            assertThat(resolver.resolve("porc demi-sel")?.canonicalId).isEqualTo("fr:petit-sale")
            assertThat(spansOf("350 g de petit salé cuit sans os")).containsExactly("petit salé")
            assertThat(resolver.resolve("petit salé")?.parentIds).contains("en:pork-meat")
            assertThat(resolver.areEquivalent("petit salé", "sel")).isFalse()
            assertThat(offRepo.searchTaxonomy("petit salé").first().canonicalId).isEqualTo("fr:petit-sale")

            // 18. Troncatures avant : poudre de noix de coco, sauce chocolat, jus de viande/prune/papaye & coulis de fraise
            assertThat(resolver.resolve("poudre de noix de coco")?.canonicalId).isEqualTo("fr:noix-de-coco-rapee")
            assertThat(resolver.resolve("noix de coco râpée")?.canonicalId).isEqualTo("fr:noix-de-coco-rapee")
            assertThat(resolver.areEquivalent("poudre de noix de coco", "noix de coco râpée")).isTrue()
            assertThat(resolver.resolve("sauce chocolat")?.canonicalId).isEqualTo("en:chocolate-sauce")
            assertThat(resolver.resolve("jus de viande")?.canonicalId).isEqualTo("fr:jus-de-viande")
            assertThat(resolver.resolve("jus de prune")?.canonicalId).isEqualTo("fr:jus-de-prune")
            assertThat(resolver.resolve("jus de papaye")?.canonicalId).isEqualTo("fr:jus-de-papaye")
            assertThat(resolver.resolve("coulis de fraise")?.canonicalId).isEqualTo("fr:coulis-de-fraise")
            assertThat(spansOf("1 jus de viande (ex: 30 cl de bouillon de bœuf)"))
                .containsExactly("jus de viande", "bouillon de bœuf").inOrder()
            assertThat(spansOf("20 cl de jus de prune")).containsExactly("jus de prune")
            assertThat(spansOf("3 cl de jus de papaye")).containsExactly("jus de papaye")
            assertThat(spansOf("1 cuillerée à soupe d'huile d’olive ou de jus de viande"))
                .containsExactly("huile d’olive", "jus de viande").inOrder()
            assertThat(spansOf("sucre glace pour enrobage (remplaçable par du sucre en poudre, ou de la poudre de noix de coco)"))
                .contains("poudre de noix de coco")
            assertThat(spansOf("nappage (coulis de fraise, sauce chocolat)"))
                .containsExactly("coulis de fraise", "sauce chocolat").inOrder()
            assertThat(resolver.areEquivalent("jus de viande", "viande")).isFalse()
            assertThat(resolver.areEquivalent("jus de prune", "prune")).isFalse()
            assertThat(resolver.areEquivalent("coulis de fraise", "fraise")).isFalse()
            assertThat(resolver.areEquivalent("sauce chocolat", "sauce au chocolat")).isTrue()

            // 19. Troncatures après (Prio 1 + 2A + 2B) : non sucré, glace au caramel, vin jaune, zeste citron vert, fruits secs, etc.
            assertThat(spansOf("40 g de cacao noir, non sucré en poudre")).containsExactly("cacao")
            assertThat(spansOf("Glace au caramel Attention: peut contenir du gluten !")).containsExactly("Glace au caramel")
            assertThat(resolver.resolve("glace au caramel")?.canonicalId).isEqualTo("fr:glace-au-caramel")
            assertThat(resolver.resolve("glace au caramel")?.parentIds).contains("en:ice-cream")
            assertThat(spansOf("1 verre de vin jaune du Jura")).containsExactly("vin jaune du Jura")
            assertThat(resolver.resolve("vin jaune du Jura")?.canonicalId).isEqualTo("fr:vin-jaune")
            assertThat(spansOf("1 zeste de citron vert")).containsExactly("zeste de citron vert")
            assertThat(resolver.resolve("zeste de citron vert")?.canonicalId).isEqualTo("fr:zeste-de-citron-vert")
            assertThat(resolver.areEquivalent("zeste de citron vert", "zeste de citron")).isFalse()
            assertThat(spansOf("fruits secs (noisettes par exemple)")).containsExactly("fruits secs", "noisettes").inOrder()
            assertThat(resolver.resolve("fruits secs")?.canonicalId).isEqualTo("en:dried-fruit")
            assertThat(spansOf("poivrons de piquillo")).containsExactly("poivrons de piquillo")
            assertThat(resolver.resolve("poivrons de piquillo")?.canonicalId).isEqualTo("en:piquillo-pepper")
            assertThat(spansOf("150 g de raisins secs de Corinthe")).containsExactly("raisins secs de Corinthe")
            assertThat(resolver.resolve("raisins secs de Corinthe")?.canonicalId).isEqualTo("en:corinthian-raisins")
            assertThat(spansOf("15 g de levure fraîche de boulanger")).containsExactly("levure fraîche de boulanger")
            assertThat(resolver.resolve("levure fraîche de boulanger")?.canonicalId).isEqualTo("en:fresh-yeast")
            assertThat(spansOf("2 tranches de jambon de pays")).containsExactly("jambon de pays")
            assertThat(resolver.resolve("jambon de pays")?.canonicalId).isEqualTo("en:raw-ham")
            assertThat(spansOf("mesclun (Du mélange de salades du sud de la france)")).contains("mesclun")
            assertThat(resolver.resolve("mesclun")?.canonicalId).isEqualTo("fr:mesclun")
            assertThat(resolver.resolve("camembert de Normandie")?.canonicalId).isEqualTo("fr:camembert")
            assertThat(spansOf("100 g de tofu fumé")).containsExactly("tofu fumé")
            assertThat(resolver.resolve("tofu fumé")?.canonicalId).isEqualTo("fr:tofu-fume")
            assertThat(spansOf("500 g de figues sèches")).containsExactly("figues sèches")
            assertThat(resolver.resolve("figues sèches")?.canonicalId).isEqualTo("fr:figue-seche")
            assertThat(spansOf("500 g de poires séchées")).containsExactly("poires séchées")
            assertThat(resolver.resolve("poires séchées")?.canonicalId).isEqualTo("fr:poires-sechees")
            assertThat(spansOf("4 dattes séchées")).containsExactly("dattes séchées")
            assertThat(resolver.resolve("dattes séchées")?.canonicalId).isEqualTo("fr:dattes-sechees")
            assertThat(spansOf("60 g de raisins noirs séchés")).containsExactly("raisins noirs séchés")
            assertThat(resolver.resolve("raisins noirs séchés")?.canonicalId).isEqualTo("fr:raisins-noirs-seches")
            assertThat(spansOf("4 piments secs")).containsExactly("piments secs")
            assertThat(resolver.resolve("piments secs")?.canonicalId).isEqualTo("fr:piment-sec")
            assertThat(spansOf("1 litre de lait cru entier")).containsExactly("lait cru entier")
            assertThat(resolver.resolve("lait cru entier")?.canonicalId).isEqualTo("fr:lait-cru")
            assertThat(spansOf("5 feuilles de salade verte")).containsExactly("salade verte")
            assertThat(resolver.resolve("salade verte")?.canonicalId).isEqualTo("fr:salade-verte")
            assertThat(spansOf("1 biscuit de Savoie")).containsExactly("biscuit de Savoie")
            assertThat(resolver.resolve("biscuit de Savoie")?.canonicalId).isEqualTo("fr:biscuit-de-savoie")
            assertThat(spansOf("2 échalotes vertes")).containsExactly("échalotes vertes")
            assertThat(resolver.resolve("échalotes vertes")?.canonicalId).isEqualTo("fr:echalote-verte")

            // 20. IGP/AOP régionales, morue séchée & pépites de chocolat noir
            assertThat(spansOf("1 poulet de Janzé IGP")).containsExactly("poulet de Janzé")
            assertThat(resolver.resolve("poulet de Janzé")?.canonicalId).isEqualTo("fr:poulet-de-janze")
            assertThat(resolver.areEquivalent("poulet de Janzé", "poulet")).isTrue()
            assertThat(spansOf("100 Escargots de Bourgogne")).containsExactly("Escargots de Bourgogne")
            assertThat(resolver.resolve("Escargots de Bourgogne")?.canonicalId).isEqualTo("fr:escargot-de-bourgogne")
            assertThat(spansOf("1 kg de viande de taureau de camargue")).containsExactly("viande de taureau de camargue")
            assertThat(resolver.resolve("viande de taureau de camargue")?.canonicalId).isEqualTo("fr:taureau-de-camargue")
            assertThat(spansOf("100 g d'olives noires de Nice")).containsExactly("olives noires de Nice")
            assertThat(resolver.resolve("olives de Nice")?.canonicalId).isEqualTo("fr:olives-de-nice")
            assertThat(spansOf("1 cuillère à café d'eau de vie de myrte")).containsExactly("eau de vie de myrte")
            assertThat(resolver.resolve("eau de vie de myrte")?.canonicalId).isEqualTo("fr:eau-de-vie-de-myrte")
            assertThat(spansOf("1 kg de morue séchée, épaisse")).containsExactly("morue séchée")
            assertThat(resolver.resolve("morue séchée")?.canonicalId).isEqualTo("fr:morue-sechee")
            assertThat(resolver.areEquivalent("morue séchée", "morue")).isTrue()
            assertThat(spansOf("50 g de pépites de chocolat noir")).containsExactly("pépites de chocolat noir")
            assertThat(resolver.resolve("pépites de chocolat noir")?.canonicalId).isEqualTo("fr:pepites-de-chocolat")
        } finally {
            inMemoryDb.close()
        }
    }
}
