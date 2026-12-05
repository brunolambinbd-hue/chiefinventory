package com.chefinventory.app.utils

import android.util.Log

/**
 * Assistant de logging et de génération automatique de code TDD pour le pipeline OCR [RecipeOcrParser].
 *
 * Responsabilités :
 * - Formater et imprimer le code Kotlin d'un scan 2D directement exploitable dans les tests E2E ([logTddTestCodeGenerator]).
 * - Tracer les listes de lignes intermédiaires lors du déroulement des phases du pipeline ([logKotlinList]).
 * - Centraliser les impressions de traçabilité des étapes [logStep0RawScan] à [logStep6Metadata].
 */
object RecipeOcrParserLogger {
    private const val TAG = "RecipeOcrParser"

    /**
     * Formate une valeur de champ textuel sous forme de chaîne entre guillemets Kotlin ou "null" pour la génération TDD.
     *
     * @param value La valeur textuelle du champ à formater.
     * @return La représentation sous forme de littéral Kotlin (ex: `"Tarte"` ou `"null"`).
     */
    internal fun formatTddField(value: String?): String {
        return if (value != null) "\"$value\"" else "null"
    }

    /**
     * Nettoie et formate un bloc de texte multi-lignes en une liste de chaînes individuelles purgées de leurs espaces.
     *
     * @param text Le texte brut multi-lignes (ex: ingrédients ou instructions).
     * @return La liste nettoyée des éléments sous forme de chaînes.
     */
    internal fun formatTddList(text: String?): List<String> {
        if (text == null) return emptyList()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        return trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * Imprime un bloc Kotlin de test TDD copier-coller prêt à être réutilisé pour la suite de tests E2E.
     *
     * @param result Le résultat d'analyse OCR [RecipeOcrResult].
     * @param lines2D La liste des lignes de texte 2D avec leurs coordonnées spatiales.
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
     * Imprime une liste de chaînes dans Logcat sous la forme d'un tableau Kotlin copier-coller pour la traçabilité TDD.
     *
     * @param phaseTitle Titre de la phase d'analyse du pipeline OCR.
     * @param lines Liste des lignes de texte à imprimer.
     */
    internal fun logKotlinList(phaseTitle: String, lines: List<String>) {
        Log.d(TAG, "=== DÉBUT $phaseTitle (FORMAT KOTLIN LIST) ===")
        Log.d(TAG, "val rawScanLines = listOf(")
        lines.forEachIndexed { index, line ->
            val comma = if (index < lines.lastIndex) "," else ""
            val escaped = line.replace("\"", "\\\"")
            Log.d(TAG, "    \"$escaped\"$comma")
        }
        Log.d(TAG, ")")
        Log.d(TAG, "=== FIN $phaseTitle ===")
    }

    /**
     * ÉTAPE 0 : Imprime le démarrage du pipeline OCR et les lignes scannées brutes reçues.
     *
     * @param activeOffTaxonomySize Nombre de mots-clés de la taxonomie Open Food Facts active.
     * @param rawLines La liste des lignes scannées brutes.
     */
    fun logStep0RawScan(activeOffTaxonomySize: Int, rawLines: List<String>) {
        Log.d(TAG, "  └─ 📦 Taxonomie Open Food Facts : $activeOffTaxonomySize mots-clés actifs")
        logKotlinList("[0] LIGNES SCANNÉES BRUTES", rawLines)
    }

    /**
     * ÉTAPE 1 : Imprime le bilan des lignes corrigées et normalisées.
     *
     * @param normalizedLines La liste des lignes de texte corrigées.
     */
    fun logStep1Normalized(normalizedLines: List<String>) {
        logKotlinList("[1] APRÈS NORMALISATION", normalizedLines)
    }

    /**
     * ÉTAPE 2 : Imprime le bilan des lignes dépolluées du bruit OCR et des réclames.
     *
     * @param cleanedLines La liste des lignes de texte nettoyées.
     */
    fun logStep2Cleaned(cleanedLines: List<String>) {
        logKotlinList("[2] APRÈS NETTOYAGE", cleanedLines)
    }

    /**
     * ÉTAPE 3 : Imprime le titre détecté et le bilan de la catégorisation des sections brutes.
     *
     * @param detectedTitle Le titre extrait par l'Étape 3 (ou null).
     * @param rawIngredients Liste des lignes d'ingrédients brutes catégorisées.
     * @param rawInstructions Liste des lignes d'instructions brutes catégorisées.
     */
    fun logStep3Categorized(detectedTitle: String?, rawIngredients: List<String>, rawInstructions: List<String>, selectedReaderType: String? = null) {
        Log.d(TAG, "[2.5] TITRE DÉTECTÉ: ${detectedTitle ?: "Aucun"}")
        if (selectedReaderType != null) {
            Log.d(TAG, "[3] 🧭 TYPE DE RECETTE DÉTECTÉ / LECTEUR SÉLECTIONNÉ: $selectedReaderType")
        }
        Log.d(TAG, "[3] CATÉGORISATION TERMINÉE")
        logKotlinList("[3] INGRÉDIENTS BRUTS CATÉGORISÉS", rawIngredients)
        logKotlinList("[3] INSTRUCTIONS BRUTES CATÉGORISÉES", rawInstructions)
    }

    /**
     * ÉTAPE 4 : Imprime le bilan de la fusion structurelle des césures et continuations de lignes.
     *
     * @param activeOffTaxonomySize Nombre de mots-clés de la taxonomie Open Food Facts active.
     * @param mergedIngredients Liste des ingrédients fusionnés.
     * @param mergedInstructions Liste des instructions fusionnées.
     */
    fun logStep4Merged(activeOffTaxonomySize: Int, mergedIngredients: List<String>, mergedInstructions: List<String>) {
        Log.d(TAG, "[CHECK OFF TAXONOMY ÉTAPE 4] Transmission de $activeOffTaxonomySize éléments OFF à Ocr4Merger")
        logKotlinList("[4] INGRÉDIENTS FUSIONNÉS", mergedIngredients)
        logKotlinList("[4] INSTRUCTIONS FUSIONNÉES", mergedInstructions)
    }

    /**
     * ÉTAPE 5 : Imprime le bilan de la beautification et de la présentation finale.
     *
     * @param activeOffTaxonomySize Nombre de mots-clés de la taxonomie Open Food Facts active.
     * @param detectedTitle Le titre détecté.
     * @param finalIngredients La liste des ingrédients beautifiés.
     * @param finalInstructions La liste des instructions beautifiées.
     */
    fun logStep5Beautified(
        activeOffTaxonomySize: Int,
        detectedTitle: String?,
        finalIngredients: List<String>,
        finalInstructions: List<String>
    ) {
        Log.d(TAG, "[CHECK OFF TAXONOMY ÉTAPE 5] Transmission de $activeOffTaxonomySize éléments OFF à Ocr5Beautifier")
        logKotlinList("[5] INGRÉDIENTS FINAUX BEAUTIFIED", finalIngredients)
        logKotlinList("[5] INSTRUCTIONS FINALES BEAUTIFIED", finalInstructions)

        Log.d(TAG, "[4-5] RÉSULTATS FINAUX (BEAUTIFIED):")
        Log.d(TAG, "    TITRE FINAL: $detectedTitle")
        finalIngredients.forEachIndexed { i, ing ->
            Log.d(TAG, "    ING[$i]: $ing")
            val parsed = IngredientParser.parse(ing)
            Log.d(TAG, "    -> SPLIT FINAL: Q=${parsed.quantity}, U=${parsed.unit}, N='${parsed.name}'")
        }
        finalInstructions.forEachIndexed { i, inst -> Log.d(TAG, "    INSTR[$i]: $inst") }
    }

    /**
     * ÉTAPE 6 : Imprime dans Logcat le récapitulatif des méta-données finales extraites à l'Étape 6 du pipeline OCR.
     *
     * @param result Le résultat d'analyse OCR [RecipeOcrResult].
     */
    fun logStep6Metadata(result: RecipeOcrResult, selectedReaderType: String? = null) {
        Log.d(TAG, "[6] MÉTA-DONNÉES EXTRAITES:")
        if (selectedReaderType != null) {
            Log.d(TAG, "    - 🧭 Type de Recette / Lecteur: $selectedReaderType")
        }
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
    }

    /**
     * Alias de rétrocompatibilité pour [logStep6Metadata].
     */
    fun logFinalExtractedMetadata(result: RecipeOcrResult) {
        logStep6Metadata(result)
    }
}
