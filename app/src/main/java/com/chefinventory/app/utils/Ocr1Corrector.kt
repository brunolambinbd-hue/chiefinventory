package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager
import java.io.File
import java.util.regex.Matcher

/**
 * Étape 1 du pipeline OCR : Correction et normalisation des caractères, chiffres, fractions et symboles.
 *
 * Ordre d'Exécution des Traitements :
 * 1. Garde-fou d'entrée et Early-Exit si la ligne est vide.
 * 2. Réparations orthographiques de mots entiers et élisions (`ocr_step1_spelling_repairs.xml`, `getSpellingRepairPattern`).
 * 3. Protection des mots-clés d'en-tête contre la confusion 'I'->'1' ([OcrRegexes.Normalizer.PROTECTED_KEYWORDS]).
 * 4. Nettoyage des préfixes parasites et puces devant un chiffre ([OcrRegexes.Normalizer.PREFIX_T_BEFORE_DIGIT]).
 * 5. Suppression des bruits de dates, devises et prix ([OcrRegexes.Normalizer.NOISE_REMOVAL]).
 * 6. Correction du chiffre '1' mal lu ([OcrRegexes.Normalizer.OCR_ONE_CORRECTION]).
 * 7. Conversions de fractions et nombres si présence de chiffre ([OcrRegexes.Quantities.FRACTION_RULES], `isDigit()`).
 * 8. Conversion des diacritiques et accents parasites Unicode (`ocr_step1_diacritic_repairs.xml`).
 * 9. Normalisation des cuillères si la ligne contient 'c' ([OcrRegexes.Normalizer.SPOON_NORMALIZATION], `contains('c')`).
 * 10. Séparation Chiffre / Unité ([OcrRegexes.Normalizer.NUMBER_UNIT_SEPARATION]).
 * 11. Nettoyage de la ponctuation finale parasite ([OcrRegexes.Normalizer.TRAILING_PUNCTUATION]).
 * 12. Effondrement des espaces multiples et retrait des espaces de bordure ([OcrRegexes.Normalizer.MULTIPLE_SPACES]).
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr1Corrector {

    private const val TAG = "Ocr1Corrector"

    /**
     * Charge dynamiquement la liste des paires de réparations diacritiques depuis les ressources du projet.
     *
     * @param projectDir Le répertoire racine du projet à partir duquel localiser `res/values`.
     * @return La liste des paires "fautif|correct", ou une liste vide en cas d'erreur.
     */
    internal fun loadDefaultDiacriticRepairs(projectDir: File = File(".")): List<String> {
        return try {
            val vocab = OcrVocabularyLoader.loadFromProjectResources(projectDir)
            vocab.ocrDiacriticRepairs
        } catch (e: Exception) {
            LogManager.e(TAG, OcrVocabulary().logErrDiacriticRepairs, e)
            emptyList()
        }
    }

    /** Diacritiques et accents parasites par défaut chargés dynamiquement depuis `R.array.ocr_diacritic_repairs` (`ocr_step1_diacritic_repairs.xml`). */
    internal val defaultDiacriticRepairs: List<String>
        get() = loadDefaultDiacriticRepairs()

    /**
     * Effectue la correction complète d'une ligne spatiale 2D [OcrTextLine] issue de l'OCR en préservant ses coordonnées BoundingBox.
     *
     * @param line La ligne spatiale 2D [OcrTextLine].
     * @param repairs Liste facultative de paires de réparations orthographiques.
     * @param diacriticRepairs Liste facultative de réparations diacritiques.
     * @return La ligne [OcrTextLine] corrigée avec BoundingBoxes conservées.
     */
    fun correctLine(line: OcrTextLine, repairs: List<String> = emptyList(), diacriticRepairs: List<String> = emptyList()): OcrTextLine {
        if (line.text.isBlank()) return line.copy(text = "")
        val correctedText = correct(line.text, repairs, diacriticRepairs)
        val resultLine = line.copy(text = correctedText)
        LogManager.d(TAG, "CORRECTED 2D: '${resultLine.text}' [top=${line.top}, left=${line.left}, bottom=${line.bottom}, right=${line.right}]")
        return resultLine
    }

    /**
     * Effectue la correction complète d'une chaîne de texte brute issue de l'OCR.
     *
     * @param input La chaîne de texte brute.
     * @param repairs Liste facultative de paires de réparations orthographiques (ex: de [OcrVocabulary.ocrSpellingRepairs]).
     * @param diacriticRepairs Liste facultative de réparations diacritiques (ex: de [OcrVocabulary.ocrDiacriticRepairs]).
     * @return La chaîne nettoyée et corrigée.
     */
    fun correct(input: String, repairs: List<String> = emptyList(), diacriticRepairs: List<String> = emptyList()): String {

        // 1. Garde-fou d'entrée : chaîne vide ou blanche
        if (input.isBlank()) {
            return ""
        }

        // 1. Normalisation Unicode NFC universelle (précomposée) dès l'entrée du pipeline :
        var text = java.text.Normalizer.normalize(input.trim(), java.text.Normalizer.Form.NFC)

        // 2. Sélection de la table de diacritiques (reçue ou par défaut depuis diacritic_repairs.xml)
        val activeDiacritics = diacriticRepairs.ifEmpty { defaultDiacriticRepairs }

        // 3. Application des réparations orthographiques issues de ocr_repairs.xml
        text = applySpellingRepairs(text, repairs)

        // Chargement du vocabulaire data-driven
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        text = applyCaseSensitiveSpellingRepairs(text, vocab.ocrCaseSensitiveSpellingRepairs)

        val ingredientsWord = vocab.ocr1CanonicalIngredientsHeader
        val instructionsWord = vocab.ocr1CanonicalInstructionsHeader
        val suffixPrefix = vocab.ocr1IngredientsSuffixPrefix

        // 4. Protection des mots-clés d'en-tête de section ("INGRÉDIENTS", "INSTRUCTIONS") contre la confusion 'I' -> '1'
        text = text.replace(OcrRegexes.Normalizer.PROTECTED_KEYWORDS) { match ->
            val rawMatch = match.value
            val suffix = match.groupValues[1]

            val replacement = if (suffix.lowercase().startsWith(suffixPrefix)) {
                ingredientsWord
            } else {
                instructionsWord
            }

            if (rawMatch != replacement) {
                LogManager.d(TAG, String.format(vocab.logOcr1ProtectedHeaderRepaired, rawMatch, replacement))
            }

            replacement
        }

        // 5. Suppression du préfixe 't' parasite devant un chiffre (ex: "t 10 min" -> "10 min")
        text = text.replace(OcrRegexes.Normalizer.PREFIX_T_BEFORE_DIGIT, "")

        // 6. Suppression des symboles de tolérance (±, +/-, +) et des puces parasites devant un chiffre (ex: "! 100 g" -> "100 g")
        text = text.replace("±", "").replace("+/-", "").replace("+-", "")
            .replace(OcrRegexes.Normalizer.ENVIRON_WORD, "")
            .replace(OcrRegexes.Normalizer.PLUS_TOLERANCE_SYMBOL, "")
            .replace(OcrRegexes.Normalizer.SYMBOL_BEFORE_DIGIT, "")

        // 7. Suppression du bruit de dates, devises et prix (ex: "14/12/94", "15.50 EUR", "20 €")
        OcrRegexes.Normalizer.NOISE_REMOVAL.forEach { (regex, replacement) -> text = text.replace(regex, replacement) }

        // 8. Correction de la confusion du chiffre '1' lu comme '|', '!', 'i' ou 'l' ou 'I' ou 'L' devant un mot (non précédé d'un chiffre et non suivi d'un litre)
        text = text.replace(Regex("(?<!\\d)(^|•\\s*|[\\-*]\\s*|\\()([|!](?=[\\s\\p{L}])|[IiLl](?=\\s+(?!(?:d'|de\\b|du\\b|des\\b))\\p{L}))")) { match -> match.groupValues[1] + "1 " }
        text = text.replace(Regex("(?i)\\b(de|du|d'|avec|pour)\\s+[lLIi!|](?=\\s+\\p{L})")) { match -> "${match.groupValues[1]} 1" }
        text = text.replace(OcrRegexes.Normalizer.OCR_ONE_BEFORE_DIGITS, "1")

        // 9. Garde-fou de performance Chiffres : ne déclencher FRACTION_RULES et NUMBER_CORRECTIONS que si la ligne contient au moins un chiffre
        if (text.any { it.isDigit() }) {
            OcrRegexes.Quantities.FRACTION_RULES.forEach { (regex, replacement) -> text = text.replace(regex, replacement) }
        }
        OcrRegexes.Quantities.NUMBER_CORRECTIONS.forEach { (regex, replacement) -> text = text.replace(regex, replacement) }

        // 10. Conversion des diacritiques et accents parasites Unicode (diacritic_repairs.xml)
        text = applyDiacriticRepairs(text, activeDiacritics)

        // 11. Corrections des articles ("1 e" -> "le") et liaisons linguistiques ("d' orange" -> "d'orange")
        OcrRegexes.Normalizer.ARTICLE_CORRECTIONS.forEach { (regex, replacement) -> text = text.replace(regex, replacement) }
        OcrRegexes.Normalizer.LINGUISTIC_CORRECTIONS.forEach { (regex, replacement) -> text = text.replace(regex, replacement) }

        // 11.4 Correction dynamique basée sur les verbes d'action XML ("verbe + l heure", fractions 'A'/'Ys')
        text = applyDynamicActionVerbRules(text, vocab.stepActionKeywords)

        // 11.5 Séparation générale d'un mot/verbe collé à un chiffre (ex: "Ajoutez2" -> "Ajoutez 2")
        text = text.replace(Regex("(?i)\\b(\\p{L}{2,})(\\d+)\\b"), "$1 $2")

        // 11.6 Transcriptions d'artefact OCR "•h" ou ".h" devant un ingrédient -> "1/2 "
        text = text.replace(Regex("(?i)(?:^|[•.]\\s*)h\\b(?=\\s+[\\p{L}])"), "1/2 ")

        // 11.7 Purge des pictogrammes et symboles graphiques parasites en début de ligne ("ģ-", "ģ", "¶", "§")
        text = text.replace(Regex("(?i)^[ģ¶§©Əở]+-?\\s*"), "")

        // 11.8 Purge précoce des scories parasites OCR en fin de mot/ligne ("S3", "BR", "LS", "sh") avant toute prise de décision
        text = text.replace(Regex("(?i)\\s+\\b(S3|BR|LS|sh)\\b"), "").trim()

        // 12. Garde-fou de performance Cuillères : ne déclencher SPOON_NORMALIZATION que si la ligne contient la lettre 'c'
        if (text.contains('c', ignoreCase = true)) {
            text = text.replace(Regex("(?i)\\b(\\d+)(c\\.)"), "$1 $2")
                .replace(Regex("(?i)\\bc\\.\\s*à"), "c. à")
            OcrRegexes.Normalizer.SPOON_NORMALIZATION.forEach { (regex, replacement) -> text = text.replace(regex, replacement) }
        }

        // 13. Séparation d'un nombre collé à son unité (ex: "500g" -> "500 g", "1l" -> "1 l")
        text = text.replace(OcrRegexes.Normalizer.NUMBER_UNIT_SEPARATION) { match ->
            "${match.groupValues[1]} ${match.groupValues[2].lowercase()}"
        }

        // 14. Nettoyage de la ponctuation finale parasite (virgules, deux-points, points-virgules) tout en préservant
        // le tiret de césure ainsi que le ':' final lorsqu'il est nécessaire à l'identification d'une sous-catégorie
        // (ex. "La pommade (le pistou) :", "Génoise :", mais "Pour la garniture :" -> "Pour la garniture").
        val trimmedForColonCheck = text.trimEnd()
        val preserveSubHeaderColon = trimmedForColonCheck.endsWith(":") &&
            IngredientParser.isIngredientSubHeader(trimmedForColonCheck, vocab) &&
            !IngredientParser.isIngredientSubHeader(trimmedForColonCheck.removeSuffix(":").trimEnd(), vocab)
        text = text.replace(OcrRegexes.Normalizer.TRAILING_PUNCTUATION, "")

        // 15. Effondrement des espaces multiples consécutifs en un espace unique et retrait des espaces de bordure
        val cleaned = text.replace(OcrRegexes.Normalizer.MULTIPLE_SPACES, " ").trim()
        return if (preserveSubHeaderColon) "$cleaned :" else cleaned
    }

    /**
     * Alias de rétrocompatibilité conservé pour la méthode de normalisation.
     */
    @Deprecated("Utiliser correct()", ReplaceWith("correct(input, repairs, diacriticRepairs)"))
    fun normalize(input: String, repairs: List<String> = emptyList(), diacriticRepairs: List<String> = emptyList()): String =
        correct(input, repairs, diacriticRepairs)

    /**
     * Applique la table de conversion des diacritiques et accents parasites issue de [diacriticRepairs].
     *
     * @param text Le texte sur lequel corriger les diacritiques.
     * @param diacriticRepairs La liste des paires "fautif|correct" (ex: "ế|é").
     * @return Le texte nettoyé de ses diacritiques parasites.
     */
    internal fun applyDiacriticRepairs(text: String, diacriticRepairs: List<String>): String {
        if (diacriticRepairs.isEmpty()) {
            return text
        } else {
            var result = text
            for (repair in diacriticRepairs) {
                val parts = repair.split("|")
                if (parts.size == 2) {
                    result = result.replace(parts[0], parts[1])
                }
            }
            return result
        }
    }

    /**
     * Applique les réparations orthographiques du dictionnaire XML [repairs] sur la chaîne [text].
     *
     * @param text Le texte sur lequel appliquer les réparations.
     * @param repairs La liste des réparations au format "fautif|correct".
     * @return Le texte réparé.
     */
    internal fun applySpellingRepairs(text: String, repairs: List<String>): String {
        if (!text.any { it.isLetter() }) {
            return text
        } else {
            var result = text
            for (repair in repairs) {
                val parts = repair.split("|")
                if (parts.size == 2) {
                    val wrong = parts[0].trim().replace("\\'", "'")
                    val correct = parts[1].trim().replace("\\'", "'")
                    val pattern = OcrRegexes.getSpellingRepairPattern(wrong)
                    result = pattern.replace(result, Matcher.quoteReplacement(correct))
                }
            }
            return result
        }
    }

    /**
     * Applique les réparations orthographiques sensibles à la casse stricte (ex: "RecouVrez" -> "Recouvrez").
     */
    internal fun applyCaseSensitiveSpellingRepairs(text: String, repairs: List<String>): String {
        if (!text.any { it.isLetter() } || repairs.isEmpty()) {
            return text
        } else {
            var result = text
            for (repair in repairs) {
                val parts = repair.split("|")
                if (parts.size == 2) {
                    val wrong = parts[0].trim().replace("\\'", "'")
                    val correct = parts[1].trim().replace("\\'", "'")
                    val pattern = Regex("(?<!\\p{L})" + java.util.regex.Pattern.quote(wrong) + "(?!\\p{L})")
                    result = pattern.replace(result, Matcher.quoteReplacement(correct))
                }
            }
            return result
        }
    }

    /**
     * Applique les règles dynamiques pilotées par les verbes d'action culinaires (`length >= 3`) :
     * - `"<verbe> l heure(s)"` → `"<verbe> 1 heure(s)"`
     * - `"<verbe> A de/d'"` → `"<verbe> 1/4 de/d'"`
     * - `"<verbe> Ys/Y de/du/d'"` → `"<verbe> 1/3 de/du/d'"`
     *
     * @param inputText La ligne de texte en cours de normalisation.
     * @param stepActionKeywords La liste des verbes d'action culinaires issus du vocabulaire OCR.
     * @return Le texte corrigé, ou [inputText] inchangé si aucun verbe d'au moins 3 caractères n'est fourni.
     */
    internal fun applyDynamicActionVerbRules(inputText: String, stepActionKeywords: List<String>): String {
        val actionVerbs = stepActionKeywords.filter { it.length >= 3 }
        if (actionVerbs.isEmpty()) return inputText

        var result = inputText
        val verbsPattern = Regex("(?i)\\b(${actionVerbs.joinToString("|") { Regex.escape(it) }})\\s+l\\s+(?=heures?\\b)")
        result = result.replace(verbsPattern) { match -> "${match.groupValues[1]} 1 " }

        val aFractionPattern = OcrRegexesDynamicHelpers.getAFractionToQuarterPattern(actionVerbs)
        result = result.replace(aFractionPattern) { match -> "${match.groupValues[1]} 1/4 " }

        val thirdFractionPattern = OcrRegexesDynamicHelpers.getThirdFractionPattern(actionVerbs)
        result = result.replace(thirdFractionPattern) { match -> "${match.groupValues[1]} 1/3 " }
        return result
    }
}
