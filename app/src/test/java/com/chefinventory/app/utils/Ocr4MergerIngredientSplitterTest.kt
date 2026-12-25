package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [Ocr4MergerIngredientSplitter].
 */
class Ocr4MergerIngredientSplitterTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_DefaultArgumentsOverloadsAndBlankLine() {
        val result1 = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine", listOf("farine"))
        assertWithMessage("Un ingrédient unique '200 g de farine' ne doit pas être scindé")
            .that(result1)
            .containsExactly("200 g de farine")

        val result2 = Ocr4MergerIngredientSplitter.splitCombinedIngredients("   ", emptyList())
        assertWithMessage("Une ligne d'ingrédients vide doit retourner une liste vide")
            .that(result2)
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ParenthesisAndPrefixNumbers() {
        val result = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de beurre (doux) 100 g de sucre", listOf("beurre", "sucre"))
        assertWithMessage("Les deux ingrédients combinés avec parenthèses doivent être scindés proprement")
            .that(result)
            .containsExactly("200 g de beurre (doux)", "100 g de sucre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `splitCombinedIngredients should use data driven modifiers and not split size adjectives`() {
        val result = Ocr4MergerIngredientSplitter.splitCombinedIngredients(
            "1 petite salade frisée",
            listOf("salade"),
            preparationModifiers = listOf("petite", "frisée")
        )
        assertWithMessage("L'adjectif de taille 'petite' ne doit pas séparer le nom de l'ingrédient")
            .that(result)
            .containsExactly("1 petite salade frisée")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ExhaustiveBranchCoverage() {
        val common = listOf("farine", "sucre", "beurre", "haché", "sel de Guérande", "poivre d'Espelette")

        // 1. Bullet symbol splits ('•', ' * ', ' - ')
        val bulletDot = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• 200 g de farine • 100 g de sucre", common)
        assertWithMessage("Bullet • split").that(bulletDot).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        val bulletStar = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine * 100 g de sucre", common)
        assertWithMessage("Bullet * split").that(bulletStar).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        val bulletHyphen = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine - Votre Marché - 100 g de sucre", common)
        assertWithMessage("Bullet - split with votre marché noise filter").that(bulletHyphen).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 2. Hyphen in parenthesis (not split as bullet)
        val hyphenParen = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine (type 55 - T55)", common)
        assertWithMessage("Hyphen in paren not split").that(hyphenParen).containsExactly("200 g de farine (type 55 - T55)")

        // 3. Seasoning phrases & Compound food names
        val seasoning = Ocr4MergerIngredientSplitter.splitCombinedIngredients("sel de Guérande", common)
        assertWithMessage("Seasoning phrase protected").that(seasoning).containsExactly("sel de Guérande")

        val seasoningPoivre = Ocr4MergerIngredientSplitter.splitCombinedIngredients("poivre d'Espelette", common)
        assertWithMessage("Seasoning poivre d' protected").that(seasoningPoivre).containsExactly("poivre d'Espelette")

        val seasoningPoivreDu = Ocr4MergerIngredientSplitter.splitCombinedIngredients("poivre du Sichuan", common)
        assertWithMessage("Seasoning poivre du protected").that(seasoningPoivreDu).containsExactly("poivre du Sichuan")

        val compoundFromage = Ocr4MergerIngredientSplitter.splitCombinedIngredients("fromage blanc 200g", common)
        assertWithMessage("Compound fromage protected").that(compoundFromage).containsExactly("fromage blanc 200g")

        val compoundHuile = Ocr4MergerIngredientSplitter.splitCombinedIngredients("huile de tournesol 2 c. à s.", common)
        assertWithMessage("Compound huile protected").that(compoundHuile).containsExactly("huile de tournesol 2 c. à s.")

        val compoundSauce = Ocr4MergerIngredientSplitter.splitCombinedIngredients("sauce tomate 100g", common)
        assertWithMessage("Compound sauce protected").that(compoundSauce).containsExactly("sauce tomate 100g")

        // 4. Prefix numbers stripping
        val prefixOnlyBlank = Ocr4MergerIngredientSplitter.splitCombinedIngredients("1 2 3 ", common)
        assertWithMessage("Prefix only blank line returns empty").that(prefixOnlyBlank).isEmpty()

        val prefixWithIngredients = Ocr4MergerIngredientSplitter.splitCombinedIngredients("1 2 3 200 g de farine 100 g de sucre", common)
        assertWithMessage("Prefix numbers stripped then split").that(prefixWithIngredients).containsExactly("200 g de farine", "100 g de sucre")

        // 5. OffTaxonomyList & empty common keywords fallback
        val emptyKeywordsResult = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine", emptyList())
        assertWithMessage("Empty keywords returns line").that(emptyKeywordsResult).containsExactly("200 g de farine")

        val offTaxonomyResult = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine 100 g de sucre", emptyList(), offTaxonomyList = listOf("farine", "sucre"))
        assertWithMessage("OffTaxonomy ingredients split").that(offTaxonomyResult).containsExactly("200 g de farine", "100 g de sucre")

        // 6. Hache variants fallback (empty ingredientPreparationSuffixModifiers)
        val hacheSplit = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de boeuf haché 100 g de sucre", listOf("boeuf", "sucre"))
        assertWithMessage("Haché modifier split").that(hacheSplit).containsExactly("200 g de boeuf haché", "100 g de sucre")

        // 7. Inside parentheses match
        val insideParenSplit = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de beurre (fondu) 100 g de sucre", listOf("beurre", "sucre"))
        assertWithMessage("Inside paren split").that(insideParenSplit).containsExactly("200 g de beurre (fondu)", "100 g de sucre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_SingleBulletParenthesisAndTrailingSplitter_Coverage() {
        val common = listOf("farine", "sucre", "beurre")

        // 1. Single bullet line -> bulletSplit.size == 1 -> proceeds to standard split (L39 false branch)
        val singleBullet = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• 200 g de farine", common)
        assertWithMessage("Single bullet line returns single element").that(singleBullet).containsExactly("• 200 g de farine")

        // 2. Parenthesis quantity at split position -> matchEndText.startsWith("(") -> isParenthesisQuantity true -> L115 false branch
        val parenQty = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine (200 g) 100 g de sucre", common)
        assertWithMessage("Parenthesis quantity not split").that(parenQty).containsExactly("200 g de farine (200 g)", "100 g de sucre")

        // 3. Trailing hyphen separator -> trailing split marker creates empty part -> filter isNotBlank false (L124)
        val trailingSeparator = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine ##SPLIT## 100 g de sucre ##SPLIT## ", common)
        assertWithMessage("Trailing separator split").that(trailingSeparator).containsExactly("200 g de farine", "100 g de sucre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_NestedParenthesisSplit_Coverage() {
        val common = listOf("beurre", "beurre doux", "beurre salé", "sucre")

        // Split match inside parentheses ("50 g de beurre doux 50 g de beurre salé"):
        // matchEndText.startsWith("(") is false, but isInsideParentheses is true -> exercises B = true in L114 and return@forEach in L115
        val nestedParen = Ocr4MergerIngredientSplitter.splitCombinedIngredients(
            "200 g de beurre (50 g de beurre doux 50 g de beurre salé) 100 g de sucre",
            common
        )
        assertWithMessage("Nested parenthesis content not split")
            .that(nestedParen)
            .containsExactly("200 g de beurre (50 g de beurre doux 50 g de beurre salé)", "100 g de sucre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ProtectedHeadersFilter_Coverage() {
        val common = listOf("farine", "sucre", "beurre")

        // 1. Ingrédients :
        val resultIngr = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• Ingrédients : • 200 g de farine • 100 g de sucre", common)
        assertWithMessage("Filter Ingrédients header").that(resultIngr).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 2. Composition :
        val resultComp = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• Composition : • 200 g de farine • 100 g de sucre", common)
        assertWithMessage("Filter Composition header").that(resultComp).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 3. Ce qu'il vous faut :
        val resultFaut = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• Ce qu'il vous faut : • 200 g de farine • 100 g de sucre", common)
        assertWithMessage("Filter Ce qu'il vous faut header").that(resultFaut).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 4. Dans votre marché :
        val resultDansMarche = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• Dans votre marché : • 200 g de farine • 100 g de sucre", common)
        assertWithMessage("Filter Dans votre marché header").that(resultDansMarche).containsExactly("200 g de farine", "100 g de sucre").inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ProtectedSeasoningPrefixes_Coverage() {
        val common = listOf("piment de Cayenne", "fleur de sel", "sucre")

        val piment = Ocr4MergerIngredientSplitter.splitCombinedIngredients("piment de Cayenne 200g", common)
        assertWithMessage("Protected seasoning piment de Cayenne").that(piment).containsExactly("piment de Cayenne 200g")

        val fleur = Ocr4MergerIngredientSplitter.splitCombinedIngredients("fleur de sel de Camargue 100g", common)
        assertWithMessage("Protected seasoning fleur de sel").that(fleur).containsExactly("fleur de sel de Camargue 100g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ProtectedCompoundFoodPrefixes_Coverage() {
        val common = listOf("fromage blanc", "jambon cru", "huile d'olive", "sauce tomate")

        val fromage = Ocr4MergerIngredientSplitter.splitCombinedIngredients("fromage blanc 100g", common)
        assertWithMessage("Protected compound fromage").that(fromage).containsExactly("fromage blanc 100g")

        val jambon = Ocr4MergerIngredientSplitter.splitCombinedIngredients("jambon cru 4 tranches", common)
        assertWithMessage("Protected compound jambon").that(jambon).containsExactly("jambon cru 4 tranches")

        val huile = Ocr4MergerIngredientSplitter.splitCombinedIngredients("huile d'olive 2 c. à s.", common)
        assertWithMessage("Protected compound huile").that(huile).containsExactly("huile d'olive 2 c. à s.")

        val sauce = Ocr4MergerIngredientSplitter.splitCombinedIngredients("sauce tomate 15cl", common)
        assertWithMessage("Protected compound sauce").that(sauce).containsExactly("sauce tomate 15cl")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitByBulletOrHyphen_DirectIsolationCoverage() {
        val protectedHeaders = listOf("ingrédients", "votre marché")

        // 1. Line with bullets -> splits
        val splitBullets = Ocr4MergerIngredientSplitter.splitByBulletOrHyphen("• 200 g de farine • 100 g de sucre", protectedHeaders)
        assertWithMessage("Bullet split").that(splitBullets).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 2. Line with header noise to filter -> filters header
        val splitHeader = Ocr4MergerIngredientSplitter.splitByBulletOrHyphen("• Ingrédients : • 200 g de farine • 100 g de sucre", protectedHeaders)
        assertWithMessage("Header noise filtered").that(splitHeader).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 3. Line without bullet/hyphen -> returns emptyList()
        val noBullet = Ocr4MergerIngredientSplitter.splitByBulletOrHyphen("200 g de farine 100 g de sucre", protectedHeaders)
        assertWithMessage("No bullet returns empty").that(noBullet).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsProtectedIngredientLine_DirectIsolationCoverage() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val common = listOf("farine")

        assertThat(Ocr4MergerIngredientSplitter.isProtectedIngredientLine("sel de Guérande", common, vocab)).isTrue()
        assertThat(Ocr4MergerIngredientSplitter.isProtectedIngredientLine("fromage blanc 200g", common, vocab)).isTrue()
        assertThat(Ocr4MergerIngredientSplitter.isProtectedIngredientLine("farine", common, vocab)).isTrue()
        assertThat(Ocr4MergerIngredientSplitter.isProtectedIngredientLine("200 g de farine 100 g de sucre", common, vocab)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStripInitialNoiseNumbers_DirectIsolationCoverage() {
        assertThat(Ocr4MergerIngredientSplitter.stripInitialNoiseNumbers("1 2 3 200 g de farine")).isEqualTo("200 g de farine")
        assertThat(Ocr4MergerIngredientSplitter.stripInitialNoiseNumbers("200 g de farine")).isEqualTo("200 g de farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBuildPotentialSplitsRegex_DirectIsolationCoverage() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val regex = Ocr4MergerIngredientSplitter.buildPotentialSplitsRegex(
            effectiveCommon = listOf("farine", "sucre"),
            mandatoryComplements = emptyList(),
            preparationModifiers = emptyList(),
            splitterConnectors = emptyList(),
            culinaryUnits = emptyList(),
            vocab = vocab
        )
        assertThat(regex).isNotNull()
        assertThat(regex.pattern).contains("farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testInsertSplitMarkersAndParse_DirectIsolationCoverage() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val regex = Ocr4MergerIngredientSplitter.buildPotentialSplitsRegex(
            effectiveCommon = listOf("farine", "sucre", "beurre"),
            mandatoryComplements = emptyList(),
            preparationModifiers = emptyList(),
            splitterConnectors = emptyList(),
            culinaryUnits = emptyList(),
            vocab = vocab
        )

        // 1. Normal split (isParenthesisQuantity is false)
        val markedNormal = Ocr4MergerIngredientSplitter.insertSplitMarkers("200 g de farine 100 g de sucre", regex)
        assertThat(markedNormal).contains("##SPLIT##")

        // 2. Parenthesis startsWith("(") is true (isParenthesisQuantity is true)
        val markedParenStart = Ocr4MergerIngredientSplitter.insertSplitMarkers("200 g de farine (200 g) 100 g de sucre", regex)
        assertThat(markedParenStart).contains("##SPLIT##")

        // 3. Inside parenthesis isInsideParentheses is true (isParenthesisQuantity is true)
        val markedInsideParen = Ocr4MergerIngredientSplitter.insertSplitMarkers("200 g de farine (ou 100 g de sucre)", regex)
        assertThat(markedInsideParen).doesNotContain("##SPLIT##")

        // 4. No matches (loop 0 times)
        val markedNoMatch = Ocr4MergerIngredientSplitter.insertSplitMarkers("200 g de farine", Regex("(?!)"))
        assertThat(markedNoMatch).isEqualTo("200 g de farine")

        val splits = Ocr4MergerIngredientSplitter.parseAndCleanSplits(markedNormal)
        assertThat(splits).containsExactly("200 g de farine", "100 g de sucre").inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_PreservesContainerUnitWithDePreposition() {
        val commonItems = listOf("lasagne aux œufs", "lasagne", "farine", "sucre")
        val input = "200 g de feuilles de lasagne aux œufs"

        val result = Ocr4MergerIngredientSplitter.splitCombinedIngredients(input, commonItems)

        assertWithMessage("La ligne contenant une unité/forme suivie de 'de ' ne doit pas être scindée et doit conserver 'de'")
            .that(result)
            .containsExactly("200 g de feuilles de lasagne aux œufs")
    }

    /**
     * Couvre l'ensemble des garde-fous de [Ocr4MergerIngredientSplitter.insertSplitMarkers]
     * (lignes 214 et 220 : `isInsideParen`, `startsWith("(")`, `isSpoonUnitCafe` vrai/faux,
     * `isPrecededByFoodPrefix`, `isPrecededByConnector`, `isPrecededByNumberWord`,
     * `isFollowedByDePreposition` et scission nominale).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testInsertSplitMarkers_AllGuardConditionsOnLines214And220() {
        val spaceSplit = Regex(" ")

        // 1. isInsideParen == true
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("(sel poivre)", spaceSplit))
            .doesNotContain("##SPLIT##")

        // 2. matchEndText.startsWith("(") == true
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("tomates (bio)", spaceSplit))
            .doesNotContain("##SPLIT##")

        // 3. isSpoonUnitCafe : prefix match + 'café' (true -> bloqué) vs prefix match + 'soupe' (false sur L214)
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("1 c. à café", spaceSplit))
            .doesNotContain("à ##SPLIT##café")
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("1 c. à soupe", spaceSplit))
            .contains("à ##SPLIT##soupe")

        // 4. isPrecededByFoodPrefix == true ('huile de' matche huile\s+de\s*$)
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("huile de olive", spaceSplit))
            .doesNotContain("de ##SPLIT##olive")

        // 5. isPrecededByConnector == true (sans food prefix)
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("tarte de pommes", spaceSplit))
            .doesNotContain("de ##SPLIT##pommes")

        // 6. isPrecededByNumberWord == true
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("deux pommes", spaceSplit))
            .doesNotContain("##SPLIT##")

        // 7. isFollowedByDePreposition == true
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("filet de poulet", spaceSplit))
            .doesNotContain("##SPLIT##")

        // 8. Tous les garde-fous à false -> scission insérée
        assertThat(Ocr4MergerIngredientSplitter.insertSplitMarkers("sel poivre", spaceSplit))
            .contains("##SPLIT##")
    }
}
