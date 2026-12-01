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
        val effectiveCommon = (commonItems + offTaxonomyList).distinct()
        var cleanedLine = line.trim()
        if (cleanedLine.isBlank()) return emptyList()

        val hasBulletSymbol = cleanedLine.contains("•") || cleanedLine.contains(" * ")
        val hasHyphenSeparator = cleanedLine.contains(" - ") && !cleanedLine.contains("(")
        if (hasBulletSymbol || hasHyphenSeparator) {
            val bulletSplit = cleanedLine.split(Regex("\\s*[•*]\\s*|\\s+-\\s+"))
                .map { it.trim().removePrefix("•").removePrefix("*").removePrefix("-").trim() }
                .filter { it.isNotBlank() && !it.equals("votre marché", ignoreCase = true) && !it.equals("votre marché:", ignoreCase = true) }
            if (bulletSplit.size > 1) {
                val resultList = mutableListOf<String>()
                for (part in bulletSplit) {
                    resultList.addAll(splitCombinedIngredients(part, commonItems, mandatoryComplements, preparationModifiers, splitterConnectors, culinaryUnits, offTaxonomyList))
                }
                return resultList
            }
        }

        val lower = java.text.Normalizer.normalize(cleanedLine.lowercase(), java.text.Normalizer.Form.NFC)
        val seasoningPrefixes = setOf("sel de ", "sel du ", "sel d'", "poivre de ", "poivre du ", "poivre d'")
        val isSeasoningPhrase = seasoningPrefixes.any { lower.startsWith(it) }

        val parsedName = IngredientParser.parse(cleanedLine).name.lowercase().trim()
        val compoundFoodPrefixes = setOf("fromage ", "jambon ", "huile ", "sauce ")
        val isCompoundFoodName = compoundFoodPrefixes.any { parsedName.startsWith(it) }

        if (isSeasoningPhrase || isCompoundFoodName || effectiveCommon.any { java.text.Normalizer.normalize(it.trim().lowercase(), java.text.Normalizer.Form.NFC) == lower }) {
            return listOf(cleanedLine)
        }

        val prefixMatch = Regex("^(\\d+\\s+){2,}\\d+").find(cleanedLine)
        if (prefixMatch != null) {
            cleanedLine = cleanedLine.substring(prefixMatch.range.last + 1).trim()
        }
        
        if (cleanedLine.isBlank()) return emptyList()

        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val hacheVariants = vocab.ingredientPreparationSuffixModifiers
        val otherKeywords = effectiveCommon.filter { it.lowercase() !in hacheVariants }
        
        val otherKeywordsRegex = if (otherKeywords.isNotEmpty()) {
            otherKeywords.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        } else {
            LogManager.w(TAG, "Attention : liste d'ingrédients connus vide, désactivation du découpage par mots-clés")
            "(?!)"
        }
        val hacheRegex = hacheVariants.joinToString("|") { Regex.escape(it) }

        // Adjectifs de taille/forme d'origine intégrés dans ocr_step4_ingredient_connectors.xml :
        // val sizeAdjectives = listOf("beau", "beaux", "belle", "belles", "petit", "petite", "petits", "petites", "grand", "grande", "grands", "grandes", "moyen", "moyenne", "moyens", "moyennes", "fine", "fines", "gros", "grosse", "grosses")
        // HARDCODED CONSERVÉ EN COMMENTAIRE : val numberWords = (vocab.orphanNounNumberWords + listOf("cinq", "deux", "trois", "quatre", "six", "sept", "huit", "neuf", "dix")).map { it.lowercase().trim() }
        val numberWords = vocab.orphanNounNumberWords.map { it.lowercase().trim() }
        // HARDCODED CONSERVÉ EN COMMENTAIRE : val alternativeConnectors = listOf("ou", "ou de", "ou d'", "ou du", "ou des", "soit", "ou bien", "véritable", "veritable", "vrai", "vrais", "nouvelles", "nouvelle", "nouveaux", "nouveau")
        val alternativeConnectors = vocab.ingredientConnectors.map { it.lowercase().trim() }
        val defaultConnectors = (vocab.ingredientConnectors + vocab.standaloneArticles + vocab.culinaryMeasurementUnits + numberWords + alternativeConnectors).map { it.lowercase().trim() }.distinct()
        val baseConnectors = splitterConnectors.ifEmpty { defaultConnectors }
        val defaultUnits = vocab.culinaryMeasurementUnits.map { it.lowercase().trim() }.distinct()
        val activeUnits = culinaryUnits.ifEmpty { defaultUnits }
        val allConnectors = (baseConnectors + mandatoryComplements.map { it.lowercase() } + activeUnits.map { it.lowercase() }).distinct()
        val connectors = allConnectors.joinToString("|") { Regex.escape(it) }
        
        // HARDCODED CONSERVÉ EN COMMENTAIRE : val colorModifiers = listOf("noires", "noire", "noirs", "noir", "nouvelles", "nouvelle", "nouveaux", "nouveau")
        val modifierWordsList = (preparationModifiers + vocab.ingredientPreparationModifiers + vocab.ingredientVarietyQualifiers).distinct()
        val modifierWords = modifierWordsList.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it.lowercase()) }

        val seasoningPhrases = vocab.ingredientEndMarkers.filter { it.contains(" ") }
        val seasoningRegex = seasoningPhrases.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }

        val qtyPattern = "(?:\\d+(?:/\\d+)?|(?<=\\s|^)[1Il!|](?!\\p{L})(?:/\\d+)?)"

        val potentialSplits = Regex(
            "(?<=[\\p{L}).,])(?<!\\b(?:$connectors))\\s+(?!(?:$connectors|$modifierWords)\\b)(?<!\\()(?=$qtyPattern\\s+[\\p{L}])|" +
            "(?<=[\\p{L},])(?<!\\b(?:$connectors))\\s+(?!(?:$modifierWords)\\b)(?=$otherKeywordsRegex)|" +
            "(?<=[\\p{L},])(?<!\\b(?:$connectors))\\s+(?=(?:$hacheRegex)\\b\\s+(?:de|du|d'|d\\s+))|" +
            "(?<=[\\p{L}])\\s+(?=(?:$seasoningRegex)\\b)",
            RegexOption.IGNORE_CASE
        )

        val sb = StringBuilder(cleanedLine)
        var offset = 0
        potentialSplits.findAll(cleanedLine).forEach { match ->
            LogManager.d(TAG, "DEBUG SPLIT MATCH = '" + match.value + "' at " + match.range + " in '" + cleanedLine + "'")
            val matchEndText = cleanedLine.substring(match.range.last + 1).trimStart()
            val isParenthesisQuantity = matchEndText.startsWith("(") || OcrTextUtils.isInsideParentheses(cleanedLine, match.range.first)
            if (!isParenthesisQuantity) {
                val splitPos = match.range.first + offset
                sb.insert(splitPos + 1, "##SPLIT##")
                offset += "##SPLIT##".length
            }
        }

        return sb.toString().split("##SPLIT##")
            .map { it.trim().replace(Regex("[,:;\\s\\-]+$"), "") }
            .filter { it.isNotBlank() }
    }
}
