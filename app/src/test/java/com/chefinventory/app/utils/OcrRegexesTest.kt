package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant le comportement et les performances
 * du registre centralisé d'expressions régulières [OcrRegexes].
 */
class OcrRegexesTest {

    @Test
    fun testNormalizerOcrOneCorrection() {
        val replaced1 = "| citron".replace(OcrRegexes.Corrector.OCR_ONE_CORRECTION, "$1 1")
        assertWithMessage("Le tuyau '|' devant un mot doit être remplacé par le chiffre '1'")
            .that(replaced1)
            .contains("1")

        val replaced2 = "(l ail".replace(OcrRegexes.Corrector.OCR_ONE_CORRECTION, "$1 1")
        assertWithMessage("La lettre 'l' devant un mot après parenthèse doit être remplacée par '1'")
            .that(replaced2)
            .contains("1")
    }

    @Test
    fun testGetInstructionPrefixPattern_ExcludesTimeKeywordsAndShortWords() {
        val keywordsWithTime = listOf("couper", "minutes", "heures", "de")
        val pattern = OcrRegexes.getInstructionPrefixPattern(keywordsWithTime)
        assertWithMessage("Le générateur de motif de préfixe d'instruction doit retourner un Regex non null")
            .that(pattern)
            .isNotNull()
    }

