package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Lecteur 2 (Catégoriseur 2 Colonnes - Ingrédients en Premier) du pipeline OCR :
 * Traitement spatial 2D (BoundingBox) des fiches de recettes à 2 colonnes d'ingrédients en premier (ex: Soupe verte aux légumes).
 *
 * Responsabilités :
 * - Utiliser intensivement le positionnement BoundingBox 2D (`left`, `top`, `right`, `bottom`).
 * - Ré-ordonner la Colonne 1 (Gauche) puis la Colonne 2 (Droite).
 * - Déléguer 100% de la catégorisation d'ingrédients au moteur 1D [Ocr3CategorizerOneColumnIngredientFirst.categorize] (0 duplication).
 */
object Ocr3CategorizerTwoColumnsIngredientFirst {

    private const val TAG = "Ocr3CategorizerTwoColumnsIngredientFirst"

    /**
     * Catégorise une recette à 2 colonnes d'ingrédients en ré-ordonnant géométriquement les lignes 2D,
     * puis en déléguant la catégorisation d'ingrédients au moteur 1D [Ocr3CategorizerOneColumnIngredientFirst].
     *
     * @param lines2D La liste des lignes 2D scannées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return L'objet [RawSections] alimenté par le résultat ré-ordonné.
     */
    fun categorize(lines2D: List<OcrTextLine>, vocabulary: OcrVocabulary): RawSections {
        val results = RawSections()
        val col1Lines2D = lines2D.filter { it.left < 450 }
        val col2Lines2D = lines2D.filter { it.left >= 450 }

        val col1InstructionTopLimit = findInstructionTopLimit(col1Lines2D, vocabulary, results)
        val col2InstructionTopLimit = findInstructionTopLimit(col2Lines2D, vocabulary, results)

        val candidates2D = extractIngredientCandidates(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary, results)

        val twoColsResult = Ocr3SpatialColumnClusteredGrouper.groupLinesByXColumns(candidates2D, vocabulary)
        val reorderedIngredientsStream = Ocr3SpatialColumnClusteredGrouper.assembleReordered1DStream(twoColsResult, vocabulary)

        val reorderedInstructions = extractInstructionLines(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary)

        val fullStream = reorderedIngredientsStream + reorderedInstructions
        val finalSections = Ocr3CategorizerOneColumnIngredientFirst.categorizeDirect(fullStream, vocabulary)

        if (finalSections.detectedNutriScore == null) finalSections.detectedNutriScore = results.detectedNutriScore
        if (finalSections.detectedPrepTime == null) finalSections.detectedPrepTime = results.detectedPrepTime
        if (finalSections.detectedCookTime == null) finalSections.detectedCookTime = results.detectedCookTime
        if (finalSections.detectedRestingTime == null) finalSections.detectedRestingTime = results.detectedRestingTime
        if (finalSections.detectedServings == null) finalSections.detectedServings = results.detectedServings
        if (finalSections.detectedKcal == null) finalSections.detectedKcal = results.detectedKcal
        if (finalSections.detectedDifficulty == null) finalSections.detectedDifficulty = results.detectedDifficulty
        if (finalSections.detectedPriceRating == null) finalSections.detectedPriceRating = results.detectedPriceRating
        if (finalSections.detectedNutritionInfo == null) finalSections.detectedNutritionInfo = results.detectedNutritionInfo

        return finalSections
    }

    /**
     * Reconstitue une liste 1D propre et ré-ordonnée (Colonne 1 Gauche, Colonne 2 Droite, Instructions)
     * en réutilisant les fonctions d'ingrédients et de méta-données existantes.
     *
     * @param lines2D La liste des lignes 2D nettoyées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param results L'objet [RawSections] alimenté avec les méta-données extraites.
     * @return La liste 1D de lignes ré-ordonnées prête pour [Ocr3CategorizerOneColumnIngredientFirst.categorize].
     */
    fun reorder2DLines(
        lines2D: List<OcrTextLine>,
        vocabulary: OcrVocabulary,
        results: RawSections
    ): List<String> {
        if (lines2D.isEmpty()) return emptyList()

        val col1Lines2D = lines2D.filter { it.left < 450 }
        val col2Lines2D = lines2D.filter { it.left >= 450 }

        val col1InstructionTopLimit = findInstructionTopLimit(col1Lines2D, vocabulary, results)
        val col2InstructionTopLimit = findInstructionTopLimit(col2Lines2D, vocabulary, results)

        val ingredientCandidates2D = extractIngredientCandidates(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary, results)

        val reordered1DLines = mutableListOf<String>()
        reordered1DLines.addAll(sortTwoColumnsSpatially(ingredientCandidates2D))
        reordered1DLines.addAll(extractInstructionLines(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary))

        LogManager.d(TAG, "Reorder2DLines: ${ingredientCandidates2D.size} ingrédients 2D ré-ordonnés en 1D.")
        return reordered1DLines
    }

