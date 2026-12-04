package com.chefinventory.app.utils

import android.graphics.Bitmap
import android.content.res.Resources
import android.util.Log
import com.google.mlkit.vision.text.Text
import com.parabd.lib.traceability.utils.LogManager

/**
 * Façade orchestratrice principale du pipeline OCR de recettes culinaires.
 *
 * Responsabilités :
 * - Offrir les points d'entrée officiels de l'application pour traiter soit un objet vision [Text] de ML Kit,
 *   soit du texte brut scanné (tests unitaires et support legacy).
 * - Enchaîner séquentiellement les 5 étapes du pipeline OCR :
 *   1. Normalisation des caractères, symboles et diacritiques ([Ocr1Normalizer]).
 *   2. Nettoyage du bruit publicitaire ([Ocr2Cleaner]).
 *   2.5. Extraction et scoring du titre ([OcrTitleExtractor]).
 *   3. Catégorisation intelligente et machine à états ([Ocr3Categorizer]).
 *   4. Fusion structurelle des césures et continuations ([Ocr4Merger]).
 *   5. Beautification et présentation finale ([Ocr5Beautifier]).
 * - Reconstituer et retourner l'objet structuré final [RecipeOcrResult].
 */
object RecipeOcrParser {
    private const val TAG = "RecipeOCR"

    /**
     * Point d'entrée recommandé utilisant l'objet [Text] de ML Kit et les ressources Android [Resources].
     *
     * @param visionText L'objet de résultat de reconnaissance textuelle fourni par Google ML Kit.
     * @param res Les ressources de l'application Android permettant de charger [OcrVocabulary].
     * @return Le résultat d'analyse structuré [RecipeOcrResult].
     */
    fun parse(visionText: Text, res: Resources): RecipeOcrResult =
        parse(visionText, res, emptyList())

    /**
     * Surcharge avec liste optionnelle d'ingrédients de la base Room DB Open Food Facts.
     */
    fun parse(visionText: Text, res: Resources, offTaxonomyList: List<String>): RecipeOcrResult {
        return parse(visionText, OcrVocabulary.fromResources(res), bitmap = null, offTaxonomyList = offTaxonomyList)
    }

    /**
     * Point d'entrée recommandé utilisant l'objet [Text] de ML Kit et le vocabulaire métier [OcrVocabulary].
     *
     * @param visionText L'objet de résultat de reconnaissance textuelle fourni par Google ML Kit.
     * @param vocabulary Le vocabulaire métier data-driven contenant les dictionnaires XML du projet.
     * @return Le résultat d'analyse structuré [RecipeOcrResult].
     */
    fun parse(visionText: Text, vocabulary: OcrVocabulary): RecipeOcrResult =
        parse(visionText, vocabulary, null, emptyList())

    /**
     * Surcharge acceptant un Bitmap d'origine optionnel.
     */
    fun parse(visionText: Text, vocabulary: OcrVocabulary, bitmap: Bitmap?): RecipeOcrResult =
        parse(visionText, vocabulary, bitmap, emptyList())

    /**
     * Surcharge complète acceptant un Bitmap d'origine et la liste d'ingrédients OFF.
     */
    fun parse(
        visionText: Text,
        vocabulary: OcrVocabulary,
        bitmap: Bitmap?,
        offTaxonomyList: List<String>
    ): RecipeOcrResult {
        Log.d(TAG, "=== DÉBUT PIPELINE OCR (Extraction par blocs 2D) ===")

        val lines2D = mutableListOf<OcrTextLine>()
        visionText.textBlocks.forEach { block ->
            block.lines.forEach { line ->
                val box = line.boundingBox
                Log.d(TAG, "RAW SCAN 2D: '${line.text}' [top=${box?.top}, left=${box?.left}, bottom=${box?.bottom}, right=${box?.right}]")
                val top = box?.top ?: 0
                val left = box?.left ?: 0
                val bottom = box?.bottom ?: 0
                val right = box?.right ?: 0
                lines2D.add(OcrTextLine(text = line.text, top = top, left = left, bottom = bottom, right = right, bitmap = bitmap))
            }
        }

        val rawLines = lines2D.map { it.text }
        return executePipeline(rawLines, vocabulary, lines2D, offTaxonomyList)
    }

