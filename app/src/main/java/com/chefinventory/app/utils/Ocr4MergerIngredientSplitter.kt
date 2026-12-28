package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Sous-composant de l'Étape 4 (Fusion & Découpage) : Scinde les lignes d'ingrédients combinées en éléments distincts.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr4MergerIngredientSplitter {
    private const val TAG = "Ocr4MergerSplitter"

    /**
     * Découpe une ligne contenant plusieurs ingrédients fusionnés (ex: *"4 toasts salade de blé"* ➔ *["4 toasts", "salade de blé"]*).
     *
     * @param line La ligne combinée à découper.
     * @param commonItems La liste des ingrédients connus sans quantité (`ingredients.xml`).
     * @param mandatoryComplements La liste des compléments d'ingrédients obligatoires (`complement_ingredients.xml`).
     * @return La liste des lignes d'ingrédients scindées.
     */
    fun splitCombinedIngredients(
        line: String, 
        commonItems: List<String>, 
        mandatoryComplements: List<String> = emptyList(),
        preparationModifiers: List<String> = emptyList(),
        splitterConnectors: List<String> = emptyList(),
        culinaryUnits: List<String> = emptyList(),
        offTaxonomyList: List<String> = emptyList()
    ): List<String> {
        // ETAPE 1 : Initialisation & découpage précoce par puces / séparateurs
        val effectiveCommon = (commonItems + offTaxonomyList).distinct()
        var cleanedLine = line.trim()
        if (cleanedLine.isBlank()) return emptyList()

        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val protectedHeaders = vocab.ocr1ProtectedIngredientsHeaders.map { it.trim().lowercase() }

        val bulletParts = splitByBulletOrHyphen(cleanedLine, protectedHeaders)
        if (bulletParts.isNotEmpty()) {
            val resultList = mutableListOf<String>()
            for (part in bulletParts) {
                resultList.addAll(splitCombinedIngredients(part, commonItems, mandatoryComplements, preparationModifiers, splitterConnectors, culinaryUnits, offTaxonomyList))
            }
            return resultList
        }

        // ETAPE 2 : Protection des sous-catégories d'ingrédients, phrases d'assaisonnement & aliments composés
        if (IngredientParser.isIngredientSubHeader(cleanedLine, vocab) || isProtectedIngredientLine(cleanedLine, effectiveCommon, vocab)) {
            return listOf(cleanedLine)
        }

        cleanedLine = stripInitialNoiseNumbers(cleanedLine)
        if (cleanedLine.isBlank()) return emptyList()

        // ETAPE 3 : Préparation du dictionnaire & construction de la Regex de découpage
        val potentialSplits = buildPotentialSplitsRegex(
            effectiveCommon, mandatoryComplements, preparationModifiers,
            splitterConnectors, culinaryUnits, vocab
        )

        // ETAPE 4 : Détection des points de découpage & insertion des balises ##SPLIT##
        val markedLine = insertSplitMarkers(cleanedLine, potentialSplits)

        // ETAPE 5 : Scission finale, décapage de ponctuation & filtrage des fragments
        return parseAndCleanSplits(markedLine)
    }

    /**
     * Découpe précocement une ligne d'ingrédients si elle contient des puces typographiques (`•`, `*`)
     * ou des tirets séparateurs (` - `) et qu'il y a plus d'un élément valide après nettoyage.
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée.
     * @param protectedHeaders La liste des en-têtes d'ingrédients à ignorer/filtrer.
     * @return La liste des sous-éléments nettoyés si scission possible, ou une liste vide sinon.
     */
    internal fun splitByBulletOrHyphen(
        cleanedLine: String,
        protectedHeaders: List<String>
    ): List<String> {
        val hasBulletSymbol = cleanedLine.contains("•") || cleanedLine.contains(" * ")
        val hasHyphenSeparator = cleanedLine.contains(" - ") && !cleanedLine.contains("(")
        if (!hasBulletSymbol && !hasHyphenSeparator) return emptyList()

        val bulletSplit = cleanedLine.split(OcrRegexes.Ingredients.BULLET_OR_HYPHEN_SPLITTER)
            .map { it.trim().removePrefix("•").removePrefix("*").removePrefix("-").trim() }
            .filter { part ->
                val cleanPart = part.trim().lowercase().trimEnd(':', '.')
                part.isNotBlank() && protectedHeaders.none { cleanPart == it || cleanPart.startsWith(it) }
            }
        return if (bulletSplit.size > 1) bulletSplit else emptyList()
    }

    /**
     * Détermine si une ligne d'ingrédient doit être conservée intacte sans scission
     * (assaisonnements protégés, aliments composés protégés ou correspondance exacte avec le dictionnaire).
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée.
     * @param effectiveCommon La liste des ingrédients connus.
     * @param vocab Le vocabulaire métier OCR.
     * @return `true` si la ligne est protégée contre la scission, `false` sinon.
     */
    internal fun isProtectedIngredientLine(
        cleanedLine: String,
        effectiveCommon: List<String>,
        vocab: OcrVocabulary
    ): Boolean {
        val hasMultipleQuantities = Regex("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:g|kg|cl|ml|dl|l|c\\.|càs|càc|gousses?|tranches?|bottes?)\\b.*\\b\\d+(?:[.,]\\d+)?\\s*(?:g|kg|cl|ml|dl|l|c\\.|càs|càc|gousses?|tranches?|bottes?)\\b").containsMatchIn(cleanedLine)
        if (hasMultipleQuantities) return false

        val lower = java.text.Normalizer.normalize(cleanedLine.lowercase(), java.text.Normalizer.Form.NFC)
        val seasoningPrefixes = vocab.protectedSeasoningPrefixes.map { it.lowercase().trim() }
        val isSeasoningPhrase = seasoningPrefixes.any { lower.startsWith("$it ") || lower.startsWith(it) }

        val parsedName = IngredientParser.parse(cleanedLine).name.lowercase().trim()
        val compoundFoodPrefixes = vocab.protectedCompoundFoodPrefixes.map { it.lowercase().trim() }
        val isCompoundFoodName = compoundFoodPrefixes.any { parsedName.startsWith("$it ") || parsedName.startsWith(it) }

        val isExactCommonMatch = effectiveCommon.any {
            java.text.Normalizer.normalize(it.trim().lowercase(), java.text.Normalizer.Form.NFC) == lower
        }

        return isSeasoningPhrase || isCompoundFoodName || isExactCommonMatch
    }

    /**
     * Décape les préfixes de numéros parasites en début de ligne OCR (ex: *"1 2 3 200 g de farine"* ➔ *"200 g de farine"*).
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée.
     * @return La ligne nettoyée de ses numéros parasites initiaux.
     */
    internal fun stripInitialNoiseNumbers(cleanedLine: String): String {
        val prefixMatch = OcrRegexes.Ingredients.PREFIX_NUMBERS_NOISE.find(cleanedLine)
        return if (prefixMatch != null) {
            cleanedLine.substring(prefixMatch.range.last + 1).trim()
        } else {
            cleanedLine
        }
    }

    /**
     * Construit la Regex de découpage potentiel [potentialSplits] combinant les connecteurs, les modificateurs,
     * les poudres/assaisonnements et les mots-clés du dictionnaire.
     *
     * @param effectiveCommon La liste des mots-clés d'ingrédients connus.
     * @param mandatoryComplements La liste des compléments d'ingrédients obligatoires.
     * @param preparationModifiers La liste des modificateurs de préparation.
     * @param splitterConnectors La liste optionnelle des connecteurs de scission.
     * @param culinaryUnits La liste optionnelle des unités culinaires.
     * @param vocab Le vocabulaire métier OCR.
     * @return L'expression régulière [Regex] de détection des points de découpage.
     */
    internal fun buildPotentialSplitsRegex(
        effectiveCommon: List<String>,
        mandatoryComplements: List<String>,
        preparationModifiers: List<String>,
        splitterConnectors: List<String>,
        culinaryUnits: List<String>,
        vocab: OcrVocabulary
    ): Regex {
        val hacheVariants = vocab.ingredientPreparationSuffixModifiers
        val otherKeywords = effectiveCommon.filter { it.lowercase() !in hacheVariants }
        
        val otherKeywordsRegex = if (otherKeywords.isNotEmpty()) {
            otherKeywords.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        } else {
            LogManager.w(TAG, "Attention : liste d'ingrédients connus vide, désactivation du découpage par mots-clés")
            "(?!)"
        }
        val hacheRegex = hacheVariants.joinToString("|") { Regex.escape(it) }

        val alternativeConnectors = vocab.ingredientConnectors.map { it.lowercase().trim() }
        val defaultConnectors = (vocab.ingredientConnectors + vocab.standaloneArticles + vocab.culinaryMeasurementUnits + alternativeConnectors).map { it.lowercase().trim() }.distinct()
        val baseConnectors = splitterConnectors.ifEmpty { defaultConnectors }
        val defaultUnits = vocab.culinaryMeasurementUnits.map { it.lowercase().trim() }.distinct()
        val activeUnits = culinaryUnits.ifEmpty { defaultUnits }
        val allConnectors = (baseConnectors + mandatoryComplements.map { it.lowercase() } + activeUnits.map { it.lowercase() }).distinct()
        val connectors = allConnectors.joinToString("|") { Regex.escape(it) }
        
        val modifierWordsList = (preparationModifiers + vocab.ingredientPreparationModifiers + vocab.ingredientVarietyQualifiers).distinct()
        val modifierWords = modifierWordsList.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it.lowercase()) }

        val seasoningPhrases = vocab.ingredientEndMarkers.filter { it.contains(" ") }
        val seasoningRegex = seasoningPhrases.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

        val qtyPattern = "(?:\\d+(?:/\\d+)?|(?<=\\s|^)[1Il!|](?!\\p{L})(?:/\\d+)?)"

        return Regex(
            "(?<=[\\p{L}).,])(?<!\\b(?:$connectors))\\s+(?!(?:$connectors|$modifierWords)\\b)(?<!\\()(?=$qtyPattern\\s+[\\p{L}])|" +
            "(?<=[\\p{L},])(?<!\\b(?:$connectors))\\s+(?!(?:$modifierWords)\\b)(?=$otherKeywordsRegex)|" +
            "(?<=[\\p{L},])(?<!\\b(?:$connectors))\\s+(?=(?:$hacheRegex)\\b\\s+(?:de|du|d'|d\\s+))|" +
            "(?<=[\\p{L}])\\s+(?=(?:$seasoningRegex)\\b)",
            RegexOption.IGNORE_CASE
        )
    }

    /**
     * Parcourt les points de découpage identifiés par [potentialSplits] et insère les balises de scission `##SPLIT##`
     * tout en ignorant les faux positifs situés entre parenthèses.
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée.
     * @param potentialSplits L'expression régulière des points de découpage potentiels.
     * @return La chaîne enrichie des balises `##SPLIT##`.
     */
    internal fun insertSplitMarkers(
        cleanedLine: String,
        potentialSplits: Regex
    ): String {
        val sb = StringBuilder(cleanedLine)
        var offset = 0
        potentialSplits.findAll(cleanedLine).forEach { match ->
            LogManager.d(TAG, "DEBUG SPLIT MATCH = '" + match.value + "' at " + match.range + " in '" + cleanedLine + "'")
            val prefixText = cleanedLine.substring(0, match.range.first + 1).trimEnd()
            val matchEndText = cleanedLine.substring(match.range.last + 1).trimStart()
            val isInsideParen = OcrTextUtils.isInsideParentheses(cleanedLine, match.range.first)
            val isSpoonUnitCafe = Regex("(?i)(?:c\\.?|cuill[èe]res?)\\s*[àa]\\s*$").containsMatchIn(prefixText) && matchEndText.lowercase().startsWith("café")
            val isPrecededByFoodPrefix = Regex("(?i)\\b(?:fromage|crème|creme|sauce|huile|vinaigre|jus|bouillon|beurre|pâte|pate)\\s+(?:de|du|d'|d\\s+|aux?|à|a)?\\s*$").containsMatchIn(prefixText)
            val isPrecededByConnector = Regex("(?i)\\b(?:de|du|d'|des|au|aux|en|à|a)\\s*$").containsMatchIn(prefixText)
            val isPrecededByNumberWord = Regex("(?i)\\b(?:un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix)\\s*$").containsMatchIn(prefixText)
            val isFollowedByDePreposition = Regex("(?i)^(?:de\\s+|d['’]\\s*|du\\s+|des\\s+)").containsMatchIn(matchEndText)

            if (!isInsideParen && !matchEndText.startsWith("(") && !isSpoonUnitCafe && !isPrecededByFoodPrefix && !isPrecededByConnector && !isPrecededByNumberWord && !isFollowedByDePreposition) { // NOSONAR - Artefact bytecode court-circuit JaCoCo / Sonar
                val splitPos = match.range.first + offset
                sb.insert(splitPos + 1, "##SPLIT##")
                offset += "##SPLIT##".length
            }
        }
        return sb.toString()
    }

    /**
     * Scinde la chaîne balisée [markedLine] au niveau des marqueurs `##SPLIT##`, décape la ponctuation terminale parasite
     * et retourne la liste des ingrédients nettoyés.
     *
     * @param markedLine La chaîne enrichie des balises `##SPLIT##`.
     * @return La liste des sous-éléments d'ingrédients scindés.
     */
    internal fun parseAndCleanSplits(markedLine: String): List<String> {
        return markedLine.split("##SPLIT##")
            .map { it.trim().replace(Regex("[,:;\\s\\-]+$"), "") }
            .filter { it.isNotBlank() }
    }
}