    /**
     * Évalue si la ligne contient des expressions de durée ou méta-données de temps.
     */
    internal fun isTimeMetadataLine(cleanInstLine: String, lower: String): Boolean {
        if (lower.contains("cuisson")) return true
        if (lower.contains("préparation")) return true
        if (lower.contains("preparation")) return true
        if (OcrRegexes.Metadata.TIME_PREFIX.containsMatchIn(cleanInstLine)) return true
        return OcrRegexes.Metadata.TIME_SUFFIX.containsMatchIn(cleanInstLine)
    }

    /**
     * Évalue si une ligne nettoyée correspond à une consigne d'instruction.
     */
    internal fun isInstructionLineCandidate(
        cleanInstLine: String,
        results: RawSections,
        vocabulary: OcrVocabulary,
        line2D: OcrTextLine
    ): Boolean {
        val lower = cleanInstLine.lowercase()
        val metaCheck = RecipeMetadataParser.extractMetadata(cleanInstLine, results, vocabulary, line2D.bitmap, line2D.bounds)
        if (metaCheck.isPureMetadata) return false
        if (isTimeMetadataLine(cleanInstLine, lower)) return false

        val instructionHeaders = vocabulary.ocr1ProtectedInstructionsHeaders.map { it.lowercase().trim() }
        if (instructionHeaders.any { lower.startsWith(it) }) return true
        if (OcrInstructionUtils.hasStartVerb(cleanInstLine, vocabulary.stepStartVerbs)) return true

        if (cleanInstLine.length <= 20) return false
        return OcrInstructionUtils.hasActionVerb(cleanInstLine, vocabulary.stepActionKeywords)
    }

    /**
     * Pré-analyse dynamique de la position 2D de la première consigne d'instruction (0 seuil hardcodé).
     *
     * @param lines2D La liste des lignes 2D scannées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param results L'objet [RawSections] alimenté avec les méta-données.
     * @return La coordonnée Y 'top' de la première ligne d'instruction détectée, ou [Int.MAX_VALUE] si aucune.
     */
    internal fun findInstructionTopLimit(
        lines2D: List<OcrTextLine>,
        vocabulary: OcrVocabulary,
        results: RawSections
    ): Int {
        val repairs = vocabulary.ocrSpellingRepairs

        val firstInstructionLine = lines2D.firstOrNull { line ->
            val trimmed = Ocr1Corrector.correct(line.text, repairs, vocabulary.ocrDiacriticRepairs).trim()
            val cleanInstLine = OcrInstructionUtils.stripSingleLeadingAlphaOrBulletPrefix(trimmed)
            isInstructionLineCandidate(cleanInstLine, results, vocabulary, line)
        }

        return firstInstructionLine?.top ?: Int.MAX_VALUE
    }

    /**
     * Traitement et extraction des candidats d'ingrédients situés au-dessus de la limite d'instruction.
     *
     * @param lines2D La liste des lignes 2D scannées.
     * @param instructionTopLimit La limite d'altitude Y haute des instructions.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param results L'objet [RawSections] alimenté avec les méta-données.
     * @return La liste nettoyée des lignes d'ingrédients 2D candidates.
     */
    internal fun extractIngredientCandidates(
        lines2D: List<OcrTextLine>,
        instructionTopLimit: Int,
        vocabulary: OcrVocabulary,
        results: RawSections
    ): List<OcrTextLine> {
        return extractIngredientCandidates(lines2D, instructionTopLimit, instructionTopLimit, vocabulary, results)
    }