    @JvmName("parseRawLines")
    fun parse(rawLines: List<String>, vocabulary: OcrVocabulary): RecipeOcrResult =
        parse(rawLines, vocabulary, emptyList())

    @JvmName("parseRawLinesWithTaxonomy")
    fun parse(rawLines: List<String>, vocabulary: OcrVocabulary, offTaxonomyList: List<String>): RecipeOcrResult {
        return executePipeline(rawLines, vocabulary, emptyList(), offTaxonomyList)
    }

    /**
     * Point d'entrée TDD d'isolation 2D utilisant une liste de [OcrTextLine] et le vocabulaire [OcrVocabulary].
     */
    fun parse(lines2D: List<OcrTextLine>, vocabulary: OcrVocabulary): RecipeOcrResult =
        parse(lines2D, vocabulary, emptyList())

    fun parse(lines2D: List<OcrTextLine>, vocabulary: OcrVocabulary, offTaxonomyList: List<String>): RecipeOcrResult {
        val rawLines = lines2D.map { it.text }
        return executePipeline(rawLines, vocabulary, lines2D, offTaxonomyList)
    }

    fun parse(fullText: String, res: Resources): RecipeOcrResult =
        parse(fullText, res, emptyList())

    fun parse(fullText: String, res: Resources, offTaxonomyList: List<String>): RecipeOcrResult {
        return parse(fullText, OcrVocabulary.fromResources(res), offTaxonomyList = offTaxonomyList)
    }

    fun parse(fullText: String, vocabulary: OcrVocabulary): RecipeOcrResult =
        parse(fullText, vocabulary, emptyList())

    fun parse(fullText: String, vocabulary: OcrVocabulary, offTaxonomyList: List<String>): RecipeOcrResult {
        Log.d(TAG, "=== DÉBUT PIPELINE OCR (Texte brut) ===")

        if (fullText.isBlank()) return RecipeOcrResult()

        val rawLines = fullText.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val lines2D = rawLines.mapIndexed { idx, text -> OcrTextLine(text = text, top = idx * 50, bottom = idx * 50 + 20) }
        return executePipeline(rawLines, vocabulary, lines2D, offTaxonomyList)
    }

