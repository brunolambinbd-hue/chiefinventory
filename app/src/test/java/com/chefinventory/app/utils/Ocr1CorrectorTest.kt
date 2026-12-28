package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test

/**
 * Tests unitaires isolés pour l'Étape 1 du pipeline OCR ([Ocr1Corrector]).
 */
class Ocr1CorrectorTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @Test
    fun testNormalize_StandardFlowsAndSpellingRepairs() {
        // Blank input
        assertWithMessage("Le texte d'entrée vide doit retourner une chaîne vide")
            .that(Ocr1Corrector.correct(""))
            .isEmpty()

        // Fraction rules and number corrections
        assertWithMessage("Les règles de fractions et unités doivent être conservées")
            .that(Ocr1Corrector.correct("1/2 l de lait"))
            .isEqualTo("1/2 l de lait")

        assertWithMessage("L'artefact OCR 'll d'eau' doit être réparé en '1 l d'eau'")
            .that(Ocr1Corrector.correct("de ll d'eau", vocabulary.ocrSpellingRepairs))
            .isEqualTo("de 1 l d'eau")

        assertWithMessage("L'artefact OCR 'lemps de preparation' doit être réparé en 'temps de preparation'")
            .that(Ocr1Corrector.correct("lemps de preparation", vocabulary.ocrSpellingRepairs))
            .contains("temps de preparation")

        assertWithMessage("L'artefact OCR 'aeufs' et 'aeuf' doit être réparé en 'œufs' et 'œuf'")
            .that(Ocr1Corrector.correct("lasagne aux aeufs et 1 aeuf", vocabulary.ocrSpellingRepairs))
            .contains("lasagne aux œufs et 1 œuf")

        assertWithMessage("L'artefact OCR 'cisson' doit être réparé en 'cuisson'")
            .that(Ocr1Corrector.correct("Comptez 10 mn de cisson.", vocabulary.ocrSpellingRepairs))
            .contains("Comptez 10 mn de cuisson.")

        assertWithMessage("L'artefact de casse OCR 'RecouVrez' doit être réparé en 'Recouvrez'")
            .that(Ocr1Corrector.correct("•RecouVrez les épinards avec"))
            .contains("Recouvrez les épinards")

        assertWithMessage("L'abréviation 'po' précédée d'un nombre doit être corrigée en '12 pc'")
            .that(Ocr1Corrector.correct("lasagne aux œufs (12 po)"))
            .contains("12 pc")

        assertWithMessage("Le nombre 12 devant une unité 'pc' doit être conservé en '12 pc'")
            .that(Ocr1Corrector.correct("12 pc"))
            .contains("12 pc")

        assertWithMessage("Le nombre 12 devant un nom d'ingrédient au singulier 'citron' doit être corrigé en '1/2 citron'")
            .that(Ocr1Corrector.correct("12 citron"))
            .contains("1/2 citron")

        assertWithMessage("L'artefact OCR 'reposer l heure' après un verbe d'action doit être corrigé en 'reposer 1 heure'")
            .that(Ocr1Corrector.correct("reposer l heure au frigo"))
            .isEqualTo("reposer 1 heure au frigo")

        assertWithMessage("L'artefact OCR 'laisser l heure' après un verbe d'action doit être corrigé en 'laisser 1 heure'")
            .that(Ocr1Corrector.correct("laisser l heure à feu doux"))
            .isEqualTo("laisser 1 heure à feu doux")

        assertWithMessage("Une expression linguistique ordinaire comme 'à l'heure du repas' ne doit pas être altérée")
            .that(Ocr1Corrector.correct("à l'heure du repas"))
            .isEqualTo("à l'heure du repas")

        // Spelling repairs from dictionary
        val result1 = Ocr1Corrector.correct("poisson au goit de crabe", vocabulary.ocrSpellingRepairs)
        assertWithMessage("La réparation orthographique 'goit' -> 'goût' doit être appliquée")
            .that(result1)
            .isEqualTo("poisson au goût de crabe")

        val result2 = Ocr1Corrector.correct("FONDUE ÀLA BIERE", vocabulary.ocrSpellingRepairs)
        assertWithMessage("La séparation de contraction 'ÀLA' -> 'À LA' doit être appliquée")
            .that(result2)
            .isEqualTo("FONDUE À LA BIERE")

        // Test applySpellingRepairs with invalid formats and non-letter text
        assertWithMessage("Les lignes sans lettres ne doivent pas appliquer de réparation orthographique")
            .that(Ocr1Corrector.applySpellingRepairs("12345", listOf("wrong|correct")))
            .isEqualTo("12345")

        assertWithMessage("Les règles de réparations sans pipe '|' doivent être ignorées de manière sécurisée")
            .that(Ocr1Corrector.applySpellingRepairs("test", listOf("invalid_no_pipe", "wrong|correct")))
            .isEqualTo("test")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrect_TransformsLBeforeSpoonTo1() {
        assertWithMessage("L'artefact OCR 'à l c. à' devant 'soupe' doit être corrigé en 'à 1 c. à'")
            .that(Ocr1Corrector.correct("Continuez à faire mijoter pour réduire le jus de cuisson à l c. à soupe."))
            .isEqualTo("Continuez à faire mijoter pour réduire le jus de cuisson à 1 c. à soupe.")

        assertWithMessage("L'artefact OCR 'à I c. à café' doit être corrigé en 'à 1 c. à café'")
            .that(Ocr1Corrector.correct("à I c. à café de sucre"))
            .isEqualTo("à 1 c. à café de sucre")

        assertWithMessage("L'artefact OCR 'l c. à soupe' en début de ligne doit être corrigé en '1 c. à soupe'")
            .that(Ocr1Corrector.correct("l c. à soupe de farine"))
            .isEqualTo("1 c. à soupe de farine")

        assertWithMessage("Une expression avec apostrophe comme 'à l'eau' ne doit pas être altérée")
            .that(Ocr1Corrector.correct("à l'eau"))
            .isEqualTo("à l'eau")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrect_TransformsAFractionToQuarterAfterActionVerbFromXml() {
        assertWithMessage("L'artefact OCR 'Étalez A de la' après un verbe d'action XML doit être corrigé en 'Étalez 1/4 de la'")
            .that(Ocr1Corrector.correct("Étalez A de la préparation"))
            .isEqualTo("Étalez 1/4 de la préparation")

        assertWithMessage("L'artefact OCR 'Ajoutez A d'eau' après un verbe d'action XML doit être corrigé en 'Ajoutez 1/4 d'eau'")
            .that(Ocr1Corrector.correct("Ajoutez A d'eau"))
            .isEqualTo("Ajoutez 1/4 d'eau")

        assertWithMessage("L'artefact OCR 'Incorporez A du mélange' doit être corrigé en 'Incorporez 1/4 du mélange'")
            .that(Ocr1Corrector.correct("Incorporez A du mélange"))
            .isEqualTo("Incorporez 1/4 du mélange")

        assertWithMessage("Une vraie préposition comme 'Ajoutez à la préparation' ne doit pas être altérée")
            .that(Ocr1Corrector.correct("Ajoutez à la préparation"))
            .isEqualTo("Ajoutez à la préparation")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrect_TransformsThirdFractionAfterActionVerbFromXml() {
        assertWithMessage("L'artefact OCR 'répartissez Ys du saumon' après un verbe d'action XML doit être corrigé en 'répartissez 1/3 du saumon'")
            .that(Ocr1Corrector.correct("Répartissez Ys du saumon par-dessus"))
            .isEqualTo("Répartissez 1/3 du saumon par-dessus")

        assertWithMessage("L'artefact OCR 'versez Y de la crème' après un verbe d'action XML doit être corrigé en 'versez 1/3 de la crème'")
            .that(Ocr1Corrector.correct("Versez Y de la crème"))
            .isEqualTo("Versez 1/3 de la crème")
    }

    @Test
    fun testCorrect_TransformsPoToPcAfterQuantity() {
        assertWithMessage("Ocr1Corrector doit transformer '12 po' en '12 pc'")
            .that(Ocr1Corrector.correct("200 g de feuilles de lasagne aux œufs (12 po)"))
            .isEqualTo("200 g de feuilles de lasagne aux œufs (12 pc)")

        assertWithMessage("Ocr1Corrector doit transformer '8 po.' en '8 pc.'")
            .that(Ocr1Corrector.correct("8 po."))
            .isEqualTo("8 pc.")

        assertWithMessage("Ocr1Corrector ne doit PAS modifier les mots contenant 'po' comme 'poivre'")
            .that(Ocr1Corrector.correct("200 g de poivre noir"))
            .isEqualTo("200 g de poivre noir")

        assertWithMessage("Ocr1Corrector ne doit PAS modifier les mots contenant 'po' comme 'pommes'")
            .that(Ocr1Corrector.correct("1 kg de pommes de terre"))
            .isEqualTo("1 kg de pommes de terre")
    }

    @Test
    fun testNormalize_DiacriticRepairsAndEmptyListAndInvalidEntries() {
        val diacritics = vocabulary.ocrDiacriticRepairs
        assertWithMessage("Le diacritique corrompu 'ế' doit être réparé en 'é'")
            .that(Ocr1Corrector.correct("ế", diacriticRepairs = diacritics))
            .isEqualTo("é")

        assertWithMessage("Le diacritique corrompu 'ề' doit être réparé en 'è'")
            .that(Ocr1Corrector.correct("ề", diacriticRepairs = diacritics))
            .isEqualTo("è")

        assertWithMessage("Le diacritique corrompu 'ấ' doit être réparé en 'â'")
            .that(Ocr1Corrector.correct("ấ", diacriticRepairs = diacritics))
            .isEqualTo("â")

        assertWithMessage("Le diacritique corrompu 'ầ' doit être réparé en 'à'")
            .that(Ocr1Corrector.correct("ầ", diacriticRepairs = diacritics))
            .isEqualTo("à")

        assertWithMessage("Le diacritique corrompu 'ặ' doit être réparé en 'a'")
            .that(Ocr1Corrector.correct("ặ", diacriticRepairs = diacritics))
            .isEqualTo("a")

        // Empty diacritic repairs fallback
        assertWithMessage("Une liste de diacritiques vide doit retourner le texte inchangé")
            .that(Ocr1Corrector.applyDiacriticRepairs("test", emptyList()))
            .isEqualTo("test")

        // Invalid diacritic entries without pipe
        val withInvalidDiacritic = Ocr1Corrector.correct("ế", diacriticRepairs = listOf("invalid_no_pipe"))
        assertWithMessage("Les entrées de diacritiques invalides doivent être ignorées sans planter")
            .that(withInvalidDiacritic)
            .isEqualTo("ế")
    }

    @Test
    fun testNormalize_TrailingPunctuationRemoval() {
        assertWithMessage("La virgule parasite de fin de ligne doit être retirée")
            .that(Ocr1Corrector.correct("500 g de farine,"))
            .isEqualTo("500 g de farine")

        assertWithMessage("Les deux-points parasites de fin de ligne doivent être retirés")
            .that(Ocr1Corrector.correct("200 ml d'eau:"))
            .isEqualTo("200 ml d'eau")

        assertWithMessage("Le point-virgule parasite de fin de ligne doit être retiré")
            .that(Ocr1Corrector.correct("1 pincée de sel;"))
            .isEqualTo("1 pincée de sel")

        // Trailing hyphen should be preserved for hyphenated multi-line instructions
        assertWithMessage("Le tiret de césure de fin de ligne doit être préservé pour l'Étape 4")
            .that(Ocr1Corrector.correct("Hachez finement le surimi ou-"))
            .isEqualTo("Hachez finement le surimi ou-")
    }

    @Test
    fun testCorrect_NfcUnicodeNormalization() {
        // Forme NFD décomposée ('a' + U+0300)
        val nfdInput = "1 mangue a\u0300 point"
        val expectedNfc = "1 mangue à point"

        val result = Ocr1Corrector.correct(nfdInput, vocabulary.ocrSpellingRepairs, vocabulary.ocrDiacriticRepairs)

        assertWithMessage("Ocr1Corrector doit normaliser la forme NFD décomposée vers la forme NFC canonique")
            .that(result)
            .isEqualTo(expectedNfc)

        assertWithMessage("La longueur de la chaîne NFC normalisée doit correspondre exactement au texte canonique")
            .that(result.length)
            .isEqualTo(expectedNfc.length)
    }

    @Test
    fun testExhaustiveOcr1CorrectorCoverage_WithoutModifyingSourceFile() {
        assertWithMessage("Ocr1Corrector doit générer une représentation textuelle valide")
            .that(Ocr1Corrector.toString())
            .contains("Ocr1Corrector")

        // 1. loadDefaultDiacriticRepairs with error fallback (Line 39, 40, 41)
        val tempFile = java.io.File.createTempFile("invalid_dir", ".tmp")
        val emptyDiacritics = Ocr1Corrector.loadDefaultDiacriticRepairs(tempFile)
        tempFile.delete()
        assertWithMessage("Un fichier invalide doit déclencher le catch et retourner une liste vide")
            .that(emptyDiacritics)
            .isEmpty()

        // 2. defaultDiacriticRepairs getter (Line 57)
        val defaultDiacritics = Ocr1Corrector.defaultDiacriticRepairs
        assertWithMessage("Les diacritiques par défaut doivent être chargés")
            .that(defaultDiacritics)
            .isNotEmpty()

        // 3. correctLine with 2D OcrTextLine (Line 58)
        val blank2DLine = OcrTextLine("   ", top = 100, left = 50)
        val correctedBlank2D = Ocr1Corrector.correctLine(blank2DLine)
        assertWithMessage("Une ligne 2D blanche doit être retournée nettoyée").that(correctedBlank2D.text).isEmpty()

        val valid2DLine = OcrTextLine("500g de farine", top = 100, left = 50)
        val correctedValid2D = Ocr1Corrector.correctLine(valid2DLine)
        assertWithMessage("Une ligne 2D valide doit être corrigée").that(correctedValid2D.text).isEqualTo("500 g de farine")

        // 4. Prefix 't' before digit removal (Line 108)
        val resultPrefixT = Ocr1Corrector.correct("t 10 min")
        assertWithMessage("Le préfixe 't' parasite devant un chiffre doit être retiré").that(resultPrefixT).contains("10 min")

        // 5. Number-unit separation (Line 129)
        val resultNumUnit = Ocr1Corrector.correct("500g 1l")
        assertWithMessage("Les nombres collés aux unités '500g 1l' doivent être séparés en '500 g 1 l'")
            .that(resultNumUnit)
            .isEqualTo("500 g 1 l")

        // 6. applyCaseSensitiveSpellingRepairs (Line 240)
        assertWithMessage("Texte sans lettres ne doit pas appliquer de réparation sensible à la casse")
            .that(Ocr1Corrector.applyCaseSensitiveSpellingRepairs("12345", listOf("wrong|correct")))
            .isEqualTo("12345")

        assertWithMessage("Règles vides doivent retourner le texte inchangé")
            .that(Ocr1Corrector.applyCaseSensitiveSpellingRepairs("RecouVrez", emptyList()))
            .isEqualTo("RecouVrez")

        val resultCaseSensitive = Ocr1Corrector.applyCaseSensitiveSpellingRepairs("RecouVrez", listOf("RecouVrez | Recouvrez", "invalid_rule_no_pipe"))
        assertWithMessage("La réparation sensible à la casse 'RecouVrez' -> 'Recouvrez' doit être appliquée")
            .that(resultCaseSensitive)
            .isEqualTo("Recouvrez")

        // 7. Deprecated normalize function
        @Suppress("DEPRECATION")
        val resultNormalize = Ocr1Corrector.normalize("500g de farine")
        assertWithMessage("La méthode normalize doit agir comme un alias de correct").that(resultNormalize).isEqualTo("500 g de farine")

        // 8. Line 129: OCR confusion 'de l' -> 'de 1'
        val resultDeL = Ocr1Corrector.correct("200 g de l pommes")
        assertWithMessage("de l pommes doit être corrigé en de 1 pommes").that(resultDeL).contains("de 1 pommes")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrect_FeculeDeMaisAndNoixMuscade_RepairsWithoutAffectingConjunctionMais() {
        val repairs = vocabulary.ocrSpellingRepairs

        val fecule = Ocr1Corrector.correct("de fécule de mais", repairs)
        assertWithMessage("'de fécule de mais' doit être réparé en 'de fécule de maïs'")
            .that(fecule)
            .isEqualTo("de fécule de maïs")

        val muscade = Ocr1Corrector.correct(".1 noix muscade", repairs)
        assertWithMessage("'.1 noix muscade' doit contenir 'noix de muscade'")
            .that(muscade)
            .contains("noix de muscade")

        val conjunction = Ocr1Corrector.correct("Laissez mijoter mais ne faites pas bouillir.", repairs)
        assertWithMessage("La conjonction 'mais' dans une consigne ne doit pas être transformée en 'maïs'")
            .that(conjunction)
            .isEqualTo("Laissez mijoter mais ne faites pas bouillir.")

        val biereGlitch = Ocr1Corrector.correct("À LA BIẾRE", repairs, vocabulary.ocrDiacriticRepairs)
        assertWithMessage("'À LA BIẾRE' doit être réparé avec un accent grave ('bière') et non aigu")
            .that(biereGlitch.lowercase())
            .isEqualTo("à la bière")

        val biereAigu = Ocr1Corrector.correct("biére blonde", repairs, vocabulary.ocrDiacriticRepairs)
        assertWithMessage("'biére blonde' doit être réparé en 'bière blonde'")
            .that(biereAigu)
            .isEqualTo("bière blonde")
    }

    /**
     * Teste unitairement [Ocr1Corrector.applyDynamicActionVerbRules] sur liste vide,
     * verbes trop courts (`< 3` caractères) et mix de verbes courts/valides pour les 3 règles dynamiques.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyDynamicActionVerbRules_EmptyShortAndValidActionVerbs() {
        assertWithMessage("Liste vide -> texte inchangé")
            .that(Ocr1Corrector.applyDynamicActionVerbRules("Cuire l heure", emptyList()))
            .isEqualTo("Cuire l heure")

        assertWithMessage("Verbes < 3 caractères ignorés -> texte inchangé")
            .that(Ocr1Corrector.applyDynamicActionVerbRules("Cuire l heure", listOf("a", "ab")))
            .isEqualTo("Cuire l heure")

        val mixedVerbs = listOf("ab", "cuire", "étalez", "répartissez")
        assertWithMessage("Verbe + 'l heure' doit devenir '1 heure'")
            .that(Ocr1Corrector.applyDynamicActionVerbRules("Cuire l heure au four", mixedVerbs))
            .isEqualTo("Cuire 1 heure au four")
        assertWithMessage("Verbe + 'A de la' doit devenir '1/4 de la'")
            .that(Ocr1Corrector.applyDynamicActionVerbRules("Étalez A de la sauce", mixedVerbs))
            .isEqualTo("Étalez 1/4 de la sauce")
        assertWithMessage("Verbe + 'Ys du' doit devenir '1/3 du'")
            .that(Ocr1Corrector.applyDynamicActionVerbRules("Répartissez Ys du fromage", mixedVerbs))
            .isEqualTo("Répartissez 1/3 du fromage")
    }

    /**
     * Sous-catégories d'ingrédients (Étape 2) : vérifie que le `:` final est conservé sur les
     * sous-en-têtes reconnus (`La pommade (le pistou) :`, `Génoise :`, `Pour la sauce :`) tout
     * en continuant à décaper les `:` parasites sur les ingrédients ordinaires (`200 ml d'eau:`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrect_PreservesTrailingColonOnIngredientSubHeadersOnly() {
        assertWithMessage("Le ':' final d'une sous-catégorie reconnue doit être préservé")
            .that(Ocr1Corrector.correct("La pommade (le pistou) :"))
            .isEqualTo("La pommade (le pistou) :")
        assertWithMessage("Le ':' final de 'Génoise :' doit être préservé")
            .that(Ocr1Corrector.correct("Génoise :"))
            .isEqualTo("Génoise :")
        assertWithMessage("Le ':' final de 'Pour la garniture :' est décapé car déjà reconnu sans ':'")
            .that(Ocr1Corrector.correct("Pour la garniture :"))
            .isEqualTo("Pour la garniture")
        assertWithMessage("Le ':' final d'un ingrédient quantifié reste supprimé")
            .that(Ocr1Corrector.correct("200 ml d'eau:"))
            .isEqualTo("200 ml d'eau")
    }
}
