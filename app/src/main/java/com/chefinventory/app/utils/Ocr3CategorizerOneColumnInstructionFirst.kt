package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Lecteur 4 (Catégoriseur 1 Colonne - Instructions en Premier) du pipeline OCR :
 * Traitement des recettes en 1 colonne dites "inversées" (Type 4) dont les consignes d'instructions
 * apparaissent en premier (haut/gauche) et dont la liste d'ingrédients apparaît en second (tout en bas).
 *
 * Responsabilités :
 * - Détecter si un scan de recette commence par des consignes d'instructions et comporte une liste d'ingrédients du bas.
 * - Passe 1 : Isoler les consignes du haut dans [RawSections.rawInstructionsList] et les ingrédients du bas dans [RawSections.rawIngredientsList].
 * - Passe 2 : Évaluer et réparer le titre du haut en utilisant les mots-clés d'ingrédients extraits du bas.
 * - Extraire les métadonnées, le vin et les sources.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr3CategorizerOneColumnInstructionFirst {
    private const val TAG = "Ocr3CategorizerOneColumnInstructionFirst"

    /**
     * Détermine si le scan de recette correspond à une recette en 1 colonne avec instructions en premier (Type 4).
     *
     * @param lines La liste des lignes de texte scannées nettoyées (sans le titre).
     * @param vocabulary Le vocabulaire métier OCR.
     * @return `true` s'il s'agit d'une recette avec instructions en premier, `false` sinon.
     */
    fun isInvertedRecipe(lines: List<String>, vocabulary: OcrVocabulary): Boolean {
        if (lines.isEmpty()) return false

        // 1. Si la fiche contient un en-tête d'ingrédients explicite ("INGRÉDIENTS", "COMPOSITION"), ce n'est PAS du Type 4 !
        val hasExplicitIngrHeader = lines.any { line ->
            val lower = line.lowercase().trim()
            vocabulary.ocr1ProtectedIngredientsHeaders.any { lower.contains(it.lowercase()) }
        }
        if (hasExplicitIngrHeader) return false

        // 2. Détection du démarrage par des instructions (numéro d'étape 1), 2), ou verbe d'action)
        val startsWithInstruction = lines.take(5).any { line ->
            val hasAction = OcrInstructionUtils.hasActionVerb(line, vocabulary.stepActionKeywords)
            val isStepNum = Regex("^\\s*\\d{1,2}\\s*[.)\\-]").containsMatchIn(line)
            hasAction || isStepNum
        }

        if (!startsWithInstruction) return false

        // 3. Vérification de la présence d'un bloc d'ingrédients du bas (ex: "POUR 4 PERSONNES" ou liste quantifiée plus bas)
        val hasBottomIngredientBlock = lines.drop(2).any { line ->
            val lower = line.lowercase().trim()
            val nutritionKeywords = setOf("valeurs", "nutrition", "protcines", "protéines", "glucides", "satures")
            val isNutritionTableLine = nutritionKeywords.any { lower.contains(it) }
            if (isNutritionTableLine) return@any false
            val hasServingsHeader = lower.contains("pour") && lower.contains("personnes")
            val parsed = IngredientParser.parse(line, vocabulary.culinaryMeasurementUnits)
            val hasQtyAndName = parsed.quantity != null && parsed.name.isNotBlank()
            val hasHardIngr = hasQtyAndName && !OcrInstructionUtils.hasActionVerb(line, vocabulary.stepActionKeywords)
            hasServingsHeader || hasHardIngr
        }

        val result = hasBottomIngredientBlock
        LogManager.d(TAG, String.format(vocabulary.logOcr3InvertedIsInverted, result))
        return result
    }

    /**
     * Catégorise une recette en 1 colonne avec instructions en premier (Type 4) :
     * - Passe 1 : Sépare les consignes du haut et la liste d'ingrédients du bas.
     * - Passe 2 : Évalue et répare le titre d'après la liste d'ingrédients du bas.
     *
     * @param lines La liste des lignes de texte scannées.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param originalCleanedLines Liste des lignes nettoyées d'origine pour l'extraction du titre.
     * @return L'objet [RawSections] alimenté avec le titre réparé, les instructions, ingrédients et métadonnées.
     */
    fun categorizeInvertedRecipe(
        lines: List<String>, 
        vocabulary: OcrVocabulary, 
        originalCleanedLines: List<String> = emptyList()
    ): RawSections {
        LogManager.d(TAG, vocabulary.logOcr3InvertedStart)
        val results = RawSections()

        var currentSection = Ocr3CategorizerOneColumnIngredientFirst.SECTION_INSTRUCTIONS
        val wineState = Ocr3CategorizerWine.WineState()
        val seenIngredientKeywords = mutableSetOf<String>()
        var prevOriginalLine = ""

        // PASSE 1 : Extraction des consignes d'instructions du haut et des ingrédients du bas
        for (line in lines) {
            var workingLine = line.trim()
            if (workingLine.isBlank()) continue

            if (wineState.isWineSectionClosed) continue

            val prevLineEndsWithHyphen = prevOriginalLine.trimEnd().endsWith("-")

            // 1. Détection du basculement en SECTION_INGREDIENTS pour le bloc d'ingrédients du bas
            val lowerLine = workingLine.lowercase()
            val containsAction = OcrInstructionUtils.hasActionVerb(workingLine, vocabulary.stepActionKeywords)
            val isStepNumber = Regex("^\\s*\\d{1,2}\\s*[.)\\-]").containsMatchIn(workingLine)

            val isServingsHeader = !containsAction && !isStepNumber && ((lowerLine.contains("pour") && lowerLine.contains("personnes")) || lowerLine.contains("personnes") || lowerLine.contains("portions"))
            val isIngrHeader = !containsAction && vocabulary.ocr1ProtectedIngredientsHeaders.any { lowerLine.contains(it.lowercase()) }
            val hasExplicitWine = vocabulary.ocr3ExplicitWineHeaders.any { lowerLine.contains(it.lowercase()) }
            val hasWineWord = Regex("(?i)\\bvin(?:s)?\\b").containsMatchIn(workingLine)
            val isVinegar = lowerLine.contains("vinaigre")
            val isVinegarette = lowerLine.contains("vinaigrette")
            val hasVinegar = if (isVinegar) true else isVinegarette
            val hasWineKeyword = hasWineWord && !hasVinegar
            val hasWine = if (hasExplicitWine) true else hasWineKeyword
            val isWineHeader = !containsAction && hasWine

            if (isWineHeader && !prevLineEndsWithHyphen) {
                Ocr3CategorizerWine.processWineLine(workingLine, currentSection, false, false, false, vocabulary, wineState)
                currentSection = Ocr3CategorizerOneColumnIngredientFirst.SECTION_NONE
                prevOriginalLine = line
                continue
            }

            if (currentSection == Ocr3CategorizerOneColumnIngredientFirst.SECTION_INSTRUCTIONS && !prevLineEndsWithHyphen) {
                if (isServingsHeader || isIngrHeader) {
                    currentSection = Ocr3CategorizerOneColumnIngredientFirst.SECTION_INGREDIENTS
                    LogManager.d(TAG, String.format(vocabulary.logOcr3InvertedBottomIngrSwitch, line))
                }
            }

            // 2. Extraction des méta-données (Portions, Temps, Kcal, Prix)
            val metaResult = RecipeMetadataParser.extractMetadata(workingLine, results, vocabulary)
            if (metaResult.isPureMetadata) continue
            workingLine = metaResult.remainingLine.trim()

            // 3. Traitement des recommandations de vins (uniquement si la ligne ne contient aucun verbe d'action culinaire)
            if (!containsAction && Ocr3CategorizerWine.processWineLine(workingLine, currentSection, false, false, false, vocabulary, wineState)) {
                if (currentSection == Ocr3CategorizerOneColumnIngredientFirst.SECTION_INGREDIENTS) {
                    currentSection = Ocr3CategorizerOneColumnIngredientFirst.SECTION_NONE
                }
                continue
            }

            // 4. Traitement des sources/établissements
            if (!OcrInstructionUtils.hasActionVerb(workingLine, vocabulary.stepActionKeywords) && Ocr3CategorizerSource.isSourceLine(workingLine, vocabulary)) {
                val cleanedSource = Ocr3CategorizerSource.cleanSourceLine(workingLine, vocabulary)
                if (cleanedSource !in results.detectedSourceList) {
                    results.detectedSourceList.add(cleanedSource)
                }
                continue
            }

            // 5. Classification selon la section active
            when (currentSection) {
                Ocr3CategorizerOneColumnIngredientFirst.SECTION_INGREDIENTS -> {
                    if (!Ocr2Cleaner.isTechnicalDimension(workingLine, vocabulary)) {
                        results.rawIngredientsList.add(workingLine)
                        val parsed = IngredientParser.parse(workingLine, vocabulary.culinaryMeasurementUnits)
                        val keywords = extractKeywordsFromText(parsed.name, parsed.supplementalInfo)
                            .filter { kw -> vocabulary.ingredientPreparationModifiers.none { mod -> mod.equals(kw, ignoreCase = true) } }
                        seenIngredientKeywords.addAll(keywords)
                    }
                }
                else -> {
                    val cleanInstruction = workingLine.replace(OcrRegexes.Beautifier.BULLET_PREFIX, "").trim()
                    if (cleanInstruction.isNotBlank()) {
                        results.rawInstructionsList.add(cleanInstruction)
                    }
                }
            }
            prevOriginalLine = line
        }

        results.detectedWineList.addAll(wineState.detectedWineList)
        results.ingredientKeywords = seenIngredientKeywords

        // PASSE 2 : Extraction et réparation du Titre en utilisant les mots-clés d'ingrédients du bas
        val titleLines = if (originalCleanedLines.isNotEmpty()) originalCleanedLines else lines
        val titleResult = Ocr3CategorizerTitleExtractor.extractTitle(titleLines, vocabulary)
        if (titleResult.title != null) {
            results.detectedTitle = titleResult.title
        }

        LogManager.d(TAG, vocabulary.logOcr3InvertedEnd)
        return results
    }

    /**
     * Extrait les mots-clés significatifs d'un nom d'ingrédient et de ses informations complémentaires de longueur >= 3.
     *
     * @param name Le nom de l'ingrédient.
     * @param info Les informations complémentaires facultatives.
     * @return La liste des mots-clés significatifs uniques en minuscules.
     */
    internal fun extractKeywordsFromText(name: String, info: String?): List<String> {
        val hasInfo = !info.isNullOrBlank()
        val textToSplit = if (hasInfo) "$name $info" else name
        return textToSplit.split(Regex("[\\s,.'’()\\-*•/0-9]+"))
            .map { it.trim().lowercase() }
            .filter { it.length >= 3 }
            .distinct()
    }
}
