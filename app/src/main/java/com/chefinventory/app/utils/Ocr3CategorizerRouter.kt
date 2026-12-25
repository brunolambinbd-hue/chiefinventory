package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Aiguilleur intelligent de l'Étape 3 du pipeline OCR :
 * Évalue la structure de la fiche de recette et oriente les lignes nettoyées vers l'un des 4 Lecteurs de Recettes :
 * 1. [Ocr3CategorizerOneColumnIngredientFirst] (Type 1 : une colonne, ingrédients d'abord)
 * 2. [Ocr3CategorizerTwoColumnsIngredientFirst] (Type 2 : deux colonnes d'ingrédients, positionnement 2D BoundingBox)
 * 3. [Ocr3CategorizerOneColumnOnlyInstructions] (Type 3 : une colonne, instructions seules)
 * 4. [Ocr3CategorizerOneColumnInstructionFirst] (Type 4 : une colonne, instructions en premier)
 */
object Ocr3CategorizerRouter {

    private const val TAG = "Ocr3CategorizerRouter"

    /**
     * Énumération représentative des 4 Lecteurs de Recettes supportés par le pipeline OCR Étape 3.
     */
    enum class ReaderType {
        /** Lecteur 1 : Recette en une colonne avec Ingrédients en premier. */
        ONE_COLUMN_INGREDIENT_FIRST,

        /** Lecteur 2 : Recette avec deux colonnes d'Ingrédients en premier (Positionnement 2D BoundingBox). */
        TWO_COLUMNS_INGREDIENT_FIRST,

        /** Lecteur 3 : Recette en une colonne avec Instructions seules (Ingrédients implicites extraits). */
        ONE_COLUMN_ONLY_INSTRUCTIONS,

        /** Lecteur 4 : Recette en une colonne avec Instructions en premier (Ingrédients tout en bas). */
        ONE_COLUMN_INSTRUCTION_FIRST
    }

    /**
     * Analyse la typologie de la recette et route les lignes vers le lecteur de recettes approprié.
     *
     * @param linesWithoutTitle La liste des lignes nettoyées sans le titre.
     * @param lines2D La liste des lignes 2D scannées avec coordonnées BoundingBox.
     * @param cleanedLines La liste initiale des lignes nettoyées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return L'objet [RawSections] alimenté par le lecteur sélectionné.
     */
    fun routeAndCategorize(
        linesWithoutTitle: List<String>,
        lines2D: List<OcrTextLine>,
        cleanedLines: List<String>,
        vocabulary: OcrVocabulary
    ): RawSections {
        val (readerType, lines2DWithoutTitle) = evaluateReaderType(linesWithoutTitle, lines2D, vocabulary)

        val logName = when (readerType) {
            ReaderType.ONE_COLUMN_ONLY_INSTRUCTIONS -> "3️⃣ Ocr3CategorizerOneColumnOnlyInstructions (Type 3 : 1 Colonne - Instructions Seules)"
            ReaderType.ONE_COLUMN_INSTRUCTION_FIRST -> "4️⃣ Ocr3CategorizerOneColumnInstructionFirst (Type 4 : 1 Colonne - Instructions en Premier)"
            ReaderType.TWO_COLUMNS_INGREDIENT_FIRST -> "2️⃣ Ocr3CategorizerTwoColumnsIngredientFirst (Type 2 : 2 Colonnes d'Ingrédients en Premier 2D)"
            ReaderType.ONE_COLUMN_INGREDIENT_FIRST -> "1️⃣ Ocr3CategorizerOneColumnIngredientFirst (Type 1 : 1 Colonne - Ingrédients en Premier)"
        }
        LogManager.d(TAG, "[3] ➔ LECTEUR SÉLECTIONNÉ : $logName")

        val sections = when (readerType) {
            ReaderType.ONE_COLUMN_ONLY_INSTRUCTIONS ->
                Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(linesWithoutTitle, vocabulary)

            ReaderType.ONE_COLUMN_INSTRUCTION_FIRST ->
                Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(linesWithoutTitle, vocabulary, cleanedLines)

            ReaderType.TWO_COLUMNS_INGREDIENT_FIRST ->
                Ocr3CategorizerTwoColumnsIngredientFirst.categorize(lines2DWithoutTitle, vocabulary)

            ReaderType.ONE_COLUMN_INGREDIENT_FIRST ->
                Ocr3CategorizerOneColumnIngredientFirst.categorize(linesWithoutTitle, vocabulary)
        }
        sections.selectedReaderType = logName
        return sections
    }

    /**
     * Évalue de manière isolée et découpée le type de lecteur de recette parmi les quatre lecteurs disponibles.
     *
     * @param linesWithoutTitle La liste des lignes nettoyées sans le titre.
     * @param lines2D La liste des lignes 2D scannées avec coordonnées BoundingBox.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return La paire contenant le [ReaderType] sélectionné et la liste filtrée des lignes 2D sans le titre.
     */
    internal fun evaluateReaderType(
        linesWithoutTitle: List<String>,
        lines2D: List<OcrTextLine>,
        vocabulary: OcrVocabulary
    ): Pair<ReaderType, List<OcrTextLine>> {
        val repairs = vocabulary.ocrSpellingRepairs

        val isInstructionFirst = Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(linesWithoutTitle, vocabulary)

        val titleLines2D = lines2D.filter { line2D ->
            val cleanText = Ocr1Corrector.correct(line2D.text, repairs).trim().lowercase()
            isTitleCandidateLine(cleanText, linesWithoutTitle)
        }

        val lines2DWithoutTitleRaw = align2DLinesWithCleanedLines(
            lines2D = lines2D,
            linesWithoutTitle = linesWithoutTitle,
            titleLines2D = titleLines2D,
            repairs = repairs,
            diacriticRepairs = vocabulary.ocrDiacriticRepairs
        )

        val splitX = calculateDynamicSplitX(lines2DWithoutTitleRaw)
        val col1Lines2D = lines2DWithoutTitleRaw.filter { it.left in 1..<splitX }
        val col2Lines2D = lines2DWithoutTitleRaw.filter { it.left >= splitX }

        val (col1HasIngredients, col1HasStrongIngredients) = evaluateColumnIngredientSignal(col1Lines2D, vocabulary)
        val (col2HasIngredients, _) = evaluateColumnIngredientSignal(col2Lines2D, vocabulary)
        val col2HasInstructions = col2Lines2D.any { line ->
            OcrInstructionUtils.hasActionVerb(line.text, vocabulary.stepActionKeywords)
        }
        val isTwoIngredientColumns = col1HasIngredients && col2HasIngredients
        val isLeftIngredientsRightInstructions = col1HasStrongIngredients && col2HasInstructions
        val isTrueTwoColumns = col1Lines2D.isNotEmpty() && col2Lines2D.isNotEmpty() &&
            (isTwoIngredientColumns || isLeftIngredientsRightInstructions)

        if (!isTrueTwoColumns) {
            val isOnlyInstructions = Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithoutTitle, vocabulary)
            if (isOnlyInstructions) return Pair(ReaderType.ONE_COLUMN_ONLY_INSTRUCTIONS, lines2DWithoutTitleRaw)

            if (isInstructionFirst) return Pair(ReaderType.ONE_COLUMN_INSTRUCTION_FIRST, lines2DWithoutTitleRaw)
        }

        val hasIngredientsHeader = vocabulary.ocr1ProtectedIngredientsHeaders.any { header ->
            val cleanHeader = header.trim().lowercase()
            linesWithoutTitle.any { line ->
                val lowerLine = line.trim().lowercase().removeSuffix(":").removeSuffix(".")
                lowerLine == cleanHeader || lowerLine.startsWith("$cleanHeader ") || lowerLine.startsWith("$cleanHeader:")
            }
        }

        val col1Lines = lines2DWithoutTitleRaw.filter { it.left < splitX }
        val otherLines = lines2DWithoutTitleRaw.filter { it.left >= splitX }
        val sortedCol1Lines = Ocr2DSpatialLayoutSorter.sortSpatially(col1Lines)
        val lines2DWithoutTitle = sortedCol1Lines + otherLines

        val isReal2DScan = lines2DWithoutTitle.any { is2DLine(it) }
        val isTwoColumns = !hasIngredientsHeader && isReal2DScan && isTrueTwoColumns

        val selectedType = if (isTwoColumns) ReaderType.TWO_COLUMNS_INGREDIENT_FIRST else ReaderType.ONE_COLUMN_INGREDIENT_FIRST
        return Pair(selectedType, lines2DWithoutTitleRaw)
    }

    /**
     * Calcule dynamiquement le seuil de séparation X (splitX) entre la Colonne Gauche et la Colonne Droite
     * d'après les coordonnées BoundingBox 2D réelles des lignes [lines2D].
     *
     * @param lines2D La liste des lignes 2D scannées.
     * @return La valeur de seuil X (splitX) adaptée à la largeur active de la page.
     */
    fun calculateDynamicSplitX(lines2D: List<OcrTextLine>): Int {
        if (lines2D.isEmpty()) return 450
        val minLeft = lines2D.fold(Int.MAX_VALUE) { min, line -> if (line.left in 1..<min) line.left else min }
        val maxRight = lines2D.fold(Int.MIN_VALUE) { max, line -> if (line.right > max) line.right else max }
        val activeWidth = maxRight - minLeft
        if (activeWidth <= 0) return 450

        val rightColCandidate = lines2D.filter { it.left > minLeft + (activeWidth * 0.30).toInt() }.minByOrNull { it.left }
        return if (rightColCandidate != null) {
            (minLeft + rightColCandidate.left) / 2
        } else {
            minLeft + activeWidth / 2
        }
    }

    private fun is2DLine(line: OcrTextLine): Boolean =
        (line.right > 300) or (line.left > 300) or (line.bottom > 300)

    /**
     * Évalue si une colonne 2D contient des ingrédients avant le début de ses instructions.
     *
     * @return Paire `(hasAnyIngredient, hasStrongIngredient)` où `hasStrongIngredient` exige un signal explicite
     * d'ingrédient (quantité/unité, ingrédient commun ou complément/sel) sans repli permissif sur `text.length <= 15`.
     */
    internal fun evaluateColumnIngredientSignal(
        columnLines: List<OcrTextLine>,
        vocabulary: OcrVocabulary
    ): Pair<Boolean, Boolean> {
        val tempResults = RawSections()
        val instructionHeaders = vocabulary.ocr1ProtectedInstructionsHeaders.map { it.lowercase().trim() }
        var hasAnyIngredient = false
        var hasStrongIngredient = false
        for (line in columnLines.sortedBy { it.top }) {
            val text = line.text.trim()
            if (text.isBlank()) continue
            val lower = text.lowercase()
            if (lower.contains("marché") || lower.contains("marche") || lower.contains("mardh") || lower.contains("budget") || lower.contains("prix") || lower.contains("facile")) {
                continue
            }
            val meta = RecipeMetadataParser.extractMetadata(text, tempResults, vocabulary, line.bitmap, line.bounds)
            if (meta.isPureMetadata) continue

            val cleanLowerHeader = lower.removeSuffix(":").removeSuffix(".").trim()
            val isInstructionHeader = instructionHeaders.any { h ->
                cleanLowerHeader == h || cleanLowerHeader.startsWith("$h ") || cleanLowerHeader.startsWith("$h:")
            }
            val isStepNumber = Regex("^\\s*\\d{1,2}\\s*[.)\\-]").containsMatchIn(text)
            val hasAction = OcrInstructionUtils.hasActionVerb(text, vocabulary.stepActionKeywords)
            if (isInstructionHeader || isStepNumber || hasAction) {
                break
            }

            val parsed = IngredientParser.parse(text, vocabulary.culinaryMeasurementUnits)
            val hasQtyOrUnit = parsed.quantity != null || parsed.unit != null
            val isCommon = vocabulary.commonIngredientsNoQty.any { Regex("(?i)\\b${Regex.escape(it)}\\b").containsMatchIn(text) }
            val isComplementOrSalt = vocabulary.mandatoryComplementIngredients.any { Regex("(?i)\\b${Regex.escape(it)}\\b").containsMatchIn(text) } ||
                vocabulary.saltVarietyOrigins.any { Regex("(?i)\\b${Regex.escape(it)}\\b").containsMatchIn(text) }

            if (hasQtyOrUnit || isCommon || isComplementOrSalt) {
                hasStrongIngredient = true
                hasAnyIngredient = true
                break
            }
            if (text.length <= 15) {
                hasAnyIngredient = true
            }
        }
        return Pair(hasAnyIngredient, hasStrongIngredient)
    }

    /**
     * Aligne les lignes 2D [lines2D] sur [linesWithoutTitle] en 2 passes 1-à-1 (correspondances exactes d'abord,
     * puis correspondances partielles sur les cibles restantes) afin qu'une ligne de titre retirée (ex : `"FONDUE"`)
     * ne puisse jamais réutiliser et dupliquer une ligne déjà appariée (ex : `"FONDUE EE *"`).
     */
    internal fun align2DLinesWithCleanedLines(
        lines2D: List<OcrTextLine>,
        linesWithoutTitle: List<String>,
        titleLines2D: List<OcrTextLine>,
        repairs: List<String>,
        diacriticRepairs: List<String>
    ): List<OcrTextLine> {
        if (lines2D.isEmpty() || linesWithoutTitle.isEmpty()) return emptyList()

        val targetLowers = linesWithoutTitle.map { OcrLevenshteinUtils.stripAccents(it.trim().lowercase()) }
        val availableTargets = linesWithoutTitle.indices.toMutableSet()
        val matchedTextByIndex = arrayOfNulls<String>(lines2D.size)
        val cleanLowers = lines2D.map { line2D ->
            val correctedText = Ocr1Corrector.correct(line2D.text, repairs, diacriticRepairs).trim()
            OcrLevenshteinUtils.stripAccents(correctedText.lowercase())
        }
        val isExcludedTitle = lines2D.map { line2D ->
            titleLines2D.any { tLine -> tLine.text.trim().equals(line2D.text.trim(), ignoreCase = true) }
        }

        // Passe 1 : correspondances exactes prioritaires (consommation 1-à-1)
        for (i in lines2D.indices) {
            if (isExcludedTitle[i]) continue
            val cleanLower = cleanLowers[i]
            val exactIdx = availableTargets.firstOrNull { idx -> targetLowers[idx] == cleanLower }
            if (exactIdx != null) {
                matchedTextByIndex[i] = linesWithoutTitle[exactIdx]
                availableTargets.remove(exactIdx)
            }
        }

        // Passe 2 : correspondances partielles uniquement sur les cibles non encore consommées
        for (i in lines2D.indices) {
            if (isExcludedTitle[i] || matchedTextByIndex[i] != null) continue
            val cleanLower = cleanLowers[i]
            if (cleanLower.isBlank()) continue
            val partialIdx = availableTargets.firstOrNull { idx ->
                val targetLower = targetLowers[idx]
                targetLower.isNotBlank() && (targetLower.contains(cleanLower) || cleanLower.contains(targetLower))
            }
            if (partialIdx != null) {
                matchedTextByIndex[i] = linesWithoutTitle[partialIdx]
                availableTargets.remove(partialIdx)
            }
        }

        return lines2D.mapIndexedNotNull { i, line2D ->
            val matched = matchedTextByIndex[i]
            if (matched != null) line2D.copy(text = matched) else null
        }
    }

    /**
     * Determines atomically whether a normalized line [cleanText] is a title candidate excluded from [linesWithoutTitle].
     *
     * @param cleanText Normalized lowercase text line to test.
     * @param linesWithoutTitle Cleaned recipe lines excluding the title.
     * @return `true` if [cleanText] is non-blank and does not match or overlap any line in [linesWithoutTitle].
     */
    internal fun isTitleCandidateLine(
        cleanText: String,
        linesWithoutTitle: List<String>
    ): Boolean {
        return cleanText.isNotBlank() && linesWithoutTitle.none { target ->
            val targetLower = target.trim().lowercase()
            targetLower.contains(cleanText) || cleanText.contains(targetLower)
        }
    }
}