    internal fun executePipeline(
        rawLines: List<String>,
        vocabulary: OcrVocabulary,
        lines2D: List<OcrTextLine>,
        offTaxonomyList: List<String>
    ): RecipeOcrResult {
        if (rawLines.isEmpty()) return RecipeOcrResult()

        val activeOffTaxonomy = if (offTaxonomyList.isNotEmpty()) offTaxonomyList else vocabulary.offTaxonomyList
        Log.d(TAG, "[CHECK OFF TAXONOMY] Entrée du Pipeline : ${activeOffTaxonomy.size} éléments OFF reçus")

        // LOG [0.0] : TRACÉ DÉDIÉ COPIER-COLLER AU FORMAT KOTLIN LIST FOR TESTS
        logKotlinList("[0] RAW SCAN ML KIT", rawLines)

        val preparationModifiers = vocabulary.ingredientPreparationModifiers
        val commonIngredients = vocabulary.commonIngredientsNoQty
        val repairs = vocabulary.ocrSpellingRepairs

        // Pre-extraction of 2D standalone time badges (e.g. OcrTextLine("20", top=850, left=1282))
        var earlyDetectedPrepTime: String? = null
        if (lines2D.isNotEmpty()) {
            val standaloneTimeLine = lines2D.firstOrNull { line2D ->
                val text = line2D.text.trim()
                val match = OcrRegexes.Metadata.STANDALONE_BADGE_TIME.find(text)
                if (match != null) {
                    val num = match.groupValues[1].toIntOrNull()
                    num != null && num in 5..180 && (num % 5 == 0 || num in setOf(12, 15, 30, 45, 60))
                } else false
            }
            if (standaloneTimeLine != null) {
                val match = OcrRegexes.Metadata.STANDALONE_BADGE_TIME.find(standaloneTimeLine.text.trim())
                earlyDetectedPrepTime = match?.groupValues?.getOrNull(1)
            }
        }

        // ÉTAPE 1 : Correction et Normalisation
        val normalizedLines = rawLines.map { Ocr1Corrector.normalize(it, repairs) }
        logKotlinList("[1] APRÈS NORMALISATION", normalizedLines)

        // ÉTAPE 2 : Nettoyage (Suppression du bruit de scan, pubs et mots exclus + capture précoce des sources)
        val cleaningResult = Ocr2Cleaner.cleanWithVocabulary(normalizedLines, vocabulary)
        val cleanedLines = cleaningResult.cleanedLines
        logKotlinList("[2] APRÈS NETTOYAGE", cleanedLines)

        val spatiallySortedCleanedLines = if (lines2D.isNotEmpty()) {
            Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        } else {
            cleanedLines
        }

        // ÉTAPE 3 : Extraction du Titre et Catégorisation
        val titleResult = Ocr3CategorizerTitleExtractor.extractTitle(spatiallySortedCleanedLines, vocabulary, lines2D, activeOffTaxonomy)
        val linesWithoutTitle = titleResult.cleanedLines
        Log.d(TAG, "[2.5] TITRE DÉTECTÉ: ${titleResult.title ?: "Aucun"}")

        // ÉTAPE 3 : Catégorisation (Aiguillage intelligent vers l'un des 4 Lecteurs de Recettes via Ocr3CategorizerRouter)
        val sections = Ocr3CategorizerRouter.routeAndCategorize(linesWithoutTitle, lines2D, spatiallySortedCleanedLines, vocabulary)

        if (sections.detectedPrepTime == null && earlyDetectedPrepTime != null) {
            sections.detectedPrepTime = earlyDetectedPrepTime
        }

        if (!titleResult.title.isNullOrBlank()) {
            sections.detectedTitle = titleResult.title
        }
        if (sections.detectedSourceList.isEmpty() && cleaningResult.earlyDetectedSources.isNotEmpty()) {
            sections.detectedSourceList.addAll(cleaningResult.earlyDetectedSources)
        }
        Log.d(TAG, "[3] CATÉGORISATION TERMINÉE")

        logKotlinList("[3] INGRÉDIENTS BRUTS CATÉGORISÉS", sections.rawIngredientsList)
        logKotlinList("[3] INSTRUCTIONS BRUTES CATÉGORISÉES", sections.rawInstructionsList)

        // ÉTAPE 4 : Fusion (Merger)
        Log.d(TAG, "[CHECK OFF TAXONOMY ÉTAPE 4] Transmission de ${activeOffTaxonomy.size} éléments OFF à Ocr4Merger")
        val mergedIngredients = Ocr4Merger.mergeIngredients(
            rawIngredients = sections.rawIngredientsList, 
            preparationModifiers = preparationModifiers, 
            commonIngredients = commonIngredients, 
            mandatoryComplements = vocabulary.mandatoryComplementIngredients,
            customConnectors = vocabulary.ingredientConnectors,
            saltOrigins = vocabulary.saltVarietyOrigins,
            pepperOrigins = vocabulary.pepperDeOriginItems,
            offTaxonomyList = activeOffTaxonomy
        )
        val mergedInstructions = Ocr4Merger.mergeInstructions(sections.rawInstructionsList)

        logKotlinList("[4] INGRÉDIENTS FUSIONNÉS", mergedIngredients)
        logKotlinList("[4] INSTRUCTIONS FUSIONNÉES", mergedInstructions)

        // ÉTAPE 5 : Beautification (Présentation finale à l'écran)
        Log.d(TAG, "[CHECK OFF TAXONOMY ÉTAPE 5] Transmission de ${activeOffTaxonomy.size} éléments OFF à Ocr5Beautifier")
        val finalIngredients = Ocr5Beautifier.beautifyIngredients(
            mergedIngredients,
            vocabulary.baseIngredientsExpectingVariety,
            vocabulary.ingredientVarietyQualifiers,
            activeOffTaxonomy
        )
        val finalInstructions = Ocr5Beautifier.beautifyInstructions(
            mergedInstructions, 
            vocabulary.stepActionKeywords, 
            vocabulary.hangingConnectors,
            vocabulary.culinaryMeasurementUnits,
            vocabulary.ocrSpellingRepairs,
            activeOffTaxonomy,
            sections.detectedWineList
        )
        val finalWines = Ocr5Beautifier.beautifyWines(sections.detectedWineList)
        val finalSources = Ocr5Beautifier.beautifySources(sections.detectedSourceList)

        logKotlinList("[5] INGRÉDIENTS FINAUX BEAUTIFIED", finalIngredients)
        logKotlinList("[5] INSTRUCTIONS FINALES BEAUTIFIED", finalInstructions)

        Log.d(TAG, "[4-5] RÉSULTATS FINAUX (BEAUTIFIED):")
        Log.d(TAG, "    TITRE FINAL: ${sections.detectedTitle}")
        finalIngredients.forEachIndexed { i, ing -> 
            Log.d(TAG, "    ING[$i]: $ing")
            val parsed = IngredientParser.parse(ing)
            Log.d(TAG, "    -> SPLIT FINAL: Q=${parsed.quantity}, U=${parsed.unit}, N='${parsed.name}'")
        }
        finalInstructions.forEachIndexed { i, inst -> Log.d(TAG, "    INSTR[$i]: $inst") }

        val finalCategory = cleaningResult.earlyDetectedCategory

        val finalTitle = Ocr5BeautifierTitle.beautifyTitle(sections.detectedTitle)

        val finalNutriScore = sections.detectedNutriScore?.trim()?.uppercase()?.takeIf {
            it in setOf("A", "B", "C", "D", "E")
        }

        val result = RecipeOcrResult(
            title = finalTitle,
            category = finalCategory,
            ingredients = finalIngredients.joinToString("\n"),
            instructions = finalInstructions.joinToString("\n"),
            wine = if (finalWines.isNotEmpty()) finalWines.joinToString(" ") else null,
            source = if (finalSources.isNotEmpty()) finalSources.joinToString(", ") else null,
            servings = sections.detectedServings,
            prepTime = sections.detectedPrepTime,
            cookTime = sections.detectedCookTime,
            restingTime = sections.detectedRestingTime,
            kcalPerServing = sections.detectedKcal,
            difficulty = sections.detectedDifficulty,
            priceRating = sections.detectedPriceRating,
            nutritionInfo = sections.detectedNutritionInfo,
            nutriScore = finalNutriScore
        )

        // LOG FINAL DES MÉTA-DONNÉES EXTRAITES
        Log.d(TAG, "[6] MÉTA-DONNÉES EXTRAITES:")
        Log.d(TAG, "    - Portions: ${result.servings ?: "N/A"}")
        Log.d(TAG, "    - Kcal/por: ${result.kcalPerServing ?: "N/A"}")
        Log.d(TAG, "    - Difficulté: ${result.difficulty ?: "N/A"}")
        Log.d(TAG, "    - Prix/Coût: ${result.priceRating ?: "N/A"}")
        Log.d(TAG, "    - Prép (min): ${result.prepTime ?: "N/A"}")
        Log.d(TAG, "    - Cuisson (min): ${result.cookTime ?: "N/A"}")
        Log.d(TAG, "    - Repos (min): ${result.restingTime ?: "N/A"}")
        Log.d(TAG, "    - Vin: ${result.wine ?: "N/A"}")
        Log.d(TAG, "    - Source: ${result.source ?: "N/A"}")
        Log.d(TAG, "=== FIN PIPELINE OCR ===")

        return result
    }

