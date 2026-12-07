package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Lecteur 3 (Catégoriseur 1 Colonne - Instructions Seules) du pipeline OCR :
 * Traitement des recettes en 1 colonne contenant uniquement des consignes d'instructions fluides (sans section d'ingrédients dédiée).
 *
 * Responsabilités :
 * - Conserver 100% du texte de préparation fluide et intact dans [RawSections.rawInstructionsList].
 * - Extraire les ingrédients implicites (quantités + noms d'aliments) contenus dans le texte des consignes
 *   pour alimenter [RawSections.rawIngredientsList] afin d'indexer la recette pour le moteur de recherche par garde-manger.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr3CategorizerOneColumnOnlyInstructions {
    private const val TAG = "Ocr3CategorizerOneColumnOnlyInstructions"

    private val STEP_NUMBER_REGEX = Regex("^\\d{1,2}(?:\\s+[\\p{Lu}]|[.)\\-])")

    internal fun isNarrativeMetaLine(line: String, lower: String, metaPrefixes: List<String>): Boolean {
        if (OcrRegexes.Metadata.TIME_COMBINED.containsMatchIn(line)) return true
        if (OcrRegexes.Metadata.TIME_PREFIX.containsMatchIn(line)) return true
        if (OcrRegexes.Metadata.TIME_SUFFIX.containsMatchIn(line)) return true
        if (lower.contains("cuisson")) return true
        if (lower.contains("préparation")) return true
        if (lower.contains("preparation")) return true
        if (OcrRegexes.Metadata.DIFFICULTY.containsMatchIn(line)) return true
        if (OcrRegexes.Metadata.SERVINGS.containsMatchIn(line)) return true
        if (OcrRegexes.Metadata.KCAL.containsMatchIn(line)) return true
        if (OcrRegexes.Metadata.NUTRI_SCORE.containsMatchIn(line)) return true
        if (metaPrefixes.any { lower.startsWith(it) }) return true
        return lower.startsWith("pour ")
    }

    internal fun isNutritionTableLine(
        lower: String,
        vocabulary: OcrVocabulary = OcrVocabularyLoader.loadFromProjectResources()
    ): Boolean {
        val keywords = vocabulary.ocrNutritionTableKeywords
        return keywords.any { lower.contains(it.lowercase()) }
    }

    internal fun isFirstInstructionCandidate(
        line: String,
        lower: String,
        metaPrefixes: List<String>,
        vocabulary: OcrVocabulary
    ): Boolean {
        if (lower == "pour") return false
        if (metaPrefixes.any { lower.startsWith(it) }) return false
        if (Ocr3CategorizerProperNameDetector.isLikelyProperNameOrSource(line, vocabulary)) return false
        if (vocabulary.excludedOcrKeywords.any { it.equals(line.trim(), ignoreCase = true) }) return false

        if (OcrInstructionUtils.hasActionVerb(line, vocabulary.stepActionKeywords)) return true
        if (Ocr3CategorizerInstructionTriggerDetector.hasInstructionTrigger(line, vocabulary.instructionSwitchKeywords)) return true
        if (STEP_NUMBER_REGEX.containsMatchIn(line)) return true
        val firstChar = line.firstOrNull()
        return firstChar == '•' || firstChar == '-'
    }

    /**
     * Détermine si la fiche scannée contient un en-tête d'ingrédients explicite ("INGRÉDIENTS", "COMPOSITION").
     *
     * @param lines La liste des lignes de texte scannées nettoyées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` si un en-tête d'ingrédients explicite est présent, `false` sinon.
     */
    internal fun hasExplicitIngredientHeader(lines: List<String>, vocabulary: OcrVocabulary): Boolean {
        for (line in lines) {
            val lower = line.lowercase().trim()
            if (vocabulary.ocr1ProtectedIngredientsHeaders.any { lower.contains(it.lowercase()) }) {
                return true
            }
        }
        return false
    }
    /**
     * Détermine si la fiche scannée contient un en-tête d'instructions ET un ingrédient quantifié (Incompatibilité Type 1).
     *
     * @param lines La liste des lignes de texte scannées nettoyées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` si un conflit d'en-tête d'instructions et d'ingrédient quantifié est présent, `false` sinon.
     */
    internal fun hasType1InstructionHeaderConflict(lines: List<String>, vocabulary: OcrVocabulary): Boolean {
        var hasInstructionHeader = false
        for (line in lines) {
            val lower = line.lowercase().trim().trimEnd(':', '.')
            if (vocabulary.ocr1ProtectedInstructionsHeaders.any { lower.startsWith(it.lowercase()) }) {
                if (vocabulary.durationUnits.none { lower.contains(it.lowercase()) }) {
                    hasInstructionHeader = true
                    break
                }
            }
        }

        if (!hasInstructionHeader) return false

        val durationUnits = vocabulary.durationUnits.map { it.lowercase() }.toSet()
        val durationEndings = vocabulary.timeHeaderKeywords.map { " ${it.trim().lowercase()}" }

        for (line in lines) {
            val parsed = IngredientParser.parse(line, vocabulary.culinaryMeasurementUnits)
            if (parsed.quantity != null && parsed.name.isNotEmpty()) {
                val unit = parsed.unit
                if (unit != null) {
                    val unitLower = unit.lowercase().trim()
                    if (durationUnits.contains(unitLower)) {
                        continue
                    }
                }

                val isDurationByEnding = durationEndings.any { line.endsWith(it, ignoreCase = true) }
                if (!isDurationByEnding) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Détermine si la fiche scannée contient un bloc d'ingrédients du bas de type "POUR X PERSONNES" (Incompatibilité Type 4 Inversé).
     *
     * @param lines La liste des lignes de texte scannées nettoyées.
     * @return `true` si un bloc d'ingrédients du bas est présent, `false` sinon.
     */
    internal fun hasBottomIngredientListConflict(
        lines: List<String>,
        vocabulary: OcrVocabulary = OcrVocabularyLoader.loadFromProjectResources()
    ): Boolean {
        val maxIndex = lines.size - 1
        var i = 2
        while (i <= maxIndex) {
            val lower = lines[i].lowercase().trim()
            if (!isNutritionTableLine(lower, vocabulary)) {
                val nextLower = if (i + 1 < lines.size) lines[i + 1].lowercase().trim() else ""
                if (lower.contains("pour") && lower.contains("personnes")) {
                    return true
                }
                if (lower == "pour" && nextLower.contains("personnes")) {
                    return true
                }
            }
            i++
        }
        return false
    }

    /**
     * Détermine si la fiche scannée contient un en-tête d'ingrédients explicite, un conflit Type 1 (en-tête d'instructions + ingrédient quantifié)
     * ou un bloc d'ingrédients du bas (Type 4 Inversé).
     *
     * @param lines La liste des lignes de texte scannées nettoyées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` si un conflit de format ou d'en-tête explicite est détecté, `false` sinon.
     */
    internal fun hasExplicitIngredientOrInstructionConflicts(lines: List<String>, vocabulary: OcrVocabulary): Boolean {
        if (hasExplicitIngredientHeader(lines, vocabulary)) return true
        if (hasType1InstructionHeaderConflict(lines, vocabulary)) return true
        return hasBottomIngredientListConflict(lines, vocabulary)
    }

    /**
     * Détermine si la fiche scannée contient au moins une ligne d'ingrédient autonome quantifiée apparaissant AVANT le début des instructions.
     *
     * @param lines La liste des lignes de texte scannées nettoyées.
     * @param metaPrefixes La liste des préfixes de méta-données.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` si une ligne d'ingrédient autonome pré-instructions est trouvée, `false` sinon.
     */
    internal fun hasStandaloneIngredientLineBeforeInstructions(
        lines: List<String>,
        metaPrefixes: List<String>,
        vocabulary: OcrVocabulary
    ): Boolean {
        var hasInstructionStarted = false
        val tempResults = RawSections()
        return lines.any { line ->
            val lower = line.lowercase().trim()
            if (isNutritionTableLine(lower, vocabulary)) return@any false
            val meta = RecipeMetadataParser.extractMetadata(line, tempResults, vocabulary)
            if (meta.isPureMetadata) return@any false
            val hasAction = OcrInstructionUtils.hasActionVerb(line, vocabulary.stepActionKeywords)
            val isMetaHeader = isNarrativeMetaLine(line, lower, metaPrefixes)
            val isHeader = isMetaHeader || vocabulary.ocr1ProtectedIngredientsHeaders.map { it.lowercase() }.any { lower.startsWith(it) }

            val isTrigger = Ocr3CategorizerInstructionTriggerDetector.hasInstructionTrigger(line, vocabulary.instructionSwitchKeywords)
            if (!isMetaHeader && (hasAction || isTrigger)) {
                hasInstructionStarted = true
            }

            if (isHeader || hasInstructionStarted) return@any false

            val parsed = IngredientParser.parse(line, vocabulary.culinaryMeasurementUnits)
            if (parsed.quantity == null) return@any false
            val hasValidName = parsed.name.length >= 3
            val hasValidUnit = parsed.unit != null
            hasValidName || hasValidUnit
        }
    }

    /**
     * Recherche la première véritable ligne d'instruction (verbe d'action ou numéro d'étape) dans la fiche scannée.
     *
     * @param lines La liste des lignes de texte scannées nettoyées.
     * @param metaPrefixes La liste des préfixes de méta-données.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return La première ligne d'instruction identifiée, ou null si aucune consigne n'est trouvée.
     */
    internal fun findFirstInstructionLine(
        lines: List<String>,
        metaPrefixes: List<String>,
        vocabulary: OcrVocabulary
    ): String? {
        return lines.firstOrNull { line ->
            val lower = line.lowercase().trim()
            isFirstInstructionCandidate(line, lower, metaPrefixes, vocabulary)
        }
    }

    /**
     * Détermine si le scan de recette correspond à une recette en 1 colonne contenant uniquement des instructions (sans section d'ingrédients).
     *
     * @param lines La liste des lignes de texte scannées nettoyées (sans le titre).
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` s'il s'agit d'une recette avec instructions seulement, `false` sinon.
     */
    fun isNarrativeInstructionOnlyRecipe(lines: List<String>, vocabulary: OcrVocabulary): Boolean {
        if (lines.isEmpty()) return false

        // 1. Conflits d'en-têtes explicites ou de structures Type 1 / Type 4 Inversé
        if (hasExplicitIngredientOrInstructionConflicts(lines, vocabulary)) return false

        val metaPrefixes = (vocabulary.timeHeaderPrefixes + vocabulary.timeHeaderKeywords).map { it.lowercase().trim() }.distinct()

        // 2. Si la fiche contient au moins une ligne d'ingrédient autonome AVANT le début des instructions
        if (hasStandaloneIngredientLineBeforeInstructions(lines, metaPrefixes, vocabulary)) return false

        // 3. Recherche de la première véritable ligne d'instruction (verbe d'action ou numéro d'étape)
        val firstInstructionLine = findFirstInstructionLine(lines, metaPrefixes, vocabulary)

        val result = firstInstructionLine != null
        LogManager.d(TAG, String.format(vocabulary.logOcr3NarrativeIsNarrative, result, firstInstructionLine ?: ""))
        return result
    }

    /**
     * Traite les lignes d'instructions narratives sans verbe d'action culinaire (détection des sources/établissements et du bruit post-section vin).
     *
     * @param workingLine La ligne de texte nettoyée.
     * @param results L'objet [RawSections] de destination.
     * @param wineState L'état courant de détection de vin.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` si la ligne correspond à une source ou du bruit post-vin et doit être ignorée, `false` sinon.
     */
    internal fun processNonActionNarrativeLine(
        workingLine: String,
        results: RawSections,
        wineState: Ocr3CategorizerWine.WineState,
        vocabulary: OcrVocabulary
    ): Boolean {
        // 3. Traitement des sources/établissements
        if (Ocr3CategorizerSource.isSourceLine(workingLine, vocabulary)) {
            val cleanedSource = Ocr3CategorizerSource.cleanSourceLine(workingLine, vocabulary)
            if (!results.detectedSourceList.contains(cleanedSource)) {
                results.detectedSourceList.add(cleanedSource)
            }
            return true
        }

        // 4. Ignorer le bruit de bas de page/étiquette de bouteille après fermeture de la section vin
        if (wineState.isWineSectionClosed) {
            LogManager.d(TAG, "  [NARRATIVE] Ligne de bruit rejetée après fermeture vin ➔ '$workingLine'")
            return true
        }

        return false
    }

    /**
     * Vérifie si une ligne ne contient pas de verbe d'action culinaire et la traite si c'est une source ou du bruit post-section vin.
     *
     * @param workingLine La ligne de texte nettoyée.
     * @param results L'objet [RawSections] de destination.
     * @param wineState L'état courant de détection de vin.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` si la ligne est sans verbe d'action et consommée comme source ou bruit, `false` sinon.
     */
    internal fun processNonActionNarrativeLineIfNeeded(
        workingLine: String,
        results: RawSections,
        wineState: Ocr3CategorizerWine.WineState,
        vocabulary: OcrVocabulary
    ): Boolean {
        if (OcrInstructionUtils.hasActionVerb(workingLine, vocabulary.stepActionKeywords)) {
            return false
        }
        return processNonActionNarrativeLine(workingLine, results, wineState, vocabulary)
    }

    /**
     * Traite une ligne individuelle de scan pour la catégorisation narrative : extrait les méta-données, le vin, la source ou le bruit, et retourne la consigne d'instruction nettoyée.
     *
     * @param line La ligne brute de scan à traiter.
     * @param results L'objet [RawSections] de destination.
     * @param wineState L'état courant de détection de vin.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return La consigne d'instruction nettoyée, ou null si la ligne a été consommée comme méta-donnée, vin, source ou bruit.
     */
    internal fun processNarrativeLine(
        line: String,
        results: RawSections,
        wineState: Ocr3CategorizerWine.WineState,
        vocabulary: OcrVocabulary
    ): String? {
        var workingLine = line.trim()
        if (workingLine.isEmpty()) return null

        // 1. Extraction des méta-données (Portions, Temps, Kcal)
        val metaResult = RecipeMetadataParser.extractMetadata(workingLine, results, vocabulary)
        if (metaResult.isPureMetadata) return null
        workingLine = metaResult.remainingLine.trim()

        // 2. Traitement des recommandations de vins
        if (Ocr3CategorizerWine.processWineLine(workingLine, 2, true, false, false, vocabulary, wineState)) {
            return null
        }

        if (processNonActionNarrativeLineIfNeeded(workingLine, results, wineState, vocabulary)) {
            return null
        }

        val cleanInstruction = workingLine.replace(OcrRegexes.Beautifier.BULLET_PREFIX, "").trim()
        return if (cleanInstruction.isNotBlank()) cleanInstruction else null
    }

    /**
     * Finalise le remplissage de l'objet [RawSections] : fusionne les consignes, les vins détectés et extrait les ingrédients implicites pour le moteur de garde-manger.
     *
     * @param instructionLines La liste des consignes d'instructions nettoyées.
     * @param wineState L'état courant de détection de vin.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param results L'objet [RawSections] de destination.
     */
    internal fun finalizeNarrativeResults(
        instructionLines: List<String>,
        wineState: Ocr3CategorizerWine.WineState,
        vocabulary: OcrVocabulary,
        results: RawSections
    ) {
        results.rawInstructionsList.addAll(instructionLines)
        for (wine in wineState.detectedWineList) {
            if (!results.detectedWineList.contains(wine)) {
                results.detectedWineList.add(wine)
            }
        }
        Ocr3NarrativeIngredientExtractor.extractImpliedIngredients(instructionLines, vocabulary, results)
    }

    /**
     * Catégorise une recette en 1 colonne avec instructions seulement : conserve l'intégralité des consignes fluides et extrait les ingrédients implicites pour le garde-manger.
     *
     * @param lines La liste des lignes de texte scannées (sans le titre).
     * @param vocabulary Le vocabulaire métier OCR.
     * @return L'objet [RawSections] alimenté avec les consignes fluides et les ingrédients pour la BDD.
     */
    fun categorizeNarrativeRecipe(lines: List<String>, vocabulary: OcrVocabulary): RawSections {
        LogManager.d(TAG, vocabulary.logOcr3NarrativeStart)
        val results = RawSections()

        val instructionLines = mutableListOf<String>()
        val wineState = Ocr3CategorizerWine.WineState()

        for (line in lines) {
            val cleanInstruction = processNarrativeLine(line, results, wineState, vocabulary)
            if (cleanInstruction != null) {
                instructionLines.add(cleanInstruction)
            }
        }

        finalizeNarrativeResults(instructionLines, wineState, vocabulary, results)

        LogManager.d(TAG, vocabulary.logOcr3NarrativeEnd)
        return results
    }
}