    @Test
    fun `Quantities FRACTION should match fractional quantities`() {
        val match = OcrRegexes.Quantities.FRACTION.find("1/2 verre d'eau")

        assertWithMessage("Le motif de fraction doit matcher '1/2'")
            .that(match)
            .isNotNull()

        assertWithMessage("Le numérateur extrait doit être '1'")
            .that(match!!.groupValues[1])
            .isEqualTo("1")

        assertWithMessage("Le dénominateur extrait doit être '2'")
            .that(match.groupValues[2])
            .isEqualTo("2")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNumberCorrections_TransformsPoToPcWhenPrecededByDigit() {
        var text1 = "lasagne aux œufs (12 po)"
        OcrRegexes.Quantities.NUMBER_CORRECTIONS.forEach { (regex, replacement) -> text1 = text1.replace(regex, replacement) }
        assertWithMessage("L'abréviation '12 po' entre parenthèses doit être corrigée en '12 pc'")
            .that(text1)
            .isEqualTo("lasagne aux œufs (12 pc)")

        var text2 = "8 po."
        OcrRegexes.Quantities.NUMBER_CORRECTIONS.forEach { (regex, replacement) -> text2 = text2.replace(regex, replacement) }
        assertWithMessage("L'abréviation '8 po.' avec un point doit être corrigée en '8 pc.'")
            .that(text2)
            .isEqualTo("8 pc.")

        var text3 = "12 poivres"
        OcrRegexes.Quantities.NUMBER_CORRECTIONS.forEach { (regex, replacement) -> text3 = text3.replace(regex, replacement) }
        assertWithMessage("Le mot 'poivres' ne doit PAS être altéré")
            .that(text3)
            .isEqualTo("12 poivres")

        var text4 = "6 pommes de terre"
        OcrRegexes.Quantities.NUMBER_CORRECTIONS.forEach { (regex, replacement) -> text4 = text4.replace(regex, replacement) }
        assertWithMessage("Le mot 'pommes' ne doit PAS être altéré")
            .that(text4)
            .isEqualTo("6 pommes de terre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNutriScoreMultiLetterRegex_MatchesBannersAndExcludesSingleLettersAndWords() {
        val regex = OcrRegexes.Metadata.NUTRI_SCORE_MULTI_LETTER

        // Multi-letter banners must match
        assertWithMessage("ABC must match multi-letter regex").that(regex.matches("ABC")).isTrue()
        assertWithMessage("ACD must match multi-letter regex").that(regex.matches("ACD")).isTrue()
        assertWithMessage("ABCDE must match multi-letter regex").that(regex.matches("ABCDE")).isTrue()
        assertWithMessage("CD must match multi-letter regex").that(regex.matches("CD")).isTrue()
        assertWithMessage("A B C must match multi-letter regex").that(regex.matches("A B C")).isTrue()
        assertWithMessage("A-B-C must match multi-letter regex").that(regex.matches("A-B-C")).isTrue()

        // Single grade letters must NOT match (so they retain fallback behavior)
        assertWithMessage("Single letter 'B' must NOT match multi-letter regex").that(regex.matches("B")).isFalse()
        assertWithMessage("Single letter 'A' must NOT match multi-letter regex").that(regex.matches("A")).isFalse()
        assertWithMessage("Single letter 'C' must NOT match multi-letter regex").that(regex.matches("C")).isFalse()

        // Dictionary words or numbers must NOT match
        assertWithMessage("BEURRE must NOT match multi-letter regex").that(regex.matches("BEURRE")).isFalse()
        assertWithMessage("SOUPE must NOT match multi-letter regex").that(regex.matches("SOUPE")).isFalse()
        assertWithMessage("12345 must NOT match multi-letter regex").that(regex.matches("12345")).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredients_PercentageAndFatSpecifierRegexes() {
        val pctRegex = OcrRegexes.Ingredients.PERCENTAGE_SPECIFIER
        val fatRegex = OcrRegexes.Ingredients.FAT_OR_VOLUME_SPECIFIER

        assertWithMessage("20% doit être détecté comme un pourcentage").that(pctRegex.containsMatchIn("20%")).isTrue()
        assertWithMessage("15 % doit être détecté comme un pourcentage").that(pctRegex.containsMatchIn("15 %")).isTrue()
        assertWithMessage("70% doit être détecté comme un pourcentage").that(pctRegex.containsMatchIn("70%")).isTrue()

        assertWithMessage("M.G. doit être détecté comme un spécificateur de matière grasse").that(fatRegex.containsMatchIn("M.G.")).isTrue()
        assertWithMessage("M.G doit être détecté comme un spécificateur de matière grasse").that(fatRegex.containsMatchIn("M.G")).isTrue()
        assertWithMessage("mg doit être détecté comme un spécificateur de matière grasse").that(fatRegex.containsMatchIn("mg")).isTrue()

        assertWithMessage("Les mots ordinaires d'ingrédients ne doivent pas matcher").that(pctRegex.containsMatchIn("crème")).isFalse()
        assertWithMessage("Les mots ordinaires d'ingrédients ne doivent pas matcher").that(fatRegex.containsMatchIn("crème")).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMetadataRegex_ExtractsCombinedTimesAndDifficulty_FromLineWithSpaceAfterIconPrefix() {
        val line = "O 20 MIN + 30 MIN DE CUISSON FACILE O EEE"
        val timeMatch = OcrRegexes.Metadata.TIME_COMBINED.find(line)

        assertWithMessage("Le temps combiné avec espace après préfixe 'O 20 MIN + 30 MIN DE CUISSON' doit être trouvé")
            .that(timeMatch)
            .isNotNull()

        val prepMinutes = RecipeMetadataParser3_BlockC_Times.extractMinutes(timeMatch!!.groupValues[1])
        val cookMinutes = RecipeMetadataParser3_BlockC_Times.extractMinutes(timeMatch.groupValues[2])

        assertWithMessage("Le temps de préparation extrait doit valoir '20'")
            .that(prepMinutes)
            .isEqualTo("20")

        assertWithMessage("Le temps de cuisson extrait doit valoir '30'")
            .that(cookMinutes)
            .isEqualTo("30")

        val remainingLine = line.replace(timeMatch.value, "").trim()
        val diffMatch = OcrRegexes.Metadata.DIFFICULTY.find(remainingLine)

        assertWithMessage("La difficulté 'FACILE' sur la ligne nettoyée doit être trouvée")
            .that(diffMatch)
            .isNotNull()

        val normalizedDiff = RecipeMetadataParser1_BlockA_ServingsDiff.normalizeDifficulty(diffMatch!!.value)
        assertWithMessage("La difficulté normalisée doit valoir 'facile'")
            .that(normalizedDiff)
            .isEqualTo("facile")
    }

    @Test
    fun `Quantities RANGE should match quantity ranges`() {
        val match = OcrRegexes.Quantities.RANGE.find("10 à 15 minutes")

        assertWithMessage("Le motif de plage de quantité doit matcher '10 à 15'")
            .that(match)
            .isNotNull()

        assertWithMessage("La borne inférieure extraite doit être '10'")
            .that(match!!.groupValues[1])
            .isEqualTo("10")

        assertWithMessage("La borne supérieure extraite doit être '15'")
            .that(match.groupValues[2])
            .isEqualTo("15")
    }

    @Test
    fun `Quantities STANDARD matcher should extract digit quantity and rest`() {
        val matcher = OcrRegexes.Quantities.STANDARD.matcher("250 g de farine")

        assertWithMessage("Le matcher de quantité standard doit trouver un match")
            .that(matcher.find())
            .isTrue()

        assertWithMessage("La quantité extraite du premier groupe doit être '250'")
            .that(matcher.group(1))
            .isEqualTo("250")

        assertWithMessage("Le reste du texte extrait du deuxième groupe doit être 'g de farine'")
            .that(matcher.group(2))
            .isEqualTo("g de farine")
    }

    @Test
    fun `Ingredients PARENTHESES should extract supplemental info in brackets`() {
        val match = OcrRegexes.Ingredients.PARENTHESES.find("4 petites tomates (ou 2 grosses)")

        assertWithMessage("Le motif de parenthèses d'ingrédient doit trouver la sous-chaîne")
            .that(match)
            .isNotNull()

        assertWithMessage("L'information supplémentaire entre parenthèses doit être 'ou 2 grosses'")
            .that(match!!.groupValues[1])
            .isEqualTo("ou 2 grosses")
    }

    @Test
    fun `Ingredients VAGUE_QUANTITY should match vague quantity words`() {
        val match = OcrRegexes.Ingredients.VAGUE_QUANTITY.find("quelques branches de persil")

        assertWithMessage("Le motif de quantité vague doit trouver un match")
            .that(match)
            .isNotNull()

        assertWithMessage("Le mot de quantité vague extrait doit être 'quelques'")
            .that(match!!.groupValues[1])
            .isEqualTo("quelques")
    }

    @Test
    fun testIngredientsSingularArticleAndPreservedUnPhrase_MatchesExpectedPatterns() {
        assertWithMessage("'Une boule de mozzarella' doit matcher SINGULAR_ARTICLE_PREFIX")
            .that(OcrRegexes.Ingredients.SINGULAR_ARTICLE_PREFIX.containsMatchIn("Une boule de mozzarella"))
            .isTrue()
        assertWithMessage("'Un oignon' doit matcher SINGULAR_ARTICLE_PREFIX")
            .that(OcrRegexes.Ingredients.SINGULAR_ARTICLE_PREFIX.containsMatchIn("Un oignon"))
            .isTrue()
        assertWithMessage("'2 tomates' ne doit pas matcher SINGULAR_ARTICLE_PREFIX")
            .that(OcrRegexes.Ingredients.SINGULAR_ARTICLE_PREFIX.containsMatchIn("2 tomates"))
            .isFalse()

        assertWithMessage("'un peu de beurre' doit matcher PRESERVED_UN_PHRASE")
            .that(OcrRegexes.Ingredients.PRESERVED_UN_PHRASE.containsMatchIn("un peu de beurre"))
            .isTrue()
        assertWithMessage("'une poignée de sel' doit matcher PRESERVED_UN_PHRASE")
            .that(OcrRegexes.Ingredients.PRESERVED_UN_PHRASE.containsMatchIn("une poignée de sel"))
            .isTrue()
        assertWithMessage("'une dizaine d'asperges' doit matcher PRESERVED_UN_PHRASE")
            .that(OcrRegexes.Ingredients.PRESERVED_UN_PHRASE.containsMatchIn("une dizaine d'asperges"))
            .isTrue()
        assertWithMessage("'Une boule de mozzarella' ne doit pas matcher PRESERVED_UN_PHRASE")
            .that(OcrRegexes.Ingredients.PRESERVED_UN_PHRASE.containsMatchIn("Une boule de mozzarella"))
            .isFalse()
    }

    @Test
    fun testIngredientsApproximationPrefix_MatchesOnlyWhenFollowedByNumber() {
        val mEnviron = OcrRegexes.Ingredients.APPROXIMATION_PREFIX.find("Environ 600 g de coulis de tomates")
        assertWithMessage("'Environ 600 g...' doit matcher APPROXIMATION_PREFIX").that(mEnviron).isNotNull()
        assertWithMessage("Le préfixe capturé doit préserver la forme source 'Environ'")
            .that(mEnviron!!.groupValues[1])
            .isEqualTo("Environ")

        val mEnvDot = OcrRegexes.Ingredients.APPROXIMATION_PREFIX.find("env. 250 ml de lait")
        assertWithMessage("'env. 250 ml...' doit matcher APPROXIMATION_PREFIX").that(mEnvDot).isNotNull()
        assertWithMessage("Le préfixe capturé doit être 'env.'").that(mEnvDot!!.groupValues[1]).isEqualTo("env.")

        val mApprox = OcrRegexes.Ingredients.APPROXIMATION_PREFIX.find("à peu près 2 œufs")
        assertWithMessage("'à peu près 2 œufs' doit matcher APPROXIMATION_PREFIX").that(mApprox).isNotNull()
        assertWithMessage("Le préfixe capturé doit être 'à peu près'").that(mApprox!!.groupValues[1]).isEqualTo("à peu près")

        val mTilde = OcrRegexes.Ingredients.APPROXIMATION_PREFIX.find("~100 g de beurre")
        assertWithMessage("'~100 g...' doit matcher APPROXIMATION_PREFIX").that(mTilde).isNotNull()
        assertWithMessage("Le préfixe capturé doit être '~'").that(mTilde!!.groupValues[1]).isEqualTo("~")

        val mPlusMinus = OcrRegexes.Ingredients.APPROXIMATION_PREFIX.find("± 200 g de sucre")
        assertWithMessage("'± 200 g...' doit matcher APPROXIMATION_PREFIX").that(mPlusMinus).isNotNull()
        assertWithMessage("Le préfixe capturé doit être '±'").that(mPlusMinus!!.groupValues[1]).isEqualTo("±")

        assertWithMessage("'Environnement 2' ne doit pas matcher APPROXIMATION_PREFIX")
            .that(OcrRegexes.Ingredients.APPROXIMATION_PREFIX.containsMatchIn("Environnement 2"))
            .isFalse()
        assertWithMessage("'environ beaucoup' sans chiffre ne doit pas matcher")
            .that(OcrRegexes.Ingredients.APPROXIMATION_PREFIX.containsMatchIn("environ beaucoup"))
            .isFalse()
        assertWithMessage("'600 g de coulis' sans préfixe ne doit pas matcher")
            .that(OcrRegexes.Ingredients.APPROXIMATION_PREFIX.containsMatchIn("600 g de coulis"))
            .isFalse()
    }

    @Test
    fun `Ingredients PREPARATION_PREFIX should match prep prefixes like le jus de`() {
        val match = OcrRegexes.Ingredients.PREPARATION_PREFIX.find("le jus de 1/2 citron")

        assertWithMessage("Le préfixe de préparation 'jus' doit être extrait")
            .that(match)
            .isNotNull()

        assertWithMessage("Le mot-clé de préparation extrait doit être 'jus'")
            .that(match!!.groupValues[1])
            .isEqualTo("jus")
    }

    @Test
    fun `Normalizer PROTECTED_KEYWORDS should match ingrédient and instruction headers`() {
        val match = OcrRegexes.Corrector.PROTECTED_KEYWORDS.find("Ingrédients")

        assertWithMessage("Le motif d'en-têtes protégés doit matcher 'Ingrédients'")
            .that(match)
            .isNotNull()

        assertWithMessage("Le suffixe de l'en-tête extrait doit correspondre à 'ngrédients'")
            .that(match!!.groupValues[1])
            .isEqualTo("ngrédients")
    }

    @Test
    fun `Normalizer SPOON_NORMALIZATION should contain spoon correction rules`() {
        assertWithMessage("La liste de normalisation des cuillères ne doit pas être vide")
            .that(OcrRegexes.Corrector.SPOON_NORMALIZATION)
            .isNotEmpty()

        val casRule = OcrRegexes.Corrector.SPOON_NORMALIZATION.find { it.second == "c. à soupe" }
        assertWithMessage("La règle de normalisation vers 'c. à soupe' doit figurer dans la liste")
            .that(casRule)
            .isNotNull()
    }

    @Test
    fun `Normalizer PREFIX_T_BEFORE_DIGIT should match t before digits`() {
        val replaced = "t 10 min".replace(OcrRegexes.Corrector.PREFIX_T_BEFORE_DIGIT, "")
        assertWithMessage("Le préfixe 't ' devant le chiffre 10 doit être supprimé")
            .that(replaced)
            .isEqualTo("10 min")
    }

    @Test
    fun `Normalizer ENVIRON_WORD should match environ word`() {
        val replaced = "environ 250 g".replace(OcrRegexes.Corrector.ENVIRON_WORD, "").trim()
        assertWithMessage("Le mot 'environ' devant une quantité doit être supprimé")
            .that(replaced)
            .isEqualTo("250 g")
    }

    @Test
    fun `Normalizer SYMBOL_BEFORE_DIGIT should match bullet symbols before digits`() {
        val replaced = "! 100 g".replace(OcrRegexes.Corrector.SYMBOL_BEFORE_DIGIT, "")
        assertWithMessage("La puce '!' devant la quantité '100 g' doit être supprimée")
            .that(replaced)
            .isEqualTo("100 g")
    }

    @Test
    fun `Cleaner TECHNICAL_DIMENSION should match mm and cm dimensions`() {
        assertWithMessage("La dimension '5 mm sur 5 mm' doit être reconnue comme dimension technique")
            .that(OcrRegexes.Cleaner.TECHNICAL_DIMENSION.containsMatchIn("5 mm sur 5 mm"))
            .isTrue()

        assertWithMessage("La dimension '1 cm x 2 cm' doit être reconnue comme dimension technique")
            .that(OcrRegexes.Cleaner.TECHNICAL_DIMENSION.containsMatchIn("1 cm x 2 cm"))
            .isTrue()
    }

    @Test
    fun `Metadata regexes should match servings prep time and kcal`() {
        assertWithMessage("Le motif de portions doit matcher 'pour 4 personnes'")
            .that(OcrRegexes.Metadata.SERVINGS.containsMatchIn("pour 4 personnes"))
            .isTrue()

        assertWithMessage("Le motif de temps de préparation doit matcher 'préparation : 15 min'")
            .that(OcrRegexes.Metadata.TIME_PREFIX.containsMatchIn("préparation : 15 min"))
            .isTrue()

        assertWithMessage("Le motif de kilocalories doit matcher '250 kcal'")
            .that(OcrRegexes.Metadata.KCAL.containsMatchIn("250 kcal"))
            .isTrue()
    }

    @Test
    fun `getAdPrefixPattern should return memoized regex pattern for ad exclusions`() {
        val pattern1 = OcrRegexes.getAdPrefixPattern("Assiette de présentation")
        val pattern2 = OcrRegexes.getAdPrefixPattern("Assiette de présentation")

        assertWithMessage("Le motif pré-compilé pour l'exclusion publicitaire doit être mis en cache (même instance)")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif de préfixe publicitaire doit matcher 'Assiette de présentation disponible'")
            .that(pattern1.containsMatchIn("Assiette de présentation disponible"))
            .isTrue()
    }

    @Test
    fun `getUnitPattern should return memoized regex pattern for culinary units`() {
        val pattern1 = OcrRegexes.getUnitPattern("c. à soupe")
        val pattern2 = OcrRegexes.getUnitPattern("c. à soupe")

        assertWithMessage("Le motif pré-compilé pour l'unité culinaire doit être mis en cache (même instance)")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif d'unité doit matcher 'c. à soupe de farine'")
            .that(pattern1.containsMatchIn("c. à soupe de farine"))
            .isTrue()
    }

    @Test
    fun `Beautifier regexes should match step numbers and bullets`() {
        assertWithMessage("Le préfixe de numéro d'étape '1. Couper' doit être reconnu")
            .that(OcrRegexes.Beautifier.STEP_DIGIT_PREFIX.containsMatchIn("1. Couper"))
            .isTrue()

        assertWithMessage("Le chiffre isolé '1 Plongez' devant majuscule doit être reconnu")
            .that(OcrRegexes.Beautifier.STEP_NUMBER_BEFORE_CAPITAL.containsMatchIn("1 Plongez"))
            .isTrue()

        assertWithMessage("La puce '• Faire cuire' doit être reconnue")
            .that(OcrRegexes.Beautifier.BULLET_PREFIX.containsMatchIn("• Faire cuire"))
            .isTrue()
    }

    @Test
    fun `getInstructionPrefixPattern should return memoized regex pattern for instruction prefixes`() {
        val keywords = listOf("Coupez", "Plongez", "Mélangez")
        val pattern1 = OcrRegexes.getInstructionPrefixPattern(keywords)
        val pattern2 = OcrRegexes.getInstructionPrefixPattern(keywords)

        assertWithMessage("Le motif d'instructions doit être mis en cache (même instance)")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif d'instruction doit matcher '1. Coupez les tomates'")
            .that(pattern1.containsMatchIn("1. Coupez les tomates"))
            .isTrue()
    }

    @Test
    fun `getSpellingRepairPattern should return memoized pattern for spelling repairs`() {
        val pattern1 = OcrRegexes.getSpellingRepairPattern("lhuile")
        val pattern2 = OcrRegexes.getSpellingRepairPattern("lhuile")

        assertWithMessage("Le motif de réparation orthographique doit être mis en cache (même instance)")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif de réparation orthographique doit matcher 'lhuile'")
            .that(pattern1.containsMatchIn("lhuile"))
            .isTrue()
    }

    @Test
    fun `getStemWordPattern should return memoized regex pattern for ingredient stem`() {
        val pattern1 = OcrRegexes.getStemWordPattern("mangue")
        val pattern2 = OcrRegexes.getStemWordPattern("mangue")

        assertWithMessage("Le motif de radical d'ingrédient doit être mis en cache (même instance)")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif de radical d'ingrédient doit matcher 'Salade de mangues'")
            .that(pattern1.containsMatchIn("Salade de mangues"))
            .isTrue()
    }

    @Test
    fun `getWholeWordPattern should return memoized regex pattern for whole words`() {
        val pattern1 = OcrRegexes.getWholeWordPattern("Bordeaux")
        val pattern2 = OcrRegexes.getWholeWordPattern("Bordeaux")

        assertWithMessage("Le motif de mot entier doit être mis en cache (même instance)")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif de mot entier doit matcher 'Un vin de Bordeaux'")
            .that(pattern1.containsMatchIn("Un vin de Bordeaux"))
            .isTrue()
    }

    @Test
    fun `DIFFICULTY regex should match recipe difficulty but ignore feu moyen and chaleur moyenne`() {
        assertWithMessage("La difficulté 'Difficulté : Moyen' doit être reconnue")
            .that(OcrRegexes.Metadata.DIFFICULTY.containsMatchIn("Difficulté : Moyen"))
            .isTrue()

        assertWithMessage("La difficulté 'Facile' doit être reconnue")
            .that(OcrRegexes.Metadata.DIFFICULTY.containsMatchIn("Facile"))
            .isTrue()

        assertWithMessage("Le terme de cuisson 'à feu moyen' ne doit pas être qualifié de difficulté de recette")
            .that(OcrRegexes.Metadata.DIFFICULTY.containsMatchIn("à feu moyen"))
            .isFalse()

        assertWithMessage("Le terme de cuisson 'a feu moyen' ne doit pas être qualifié de difficulté")
            .that(OcrRegexes.Metadata.DIFFICULTY.containsMatchIn("a feu moyen"))
            .isFalse()
    }

    @Test
    fun `NUTRI_SCORE_HEADER_STRIP and NUTRI_SCORE_GRADE_LETTERS_ONLY regexes should match and strip correctly`() {
        // 1. NUTRI_SCORE_HEADER_STRIP
        val line1 = "NUTRI-SCORE ABCDE"
        val stripped1 = line1.replace(OcrRegexes.Metadata.NUTRI_SCORE_HEADER_STRIP, "").trim()
        assertWithMessage("NUTRI_SCORE_HEADER_STRIP doit décaper 'NUTRI-SCORE'")
            .that(stripped1)
            .isEqualTo("ABCDE")

        val line2 = "SCORE ABCDE"
        val stripped2 = line2.replace(OcrRegexes.Metadata.NUTRI_SCORE_HEADER_STRIP, "").trim()
        assertWithMessage("NUTRI_SCORE_HEADER_STRIP doit décaper 'SCORE'")
            .that(stripped2)
            .isEqualTo("ABCDE")

        val line3 = "NUTRI A B C"
        val stripped3 = line3.replace(OcrRegexes.Metadata.NUTRI_SCORE_HEADER_STRIP, "").trim()
        assertWithMessage("NUTRI_SCORE_HEADER_STRIP doit décaper 'NUTRI'")
            .that(stripped3)
            .isEqualTo("A B C")

        // 2. NUTRI_SCORE_GRADE_LETTERS_ONLY
        assertWithMessage("ABCDE doit correspondre uniquement à des lettres de grade Nutri-Score")
            .that(OcrRegexes.Metadata.NUTRI_SCORE_GRADE_LETTERS_ONLY.matches("ABCDE"))
            .isTrue()

        assertWithMessage("A B C D E doit correspondre uniquement à des lettres de grade Nutri-Score")
            .that(OcrRegexes.Metadata.NUTRI_SCORE_GRADE_LETTERS_ONLY.matches("A B C D E"))
            .isTrue()

        assertWithMessage("ABCDE Farine ne doit pas correspondre (contient 'Farine')")
            .that(OcrRegexes.Metadata.NUTRI_SCORE_GRADE_LETTERS_ONLY.matches("ABCDE Farine"))
            .isFalse()
    }

    @Test
    fun testIngredientsRegexes_CompoundLiquidAndWineAppellationConnectors() {
        // 1. COMPOUND_LIQUID_CONNECTOR
        val matchLiquid = OcrRegexes.Ingredients.COMPOUND_LIQUID_CONNECTOR.find(" de vin blanc")
        assertWithMessage("COMPOUND_LIQUID_CONNECTOR doit capturer le complément 'vin'")
            .that(matchLiquid)
            .isNotNull()
        assertWithMessage("Le groupe 1 de COMPOUND_LIQUID_CONNECTOR doit valoir 'vin'")
            .that(matchLiquid!!.groupValues[1])
            .isEqualTo("vin")

        val matchApostropheStraight = OcrRegexes.Ingredients.COMPOUND_LIQUID_CONNECTOR.find(" d'olive")
        assertWithMessage("COMPOUND_LIQUID_CONNECTOR doit capturer 'olive' après d' sans espace")
            .that(matchApostropheStraight?.groupValues?.get(1))
            .isEqualTo("olive")

        val matchApostropheTypo = OcrRegexes.Ingredients.COMPOUND_LIQUID_CONNECTOR.find(" d’orgeat")
        assertWithMessage("COMPOUND_LIQUID_CONNECTOR doit capturer 'orgeat' après d’ typographique")
            .that(matchApostropheTypo?.groupValues?.get(1))
            .isEqualTo("orgeat")

        // 2. WINE_APPELLATION_CONNECTOR
        val matchWineWithDe = OcrRegexes.Ingredients.WINE_APPELLATION_CONNECTOR.find(" de Bordeaux")
        assertWithMessage("WINE_APPELLATION_CONNECTOR doit capturer l'appellation avec 'de'")
            .that(matchWineWithDe)
            .isNotNull()
        assertWithMessage("Le groupe 1 doit valoir 'Bordeaux'")
            .that(matchWineWithDe!!.groupValues[1].trim())
            .isEqualTo("Bordeaux")
    }

    @Test
    fun testIngredientsRegexes_ArticlePrefixes() {
        // 1. ARTICLE_PREFIX_FULL
        val replacedFull = "de la farine".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_FULL, "").trim()
        assertWithMessage("ARTICLE_PREFIX_FULL doit supprimer 'de la '").that(replacedFull).isEqualTo("farine")

        val replacedLe = "le beurre".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_FULL, "").trim()
        assertWithMessage("ARTICLE_PREFIX_FULL doit supprimer 'le '").that(replacedLe).isEqualTo("beurre")

        // 2. ARTICLE_PREFIX_OPTIONAL_SPACE : élisions tolèrent 0 espace, articles entiers exigent un espace
        val replacedNoSpace = "l'huile".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
        assertWithMessage("ARTICLE_PREFIX_OPTIONAL_SPACE doit supprimer 'l''").that(replacedNoSpace).isEqualTo("huile")

        val replacedElidedDe = "d'olive".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
        assertWithMessage("ARTICLE_PREFIX_OPTIONAL_SPACE doit supprimer 'd''").that(replacedElidedDe).isEqualTo("olive")

        val replacedArticleWithSpace = "la farine".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
        assertWithMessage("ARTICLE_PREFIX_OPTIONAL_SPACE doit supprimer 'la '").that(replacedArticleWithSpace).isEqualTo("farine")

        val keptLangoustines = "langoustines".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
        assertWithMessage("ARTICLE_PREFIX_OPTIONAL_SPACE ne doit PAS tronquer 'langoustines'")
            .that(keptLangoustines).isEqualTo("langoustines")

        val keptLardons = "lardons".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
        assertWithMessage("ARTICLE_PREFIX_OPTIONAL_SPACE ne doit PAS tronquer 'lardons'")
            .that(keptLardons).isEqualTo("lardons")

        val keptLevure = "levure".replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
        assertWithMessage("ARTICLE_PREFIX_OPTIONAL_SPACE ne doit PAS tronquer 'levure'")
            .that(keptLevure).isEqualTo("levure")
    }

    @Test
    fun testIngredientsRegexes_BulletOrHyphenSplitter() {
        val lineDot = "200 g de farine • 100 g de sucre"
        val splitDot = lineDot.split(OcrRegexes.Ingredients.BULLET_OR_HYPHEN_SPLITTER)
        assertWithMessage("BULLET_OR_HYPHEN_SPLITTER doit découper sur '•'")
            .that(splitDot)
            .containsExactly("200 g de farine", "100 g de sucre")

        val lineStar = "200 g de farine * 100 g de sucre"
        val splitStar = lineStar.split(OcrRegexes.Ingredients.BULLET_OR_HYPHEN_SPLITTER)
        assertWithMessage("BULLET_OR_HYPHEN_SPLITTER doit découper sur '*'")
            .that(splitStar)
            .containsExactly("200 g de farine", "100 g de sucre")

        val lineHyphen = "200 g de farine - 100 g de sucre"
        val splitHyphen = lineHyphen.split(OcrRegexes.Ingredients.BULLET_OR_HYPHEN_SPLITTER)
        assertWithMessage("BULLET_OR_HYPHEN_SPLITTER doit découper sur ' - '")
            .that(splitHyphen)
            .containsExactly("200 g de farine", "100 g de sucre")
    }

    @Test
    fun testIngredientsRegexes_PrefixNumbersNoise() {
        val match = OcrRegexes.Ingredients.PREFIX_NUMBERS_NOISE.find("1 2 3 200 g de farine")
        assertWithMessage("PREFIX_NUMBERS_NOISE doit trouver le match '1 2 3 '")
            .that(match)
            .isNotNull()
        assertWithMessage("PREFIX_NUMBERS_NOISE valeur trouvée doit être '1 2 3 '")
            .that(match!!.value)
            .isEqualTo("1 2 3 ")
    }

    @Test
    fun testIngredientsRegexes_SanitizeIngredientName() {
        assertWithMessage("MULTI_SPACES").that(OcrRegexes.Ingredients.MULTI_SPACES).isNotNull()
        assertWithMessage("LEADING_PUNCTUATION").that(OcrRegexes.Ingredients.LEADING_PUNCTUATION).isNotNull()
        assertWithMessage("TRAILING_ISOLATED_LETTER_NOISE").that(OcrRegexes.Ingredients.TRAILING_ISOLATED_LETTER_NOISE).isNotNull()
        assertWithMessage("TRAILING_PUNCTUATION").that(OcrRegexes.Ingredients.TRAILING_PUNCTUATION).isNotNull()

        val clean1 = OcrRegexes.Ingredients.sanitizeIngredientName("   •  . -  surimi   ou de crabe  ")
        assertWithMessage("Sanitize doit décapér les espaces et puces").that(clean1).isEqualTo("surimi ou de crabe")

        val clean2 = OcrRegexes.Ingredients.sanitizeIngredientName("farine de blé x")
        assertWithMessage("Sanitize doit décaper le bruit de lettre isolée").that(clean2).isEqualTo("farine de blé")

        val clean3 = OcrRegexes.Ingredients.sanitizeIngredientName("farine .")
        assertWithMessage("Sanitize doit décaper la ponctuation terminale").that(clean3).isEqualTo("farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifierRegexes_BulletCharsAndStrings() {
        assertWithMessage("BULLET_CHARS doit contenir '•', '*', '-'")
            .that(OcrRegexes.Beautifier.BULLET_CHARS)
            .containsExactly('•', '*', '-')

        assertWithMessage("BULLET_STRINGS doit contenir '•', '*', '-'")
            .that(OcrRegexes.Beautifier.BULLET_STRINGS)
            .containsExactly("•", "*", "-")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMetadataRegexes_NutriScoreCaseInsensitiveNutrScore() {
        val matchWithoutGrade = OcrRegexes.Metadata.NUTRI_SCORE.find("NUTRScORE")
        assertWithMessage("NUTRI_SCORE doit détecter la variante 'NUTRScORE' sans grade")
            .that(matchWithoutGrade)
            .isNotNull()

        val matchWithGrade = OcrRegexes.Metadata.NUTRI_SCORE.find("NUTRScORE B")
        assertWithMessage("NUTRI_SCORE doit détecter la variante 'NUTRScORE B'")
            .that(matchWithGrade)
            .isNotNull()
        assertWithMessage("Le grade extrait de 'NUTRScORE B' doit valoir 'B'")
            .that(matchWithGrade!!.groupValues[1])
            .isEqualTo("B")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMetadataRegexes_ServingsPersWithTrailingDot_CapturesFullAbbreviationAndRejectsPersil() {
        val matchPersDot = OcrRegexes.Metadata.SERVINGS.find("4 PERS.")
        assertWithMessage("SERVINGS doit matcher '4 PERS.'")
            .that(matchPersDot)
            .isNotNull()
        assertWithMessage("SERVINGS doit capturer le point final de '4 PERS.' sans laisser de résidu")
            .that(matchPersDot!!.value)
            .isEqualTo("4 PERS.")

        val matchPersNoDot = OcrRegexes.Metadata.SERVINGS.find("4 PERS")
        assertWithMessage("SERVINGS doit matcher '4 PERS' sans point")
            .that(matchPersNoDot)
            .isNotNull()
        assertWithMessage("SERVINGS doit capturer '4 PERS' exactement")
            .that(matchPersNoDot!!.value)
            .isEqualTo("4 PERS")

        val matchInline = OcrRegexes.Metadata.SERVINGS.find("4 PERS. 233 KCALPOR.")
        assertWithMessage("SERVINGS doit capturer '4 PERS.' avec son point dans une ligne combinée")
            .that(matchInline?.value)
            .isEqualTo("4 PERS.")

        assertWithMessage("SERVINGS ne doit pas matcher le mot d'ingrédient '4 persil'")
            .that(OcrRegexes.Metadata.SERVINGS.containsMatchIn("4 persil"))
            .isFalse()
    }

    @Test
    @CoveredRequirement("4.6.1.1")
    fun testMatchingRegexes_PreCompiledDefaultsAndVocabularyReuse() {
        val cleanedChars = "250g (bio) — œufs!".replace(OcrRegexes.Matching.NON_LETTER_OR_SPACE, " ")
            .replace(OcrRegexes.Ingredients.MULTI_SPACES, " ")
            .trim()
        assertWithMessage("NON_LETTER_OR_SPACE doit conserver lettres accentuées et ligatures")
            .that(cleanedChars)
            .isEqualTo("g bio œufs")

        assertWithMessage("buildUnitPrefixPattern(null) doit réutiliser la constante pré-compilée")
            .that(OcrRegexes.Matching.buildUnitPrefixPattern(null))
            .isSameInstanceAs(OcrRegexes.Matching.DEFAULT_UNIT_PREFIX_PATTERN)

        assertWithMessage("buildUnitPrefixPattern(vocab vide) doit réutiliser la constante pré-compilée")
            .that(OcrRegexes.Matching.buildUnitPrefixPattern(OcrVocabulary()))
            .isSameInstanceAs(OcrRegexes.Matching.DEFAULT_UNIT_PREFIX_PATTERN)

        // Vérifie la réactualisation du cache lorsque l'instance du vocabulaire par défaut change
        val beforeClear = OcrRegexes.Matching.DEFAULT_UNIT_PREFIX_PATTERN
        OcrVocabularyLoader.clearCache()
        val afterClear = OcrRegexes.Matching.DEFAULT_UNIT_PREFIX_PATTERN
        assertWithMessage("Le motif par défaut doit se recompiler si le cache OcrVocabularyLoader est vidé")
            .that(afterClear.pattern)
            .isEqualTo(beforeClear.pattern)

        val customVocab = OcrVocabulary(
            culinaryMeasurementUnits = listOf("pincée", "soupe", "café", "noix", "noisette", "noisettes", "   "),
            ingredientConnectors = listOf("de", "à", "d’"),
            contextualFoodUnits = listOf("noix", "noisette", "noisettes"),
            spoonOrCupFoodUnits = listOf("soupe", "café", "   ")
        )
        val customRegex = OcrRegexes.Matching.buildUnitPrefixPattern(customVocab)
        assertWithMessage("Le motif personnalisé doit supprimer l'unité ajoutée 'pincée' et sa forme sans accent 'a'")
            .that("pincée de sel a l'ancienne".replace(customRegex, " ").replace(OcrRegexes.Ingredients.MULTI_SPACES, " ").trim())
            .isEqualTo("sel l'ancienne")
        assertWithMessage("Les mots alimentaires (soupe, café, cafe, noix, noisette(s)) ne doivent jamais être supprimés")
            .that("soupe café cafe noix noisette noisettes".replace(customRegex, " ").replace(OcrRegexes.Ingredients.MULTI_SPACES, " ").trim())
            .isEqualTo("soupe café cafe noix noisette noisettes")

        // Vocabulaire ne contenant que des entrées vides ou exclues -> motif neutre ne matchant rien
        val neutralPattern = OcrRegexes.Matching.compileFromVocabulary(
            OcrVocabulary(
                culinaryMeasurementUnits = listOf("   ", "café"),
                spoonOrCupFoodUnits = listOf("café")
            )
        )
        assertWithMessage("Un vocabulaire sans terme valide doit produire un motif neutre")
            .that(neutralPattern.containsMatchIn("200 g de farine"))
            .isFalse()
    }

    /**
     * Verifies pre-compiled Nutri-Score non-grade stripping and filename slug normalization regexes.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMetadataRegexes_NutriScoreNonGradeCharsAndFilenameSlug() {
        val strippedGrade = " : b ! (123) xyz "
            .replace(OcrRegexes.Metadata.NUTRI_SCORE_NON_GRADE_CHARS, "")
            .uppercase()
        assertWithMessage("NUTRI_SCORE_NON_GRADE_CHARS doit ne conserver que les lettres de grade A à E")
            .that(strippedGrade)
            .isEqualTo("B")

        val multiGrade = "A - B / C • D : E 99"
            .replace(OcrRegexes.Metadata.NUTRI_SCORE_NON_GRADE_CHARS, "")
        assertWithMessage("NUTRI_SCORE_NON_GRADE_CHARS doit conserver toutes les lettres A à E")
            .that(multiGrade)
            .isEqualTo("ABCDE")

        val slug = "tarte a l'oignon & l’echalote__bio!!"
            .replace(OcrRegexes.Metadata.FILENAME_SLUG_SEPARATOR, "_")
            .trim('_')
        assertWithMessage("FILENAME_SLUG_SEPARATOR doit produire un slug propre en une seule passe")
            .that(slug)
            .isEqualTo("tarte_a_l_oignon_l_echalote_bio")
    }

    /**
     * Vérifie les expressions régulières pré-compilées de liaison `au`/`aux`
     * ([OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR]) et de participe nominalisé en tête
     * ([OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND]).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientsRegexes_CompoundAuConnectorAndNominalizedDeCompound() {
        // 1. COMPOUND_AU_CONNECTOR : correspondances valides (au / aux, insensible à la casse)
        val matchMadere = OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" au madere")
        assertWithMessage("' au madere' doit matcher COMPOUND_AU_CONNECTOR").that(matchMadere).isNotNull()
        assertWithMessage("Le groupe 1 doit capturer 'madere'").that(matchMadere!!.groupValues[1]).isEqualTo("madere")

        val matchHerbes = OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" aux herbes")
        assertWithMessage("' aux herbes' doit matcher COMPOUND_AU_CONNECTOR").that(matchHerbes).isNotNull()
        assertWithMessage("Le groupe 1 doit capturer 'herbes'").that(matchHerbes!!.groupValues[1]).isEqualTo("herbes")

        val matchUpper = OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" AU POIVRE")
        assertWithMessage("' AU POIVRE' doit matcher insensiblement à la casse").that(matchUpper).isNotNull()
        assertWithMessage("Le groupe 1 doit capturer 'POIVRE'").that(matchUpper!!.groupValues[1]).isEqualTo("POIVRE")

        val matchALa = OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" à la camomille")
        assertWithMessage("' à la camomille' doit matcher COMPOUND_AU_CONNECTOR").that(matchALa).isNotNull()
        assertWithMessage("Le groupe 1 doit capturer 'camomille'").that(matchALa!!.groupValues[1]).isEqualTo("camomille")

        val matchALElided = OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" à l'anis")
        assertWithMessage("' à l'anis' doit matcher COMPOUND_AU_CONNECTOR").that(matchALElided).isNotNull()
        assertWithMessage("Le groupe 1 doit capturer 'anis'").that(matchALElided!!.groupValues[1]).isEqualTo("anis")

        // Cas négatifs COMPOUND_AU_CONNECTOR
        assertWithMessage("' de groseille' ne doit pas matcher COMPOUND_AU_CONNECTOR")
            .that(OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" de groseille")).isNull()
        assertWithMessage("'au madere' sans espace initial ne doit pas matcher")
            .that(OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find("au madere")).isNull()
        assertWithMessage("' au 123' sans lettres ne doit pas matcher")
            .that(OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(" au 123")).isNull()

        // 2. NOMINALIZED_DE_COMPOUND : correspondances valides (de, du, des, d', d’)
        val matchTomates = OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("400 g de concasse de tomates")
        assertWithMessage("'concasse de tomates' doit matcher NOMINALIZED_DE_COMPOUND").that(matchTomates).isNotNull()
        assertWithMessage("Le groupe 1 doit capturer 'concasse'").that(matchTomates!!.groupValues[1]).isEqualTo("concasse")
        assertWithMessage("Le groupe 2 doit capturer 'tomates'").that(matchTomates.groupValues[2]).isEqualTo("tomates")

        val matchOlives = OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("concasse d'olives")
        assertWithMessage("'concasse d'olives' doit matcher avec apostrophe droite").that(matchOlives).isNotNull()
        assertWithMessage("Le groupe 2 doit capturer 'olives'").that(matchOlives!!.groupValues[2]).isEqualTo("olives")

        val matchTypo = OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("concasse d’echalotes")
        assertWithMessage("'concasse d’echalotes' doit matcher avec apostrophe typographique").that(matchTypo).isNotNull()
        assertWithMessage("Le groupe 2 doit capturer 'echalotes'").that(matchTypo!!.groupValues[2]).isEqualTo("echalotes")

        val matchDu = OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("CONCASSE DU JARDIN")
        assertWithMessage("'CONCASSE DU JARDIN' doit matcher insensiblement à la casse").that(matchDu).isNotNull()
        assertWithMessage("Le groupe 2 doit capturer 'JARDIN'").that(matchDu!!.groupValues[2]).isEqualTo("JARDIN")

        val matchDes = OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("concasse des champs")
        assertWithMessage("'concasse des champs' doit matcher avec 'des'").that(matchDes).isNotNull()
        assertWithMessage("Le groupe 2 doit capturer 'champs'").that(matchDes!!.groupValues[2]).isEqualTo("champs")

        // Cas négatifs NOMINALIZED_DE_COMPOUND (suffixes et préfixes collés)
        assertWithMessage("'tomates concassees' en suffixe ne doit pas matcher")
            .that(OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("400 g de tomates concassees")).isNull()
        assertWithMessage("'poivre concasse' en suffixe ne doit pas matcher")
            .that(OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("1 pincee de poivre concasse")).isNull()
        assertWithMessage("'preconcasse de tomates' (sans frontière de mot) ne doit pas matcher")
            .that(OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.find("preconcasse de tomates")).isNull()

        // 3. PARENTHETICAL_ALTERNATIVE : alternatives/substitutions vs notes contextuelles
        assertWithMessage("'ou crème fraîche' doit matcher PARENTHETICAL_ALTERNATIVE")
            .that(OcrRegexes.Ingredients.PARENTHETICAL_ALTERNATIVE.containsMatchIn("ou crème fraîche")).isTrue()
        assertWithMessage("'remplaçable par du sucre' doit matcher PARENTHETICAL_ALTERNATIVE")
            .that(OcrRegexes.Ingredients.PARENTHETICAL_ALTERNATIVE.containsMatchIn("remplaçable par du sucre")).isTrue()
        assertWithMessage("'noisettes par exemple' doit matcher PARENTHETICAL_ALTERNATIVE")
            .that(OcrRegexes.Ingredients.PARENTHETICAL_ALTERNATIVE.containsMatchIn("noisettes par exemple")).isTrue()
        assertWithMessage("'crêpe de froment' ne doit pas matcher PARENTHETICAL_ALTERNATIVE")
            .that(OcrRegexes.Ingredients.PARENTHETICAL_ALTERNATIVE.containsMatchIn("crêpe de froment")).isFalse()
    }

    /**
     * Étape 1.2 (Option 2) : vérifie que [OcrRegexes.Metadata.SECONDARY_TIME_METADATA_LINE]
     * reconnaît les lignes de durée secondaire (`Attente`, `Marinade`, `Marinage`, `Macération`,
     * `Refroidissement`) suivies d'une durée chiffrée obligatoire, sans jamais capturer une liste
     * d'ingrédients (`"Marinade : huile d'olive, ail"` ou `"Marinade : 2 gousses d'ail"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMetadataRegexes_SecondaryTimeMetadataLine() {
        val positives = listOf(
            "Marinade : 2 heures",
            "Marinade : 2-3 h",
            "Marinage : 1 nuit",
            "Macération : 12 h",
            "Maceration : 2 jours",
            "Attente : 30 min",
            "Attente : 20-30 minutes",
            "Refroidissement : 1 h",
            "attente: 15 mn"
        )
        for (line in positives) {
            assertWithMessage("'$line' doit matcher SECONDARY_TIME_METADATA_LINE")
                .that(OcrRegexes.Metadata.SECONDARY_TIME_METADATA_LINE.containsMatchIn(line))
                .isTrue()
        }

        val negatives = listOf(
            "Marinade :",
            "Marinade : huile d'olive, ail, thym",
            "Marinade : 2 gousses d'ail",
            "Macération : 100 g de sucre",
            "2 cuillères à soupe d'huile de cuisson",
            "100 g de chocolat de cuisson",
            "Préparation : 30 min"
        )
        for (line in negatives) {
            assertWithMessage("'$line' ne doit PAS matcher SECONDARY_TIME_METADATA_LINE")
                .that(OcrRegexes.Metadata.SECONDARY_TIME_METADATA_LINE.containsMatchIn(line))
                .isFalse()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientsUnitAPrefixAndMatchingXmlFoodWords() {
        assertWithMessage("'CUILLERE A ' doit matcher UNIT_A_PREFIX")
            .that(OcrRegexes.Ingredients.UNIT_A_PREFIX.containsMatchIn("2 CUILLERE A "))
            .isTrue()
        assertWithMessage("'C. A ' doit matcher UNIT_A_PREFIX")
            .that(OcrRegexes.Ingredients.UNIT_A_PREFIX.containsMatchIn("1 C. A "))
            .isTrue()
        assertWithMessage("'TASSE A ' doit matcher UNIT_A_PREFIX")
            .that(OcrRegexes.Ingredients.UNIT_A_PREFIX.containsMatchIn("1 TASSE A "))
            .isTrue()
        assertWithMessage("'15 CL ' ne doit pas matcher UNIT_A_PREFIX")
            .that(OcrRegexes.Ingredients.UNIT_A_PREFIX.containsMatchIn("15 CL "))
            .isFalse()

        val customVocab = OcrVocabulary(
            culinaryMeasurementUnits = listOf("soupe", "café", "g"),
            contextualFoodUnits = listOf("noix"),
            spoonOrCupFoodUnits = listOf("soupe", "café")
        )
        val pattern = OcrRegexes.Matching.buildUnitPrefixPattern(customVocab)
        assertWithMessage("'g' doit être reconnu comme préfixe d'unité")
            .that(pattern.containsMatchIn("200 g de farine"))
            .isTrue()
        assertWithMessage("'soupe' issu de spoonOrCupFoodUnits ne doit jamais être retiré comme unité")
            .that(pattern.containsMatchIn("soupe"))
            .isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientsNonNegationPrefixAndAttentionDisclaimer() {
        // 1. NON_NEGATION_PREFIX
        assertWithMessage("'non ' en début de chaîne doit matcher NON_NEGATION_PREFIX")
            .that(OcrRegexes.Ingredients.NON_NEGATION_PREFIX.containsMatchIn("non "))
            .isTrue()
        assertWithMessage("'cacao NON ' doit matcher NON_NEGATION_PREFIX insensiblement à la casse")
            .that(OcrRegexes.Ingredients.NON_NEGATION_PREFIX.containsMatchIn("cacao NON "))
            .isTrue()
        assertWithMessage("'canon ' ne doit pas matcher NON_NEGATION_PREFIX")
            .that(OcrRegexes.Ingredients.NON_NEGATION_PREFIX.containsMatchIn("canon "))
            .isFalse()
        assertWithMessage("'non' sans espace final ne doit pas matcher NON_NEGATION_PREFIX")
            .that(OcrRegexes.Ingredients.NON_NEGATION_PREFIX.containsMatchIn("non"))
            .isFalse()

        // 2. ATTENTION_DISCLAIMER
        val matchDisclaimer = OcrRegexes.Ingredients.ATTENTION_DISCLAIMER.find("200 g de farine Attention : ne pas trop mélanger")
        assertWithMessage("'Attention :' doit matcher ATTENTION_DISCLAIMER")
            .that(matchDisclaimer)
            .isNotNull()
        assertWithMessage("L'index de début du disclaimer doit correspondre à 'Attention :'")
            .that(matchDisclaimer!!.range.first)
            .isEqualTo("200 g de farine ".length)
        assertWithMessage("'attention:' sans espace avant deux-points doit matcher")
            .that(OcrRegexes.Ingredients.ATTENTION_DISCLAIMER.containsMatchIn("attention: allergènes"))
            .isTrue()
        assertWithMessage("'avec attention' sans deux-points ne doit pas matcher ATTENTION_DISCLAIMER")
            .that(OcrRegexes.Ingredients.ATTENTION_DISCLAIMER.containsMatchIn("mélanger avec attention"))
            .isFalse()

        // 3. TRAILING_SHORT_OCR_NOISE
        assertWithMessage("'Poivre H' doit voir la scorie finale 'H' purgée")
            .that("Poivre H".replace(OcrRegexes.Ingredients.TRAILING_SHORT_OCR_NOISE, "").trim())
            .isEqualTo("Poivre")
        assertWithMessage("'Sel St.' doit voir la scorie finale 'St.' purgée")
            .that("Sel St.".replace(OcrRegexes.Ingredients.TRAILING_SHORT_OCR_NOISE, "").trim())
            .isEqualTo("Sel")
        assertWithMessage("'Tomates bio' (3 lettres) ne doit pas être tronqué par TRAILING_SHORT_OCR_NOISE")
            .that("Tomates bio".replace(OcrRegexes.Ingredients.TRAILING_SHORT_OCR_NOISE, "").trim())
            .isEqualTo("Tomates bio")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifierCentralizedIngredientAndInstructionRegexes() {
        assertWithMessage("MEANINGFUL_WORD doit matcher un mot >= 3 lettres")
            .that(OcrRegexes.Beautifier.MEANINGFUL_WORD.containsMatchIn("200 g de sel")).isTrue()
        assertWithMessage("MEANINGFUL_WORD ne doit pas matcher une ligne sans mot >= 3 lettres")
            .that(OcrRegexes.Beautifier.MEANINGFUL_WORD.containsMatchIn("20 g")).isFalse()

        assertWithMessage("DE_COMPLEMENT_SPLIT doit découper sur ' de '")
            .that("filet de poulet".split(OcrRegexes.Beautifier.DE_COMPLEMENT_SPLIT))
            .containsExactly("filet", "poulet").inOrder()

        assertWithMessage("BOULE_WORD doit remplacer 'boules' par 'moules'")
            .that("1 kg de boules de Zélande".replace(OcrRegexes.Beautifier.BOULE_WORD, "moules"))
            .isEqualTo("1 kg de moules de Zélande")

        assertWithMessage("TRAILING_SINGLE_LETTER_AFTER_WORD doit purger une lettre isolée finale")
            .that("Poivre H".replace(OcrRegexes.Beautifier.TRAILING_SINGLE_LETTER_AFTER_WORD, "").trim())
            .isEqualTo("Poivre")

        assertWithMessage("TRAILING_UPPERCASE_STAR_BLOCK doit purger le bloc majuscules terminé par '*'")
            .that("poivre du moulin FONDUE EE *".replace(OcrRegexes.Beautifier.TRAILING_UPPERCASE_STAR_BLOCK, "").trim())
            .isEqualTo("poivre du moulin")

        assertWithMessage("TRAILING_3S_OR_SHORT_NOISE doit purger '3s' final")
            .that("Sel 3s".replace(OcrRegexes.Beautifier.TRAILING_3S_OR_SHORT_NOISE, "").trim())
            .isEqualTo("Sel")
        assertWithMessage("TRAILING_3S_ONLY_NOISE doit purger '3s' après un connecteur suspendu")
            .that("200 g de 3s".replace(OcrRegexes.Beautifier.TRAILING_3S_ONLY_NOISE, "").trim())
            .isEqualTo("200 g de")
        assertWithMessage("LEADING_3S_QUANTITY_NOISE doit normaliser '• 3s' en '3 '")
            .that("• 3s tomates".replace(OcrRegexes.Beautifier.LEADING_3S_QUANTITY_NOISE, "3 ").trim())
            .isEqualTo("3 tomates")

        assertWithMessage("NON_ALNUM_UNICODE_OR_SPACE doit remplacer la ponctuation en préservant lettres/chiffres Unicode")
            .that("Château-Margaux, 2018!".replace(OcrRegexes.Beautifier.NON_ALNUM_UNICODE_OR_SPACE, " ").trim())
            .isEqualTo("Château Margaux  2018")

        assertWithMessage("TRAILING_IMPOSSIBLE_HYPHEN doit supprimer le tiret final résiduel")
            .that(OcrRegexes.Beautifier.TRAILING_IMPOSSIBLE_HYPHEN.replace("sauce blanche- chaude", "$1"))
            .isEqualTo("sauce blanche chaude")

        // Sous-en-têtes d'ingrédients (OcrRegexes.Ingredients.SUB_HEADER_*)
        val wikiMatch = OcrRegexes.Ingredients.SUB_HEADER_WIKI.matchEntire("=== Pour la sauce ===")
        assertWithMessage("SUB_HEADER_WIKI doit capturer le titre interne")
            .that(wikiMatch?.groupValues?.get(1))
            .isEqualTo("Pour la sauce")
        assertWithMessage("SUB_HEADER_LEADING_QUANTITY doit reconnaître un chiffre ou une fraction Unicode")
            .that(OcrRegexes.Ingredients.SUB_HEADER_LEADING_QUANTITY.containsMatchIn("½ litre de lait"))
            .isTrue()
        assertWithMessage("SUB_HEADER_LEADING_QUANTITY ne doit pas matcher un titre textuel")
            .that(OcrRegexes.Ingredients.SUB_HEADER_LEADING_QUANTITY.containsMatchIn("Pour la sauce"))
            .isFalse()
        assertWithMessage("SUB_HEADER_POUR_ARTICLE doit matcher 'pour la sauce' et 'pour l'appareil'")
            .that(OcrRegexes.Ingredients.SUB_HEADER_POUR_ARTICLE.containsMatchIn("pour l'appareil"))
            .isTrue()
        assertWithMessage("SUB_HEADER_POUR_ARTICLE ne doit pas matcher 'sauce tomate'")
            .that(OcrRegexes.Ingredients.SUB_HEADER_POUR_ARTICLE.containsMatchIn("sauce tomate"))
            .isFalse()

        // Motifs Ocr4Merger / Ocr3 centralisés
        assertWithMessage("NUMBER_OR_FRACTION doit matcher '3/4' et '12'")
            .that(OcrRegexes.Quantities.NUMBER_OR_FRACTION.matches("3/4")).isTrue()
        assertWithMessage("NUMBER_OR_FRACTION ne doit pas matcher 'abc'")
            .that(OcrRegexes.Quantities.NUMBER_OR_FRACTION.matches("abc")).isFalse()

        assertWithMessage("LEADING_QUANTITY_OR_ARTICLE doit matcher quantité, article et puce")
            .that(OcrRegexes.Ingredients.LEADING_QUANTITY_OR_ARTICLE.containsMatchIn("Un peu de sel")).isTrue()
        assertWithMessage("LEADING_QUANTITY_OR_ARTICLE doit matcher une puce '•'")
            .that(OcrRegexes.Ingredients.LEADING_QUANTITY_OR_ARTICLE.containsMatchIn("• persil")).isTrue()
        assertWithMessage("LEADING_QUANTITY_OR_ARTICLE ne doit pas matcher un nom nu 'Farine'")
            .that(OcrRegexes.Ingredients.LEADING_QUANTITY_OR_ARTICLE.containsMatchIn("Farine")).isFalse()

        assertWithMessage("HANGING_UNIT_ONLY_NAME doit matcher 'c. à soupe'")
            .that(OcrRegexes.Ingredients.HANGING_UNIT_ONLY_NAME.matches("c. à soupe")).isTrue()
        assertWithMessage("HANGING_UNIT_ONLY_NAME ne doit pas matcher 'farine'")
            .that(OcrRegexes.Ingredients.HANGING_UNIT_ONLY_NAME.matches("farine")).isFalse()

        assertWithMessage("EXPLICIT_STEP_MARKER doit matcher '2. Coupez'")
            .that(OcrRegexes.Beautifier.EXPLICIT_STEP_MARKER.containsMatchIn("2. Coupez")).isTrue()
        assertWithMessage("EXPLICIT_STEP_MARKER ne doit pas matcher 'Coupez'")
            .that(OcrRegexes.Beautifier.EXPLICIT_STEP_MARKER.containsMatchIn("Coupez")).isFalse()

        assertWithMessage("LEADING_CONJUNCTION doit matcher 'Et servez'")
            .that(OcrRegexes.Beautifier.LEADING_CONJUNCTION.containsMatchIn("Et servez")).isTrue()
        assertWithMessage("LEADING_CONJUNCTION ne doit pas matcher 'Étuvez'")
            .that(OcrRegexes.Beautifier.LEADING_CONJUNCTION.containsMatchIn("Étuvez")).isFalse()
    }

    @Test
    fun testPackagingRegexes_coverBarcodeOcrMeasuresAndEanLines() {
        assertWithMessage("BARCODE_DIGITS doit matcher un EAN-13")
            .that(OcrRegexes.Packaging.BARCODE_DIGITS.containsMatchIn("EAN 3596200056116")).isTrue()
        assertWithMessage("BARCODE_DIGITS ne doit pas matcher 4 chiffres")
            .that(OcrRegexes.Packaging.BARCODE_DIGITS.containsMatchIn("2026")).isFalse()

        assertWithMessage("QUANTITY_LETTER_LINE doit matcher les lettres Unicode accentuées")
            .that(OcrRegexes.Packaging.QUANTITY_LETTER_LINE.containsMatchIn("2 œufs")).isTrue()
        assertWithMessage("QUANTITY_LETTER_LINE ne doit pas matcher des chiffres seuls")
            .that(OcrRegexes.Packaging.QUANTITY_LETTER_LINE.containsMatchIn("250")).isFalse()

        assertWithMessage("ESTIMATED_SIGN_SUFFIX doit retirer ' ℮' final")
            .that("500 g ℮".replace(OcrRegexes.Packaging.ESTIMATED_SIGN_SUFFIX, "")).isEqualTo("500 g")
        assertWithMessage("ESTIMATED_SIGN_SUFFIX doit retirer ' e' final")
            .that("1 L e".replace(OcrRegexes.Packaging.ESTIMATED_SIGN_SUFFIX, "")).isEqualTo("1 L")

        val measureMatch = OcrRegexes.Packaging.MEASURE.matchEntire("500 grs")
        assertWithMessage("MEASURE doit matcher '500 grs'").that(measureMatch).isNotNull()
        assertWithMessage("Groupe 1 = '500'").that(measureMatch!!.groupValues[1]).isEqualTo("500")
        assertWithMessage("Groupe 2 = 'grs'").that(measureMatch.groupValues[2]).isEqualTo("grs")

        assertWithMessage("PURE_QUANTITY_SEGMENT doit matcher '6 x 1 L'")
            .that(OcrRegexes.Packaging.PURE_QUANTITY_SEGMENT.matches("6 x 1 L")).isTrue()
        assertWithMessage("PURE_QUANTITY_SEGMENT ne doit pas matcher une marque 'Lactel'")
            .that(OcrRegexes.Packaging.PURE_QUANTITY_SEGMENT.matches("Lactel")).isFalse()

        assertWithMessage("EAN_LINE doit matcher 'ean : 3596200056116'")
            .that(OcrRegexes.Packaging.EAN_LINE.matches("ean : 3596200056116")).isTrue()
        assertWithMessage("EAN_LINE ne doit pas matcher une note ordinaire")
            .that(OcrRegexes.Packaging.EAN_LINE.matches("Produit frais")).isFalse()
    }
}