    internal fun formatTddField(value: String?): String {
        return if (value != null) "\"$value\"" else "null"
    }

    internal fun formatTddList(text: String?): List<String> {
        if (text == null) return emptyList()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * Imprime un bloc Kotlin de test TDD copier-coller prêt à être réutilisé pour la suite de 25 tests E2E.
     */
    fun logTddTestCodeGenerator(result: RecipeOcrResult, lines2D: List<OcrTextLine>) {
        Log.d(TAG, "================================================================================")
        Log.d(TAG, "=== 🧪 CODE KOTLIN DE TEST TDD GÉNÉRÉ AUTOMATIQUEMENT POUR CETTE RECETTE ===")
        Log.d(TAG, "================================================================================")
        Log.d(TAG, "val lines2D = listOf(")
        lines2D.forEachIndexed { index, line2D ->
            val comma = if (index < lines2D.lastIndex) "," else ""
            val escapedText = line2D.text.replace("\"", "\\\"")
            Log.d(TAG, "    OcrTextLine(\"$escapedText\", top = ${line2D.top}, left = ${line2D.left}, bottom = ${line2D.bottom}, right = ${line2D.right})$comma")
        }
        Log.d(TAG, ")")
        Log.d(TAG, "")
        Log.d(TAG, "// EXPECTED 17 RESULT FIELDS TO PASTE IN TEST:")
        Log.d(TAG, "// title            = ${formatTddField(result.title)}")
        Log.d(TAG, "// prepTime         = ${formatTddField(result.prepTime)}")
        Log.d(TAG, "// cookTime         = ${formatTddField(result.cookTime)}")
        Log.d(TAG, "// restingTime      = ${formatTddField(result.restingTime)}")
        Log.d(TAG, "// servings         = ${formatTddField(result.servings)}")
        Log.d(TAG, "// kcalPerServing   = ${formatTddField(result.kcalPerServing)}")
        Log.d(TAG, "// difficulty       = ${formatTddField(result.difficulty)}")
        Log.d(TAG, "// priceRating      = ${formatTddField(result.priceRating)}")
        Log.d(TAG, "// nutriScore       = ${formatTddField(result.nutriScore)}")
        Log.d(TAG, "// nutritionInfo    = ${formatTddField(result.nutritionInfo)}")
        Log.d(TAG, "// wine             = ${formatTddField(result.wine)}")
        Log.d(TAG, "// source           = ${formatTddField(result.source)}")

        val ingList = formatTddList(result.ingredients)
        Log.d(TAG, "// expectedIngredients = listOf(")
        ingList.forEachIndexed { index, ing ->
            val comma = if (index < ingList.lastIndex) "," else ""
            val escaped = ing.replace("\"", "\\\"")
            Log.d(TAG, "//     \"$escaped\"$comma")
        }
        Log.d(TAG, "// )")

        val instList = formatTddList(result.instructions)
        Log.d(TAG, "// expectedInstructions = listOf(")
        instList.forEachIndexed { index, inst ->
            val comma = if (index < instList.lastIndex) "," else ""
            val escaped = inst.replace("\"", "\\\"")
            Log.d(TAG, "//     \"$escaped\"$comma")
        }
        Log.d(TAG, "// )")
        Log.d(TAG, "================================================================================")
        Log.d(TAG, "=== 🧪 FIN CODE KOTLIN DE TEST TDD ===")
        Log.d(TAG, "================================================================================")
    }

    /**
     * Imprime une liste de chaînes dans Logcat sous la forme d'un tableau Kotlin copier-coller pour les tests unitaires.
     */
    private fun logKotlinList(phaseTitle: String, lines: List<String>) {
        Log.d(TAG, "=== DÉBUT $phaseTitle (FORMAT KOTLIN LIST) ===")
        lines.forEachIndexed { index, line ->
            val comma = if (index < lines.lastIndex) "," else ""
            Log.d(TAG, "\"$line\"$comma")
        }
        Log.d(TAG, "=== FIN $phaseTitle ===")
    }
}
