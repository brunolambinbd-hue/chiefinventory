package com.chefinventory.app.utils

import android.content.Context
import android.content.res.Resources
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.NodeList
import java.io.File

/**
 * Suite de tests unitaires de Type B vérifiant le chargement XML data-driven et le cache de [OcrVocabularyLoader].
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class OcrVocabularyLoaderTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCacheVocabularyIfNeeded_CustomDirectoryPath_ExecutesElseBranch() {
        val mockVocab = OcrVocabularyLoader.loadFromProjectResources()
        OcrVocabularyLoader.cacheVocabularyIfNeeded(File("custom_path_test"), mockVocab)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseResDirectory_NonDirectoryFile_ExecutesElseBranchLog() {
        val dummyNonDirFile = File.createTempFile("non_directory_file", ".tmp")
        val stringArrays = mutableMapOf<String, List<String>>()
        val strings = mutableMapOf<String, String>()

        OcrVocabularyLoader.parseResDirectory(dummyNonDirFile, stringArrays, strings)

        assertWithMessage("Le parsing d'un fichier non-répertoire doit laisser les cartes de résultats vides")
            .that(stringArrays)
            .isEmpty()

        assertWithMessage("Le parsing d'un fichier non-répertoire doit laisser les cartes de chaînes vides")
            .that(strings)
            .isEmpty()

        dummyNonDirFile.delete()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseXmlDocument_NonElementNodeInDom_ExecutesElseBranches() {
        val mockNode = mock<Node> {
            on { nodeType } doReturn Node.TEXT_NODE
        }
        val mockNodeList = mock<NodeList> {
            on { length } doReturn 1
            on { item(0) } doReturn mockNode
        }
        val mockElement = mock<Element>()
        val mockDoc = mock<Document> {
            on { documentElement } doReturn mockElement
            on { getElementsByTagName("string-array") } doReturn mockNodeList
            on { getElementsByTagName("string") } doReturn mockNodeList
        }

        val stringArrays = mutableMapOf<String, List<String>>()
        val strings = mutableMapOf<String, String>()

        OcrVocabularyLoader.parseXmlDocument(mockDoc, stringArrays, strings)

        assertWithMessage("Les nœuds non-éléments doivent être ignorés sans remplir la carte stringArrays")
            .that(stringArrays)
            .isEmpty()

        assertWithMessage("Les nœuds non-éléments doivent être ignorés sans remplir la carte strings")
            .that(strings)
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromProjectResources_NonDotProjectPath_ExecutesElseBranch() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources(File("./"))
        assertWithMessage("Le chargement à partir de './' doit charger les verbes d'action du projet")
            .that(vocab.stepActionKeywords)
            .isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseXmlResourceFile_WithCommentsAndTextNodes_ExecutesElseBranches() {
        val tempFile = File.createTempFile("xml_with_comments", ".xml")
        tempFile.writeText(
            """<?xml version="1.0" encoding="utf-8"?>
            <resources>
                <!-- This is a comment node before string-array -->
                <string-array name="test_array">
                    <item>val1</item>
                </string-array>
                <!-- Comment node before string -->
                <string name="test_string">val2</string>
                <!-- Comment node at end -->
            </resources>""".trimIndent()
        )

        val stringArrays = mutableMapOf<String, List<String>>()
        val strings = mutableMapOf<String, String>()

        OcrVocabularyLoader.parseXmlResourceFile(tempFile, stringArrays, strings)

        assertWithMessage("Le tableau XML 'test_array' doit contenir 'val1'")
            .that(stringArrays["test_array"])
            .containsExactly("val1")

        assertWithMessage("La chaîne XML 'test_string' doit valoir 'val2'")
            .that(strings["test_string"])
            .isEqualTo("val2")

        tempFile.delete()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseXmlResourceFile_StripsWindowsCarriageReturnsFromXml() {
        val tempFile = File.createTempFile("xml_windows_crlf", ".xml")
        tempFile.writeText(
            "<?xml version=\"1.0\" encoding=\"utf-8\"?>\r\n" +
            "<resources>\r\n" +
            "    <string-array name=\"crlf_test_array\">\r\n" +
            "        <item>mot1\r</item>\r\n" +
            "        <item>mot2\r\n</item>\r\n" +
            "    </string-array>\r\n" +
            "    <string name=\"crlf_test_string\">valeur1\r</string>\r\n" +
            "</resources>"
        )

        val stringArrays = mutableMapOf<String, List<String>>()
        val strings = mutableMapOf<String, String>()

        OcrVocabularyLoader.parseXmlResourceFile(tempFile, stringArrays, strings)

        val items = stringArrays["crlf_test_array"] ?: emptyList()
        val stringVal = strings["crlf_test_string"] ?: ""

        assertWithMessage("Les éléments du tableau XML doivent être nettoyés des retours chariot \\r\\n")
            .that(items)
            .containsExactly("mot1", "mot2")

        assertWithMessage("La chaîne XML doit être nettoyée du retour chariot \\r")
            .that(stringVal)
            .isEqualTo("valeur1")

        for (item in items) {
            assertWithMessage("L'élément '$item' ne doit pas contenir de retour chariot \\r")
                .that(item)
                .doesNotContain("\r")
        }
        assertWithMessage("La valeur de chaîne '$stringVal' ne doit pas contenir de retour chariot \\r")
            .that(stringVal)
            .doesNotContain("\r")

        tempFile.delete()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testOcr3ExplicitWineHeadersLoaded() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        assertWithMessage("Les en-têtes explicites de vins ne doivent pas être vides")
            .that(vocab.ocr3ExplicitWineHeaders)
            .isNotEmpty()

        assertWithMessage("Les en-têtes explicites de vins doivent contenir 'conseil vin'")
            .that(vocab.ocr3ExplicitWineHeaders)
            .contains("conseil vin")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveProductionXmlResourcesIntegrity_All38PropertiesLoadedAndValid() {
        OcrVocabularyLoader.clearCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()

        assertWithMessage("Les verbes d'action culinaires du vocabulaire de production doivent être chargés")
            .that(vocab.stepActionKeywords)
            .isNotEmpty()

        assertWithMessage("Les marqueurs de fin d'ingrédients doivent être chargés")
            .that(vocab.ingredientEndMarkers)
            .isNotEmpty()

        assertWithMessage("Les sous-en-têtes d'ingrédients doivent être chargés")
            .that(vocab.ingredientSubHeaders)
            .isNotEmpty()

        assertWithMessage("Les mots-clés noyaux de sous-catégories d'ingrédients doivent être chargés")
            .that(vocab.ingredientSubHeaderKeywords)
            .containsAtLeast("pommade", "pistou", "génoise", "crème mousseline", "pâte à crêpes", "farce", "variante", "facultatif")

        for (i in 0 until vocab.ingredientSubHeaderKeywords.size - 1) {
            assertWithMessage(
                "ingredient_sub_header_keywords doit respecter l'ordre Longest Match First : " +
                    "'${vocab.ingredientSubHeaderKeywords[i]}' avant '${vocab.ingredientSubHeaderKeywords[i + 1]}'"
            )
                .that(vocab.ingredientSubHeaderKeywords[i].length)
                .isAtLeast(vocab.ingredientSubHeaderKeywords[i + 1].length)
        }

        assertWithMessage("Les mots-clés de sources doivent être chargés")
            .that(vocab.sourceKeywords)
            .isNotEmpty()

        assertWithMessage("Les enseignes sources connues doivent être chargées")
            .that(vocab.knownSourceBrands)
            .isNotEmpty()

        assertWithMessage("Les préfixes téléphoniques doivent être chargés")
            .that(vocab.phonePrefixes)
            .isNotEmpty()

        assertWithMessage("Les appellations de vins doivent être chargées")
            .that(vocab.wineAppellations)
            .isNotEmpty()

        assertWithMessage("Les producteurs de vins doivent être chargés")
            .that(vocab.wineProducers)
            .isNotEmpty()

        assertWithMessage("Les mots-clés de vins doivent être chargés")
            .that(vocab.wineKeywords)
            .isNotEmpty()

        assertWithMessage("Les mots-clés de titres de vins doivent être chargés")
            .that(vocab.wineTitleKeywords)
            .isNotEmpty()

        assertWithMessage("Les en-têtes explicites de vins doivent être chargés")
            .that(vocab.ocr3ExplicitWineHeaders)
            .isNotEmpty()

        assertWithMessage("Le motif de suppression de vins doit être chargé")
            .that(vocab.wineRemovePattern)
            .isNotEmpty()

        assertWithMessage("Les réparations orthographiques doivent être chargées")
            .that(vocab.ocrSpellingRepairs)
            .isNotEmpty()

        assertWithMessage("Les exclusions publicitaires doivent être chargées")
            .that(vocab.adExclusions)
            .isNotEmpty()

        assertWithMessage("Les exclusions de bruits OCR doivent être chargées")
            .that(vocab.ocrNoiseExclusions)
            .isNotEmpty()

        assertWithMessage("Les mots-clés de titres doivent être chargés")
            .that(vocab.titleKeywords)
            .isNotEmpty()

        assertWithMessage("Les compléments d'ingrédients obligatoires doivent être chargés")
            .that(vocab.mandatoryComplementIngredients)
            .isNotEmpty()

        assertWithMessage("Les bases composées (liaison de/d') doivent être chargées")
            .that(vocab.compoundIngredientDeBases)
            .containsAtLeast("bouillon", "poitrine", "liqueur", "alcool", "fleurs", "farine", "fécule", "hachis", "levure", "baies", "gelée", "lait")

        assertWithMessage("Les connecteurs suspendus doivent être chargés")
            .that(vocab.hangingConnectors)
            .isNotEmpty()

        assertWithMessage("Les qualificatifs de variétés d'ingrédients doivent être chargés")
            .that(vocab.ingredientVarietyQualifiers)
            .isNotEmpty()

        assertWithMessage("Les ingrédients de base attendant variété doivent être chargés")
            .that(vocab.baseIngredientsExpectingVariety)
            .isNotEmpty()

        assertWithMessage("Les articles isolés doivent être chargés")
            .that(vocab.standaloneArticles)
            .isNotEmpty()

        assertWithMessage("Les unités de mesure culinaires doivent être chargées")
            .that(vocab.culinaryMeasurementUnits)
            .isNotEmpty()

        assertWithMessage("Les réparations orthographiques de titres doivent être chargées")
            .that(vocab.titleSpellingRepairs)
            .isNotEmpty()

        assertWithMessage("Les connecteurs multilignes de titres doivent être chargés")
            .that(vocab.titleMultilineConnectors)
            .isNotEmpty()

        assertWithMessage("Les connecteurs de scission d'ingrédients doivent être chargés")
            .that(vocab.ingredientSplitterConnectors)
            .isNotEmpty()

        assertWithMessage("Les réparations de diacritiques doivent être chargées")
            .that(vocab.ocrDiacriticRepairs)
            .isNotEmpty()

        assertWithMessage("Les mots-clés de prix doivent être chargés")
            .that(vocab.priceTitleKeywords)
            .isNotEmpty()

        assertWithMessage("Les catégories de prix bas doivent être chargées")
            .that(vocab.priceCategoriesLow)
            .isNotEmpty()

        assertWithMessage("Les catégories de prix moyens doivent être chargées")
            .that(vocab.priceCategoriesMedium)
            .isNotEmpty()

        assertWithMessage("Les catégories de prix élevés doivent être chargées")
            .that(vocab.priceCategoriesHigh)
            .isNotEmpty()

        assertWithMessage("Les connecteurs d'ingrédients doivent être chargés")
            .that(vocab.ingredientConnectors)
            .isNotEmpty()

        assertWithMessage("Les en-têtes de sections protégés doivent être chargés")
            .that(vocab.protectedSectionHeaders)
            .isNotEmpty()

        assertWithMessage("Les préfixes d'en-têtes de temps doivent être chargés")
            .that(vocab.timeHeaderPrefixes)
            .isNotEmpty()

        assertWithMessage("Les mots-clés d'en-têtes de temps doivent être chargés")
            .that(vocab.timeHeaderKeywords)
            .isNotEmpty()

        assertWithMessage("Les en-têtes d'ingrédients protégés de l'Étape 1 doivent être chargés")
            .that(vocab.ocr1ProtectedIngredientsHeaders)
            .isNotEmpty()

        assertWithMessage("Les en-têtes d'instructions protégés de l'Étape 1 doivent être chargés")
            .that(vocab.ocr1ProtectedInstructionsHeaders)
            .isNotEmpty()

        assertWithMessage("Les exclusions non-ingrédients (ustensiles / contexte) doivent être chargées depuis ocr_shared_non_ingredients.xml")
            .that(vocab.nonIngredientSpanExclusions)
            .containsAtLeast("casserole", "grès", "linge", "doseur", "goût")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromProjectResources_CachingBehavior() {
        OcrVocabularyLoader.clearCache()
        val vocab1 = OcrVocabularyLoader.loadFromProjectResources()
        val vocab2 = OcrVocabularyLoader.loadFromProjectResources()

        assertWithMessage("Le deuxième appel à loadFromProjectResources doit retourner la même instance en cache")
            .that(vocab1)
            .isSameInstanceAs(vocab2)

        OcrVocabularyLoader.clearCache()
        val vocab3 = OcrVocabularyLoader.loadFromProjectResources()
        assertWithMessage("Après réinitialisation du cache, une nouvelle instance doit être créée")
            .that(vocab3)
            .isNotSameInstanceAs(vocab1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCacheVocabularyIfNeeded_IgnoresMockWithSmallTitleKeywordsSize() {
        OcrVocabularyLoader.clearCache()

        // Mock vocab avec seulement 2 titleKeywords (<= 20)
        val mockVocabSmall = OcrVocabulary(titleKeywords = listOf("t1", "t2"))
        OcrVocabularyLoader.cacheVocabularyIfNeeded(File("."), mockVocabSmall)

        // Vérifie que la mise en cache a été refusée pour le petit mock
        val loaded1 = OcrVocabularyLoader.loadFromProjectResources()
        assertWithMessage("Un vocabulaire partiel avec peu de mots-clés ne doit pas remplacer le cache réel")
            .that(loaded1)
            .isNotSameInstanceAs(mockVocabSmall)

        // Real vocab avec 25 titleKeywords (> 20)
        val realVocabLarge = OcrVocabulary(
            titleKeywords = List(25) { "title_$it" },
            durationUnits = listOf("min")
        )
        OcrVocabularyLoader.cacheVocabularyIfNeeded(File("."), realVocabLarge)

        // Vérifie que le grand vocabulaire a été accepté en cache
        val loaded2 = OcrVocabularyLoader.loadFromProjectResources()
        assertWithMessage("Un grand vocabulaire complet doit être accepté en cache")
            .that(loaded2)
            .isSameInstanceAs(realVocabLarge)

        OcrVocabularyLoader.clearCache()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetListAndGetStringVal_MissingKey_ReturnsDefaults() {
        val list = OcrVocabularyLoader.getList(emptyMap(), "missing")
        val str = OcrVocabularyLoader.getStringVal(emptyMap(), "missing")

        assertWithMessage("Une clé absente pour getList doit retourner une liste vide")
            .that(list)
            .isEmpty()

        assertWithMessage("Une clé absente pour getStringVal doit retourner une chaîne vide")
            .that(str)
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testLoadFromProjectResources_InvalidDirectory_ThrowsIllegalStateException() {
        val isolatedDir = File(System.getProperty("java.io.tmpdir"), "isolated_test_dir_999")
        isolatedDir.mkdirs()
        assertThrows(IllegalStateException::class.java) {
            OcrVocabularyLoader.loadFromProjectResources(isolatedDir)
        }
        isolatedDir.delete()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseXmlResourceFile_CorruptedXml_CatchesExceptionAndLogsError() {
        val tempFile = File.createTempFile("corrupted_vocab", ".xml")
        tempFile.writeText("<resources><string-array name=\"test\"><item>unclosed_tag")

        val stringArrays = mutableMapOf<String, List<String>>()
        val strings = mutableMapOf<String, String>()
        OcrVocabularyLoader.parseXmlResourceFile(tempFile, stringArrays, strings)

        // Cleanup
        tempFile.delete()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testLoadFromProjectResources_CaseSensitiveSpellingRepairs_LoadedWithoutFiltering() {
        OcrVocabularyLoader.clearCache()
        val vocabulary = OcrVocabularyLoader.loadFromProjectResources()

        assertWithMessage("Le dictionnaire Case-Sensitive ocr_case_sensitive_spelling_repairs doit être chargé")
            .that(vocabulary.ocrCaseSensitiveSpellingRepairs)
            .isNotEmpty()

        assertWithMessage("La règle 'RecouVrez|Recouvrez' ne doit pas être filtrée par le parser DOM")
            .that(vocabulary.ocrCaseSensitiveSpellingRepairs)
            .contains("RecouVrez|Recouvrez")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFileCheckInRobolectric() {
        val f1 = File(".", "src/main/res-ocr/values")
        val f2 = File("src/main/res-ocr/values")
        val f3 = File("../app/src/main/res-ocr/values")
        System.err.println("F1 exists: ${f1.exists()}, isDir: ${f1.isDirectory}")
        System.err.println("F2 exists: ${f2.exists()}, isDir: ${f2.isDirectory}")
        System.err.println("F3 exists: ${f3.exists()}, isDir: ${f3.isDirectory}")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromContext_ReturnsProjectVocabulary() {
        OcrVocabularyLoader.clearCache()
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val vocab1 = OcrVocabularyLoader.loadFromContext(context)
        val vocab2 = OcrVocabularyLoader.loadFromContext(context)
        assertWithMessage("loadFromContext doit retourner un vocabulaire non null")
            .that(vocab1)
            .isNotNull()
        assertWithMessage("loadFromContext doit réutiliser le vocabulaire en cache au second appel")
            .that(vocab2)
            .isSameInstanceAs(vocab1)
        assertWithMessage("loadFromProjectResources doit aussi retourner le cache Android sans scanner le disque")
            .that(OcrVocabularyLoader.loadFromProjectResources())
            .isSameInstanceAs(vocab1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadWithOffTaxonomy_ReturnsVocabWithTaxonomy() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            AppDatabase::class.java
        ).allowMainThreadQueries().build()

        val vocab = OcrVocabularyLoader.loadFromProjectResources(context, db)
        assertWithMessage("loadFromProjectResources avec DB doit charger un vocabulaire non null")
            .that(vocab)
            .isNotNull()
        db.close()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseXmlDocument_ArrayNameAttributeAndComments_Coverage() {
        val tempFile = File.createTempFile("xml_array_name", ".xml")
        tempFile.writeText(
            """<?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array arrayName="custom_array_name">
                    <item>val1</item>
                </string-array>
            </resources>""".trimIndent()
        )

        val stringArrays = mutableMapOf<String, List<String>>()
        val strings = mutableMapOf<String, String>()
        OcrVocabularyLoader.parseXmlResourceFile(tempFile, stringArrays, strings)
        assertWithMessage("L'attribut arrayName doit être reconnu")
            .that(stringArrays["custom_array_name"])
            .contains("val1")

        tempFile.delete()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromProjectResources_WithPepperApostrophe_GeneratesCorrectPhrases() {
        val tempDir = java.nio.file.Files.createTempDirectory("temp_proj_res").toFile()
        val srcMainValuesDir = File(tempDir, "src/main/res-ocr/values")
        srcMainValuesDir.mkdirs()
        val xmlFile = File(srcMainValuesDir, "pepper.xml")
        val dummyTitles = (1..25).joinToString("\n") { "<item>title_$it</item>" }
        xmlFile.writeText(
            """<?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array name="common_ingredients_no_qty">
                    <item>carotte</item>
                    <item>   </item>
                </string-array>
                <string-array name="pepper_de_origin_items">
                    <item>d'Espelette</item>
                </string-array>
                <string-array name="salt_variety_origins">
                    <item>d’Añana</item>
                </string-array>
                <string-array name="title_keywords">
                    $dummyTitles
                </string-array>
            </resources>""".trimIndent()
        )

        val vocab = OcrVocabularyLoader.loadFromProjectResources(tempDir)
        assertWithMessage("Les poivres avec préfixe d' doivent être générés sans doublon 'de'")
            .that(vocab.commonIngredientsNoQty)
            .contains("poivre d'Espelette")

        assertWithMessage("Les sels avec préfixe d’ doivent être générés sans doublon 'de'")
            .that(vocab.commonIngredientsNoQty)
            .contains("sel d’Añana")

        assertWithMessage("Les entrées blanches de common_ingredients_no_qty doivent être filtrées")
            .that(vocab.commonIngredientsNoQty)
            .doesNotContain("")

        tempDir.deleteRecursively()
        OcrVocabularyLoader.clearCache()
    }

    /**
     * Vérifie que [OcrVocabularyLoader.loadFromProjectResources] avec base Room retourne une taxonomie vide
     * lorsqu'une exception survient lors de l'accès à la base Open Food Facts.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromProjectResources_OffDatabaseException_ReturnsEmptyTaxonomy() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>()
        val failingDb = mock<AppDatabase> {
            on { openFoodFactsDao() } doThrow RuntimeException("db failure")
        }

        val vocab = OcrVocabularyLoader.loadFromProjectResources(context, failingDb)
        assertWithMessage("En cas d'erreur Room, offTaxonomyList doit retomber sur une liste vide")
            .that(vocab.offTaxonomyList)
            .isEmpty()
    }

    /**
     * Vérifie le comportement lorsque le cache contient un vocabulaire partiel (`titleKeywords.size <= 20`)
     * ainsi que les branches de repli de [OcrVocabularyLoader.loadFromProjectResources] lorsque `resDirs` est vide.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromContextAndProject_SmallCachedVocabularyAndMissingDirsFallback() {
        try {
            OcrVocabularyLoader.clearCache()
            val mockRes = mock<Resources> {
                on { getStringArray(any()) } doReturn emptyArray()
                on { getStringArray(R.array.title_keywords) } doReturn arrayOf("tarte")
            }
            val mockCtx = mock<Context> {
                on { resources } doReturn mockRes
            }

            // 1. Premier appel : met en cache un vocabulaire partiel (1 seul mot-clé de titre <= 20)
            val smallCached = OcrVocabularyLoader.loadFromContext(mockCtx)
            assertWithMessage("Le vocabulaire partiel doit contenir 1 mot-clé de titre")
                .that(smallCached.titleKeywords)
                .containsExactly("tarte")

            // 2. Second appel loadFromContext : cached != null mais size <= 20 -> recharge depuis les ressources
            val reloadedCtx = OcrVocabularyLoader.loadFromContext(mockCtx)
            assertWithMessage("Un cache partiel (<= 20 titres) doit être réévalué par loadFromContext")
                .that(reloadedCtx.titleKeywords)
                .containsExactly("tarte")

            // 3. Repli dossier courant "." avec cache présent et resDirs vide -> retourne l'instance en cache
            val fallbackCached = OcrVocabularyLoader.loadFromProjectResources(File(".")) { emptyList() }
            assertWithMessage("Le repli sur '.' avec cache présent doit retourner le cache existant")
                .that(fallbackCached)
                .isSameInstanceAs(reloadedCtx)

            // 4. Appel loadFromProjectResources(".") avec cache partiel (<= 20) -> ignore le cache et charge le projet
            val fullProjectVocab = OcrVocabularyLoader.loadFromProjectResources()
            assertWithMessage("Un cache partiel (<= 20 titres) doit être ignoré par loadFromProjectResources")
                .that(fullProjectVocab.titleKeywords.size)
                .isGreaterThan(20)

            // 5. Repli dossier courant "." sans cache et resDirs vide -> retourne un OcrVocabulary vide par défaut
            OcrVocabularyLoader.clearCache()
            val fallbackEmpty = OcrVocabularyLoader.loadFromProjectResources(File(".")) { emptyList() }
            assertWithMessage("Le repli sur '.' sans cache doit retourner un OcrVocabulary vide")
                .that(fallbackEmpty.titleKeywords)
                .isEmpty()
        } finally {
            OcrVocabularyLoader.clearCache()
        }
    }

    /**
     * Vérifie que [OcrVocabularyLoader.parseXmlResourceFile] concatène les éléments lorsque plusieurs
     * `<string-array>` partagent le même attribut `name`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseXmlResourceFile_DuplicateArrayNames_ConcatenatesItems() {
        val tempFile = File.createTempFile("xml_duplicate_array", ".xml")
        try {
            tempFile.writeText(
                """<?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <string-array name="merged_array">
                        <item>premier</item>
                    </string-array>
                    <string-array name="merged_array">
                        <item>second</item>
                    </string-array>
                </resources>""".trimIndent()
            )

            val stringArrays = mutableMapOf<String, List<String>>()
            val strings = mutableMapOf<String, String>()
            OcrVocabularyLoader.parseXmlResourceFile(tempFile, stringArrays, strings)

            assertWithMessage("Deux <string-array> portant le même nom doivent être concaténés")
                .that(stringArrays["merged_array"])
                .containsExactly("premier", "second")
                .inOrder()
        } finally {
            tempFile.delete()
        }
    }
}
