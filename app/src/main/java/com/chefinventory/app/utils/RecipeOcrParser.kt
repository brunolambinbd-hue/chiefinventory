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
 *   1. Correction des caractères, symboles et diacritiques ([Ocr1Corrector]).
 *   2. Nettoyage du bruit publicitaire ([Ocr2Cleaner]).
 *   2.5. Extraction et scoring du titre ([OcrTitleExtractor]).
 *   3. Catégorisation intelligente et machine à états ([Ocr3Categorizer]).
 *   4. Fusion structurelle des césures et continuations ([Ocr4Merger]).
 *   5. Beautification et présentation finale ([Ocr5Beautifier]).
 * - Reconstituer et retourner l'objet structuré final [RecipeOcrResult].
 */
/**
 * Conteneur des sections beautifiées prêtes pour l'affichage final et l'assemblage dans [RecipeOcrResult].
 */
data class BeautifiedSections(
    val finalIngredients: List<String>,
    val finalInstructions: List<String>,
    val finalWines: List<String>,
    val finalSources: List<String>
)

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

    fun parse(visionText: Text, res: Resources, bitmap: Bitmap?, offTaxonomyList: List<String>): RecipeOcrResult {
        return parse(visionText, OcrVocabulary.fromResources(res), bitmap = bitmap, offTaxonomyList = offTaxonomyList)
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
        Log.d(TAG, "=== 🚀 DÉBUT PIPELINE OCR [VISION 2D ML KIT] ===")

        val lines2D = mutableListOf<OcrTextLine>()
        visionText.textBlocks.forEach { block ->
            block.lines.forEach { line ->
                val box = line.boundingBox
                Log.d(TAG, "  └─ 📷 Ligne 2D : '${line.text}' [top=${box?.top}, left=${box?.left}, bottom=${box?.bottom}, right=${box?.right}]")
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
        Log.d(TAG, "=== 🚀 DÉBUT PIPELINE OCR [TEXTE BRUT] ===")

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
        RecipeOcrParserLogger.logStep0RawScan(activeOffTaxonomy.size, rawLines)

        val repairs = vocabulary.ocrSpellingRepairs

        // Pre-extraction of 2D standalone time badges (e.g. OcrTextLine("20", top=850, left=1282))
        val earlyDetectedPrepTime = extractEarlyPrepTime(lines2D)

        // ÉTAPE 1 : Correction et Normalisation
        val normalizedLines = normalizeLines(rawLines, repairs)

        // ÉTAPE 2 : Nettoyage (Suppression du bruit de scan, pubs et mots exclus + capture précoce des sources)
        val cleaningResult = cleanLines(normalizedLines, vocabulary)
        val cleanedLines = cleaningResult.cleanedLines

        // ÉTAPE 3 : Extraction du Titre et Catégorisation
        val sections = extractTitleAndCategorize(
            cleanedLines, lines2D, vocabulary, activeOffTaxonomy, earlyDetectedPrepTime, cleaningResult.earlyDetectedSources
        )

        // ÉTAPE 4 : Fusion (Merger)
        val (mergedIngredients, mergedInstructions) = mergeSections(sections, vocabulary, activeOffTaxonomy)

        // ÉTAPE 5 : Beautification (Présentation finale à l'écran)
        val beautified = beautifySections(mergedIngredients, mergedInstructions, sections, vocabulary, activeOffTaxonomy)

        // ÉTAPE 6 : Assemblage Final
        val result = buildFinalResult(beautified, sections, cleaningResult.earlyDetectedCategory)

        // LOG FINAL DES MÉTA-DONNÉES EXTRAITES
        RecipeOcrParserLogger.logStep6Metadata(result, sections.selectedReaderType)

        return result
    }

    /**
     * Pré-extraction du temps de préparation depuis les badges 2D autonomes (ex: OcrTextLine("20", top=850, left=1282)).
     *
     * @param lines2D La liste des lignes de texte 2D nettoyées.
     * @return Le temps de préparation détecté sous forme de chaîne numérique (ex: "20"), ou null si aucun badge n'est trouvé.
     */
    internal fun isValidPrepTime(num: Int): Boolean {
        if (num < 5 || num > 180) return false
        if (num % 5 == 0) return true
        return num in setOf(12, 15, 30, 45, 60)
    }

    internal fun extractEarlyPrepTime(lines2D: List<OcrTextLine>): String? {
        if (lines2D.isEmpty()) return null
        val standaloneTimeLine = lines2D.firstOrNull { line2D ->
            val text = line2D.text.trim()
            val match = OcrRegexes.Metadata.STANDALONE_BADGE_TIME.find(text)
            if (match != null) {
                val num = match.groupValues[1].toInt()
                isValidPrepTime(num)
            } else false
        }
        return if (standaloneTimeLine != null) {
            val match = OcrRegexes.Metadata.STANDALONE_BADGE_TIME.find(standaloneTimeLine.text.trim())
            match!!.groupValues[1]
        } else {
            null
        }
    }

    /**
     * ÉTAPE 1 : Applique la correction orthographique et la normalisation sur chaque ligne scannée brute.
     *
     * @param rawLines La liste des lignes de texte brutes scannées.
     * @param repairs La liste des règles de réparation orthographique.
     * @return La liste des lignes corrigées et normalisées.
     */
    internal fun normalizeLines(rawLines: List<String>, repairs: List<String>): List<String> {
        val normalizedLines = rawLines.map { Ocr1Corrector.normalize(it, repairs) }
        RecipeOcrParserLogger.logStep1Normalized(normalizedLines)
        return normalizedLines
    }

    /**
     * ÉTAPE 2 : Supprime le bruit de scan, les publicités, les mots exclus et effectue la capture précoce des sources.
     *
     * @param normalizedLines La liste des lignes de texte corrigées et normalisées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return Le résultat du nettoyage [CleaningResult] contenant les lignes nettoyées et les sources détectées.
     */
    internal fun cleanLines(normalizedLines: List<String>, vocabulary: OcrVocabulary): CleaningResult {
        val cleaningResult = Ocr2Cleaner.cleanWithVocabulary(normalizedLines, vocabulary)
        RecipeOcrParserLogger.logStep2Cleaned(cleaningResult.cleanedLines)
        return cleaningResult
    }

    /**
     * ÉTAPE 3 : Effectue le tri spatial, l'extraction du titre et l'aiguillage de catégorisation vers les lecteurs de recettes.
     *
     * @param cleanedLines La liste des lignes nettoyées.
     * @param lines2D La liste des lignes de texte 2D avec coordonnées spatiales.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param activeOffTaxonomy La taxonomie Open Food Facts active.
     * @param earlyDetectedPrepTime Le temps de préparation pré-extrait (null si aucun).
     * @param earlyDetectedSources Les sources/marques pré-détectées lors du nettoyage.
     * @return L'objet [RawSections] contenant les sections brutes d'ingrédients, d'instructions et de métadonnées.
     */
    internal fun extractTitleAndCategorize(
        cleanedLines: List<String>,
        lines2D: List<OcrTextLine>,
        vocabulary: OcrVocabulary,
        activeOffTaxonomy: List<String>,
        earlyDetectedPrepTime: String?,
        earlyDetectedSources: List<String>
    ): RawSections {
        val spatiallySortedCleanedLines = if (lines2D.isNotEmpty()) {
            Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        } else {
            cleanedLines
        }

        val titleResult = Ocr3CategorizerTitleExtractor.extractTitle(spatiallySortedCleanedLines, vocabulary, lines2D, activeOffTaxonomy)
        val linesWithoutTitle = titleResult.cleanedLines
        Log.d(TAG, "[2.5] TITRE DÉTECTÉ: ${titleResult.title ?: "Aucun"}")

        val sections = Ocr3CategorizerRouter.routeAndCategorize(linesWithoutTitle, lines2D, spatiallySortedCleanedLines, vocabulary)

        if (sections.detectedPrepTime == null && earlyDetectedPrepTime != null) {
            sections.detectedPrepTime = earlyDetectedPrepTime
        }

        if (titleResult.title != null) {
            sections.detectedTitle = titleResult.title
        }
        if (sections.detectedSourceList.isEmpty() && earlyDetectedSources.isNotEmpty()) {
            sections.detectedSourceList.addAll(earlyDetectedSources)
        }
        RecipeOcrParserLogger.logStep3Categorized(
            titleResult.title, sections.rawIngredientsList, sections.rawInstructionsList, sections.selectedReaderType
        )

        return sections
    }

    /**
     * ÉTAPE 4 : Effectue la fusion des césures et continuations de lignes d'ingrédients et d'instructions via [Ocr4Merger].
     *
     * @param sections Les sections brutes issues de l'Étape 3.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param activeOffTaxonomy La taxonomie Open Food Facts active.
     * @return Une paire contenant la liste des ingrédients fusionnés et la liste des instructions fusionnées.
     */
    internal fun mergeSections(
        sections: RawSections,
        vocabulary: OcrVocabulary,
        activeOffTaxonomy: List<String>
    ): Pair<List<String>, List<String>> {
        val mergedIngredients = Ocr4Merger.mergeIngredients(
            rawIngredients = sections.rawIngredientsList,
            preparationModifiers = vocabulary.ingredientPreparationModifiers,
            commonIngredients = vocabulary.commonIngredientsNoQty,
            mandatoryComplements = vocabulary.mandatoryComplementIngredients,
            customConnectors = vocabulary.ingredientConnectors,
            saltOrigins = vocabulary.saltVarietyOrigins,
            pepperOrigins = vocabulary.pepperDeOriginItems,
            offTaxonomyList = activeOffTaxonomy
        )
        val mergedInstructions = Ocr4Merger.mergeInstructions(sections.rawInstructionsList)

        RecipeOcrParserLogger.logStep4Merged(activeOffTaxonomy.size, mergedIngredients, mergedInstructions)

        return Pair(mergedIngredients, mergedInstructions)
    }

    /**
     * ÉTAPE 5 : Applique les règles de beautification et de présentation finale via [Ocr5Beautifier].
     *
     * @param mergedIngredients La liste des ingrédients fusionnés.
     * @param mergedInstructions La liste des instructions fusionnées.
     * @param sections Les sections brutes de l'Étape 3.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param activeOffTaxonomy La taxonomie Open Food Facts active.
     * @return L'objet [BeautifiedSections] contenant les listes finalisées d'ingrédients, d'instructions, de vins et de sources.
     */
    internal fun beautifySections(
        mergedIngredients: List<String>,
        mergedInstructions: List<String>,
        sections: RawSections,
        vocabulary: OcrVocabulary,
        activeOffTaxonomy: List<String>
    ): BeautifiedSections {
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

        RecipeOcrParserLogger.logStep5Beautified(
            activeOffTaxonomy.size, sections.detectedTitle, finalIngredients, finalInstructions
        )

        return BeautifiedSections(finalIngredients, finalInstructions, finalWines, finalSources)
    }

    /**
     * ÉTAPE 6 : Mappe les métadonnées et la structure beautifiée en l'objet structuré final [RecipeOcrResult].
     *
     * @param beautified Les sections beautifiées d'ingrédients, d'instructions, de vins et de sources.
     * @param sections Les sections brutes d'Étape 3 contenant le titre, les temps et les métadonnées.
     * @param earlyDetectedCategory La catégorie d'ingrédient/recette pré-détectée lors du nettoyage.
     * @return L'objet [RecipeOcrResult] final reconstitué.
     */
    internal fun buildFinalResult(
        beautified: BeautifiedSections,
        sections: RawSections,
        earlyDetectedCategory: String?
    ): RecipeOcrResult {
        val finalTitle = Ocr5BeautifierTitle.beautifyTitle(sections.detectedTitle)
        val finalNutriScore = Ocr5Beautifier.beautifyNutriScore(sections.detectedNutriScore)

        if (finalTitle != null) {
            renameNutriScoreDebugFile(finalTitle) { java.io.File("/sdcard/Download") }
        }

        return RecipeOcrResult(
            title = finalTitle,
            category = earlyDetectedCategory,
            ingredients = beautified.finalIngredients.joinToString("\n"),
            instructions = beautified.finalInstructions.joinToString("\n"),
            wine = if (beautified.finalWines.isNotEmpty()) beautified.finalWines.joinToString(" ") else null,
            source = if (beautified.finalSources.isNotEmpty()) beautified.finalSources.joinToString(", ") else null,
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
    }

    internal fun renameNutriScoreDebugFile(
        finalTitle: String,
        downloadFolderProvider: () -> java.io.File
    ) {
        try {
            val downloadFolder = downloadFolderProvider()
            val oldFile = java.io.File(downloadFolder, "nutriscore_scanned_recipe.png")
            if (oldFile.exists()) {
                val normalizedTitle = OcrLevenshteinUtils.stripAccents(finalTitle).lowercase()
                val cleanSlug = normalizedTitle
                    .replace(OcrRegexes.Metadata.FILENAME_SLUG_SEPARATOR, "_")
                    .trim('_')
                val newFile = java.io.File(downloadFolder, "nutriscore_${cleanSlug}.png")
                oldFile.renameTo(newFile)
            }
        } catch (_: Exception) {
            // Non-critical file rename
        }
    }
}
