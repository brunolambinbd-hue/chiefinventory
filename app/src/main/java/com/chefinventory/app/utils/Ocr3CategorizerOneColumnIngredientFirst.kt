package com.chefinventory.app.utils

import android.content.res.Resources
import android.util.Log

/**
 * Lecteur 1 (Catégoriseur 1 Colonne - Ingrédients en Premier) du pipeline OCR :
 * Catégorisation intelligente 1D et Machine à États pour les recettes en 1 colonne (Ingrédients d'abord ➔ Instructions après).
 *
 * Responsabilités :
 * - Répartir les lignes de texte nettoyées dans leurs sections respectives (Ingrédients, Instructions, Vin, Méta-données).
 * - Déléguer la sous-analyse séquentielle aux processeurs assistants numérotés [Ocr3Categorizer0_Context] à [Ocr3Categorizer5_BlockE_Dispatch].
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr3CategorizerOneColumnIngredientFirst {
    private const val TAG = "Ocr3CategorizerOneColumnIngredientFirst"
    private const val MIN_KEYWORD_LENGTH = 3

    internal const val SECTION_NONE = 0
    internal const val SECTION_INGREDIENTS = 1
    internal const val SECTION_INSTRUCTIONS = 2

    /**
     * Classifie les lignes dans les différentes sections de la recette en utilisant les ressources [Resources] Android.
     *
     * @param lines La liste des lignes de texte nettoyées issues de [Ocr2Cleaner].
     * @param res Les ressources de l'application Android permettant de charger [OcrVocabulary].
     * @return L'objet [RawSections] contenant les listes brutes catégorisées et méta-données.
     */
    fun categorize(lines: List<String>, res: Resources): RawSections {
        return categorize(lines, OcrVocabulary.fromResources(res))
    }

    /**
     * Classifie les lignes dans les différentes sections de la recette en utilisant le vocabulaire métier [OcrVocabulary] (TDD/Tests).
     *
     * @param lines La liste des lignes de texte nettoyées issues de [Ocr2Cleaner].
     * @param vocabulary Le vocabulaire métier data-driven contenant les dictionnaires XML du projet.
     * @return L'objet [RawSections] contenant les listes brutes catégorisées et méta-données.
     */
    fun categorize(lines: List<String>, vocabulary: OcrVocabulary): RawSections {
        val isNarrative = Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(lines, vocabulary)
        if (isNarrative) {
            val logNarrative = vocabulary.logOcr3CategorizerNarrativeDelegation
            if (logNarrative.isNotBlank()) {
                Log.d(TAG, logNarrative)
            }
            return Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(lines, vocabulary)
        }

        return categorizeDirect(lines, vocabulary)
    }

    /**
     * Exécute la machine à états 1D de catégorisation directement sans ré-évaluer la délégation narrative.
     * Utilisé par [Ocr3CategorizerTwoColumnsIngredientFirst] après ré-ordonnancement 2D des colonnes.
     */
    fun categorizeDirect(lines: List<String>, vocabulary: OcrVocabulary): RawSections {
        val results = RawSections()
        var currentSection = SECTION_NONE
        var isIngredientListClosed = false
        val wineState = Ocr3CategorizerWine.WineState()
        val seenIngredientKeywords = mutableSetOf<String>()

        val logStart = vocabulary.logOcr3CategorizerStart
        if (logStart.isNotBlank()) {
            Log.d(TAG, logStart)
        }

        // === DEBUT BLOC 0 : Dictionnaires & Compilations Regex ===
        val ctx = Ocr3Categorizer0_Context.processBlock0_CategorizationContext(vocabulary)
        val hardQtyRegex = ctx.hardQtyRegex
        val qtyRegex = ctx.qtyRegex
        val containsActionRegex = ctx.containsActionRegex
        val ingredientConnectors = ctx.ingredientConnectors
        // === FIN BLOC 0 ===

        for ((i, line) in lines.withIndex()) {
            var workingLine = line.trim()
            val isEmptyWorkingLine = workingLine.isEmpty()
            if (isEmptyWorkingLine) {
                continue
            } else {
                Log.d(TAG, "  [LIGNE TRAITÉE] '$workingLine'")
            }

            // === DEBUT BLOC A : Méta-données & Continuation de phrase suspendue ===
            val blockA = Ocr3Categorizer1_BlockA_Metadata.processBlockA_MetadataAndHangingLine(
                workingLine, results, vocabulary, containsActionRegex,
                ingredientConnectors, currentSection, seenIngredientKeywords
            )
            if (blockA.shouldContinue) continue

            workingLine = blockA.workingLine
            var lowerLine = blockA.lowerLine
            var containsAction = blockA.containsAction
            var startsWithBullet = blockA.startsWithBullet
            val startsWithConnector = blockA.startsWithConnector
            // === FIN BLOC A ===

            // === DEBUT BLOC B : Ingrédient inachevé, Vin, Source & Purge Mots Exclus ===
            val blockB = Ocr3Categorizer2_BlockB_WineSource.processBlockB_UnfinishedWineAndExcludedKeywords(
                workingLine, currentSection, containsAction, startsWithBullet, startsWithConnector,
                isIngredientListClosed, vocabulary, results, seenIngredientKeywords, wineState
            )
            if (blockB.shouldContinue) continue
            workingLine = blockB.workingLine
            // === FIN BLOC B ===

            // === DEBUT BLOC C : Analyse Réapparition, Modificateurs & En-têtes ===
            val blockC = Ocr3Categorizer3_BlockC_Reappearance.processBlockC_ReappearanceAndHeaders(
                workingLine, currentSection, isIngredientListClosed, startsWithConnector,
                containsActionRegex, hardQtyRegex, qtyRegex, vocabulary, results, seenIngredientKeywords
            )
            lowerLine = blockC.lowerLine
            containsAction = blockC.containsAction
            startsWithBullet = blockC.startsWithBullet
            val hasWeight = blockC.hasWeight
            val hasHardQuantity = blockC.hasHardQuantity
            val isReappearance = blockC.isReappearance
            val hasInstructionTrigger = blockC.hasInstructionTrigger
            val looksLikeIngredient = blockC.looksLikeIngredient
            currentSection = blockC.updatedSection
            isIngredientListClosed = blockC.updatedIngredientListClosed
            // === FIN BLOC C ===

            // === DEBUT BLOC D : Bruit de pied de page, Signaux d'instructions & Classification de section ===
            val blockD = Ocr3Categorizer4_BlockD_Classification.processBlockD_SectionClassification(
                workingLine, currentSection, isIngredientListClosed, containsAction,
                startsWithBullet, startsWithConnector, hasWeight, hasHardQuantity,
                isReappearance, hasInstructionTrigger, looksLikeIngredient, wineState, vocabulary, results
            )
            if (blockD.shouldContinue) continue
            workingLine = blockD.workingLine
            currentSection = blockD.updatedSection
            // === FIN BLOC D ===

            // === DEBUT BLOC E : Aiguillage de section (Ingrédients, Instructions, Rattrapage) ===
            val nextLine = if (i + 1 < lines.size) {
                lines[i + 1]
            } else {
                ""
            }
            isIngredientListClosed = Ocr3Categorizer5_BlockE_Dispatch.processBlockE_SectionDispatch(
                workingLine, lowerLine, currentSection, isIngredientListClosed, containsAction,
                startsWithBullet, startsWithConnector, hasWeight, hasHardQuantity,
                isReappearance, hasInstructionTrigger, looksLikeIngredient,
                vocabulary, results, seenIngredientKeywords, nextLine
            )
            // === FIN BLOC E ===
        }
        results.detectedWineList.addAll(wineState.detectedWineList)
        results.ingredientKeywords = seenIngredientKeywords

        if (vocabulary.logOcr3CategorizerEnd.isNotBlank()) {
            Log.d(TAG, vocabulary.logOcr3CategorizerEnd)
        }

        return results
    }

    /**
     * Extrait les mots-clés d'ingrédients pertinents à partir du nom nettoyé et de l'information supplémentaire.
     *
     * @param name Le nom principal de l'ingrédient.
     * @param supplementalInfo L'information supplémentaire associée.
     * @return La liste des mots-clés significatifs de longueur >= 3.
     */
    internal fun extractKeywordsFromText(
        name: String,
        supplementalInfo: String?,
        vocabulary: OcrVocabulary = OcrVocabularyLoader.loadFromProjectResources()
    ): List<String> {
        val stopWords = setOf("dans", "avec", "pour", "plus", "moins", "vers", "sous", "sur", "chez", "entre", "faire", "faites", "votre", "quelques", "plusieurs")
        val fillers = (vocabulary.ingredientFillers + vocabulary.standaloneArticles)
            .flatMap { listOf(it, it + "s", it + "x") }
            .flatMap { it.trim().lowercase().split(Regex("\\s+")) }
            .map { OcrLevenshteinUtils.stripAccents(it).lowercase() }
            .toSet()
        val units = vocabulary.culinaryMeasurementUnits
            .flatMap { it.trim().lowercase().split(Regex("\\s+")) }
            .map { OcrLevenshteinUtils.stripAccents(it).lowercase() }
            .toSet()
        
        val combinedText = if (supplementalInfo != null) "$name $supplementalInfo" else name
        return combinedText.lowercase().split(Regex("[\\s,.'’()\\-*•/0-9]+")).filter { it.length >= MIN_KEYWORD_LENGTH && it !in stopWords && it !in units && it !in fillers }
    }
}
