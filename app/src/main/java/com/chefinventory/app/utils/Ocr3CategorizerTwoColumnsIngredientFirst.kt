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
        val splitX = Ocr3CategorizerRouter.calculateDynamicSplitX(lines2D)
        val col1Lines2D = lines2D.filter { it.left < splitX }
        val col2Lines2D = lines2D.filter { it.left >= splitX }

        val col1InstructionTopLimit = findInstructionTopLimit(col1Lines2D, vocabulary, results)
        val col2InstructionTopLimit = findInstructionTopLimit(col2Lines2D, vocabulary, results)

        val candidates2D = extractIngredientCandidates(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary, results)

        val twoColsResult = Ocr3SpatialColumnClusteredGrouper.groupLinesByXColumns(candidates2D, vocabulary)
        val reorderedIngredientsStream = Ocr3SpatialColumnClusteredGrouper.assembleReordered1DStream(twoColsResult, vocabulary)
        val cleanedIngredientsStream = cleanIngredientStream(reorderedIngredientsStream, vocabulary)

        val reorderedInstructions = extractInstructionLines(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary, results)

        val instructionTopLimit = minOf(col1InstructionTopLimit, col2InstructionTopLimit)
        extractWineAndSources(lines2D, instructionTopLimit, vocabulary, results)
        results.rawIngredientsList.addAll(cleanedIngredientsStream)
        results.rawInstructionsList.addAll(reorderedInstructions)

        return results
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

        val splitX = Ocr3CategorizerRouter.calculateDynamicSplitX(lines2D)
        val col1Lines2D = lines2D.filter { it.left < splitX }
        val col2Lines2D = lines2D.filter { it.left >= splitX }

        val col1InstructionTopLimit = findInstructionTopLimit(col1Lines2D, vocabulary, results)
        val col2InstructionTopLimit = findInstructionTopLimit(col2Lines2D, vocabulary, results)

        val ingredientCandidates2D = extractIngredientCandidates(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary, results)

        val reordered1DLines = mutableListOf<String>()
        val sortedIngredients = sortTwoColumnsSpatially(ingredientCandidates2D)
        reordered1DLines.addAll(cleanIngredientStream(sortedIngredients, vocabulary))
        reordered1DLines.addAll(extractInstructionLines(lines2D, col1InstructionTopLimit, col2InstructionTopLimit, vocabulary, results))

        LogManager.d(TAG, "Reorder2DLines: ${ingredientCandidates2D.size} ingrédients 2D ré-ordonnés en 1D.")
        return reordered1DLines
    }

    /**
     * Évalue si la ligne contient des expressions de durée ou méta-données de temps
     * à partir des mots-clés XML (`ocr_time_header_keywords`) et des motifs de durée pré-compilés.
     */
    internal fun isTimeMetadataLine(
        cleanInstLine: String,
        lower: String,
        timeHeaderKeywords: List<String>
    ): Boolean {
        val hasTimeKeyword = timeHeaderKeywords.any { keyword ->
            val cleanKeyword = keyword.trim().lowercase()
            cleanKeyword.isNotEmpty() && OcrRegexes.getWholeWordPattern(cleanKeyword).containsMatchIn(lower)
        }
        if (hasTimeKeyword) return true
        if (OcrRegexes.Metadata.TIME_PREFIX.containsMatchIn(cleanInstLine)) return true
        return OcrRegexes.Metadata.TIME_SUFFIX.containsMatchIn(cleanInstLine)
    }

    /**
     * Évalue si une ligne nettoyée correspond à une consigne d'instruction.
     */
    internal fun isInstructionLineCandidate(
        cleanInstLine: String,
        results: RawSections = RawSections(),
        vocabulary: OcrVocabulary,
        line2D: OcrTextLine
    ): Boolean {
        val lower = cleanInstLine.lowercase()
        val tempResults = RawSections()
        val metaCheck = RecipeMetadataParser.extractMetadata(cleanInstLine, tempResults, vocabulary, line2D.bitmap, line2D.bounds)
        if (metaCheck.isPureMetadata) return false
        if (isTimeMetadataLine(cleanInstLine, lower, vocabulary.timeHeaderKeywords)) return false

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

        val splitX = Ocr3CategorizerRouter.calculateDynamicSplitX(lines2D)
        for (line2D in lines2D) {
            val correctedText = Ocr1Corrector.correct(line2D.text, repairs, vocabulary.ocrDiacriticRepairs)
            val metaResult = RecipeMetadataParser.extractMetadata(
                correctedText, results, vocabulary, line2D.bitmap, line2D.bounds
            )
            if (metaResult.isPureMetadata) continue
            val cleanText = metaResult.remainingLine.trim()

            val topLimit = if (line2D.left < splitX) col1InstructionTopLimit else col2InstructionTopLimit
            if (line2D.top >= topLimit - 30) continue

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
     * Assainit le flux 1D d'ingrédients du Lecteur 2 en filtrant les en-têtes résiduels,
     * les glyphes/bruits orphelins (ex: "OEE", "A, O") et les scories en fin de ligne.
     */
    internal fun cleanIngredientStream(
        rawIngredientsStream: List<String>,
        vocabulary: OcrVocabulary
    ): List<String> {
        val protectedHeaders = vocabulary.ocr1ProtectedIngredientsHeaders.map { it.lowercase().trim() }
        val noiseExclusions = vocabulary.ocrNoiseExclusions.map { it.lowercase().trim() }

        val cleanedList = mutableListOf<String>()

        for (line in rawIngredientsStream) {
            var trimmed = line.trim()
            if (trimmed.isBlank()) continue

            val lower = trimmed.lowercase().removeSuffix(":").removeSuffix(".").trim()

            // 1. Éliminer les en-têtes de section protégés ("INGRÉDIENTS", "COMPOSITION", "VOTRE MARCHÉ")
            val isHeader = protectedHeaders.any { header ->
                lower == header || lower.startsWith("$header ") || lower.startsWith("$header:")
            }
            if (isHeader) continue

            // 2. Éliminer le bruit non-alphanumérique ou les lettres/glyphes orphelines sans quantité (ex: "OEE", "A, O", "A.", "O")
            val cleanLetters = trimmed.replace(TextNormalizer.NON_LETTER, "").trim()
            val parsed = IngredientParser.parse(trimmed, vocabulary.culinaryMeasurementUnits)
            val hasQtyOrUnit = parsed.quantity != null || parsed.unit != null
            val isKnownIngredient = vocabulary.commonIngredientsNoQty.any { OcrRegexes.getWholeWordPattern(it).containsMatchIn(trimmed) } ||
                    vocabulary.mandatoryComplementIngredients.any { OcrRegexes.getWholeWordPattern(it).containsMatchIn(trimmed) }
            val hasNoiseGlyph = trimmed.contains("€") || trimmed.contains("Ô") || OcrTextUtils.isNonAlphanumericNoise(trimmed)
            val isOrphanGlyph = (cleanLetters.length <= 2 && !hasQtyOrUnit && !isKnownIngredient) || (hasNoiseGlyph && !hasQtyOrUnit && !isKnownIngredient)
            if (isOrphanGlyph) continue

            // 3. Éliminer les bruits OCR connus
            val isNoise = noiseExclusions.any { lower == it }
            if (isNoise) continue

            // 4. Purger les scories de fin de ligne (ex: "Poivre H" -> "Poivre", "Sel S" -> "Sel", "Sel St" -> "Sel") sauf les connecteurs suspendus ("de", "d'")
            val trailingWord = trimmed.split(TextNormalizer.MULTI_SPACES).last().lowercase().removeSuffix(".").trim()
            val hangingSet = vocabulary.hangingConnectors.map { it.lowercase().trim() }.toSet()
            if (trailingWord !in hangingSet) {
                trimmed = trimmed.replace(OcrRegexes.Ingredients.TRAILING_SHORT_OCR_NOISE, "").trim()
            }
            trimmed = Ocr3CategorizerIngredientDetector.cleanIngredientSemantics(trimmed, vocabulary.excludedOcrKeywords, vocabulary.ingredientSemanticExclusions)
            if (trimmed.isBlank()) continue

            cleanedList.add(trimmed)
        }

        return cleanedList
    }

    /**
     * Traite et extrait les recommandations de vins et les sources/établissements
     * présents dans la fiche 2D en les nettoyant via [Ocr3CategorizerWine] et [Ocr3CategorizerSource].
     */
    internal fun extractWineAndSources(
        lines2D: List<OcrTextLine>,
        instructionTopLimit: Int = Int.MAX_VALUE,
        vocabulary: OcrVocabulary,
        results: RawSections
    ) {
        val wineState = Ocr3CategorizerWine.WineState()
        val candidateLines = lines2D.filter { it.top < instructionTopLimit - 10 }

        for (line2D in candidateLines) {
            val text = Ocr1Corrector.correct(line2D.text, vocabulary.ocrSpellingRepairs, vocabulary.ocrDiacriticRepairs).trim()
            if (text.isBlank()) continue

            val containsAction = OcrInstructionUtils.hasActionVerb(text, vocabulary.stepActionKeywords)
            if (!containsAction) {
                Ocr3CategorizerWine.processWineLine(text, Ocr3Categorizer.SECTION_NONE, false, false, false, vocabulary, wineState)
            }

            if (!containsAction && (Ocr3CategorizerProperNameDetector.isLikelyProperNameOrSource(text, vocabulary) || Ocr3CategorizerSource.isSourceLine(text, vocabulary))) {
                val cleanedSource = Ocr3CategorizerSource.cleanSourceLine(text, vocabulary)
                if (cleanedSource.isNotBlank() && cleanedSource !in results.detectedSourceList) {
                    results.detectedSourceList.add(cleanedSource)
                }
            }
        }
        for (wine in wineState.detectedWineList) {
            if (wine !in results.detectedWineList) {
                results.detectedWineList.add(wine)
            }
        }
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
        vocabulary: OcrVocabulary,
        results: RawSections = RawSections()
    ): List<String> {
        return extractInstructionLines(lines2D, instructionTopLimit, instructionTopLimit, vocabulary, results)
    }

    internal fun extractInstructionLines(
        lines2D: List<OcrTextLine>,
        col1InstructionTopLimit: Int,
        col2InstructionTopLimit: Int,
        vocabulary: OcrVocabulary,
        results: RawSections = RawSections()
    ): List<String> {
        val instructionLines = mutableListOf<String>()
        val repairs = vocabulary.ocrSpellingRepairs

        val splitX = Ocr3CategorizerRouter.calculateDynamicSplitX(lines2D)
        val sorted2DLines = lines2D.filter { line2D ->
            val topLimit = if (line2D.left < splitX) col1InstructionTopLimit else col2InstructionTopLimit
            line2D.top >= topLimit - 30
        }.sortedBy { it.top }

        for (instLine in sorted2DLines) {
            val correctedInst = Ocr1Corrector.correct(instLine.text, repairs, vocabulary.ocrDiacriticRepairs).trim()
            val metaResult = RecipeMetadataParser.extractMetadata(
                correctedInst, results, vocabulary, instLine.bitmap, instLine.bounds
            )
            if (metaResult.isPureMetadata) continue
            val cleanInst = OcrInstructionUtils.stripSingleLeadingAlphaOrBulletPrefix(
                metaResult.remainingLine
            ).trim()
            if (cleanInst in OcrRegexes.Beautifier.BULLET_STRINGS) continue

            val lower = cleanInst.lowercase().removeSuffix(":").removeSuffix(".").trim()

            // 1. Filtrer les en-têtes d'instructions protégés ("INSTRUCTIONS", "PRÉPARATION", "MODE DE PRÉPARATION")
            val isInstructionHeader = vocabulary.ocr1ProtectedInstructionsHeaders.any { header ->
                val h = header.lowercase().trim()
                lower == h || lower == "$h:"
            }
            if (isInstructionHeader) continue

            // 2. Filtrer le bruit nutritionnel résiduel (les en-têtes NUTRITION_HEADER sont déjà filtrés par RecipeMetadataParser)
            val isNutritionLine = vocabulary.ocrNutritionTableKeywords.any { lower.contains(it.lowercase()) }
            if (isNutritionLine) continue

            // 3. Filtrer le bruit non-alphanumérique
            if (OcrTextUtils.isNonAlphanumericNoise(cleanInst)) continue

            instructionLines.add(cleanInst)
        }
        return instructionLines
    }
}