    internal fun extractIngredientCandidates(
        lines2D: List<OcrTextLine>,
        col1InstructionTopLimit: Int,
        col2InstructionTopLimit: Int,
        vocabulary: OcrVocabulary,
        results: RawSections
    ): List<OcrTextLine> {
        val ingredientCandidates2D = mutableListOf<OcrTextLine>()
        val repairs = vocabulary.ocrSpellingRepairs

        for (line2D in lines2D) {
            val correctedText = Ocr1Corrector.correct(line2D.text, repairs, vocabulary.ocrDiacriticRepairs)
            val metaResult = RecipeMetadataParser.extractMetadata(
                correctedText, results, vocabulary, line2D.bitmap, line2D.bounds
            )
            val cleanText = metaResult.remainingLine.ifBlank { correctedText }.trim()

            val topLimit = if (line2D.left < 450) col1InstructionTopLimit else col2InstructionTopLimit
            if (line2D.top >= topLimit - 30) continue
            if (cleanText.isEmpty()) continue
            if (metaResult.isPureMetadata) continue

            ingredientCandidates2D.add(line2D.copy(text = cleanText))
        }
        return ingredientCandidates2D
    }

    /**
     * Regroupement et tri spatial 2D des 2 colonnes d'ingrédients (Colonne 1 Gauche puis Colonne 2 Droite).
     *
     * @param ingredientCandidates2D La liste des lignes d'ingrédients 2D candidates.
     * @return La liste 1D ordonnée des lignes d'ingrédients (Colonne 1 puis Colonne 2).
     */
    internal fun sortTwoColumnsSpatially(ingredientCandidates2D: List<OcrTextLine>): List<String> {
        return sortTwoColumnsSpatiallyByClusterAndSignature(ingredientCandidates2D)
    }

    /**
     * Regroupe et trie spatialement les colonnes d'ingrédients 2D en combinant le clustering X (Axe horizontal)
     * et la signature de contenu XML pour séparer déterministement la Colonne 1 (Gauche) et la Colonne 2 (Droite).
     *
     * @param ingredientCandidates2D La liste des lignes 2D d'ingrédients candidates.
     * @return La liste 1D ordonnée des lignes (Colonne 1 Gauche puis Colonne 2 Droite).
     */
    internal fun sortTwoColumnsSpatiallyByClusterAndSignature(
        ingredientCandidates2D: List<OcrTextLine>
    ): List<String> {
        if (ingredientCandidates2D.isEmpty()) return emptyList()

        val twoColumnsResult = Ocr3SpatialColumnClusteredGrouper.groupLinesByXColumns(ingredientCandidates2D)

        val reordered = mutableListOf<String>()
        for (col1Line in twoColumnsResult.columnLeft) {
            reordered.add(col1Line.text.trim())
        }
        for (col2Line in twoColumnsResult.columnRight) {
            reordered.add(col2Line.text.trim())
        }
        return reordered
    }

    /**
     * Collecte et nettoyage des lignes d'instructions situées au-dessous de la limite d'instruction.
     *
     * @param lines2D La liste des lignes 2D scannées.
     * @param instructionTopLimit La limite d'altitude Y haute des instructions.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return La liste des consignes d'instructions nettoyées ordonnées par altitude.
     */
    internal fun extractInstructionLines(
        lines2D: List<OcrTextLine>,
        instructionTopLimit: Int,
        vocabulary: OcrVocabulary
    ): List<String> {
        return extractInstructionLines(lines2D, instructionTopLimit, instructionTopLimit, vocabulary)
    }

    internal fun extractInstructionLines(
        lines2D: List<OcrTextLine>,
        col1InstructionTopLimit: Int,
        col2InstructionTopLimit: Int,
        vocabulary: OcrVocabulary
    ): List<String> {
        val instructionLines = mutableListOf<String>()
        val repairs = vocabulary.ocrSpellingRepairs

        val col1InstLines = lines2D.filter { it.left < 450 && it.top >= col1InstructionTopLimit - 30 }.sortedBy { it.top }
        val col2InstLines = lines2D.filter { it.left >= 450 && it.top >= col2InstructionTopLimit - 30 }.sortedBy { it.top }
        val sorted2DLines = col1InstLines + col2InstLines

        for (instLine in sorted2DLines) {
            val correctedInst = Ocr1Corrector.correct(instLine.text, repairs, vocabulary.ocrDiacriticRepairs).trim()
            val cleanInst = OcrInstructionUtils.stripSingleLeadingAlphaOrBulletPrefix(correctedInst)
            if (cleanInst.isBlank()) continue
            if (cleanInst in OcrRegexes.Beautifier.BULLET_STRINGS) continue

            instructionLines.add(cleanInst)
        }
        return instructionLines
    }
}
