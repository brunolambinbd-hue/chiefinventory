package com.chefinventory.app.utils

/**
 * Assistant dédié à la beautification et au nettoyage final des lignes d'ingrédients lors de l'Étape 5.
 *
 * Responsabilités :
 * - Regrouper les qualificatifs de variétés d'ingrédients orphelines réparties sur 2 lignes ([Ocr5BeautifierIngredientVarietyMerger]).
 * - Forcer la majuscule initiale sur chaque nom d'ingrédient.
 * - Supprimer les en-têtes de section résiduels ("INGRÉDIENTS:", "Composition:").
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr5BeautifierIngredient {

    /**
     * Effectue la beautification et le regroupement des qualificatifs de variétés d'ingrédients orphelins.
     *
     * @param ingredients La liste des lignes d'ingrédients issues de [Ocr4Merger].
     * @param baseIngredients Liste des ingrédients de base durant un qualificatif (`ingredient_varieties.xml`).
     * @param varietyQualifiers Liste des qualificatifs de variétés (`ingredient_varieties.xml`).
     * @return La liste nettoyée des ingrédients avec majuscule initiale et sans en-têtes résiduels.
     */
    fun beautifyIngredients(
        ingredients: List<String>,
        baseIngredients: List<String> = emptyList(),
        varietyQualifiers: List<String> = emptyList(),
        offTaxonomyList: List<String> = emptyList()
    ): List<String> {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val fullDictionary = (vocab.commonIngredientsNoQty + offTaxonomyList).distinct()
        val dictHashSet = fullDictionary.map { OcrLevenshteinUtils.stripAccents(it) }.toSet()
        val standaloneTrashWords = (vocab.standaloneArticles + vocab.hangingConnectors + vocab.priceTitleKeywords + vocab.wineTitleKeywords)
            .map { it.lowercase().trim() }
            .toSet()
        val headerTrashWords = vocab.ocr1ProtectedIngredientsHeaders.map { it.lowercase().trim() }.toSet()

        // HARDCODED CONSERVÉ EN COMMENTAIRE : val containerAndMeasurementUnits = listOf("boîte", "boite", "boîtes", "boites", "sachet", "sachets", "paquet", "paquets", "verre", "verres", "tranche", "tranches", "gousse", "gousses", "branche", "branches", "pincée", "pincées", "bocal", "bocaux", "botte", "bottes", "barquette", "barquettes", "ravier", "raviers", "pot", "pots", "pointe", "pointes", "filet", "filets", "cuisse", "cuisses", "aile", "ailes", "pilon", "pilons", "patte", "pattes", "pavé", "pavés", "pave", "paves", "escalope", "escalopes", "côte", "côtes", "côtelette", "côtelettes", "magret", "magrets", "aiguillette", "aiguillettes", "paupiette", "paupiettes", "darne", "darnes", "noix", "boule", "boules", "bille", "billes")
        val containerAndMeasurementUnits = vocab.ingredientMeatCuts

        // HARDCODED CONSERVÉ EN COMMENTAIRE : val articlesAndDeterminers = (vocab.standaloneArticles + listOf("un", "une", "des", "du", "de", "d'", "le", "la", "l'", "quelques", "plusieurs", "certains", "certaines")).map { OcrLevenshteinUtils.stripAccents(it.trim().lowercase()) }
        val articlesAndDeterminers = vocab.standaloneArticles.map { OcrLevenshteinUtils.stripAccents(it.trim().lowercase()) }

        // HARDCODED CONSERVÉ EN COMMENTAIRE : listOf("frais", "fraîche", "fraiche", "haché", "hachée", ..., "quartiers")
        val allAdjectivesAndModifiers = (
            vocab.ingredientPreparationModifiers + 
            vocab.ingredientPreparationSuffixModifiers + 
            vocab.ingredientVarietyQualifiers + 
            vocab.culinaryMeasurementUnits + 
            vocab.countableContainerUnits + 
            vocab.ingredientFillers + 
            containerAndMeasurementUnits + 
            articlesAndDeterminers + 
            vocab.ingredientFruitParts +
            vocab.nonIngredientSpanExclusions
        ).map { OcrLevenshteinUtils.stripAccents(it.trim()).uppercase() }.toSet()

        val mergedVarieties = Ocr5BeautifierIngredientVarietyMerger.beautifyIngredientVarieties(ingredients, baseIngredients, varietyQualifiers)

        return mergedVarieties.map { line ->
            beautifySingleIngredientLine(
                line, vocab, fullDictionary, dictHashSet, standaloneTrashWords, allAdjectivesAndModifiers
            )
        }.filter { line ->
            val lower = line.lowercase().trim().removeSuffix(":").removeSuffix(".")
            val isHeaderTrash = headerTrashWords.any { header -> lower.startsWith(header) }
            val hasMeaningfulWord = Regex("\\p{L}{3,}").containsMatchIn(line)
            line.isNotBlank() && hasMeaningfulWord && !isHeaderTrash && lower !in standaloneTrashWords
        }
    }

    /**
     * Applique la règle d'accord du pluriel français (-s ou -x) lorsque la quantité numérique de l'ingrédient est supérieure à 1.0.
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée.
     * @param quantity La quantité numérique extraite (null si aucune).
     * @param vocab Le vocabulaire métier OCR.
     * @return La ligne d'ingrédient accordée au pluriel si nécessaire.
     */
    fun applyFrenchPluralIfQuantityGreaterThanOne(cleanedLine: String, quantity: Double?, vocab: OcrVocabulary): String {
        if (quantity == null || quantity <= 1.0 || cleanedLine.isBlank()) return cleanedLine

        val parsed = IngredientParser.parse(cleanedLine, vocab.culinaryMeasurementUnits)
        val unit = parsed.unit?.lowercase()

        // 1. Si une unité est présente : pluraliser uniquement si l'unité est un conteneur décomptable (gousse, tranche, branche, pincée...)
        if (unit != null) {
            val containerUnits = vocab.countableContainerUnits.map { OcrLevenshteinUtils.stripAccents(it).lowercase() }.toSet()
            val cleanUnitWord = unit.split(Regex("\\s+"))[0].trim()
            if (OcrLevenshteinUtils.stripAccents(cleanUnitWord).lowercase() in containerUnits) {
                val pluralUnit = cleanUnitWord + "s"
                val pattern = Regex("(?iu)\\b${Regex.escape(cleanUnitWord)}\\b")
                return pattern.replace(cleanedLine, java.util.regex.Matcher.quoteReplacement(pluralUnit))
            }
            return cleanedLine // Ne pas modifier les unités abrégées (g, kg, cl, dl, l) ni les ingrédients massiques (farine, beurre)
        }

        // 2. Si aucune unité n'est présente (ex: "4 petites tomate"), pluraliser le nom d'ingrédient décomptable
        val name = parsed.name.trim()
        if (name.isEmpty()) return cleanedLine

        val parts = name.split(Regex("(?i)\\s+(?:de|d'|du|des)\\s+"))
        val basePart = parts[0].trim()
        val words = basePart.split(Regex("\\s+"))
        val targetWord = words.last()

        val lastChar = targetWord.lowercase().last()
        if (lastChar == 's' || lastChar == 'x') {
            return cleanedLine
        }

        val pluralWord = if (targetWord.endsWith("eau", ignoreCase = true) || targetWord.endsWith("eu", ignoreCase = true)) {
            targetWord + "x"
        } else {
            targetWord + "s"
        }

        val pattern = Regex("(?iu)\\b${Regex.escape(targetWord)}\\b")
        return pattern.replace(cleanedLine, java.util.regex.Matcher.quoteReplacement(pluralWord))
    }

    /**
     * Effectue la correction contextuelle spécifique du mot "boules" en "moules" lorsqu'un contexte de moules (zélande, marinière, bouchot, etc.) est détecté hors contexte dessert/fruit.
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée en cours de traitement.
     * @param vocab Le vocabulaire métier OCR.
     * @return La ligne d'ingrédient corrigée si nécessaire.
     */
    internal fun correctMusselContextWord(cleanedLine: String, vocab: OcrVocabulary): String {
        val lowerLine = cleanedLine.lowercase()
        val isFruitOrDessertContext = vocab.bouleLegitimateContextKeywords.any { lowerLine.contains(it.lowercase()) }
        val isMusselContext = !isFruitOrDessertContext && vocab.musselContextKeywords.any { lowerLine.contains(it.lowercase()) }

        return if (isMusselContext && Regex("(?iu)\\bboules?\\b").containsMatchIn(cleanedLine)) {
            cleanedLine.replace(Regex("(?iu)\\bboules?\\b"), "moules")
        } else {
            cleanedLine
        }
    }

    /**
     * Effectue la recherche de correction orthographique Levenshtein sur un mot individuel d'ingrédient s'il est inconnu du dictionnaire.
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée en cours de traitement.
     * @param word Le mot brut extrait du nom d'ingrédient.
     * @param fullDictionary Le dictionnaire complet des noms d'ingrédients connus.
     * @param dictHashSet Le dictionnaire normalisé (sans accents).
     * @param standaloneTrashWords Les mots poubelles autonomes.
     * @param allAdjectivesAndModifiers L'ensemble des adjectifs, modificateurs et unités.
     * @return La ligne d'ingrédient avec le mot remplacé si une meilleure correspondance Levenshtein est trouvée, ou la ligne d'origine.
     */
    internal fun correctWordWithLevenshtein(
        cleanedLine: String,
        word: String,
        fullDictionary: List<String>,
        dictHashSet: Set<String>,
        standaloneTrashWords: Set<String>,
        allAdjectivesAndModifiers: Set<String>
    ): String {
        val cleanWord = word.trim().trim('.', ',', ';', ':', '!', '?', '•', '-', '*', '(', ')', '«', '»', '"')
        val cleanWordAccent = OcrLevenshteinUtils.stripAccents(cleanWord)
        val cleanWordSingular = cleanWordAccent.lowercase().removeSuffix("s").removeSuffix("x")
        val isAlreadyInDict = dictHashSet.contains(cleanWordAccent) || dictHashSet.contains(cleanWordSingular)

        if (isAlreadyInDict) return cleanedLine

        val cleanLower = cleanWord.lowercase()
        var wordToMatch = cleanWord
        var elisionPrefix = ""
        if (cleanLower.length > 2 && (cleanLower[1] == '\'' || cleanLower[1] == '’')) {
            val firstChar = cleanLower[0]
            if (firstChar == 'd' || firstChar == 'l') {
                elisionPrefix = cleanWord.substring(0, 2)
                wordToMatch = cleanWord.substring(2)
            }
        }

        val upperAccent = cleanWordAccent.uppercase()
        val upperSingular = cleanWordSingular.uppercase()
        val isProtectedModifier = upperAccent in allAdjectivesAndModifiers || upperSingular in allAdjectivesAndModifiers

        if (wordToMatch.length > 3 && wordToMatch.lowercase() !in standaloneTrashWords && !isProtectedModifier) {
            val singleWordDict = fullDictionary.filter { !it.trim().contains(" ") }
            val bestMatch = OcrLevenshteinUtils.findBestMatch(wordToMatch, singleWordDict)
            if (bestMatch != null) {
                return applyLevenshteinReplacement(cleanedLine, cleanWord, wordToMatch, bestMatch, elisionPrefix)
            }
        }
        return cleanedLine
    }

    /**
     * Applique le remplacement Levenshtein sur une ligne d'ingrédient si la distance est inférieure ou égale au maximum toléré et qu'il ne s'agit pas d'une simple différence de pluriel.
     *
     * @param cleanedLine La ligne d'ingrédient nettoyée en cours de traitement.
     * @param cleanWord Le mot d'origine à remplacer dans la ligne.
     * @param wordToMatch Le mot sans préfixe d'élision à comparer.
     * @param bestMatch La meilleure correspondance trouvée dans le dictionnaire.
     * @param elisionPrefix Le préfixe d'élision conservé (ex: "d'", "l'"), ou chaîne vide.
     * @return La ligne modifiée si le remplacement Levenshtein est valide et applicable, ou la ligne d'origine.
     */
    internal fun applyLevenshteinReplacement(
        cleanedLine: String,
        cleanWord: String,
        wordToMatch: String,
        bestMatch: String,
        elisionPrefix: String
    ): String {
        val dist = OcrLevenshteinUtils.distance(OcrLevenshteinUtils.stripAccents(wordToMatch), OcrLevenshteinUtils.stripAccents(bestMatch))
        val maxAllowed = OcrLevenshteinUtils.getMaxAllowedErrors(bestMatch.length)
        if (dist > maxAllowed) return cleanedLine

        val isPluralDiffOnly = wordToMatch.lowercase().trim().removeSuffix("s").removeSuffix("x") == bestMatch.lowercase().trim().removeSuffix("s").removeSuffix("x")
        if (isPluralDiffOnly) return cleanedLine

        val cleanBest = bestMatch.replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_FULL, "").trim()
        val finalReplacement = if (elisionPrefix.isNotEmpty()) "$elisionPrefix$cleanBest" else cleanBest
        val pattern = Regex("(?iu)(?:^|(?<=\\s|\\b))${Regex.escape(cleanWord)}(?:$|(?=\\s|\\b))")

        return if (pattern.containsMatchIn(cleanedLine)) {
            pattern.replace(cleanedLine, java.util.regex.Matcher.quoteReplacement(finalReplacement))
        } else {
            cleanedLine
        }
    }

    /**
     * Effectue le nettoyage, la correction orthographique, l'accord du pluriel et la capitalisation d'une ligne d'ingrédient individuelle.
     *
     * @param line La ligne brute d'ingrédient issue de [Ocr4Merger].
     * @param vocab Le vocabulaire métier OCR.
     * @param fullDictionary Le dictionnaire complet d'ingrédients.
     * @param dictHashSet Le dictionnaire normalisé (sans accents).
     * @param standaloneTrashWords Les mots poubelles autonomes.
     * @param allAdjectivesAndModifiers L'ensemble des adjectifs et modificateurs.
     * @return La ligne d'ingrédient nettoyée et beautifiée.
     */
    internal fun beautifySingleIngredientLine(
        line: String,
        vocab: OcrVocabulary,
        fullDictionary: List<String>,
        dictHashSet: Set<String>,
        standaloneTrashWords: Set<String>,
        allAdjectivesAndModifiers: Set<String>
    ): String {
        var cleaned = clean3sIngredientScoria(line, vocab)
        cleaned = cleaned.replace(Regex("^\\s*[.\\-,•*!;:?\\s]+"), "").trim()
        cleaned = cleaned.replace(Regex("(?i)(?<=\\b\\p{L}{2,20}\\s)[a-zA-Z]$"), "").trim()
        cleaned = cleaned.replace(Regex("[,:;\\s.]+$"), "").trim()

        val parsed = IngredientParser.parse(cleaned, vocab.culinaryMeasurementUnits)
        val name = parsed.name.trim()
        if (name.isNotEmpty()) {
            val nameWords = name.replace(OcrRegexes.Ingredients.PARENTHESES, " ").trim().split(Regex("\\s+"))
            nameWords.forEach { word ->
                cleaned = correctWordWithLevenshtein(
                    cleaned, word, fullDictionary, dictHashSet, standaloneTrashWords, allAdjectivesAndModifiers
                )
            }
            cleaned = correctMusselContextWord(cleaned, vocab)
        }

        cleaned = applyFrenchPluralIfQuantityGreaterThanOne(cleaned, parsed.quantity, vocab)

        if (cleaned.isNotEmpty()) {
            val first = cleaned[0]
            if (first.isLowerCase()) {
                cleaned = first.titlecase() + cleaned.substring(1)
            }
        }
        return cleaned
    }

    /**
     * Nettoie les puces, pictogrammes d'édition parasites '3s', 'S3', '3' et lettres orphelines (S, H, St) en début ou fin de ligne d'ingrédient,
     * tout en préservant les connecteurs de liaison suspendus ("de", "d'").
     */
    internal fun clean3sIngredientScoria(line: String, vocab: OcrVocabulary? = null): String {
        var cleaned = line.trim()
        // Purge d'un bloc final en MAJUSCULES terminé par '*' (ex: "FONDUE EE *", "poivre du moulin FONDUE EE *")
        cleaned = cleaned.replace(Regex("(?:^|\\s+)[\\p{Lu}]{2,}(?:\\s+[\\p{Lu}]{1,})*\\s*\\*\\s*$"), "").trim()
        val hangingSet = if (vocab != null) {
            vocab.hangingConnectors.map { it.lowercase().trim() }.toSet()
        } else {
            setOf("de", "du", "d'", "des", "au", "aux", "en", "à", "a")
        }
        val trailingWord = cleaned.split(Regex("\\s+")).last().lowercase().removeSuffix(".").trim()

        if (trailingWord !in hangingSet) {
            cleaned = cleaned.replace(Regex("(?i)\\s+\\b(?:3s|s3|S3|3S|3|[a-z]{1,2})\\.?$"), "").trim()
        } else {
            cleaned = cleaned.replace(Regex("(?i)\\s+\\b(?:3s|s3|S3|3S|3)\\b$"), "").trim()
        }
        cleaned = cleaned.replace(Regex("(?i)^[•*\\-\\s]*3s\\s+(?=[\\p{L}])"), "3 ").trim()
        return cleaned
    }
}
