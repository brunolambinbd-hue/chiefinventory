package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Étape 4 du pipeline OCR : Fusion et Reconstruction Sémantique des Lignes Intermédiaires.
 *
 * Responsabilités :
 * - Fusionner les lignes d'ingrédients ou de consignes tronquées par un saut de ligne ou une césure par tiret (`-`).
 * - Détecter les noms et connecteurs suspendus en fin de ligne (*"de"*, *"du"*, *"vinaigre"*, *"huile"*).
 * - Recoller les qualificatifs de préparation orphelins (*"haché"*, *"émincé"*).
 * - Découper les blocs d'instructions narratives en phrases individuelles ordonnées (une phrase par ligne).
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr4Merger {
    private const val TAG = "Ocr4Merger"
    private val RANGE_CONNECTOR_SUFFIXES = listOf(" ou", " à", " a", "-")
    private val SALT_PREPOSITION_PREFIXES = listOf("de ", "d'")
    private val PEPPER_PREPOSITION_PREFIXES = listOf("de ", "du ", "d'")
    private val LINKING_PREPOSITION_PREFIXES = listOf("de ", "d'", "du ", "des ")
    private val HYPHEN_STANDALONE_CONJUNCTIONS = setOf("et", "ou")

    /**
     * Fusionne les lignes d'ingrédients tronquées et scinde ensuite les lignes combinées.
     *
     * @param rawIngredients La liste des lignes d'ingrédients brutes issues de [Ocr3Categorizer].
     * @param preparationModifiers La liste des adjectifs/modificateurs de préparation (`modifiers.xml`).
     * @param commonIngredients La liste des ingrédients connus sans quantité (`ingredients.xml`).
     * @param mandatoryComplements La liste des compléments d'ingrédients obligatoires (`complement_ingredients.xml`).
     * @param customConnectors Liste personnalisée de connecteurs de liaison.
     * @return La liste finale des ingrédients reconstitués et séparés.
     */
    fun mergeIngredients(
        rawIngredients: List<String>, 
        preparationModifiers: List<String>, 
        commonIngredients: List<String>,
        mandatoryComplements: List<String> = emptyList(),
        customConnectors: List<String> = emptyList(),
        saltOrigins: List<String> = emptyList(),
        pepperOrigins: List<String> = emptyList(),
        offTaxonomyList: List<String> = emptyList()
    ): List<String> {
        if (rawIngredients.isEmpty()) return emptyList()
        LogManager.d(TAG, "--- mergeIngredients START ---")

        val intermediateMerged = mutableListOf<String>()
        var current = ""
        var prevOriginalLine = ""

        for (line in rawIngredients) {
            val normalizedLine = Ocr1Corrector.normalize(line)
            if (normalizedLine.isEmpty()) continue

            if (current.isEmpty()) {
                current = normalizedLine
                prevOriginalLine = line
                continue
            }

            val isNewStart = startsWithQuantity(normalizedLine)
            val isNextCommonIngredient = commonIngredients.any { it.trim().lowercase() == normalizedLine.lowercase() }
            val prevIsHanging = isHanging(current, customConnectors)
            val nextStartsWithConnector = startsWithConnector(normalizedLine, customConnectors)
            val nextIsModifier = isOrphanModifier(normalizedLine, preparationModifiers)
            val prevEndsWithPunctuation = current.trimEnd().endsWith(".")
            val prevWasHyphenated = prevOriginalLine.trimEnd().endsWith("-")

            val hasUnclosedParen = current.count { it == '(' } > current.count { it == ')' }
            val currentLowerTrimmed = current.lowercase().trim()
            val normalizedLower = normalizedLine.lowercase()
            val prevEndsWithRangeConnector = RANGE_CONNECTOR_SUFFIXES.any { currentLowerTrimmed.endsWith(it) }
            val vocab = OcrVocabularyLoader.loadFromProjectResources()
            val isCurrentSubHeader = IngredientParser.isIngredientSubHeader(current, vocab)
            val isNextSubHeader = IngredientParser.isIngredientSubHeader(normalizedLine, vocab)
            val activeSaltOrigins = saltOrigins.ifEmpty { vocab.saltVarietyOrigins }
            val activePepperOrigins = pepperOrigins.ifEmpty { vocab.pepperDeOriginItems }
            val endsWithPepper = currentLowerTrimmed.endsWith(Ocr4MergerSeasoningHelper.SEASONING_PEPPER)
            val endsWithSalt = currentLowerTrimmed.endsWith(Ocr4MergerSeasoningHelper.SEASONING_SALT)
            val isSeasoningMerge = (endsWithPepper && Ocr4MergerSeasoningHelper.isPepperWithPrepositionOrigin(normalizedLine, activePepperOrigins)) ||
                    (endsWithSalt && Ocr4MergerSeasoningHelper.isSaltWithPrepositionOrigin(normalizedLine, activeSaltOrigins))
            val isInvalidSaltMerge = endsWithSalt &&
                    SALT_PREPOSITION_PREFIXES.any { normalizedLower.startsWith(it) } &&
                    !isSeasoningMerge
            val isInvalidPepperMerge = endsWithPepper &&
                    PEPPER_PREPOSITION_PREFIXES.any { normalizedLower.startsWith(it) } &&
                    !isSeasoningMerge
            val nextStartsWithPreposition = LINKING_PREPOSITION_PREFIXES.any { normalizedLower.startsWith(it) }
            val nextIsComplement = isSeasoningMerge || mandatoryComplements.any { it.trim().equals(normalizedLine, ignoreCase = true) }
            val allowMerge = isSeasoningMerge || (!isCurrentSubHeader && !isNextSubHeader && !isInvalidSaltMerge && !isInvalidPepperMerge && (!isNewStart && (!isNextCommonIngredient || prevIsHanging || nextStartsWithPreposition || nextIsComplement) || hasUnclosedParen || prevEndsWithRangeConnector) && !prevEndsWithPunctuation && (prevIsHanging || nextStartsWithConnector || prevWasHyphenated || nextIsModifier || nextIsComplement || prevEndsWithRangeConnector))

            if (allowMerge) {
                if (prevWasHyphenated) {
                    val currentClean = current.trimEnd()
                    val charBeforeDash = if (currentClean.endsWith("-")) {
                        if (currentClean.length >= 2) currentClean[currentClean.length - 2] else null
                    } else {
                        currentClean.lastOrNull()
                    }

                    val endsWithLetter = charBeforeDash?.isLetter() == true
                    val startsWithLetter = normalizedLine[0].isLetter()

                    val rawLastWord = currentClean.dropLast(1).trim().split(TextNormalizer.MULTI_SPACES).last().lowercase()
                    val baseWord = rawLastWord.replace(OcrRegexes.Titles.NON_LETTER_PREFIX, "").trim()
                    val nextWord = normalizedLine.trim().split(TextNormalizer.MULTI_SPACES).first().lowercase().removeSuffix(".").removeSuffix(",").replace(Regex("[^\\p{L}] +$"), "")

                    val candidateHyphenatedWord = "${baseWord}-${nextWord}".lowercase().trim()
                    val isRealCompoundWord = vocab.standaloneHyphenatedWords.any { it.trim().equals(candidateHyphenatedWord, ignoreCase = true) }
                    val isHyphenatedPrefix = baseWord in vocab.hyphenatedPrefixes.map { it.lowercase().trim() }.toSet()
                    val isStandaloneWordHyphenated = isRealCompoundWord || isHyphenatedPrefix || baseWord in HYPHEN_STANDALONE_CONJUNCTIONS

                    if (isHyphenatedPrefix || isRealCompoundWord) {
                        val base = if (currentClean.endsWith("-")) currentClean.dropLast(1) else currentClean
                        current = "${base.trim()}-${normalizedLine.trim()}"
                    } else if (endsWithLetter && startsWithLetter && !isStandaloneWordHyphenated) {
                        val base = if (currentClean.endsWith("-")) currentClean.dropLast(1) else currentClean
                        current = base.trim() + normalizedLine.trim()
                    } else {
                        val base = current.trimEnd()
                        current = if (base.endsWith(" -") || hasUnclosedParen) {
                            val cleanBase = if (base.endsWith(" -")) base else if (base.endsWith("-")) base.dropLast(1).trimEnd() + " -" else base
                            "$cleanBase ${normalizedLine.trim()}"
                        } else if (base.endsWith("-")) {
                            base.dropLast(1).trimEnd() + " " + normalizedLine.trimStart()
                        } else {
                            "$base ${normalizedLine.trim()}"
                        }
                    }
                } else {
                    val lineToAdd = if (nextStartsWithConnector) normalizedLine[0].lowercase() + normalizedLine.substring(1) else normalizedLine
                    current = "${current.trim()} ${lineToAdd.trim()}"
                }
            } else {
                intermediateMerged.add(current)
                current = normalizedLine
            }
            prevOriginalLine = line
        }
        if (current.isNotEmpty()) intermediateMerged.add(current)

        val finalSplitList = mutableListOf<String>()
        for (mergedIng in intermediateMerged) {
            val splits = Ocr4MergerIngredientSplitter.splitCombinedIngredients(
                mergedIng, 
                commonIngredients, 
                mandatoryComplements, 
                preparationModifiers,
                emptyList(),
                emptyList(),
                offTaxonomyList
            )
            finalSplitList.addAll(splits)
        }

        return finalSplitList
    }

    /**
     * Fusionne les blocs d'instructions narratives tronqués et les découpe en une phrase unique par ligne.
     *
     * @param rawInstructions La liste des lignes d'instructions brutes issues de [Ocr3Categorizer].
     * @return La liste des consignes de préparation reconstruites et séparées phrase par phrase.
     */
    fun mergeInstructions(rawInstructions: List<String>): List<String> {
        if (rawInstructions.isEmpty()) return emptyList()
        LogManager.d(TAG, "--- mergeInstructions START ---")

        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val articlesAndConnectors = (vocab.standaloneArticles + vocab.hangingConnectors + vocab.ingredientConnectors).map { it.lowercase().trim() }.distinct()

        val resultSentences = mutableListOf<String>()
        var currentBlock = ""
        var prevOriginalLine = ""

        for (line in rawInstructions) {
            val normalizedLine = Ocr1Corrector.normalize(line)
            if (normalizedLine.isEmpty()) continue

            val prevWasHyphenated = prevOriginalLine.trimEnd().endsWith("-")
            val trailingWord = currentBlock.trimEnd().lowercase().split(TextNormalizer.MULTI_SPACES).last().removeSuffix(".").removeSuffix(",")
            val endsWithParasiteArticle = trailingWord in articlesAndConnectors

            val isAbbreviationDot = vocab.culinaryMeasurementUnits.any { unit ->
                unit.endsWith(".") && currentBlock.trimEnd().lowercase().endsWith(" ${unit.lowercase()}")
            }

            val transitiveActionVerbs = vocab.stepActionKeywords.map { it.trim().lowercase() }.toSet()
            val isTransitiveActionVerb = trailingWord in transitiveActionVerbs
            val normalizedTrimmed = normalizedLine.trim()
            val nextStartsWithLowercaseOrDeterminer = normalizedTrimmed[0].isLowerCase() ||
                normalizedTrimmed.lowercase().split(TextNormalizer.MULTI_SPACES).first() in articlesAndConnectors

            val isTransitiveVerbParasiteDot = currentBlock.trimEnd().endsWith(".") && isTransitiveActionVerb && nextStartsWithLowercaseOrDeterminer
            val endsWithParasiteDot = (endsWithParasiteArticle && currentBlock.trimEnd().endsWith(".")) || isTransitiveVerbParasiteDot

            val currentEndsWithPeriod = !endsWithParasiteDot && !isAbbreviationDot && currentBlock.trimEnd().let { it.endsWith(".") || it.endsWith("!") || it.endsWith("?") }
            val currentEndsWithConjunction = currentBlock.trimEnd().let { cleanBlock ->
                val lowerClean = cleanBlock.lowercase()
                val sentenceConjunctions = vocab.ocrSentenceConjunctions
                val matchesConj = sentenceConjunctions.any { conj ->
                    val lc = conj.trim().lowercase()
                    lowerClean.endsWith(" $lc") || lowerClean.endsWith(" $lc-")
                }
                matchesConj || endsWithParasiteArticle
            }
            val hasExplicitStepMarker = OcrRegexes.Beautifier.EXPLICIT_STEP_MARKER.containsMatchIn(line) ||
                OcrRegexes.Beautifier.EXPLICIT_STEP_MARKER.containsMatchIn(normalizedLine)
            val lineStartsWithConjunction = OcrRegexes.Beautifier.LEADING_CONJUNCTION.containsMatchIn(line) ||
                OcrRegexes.Beautifier.LEADING_CONJUNCTION.containsMatchIn(normalizedLine)
            val currentHasUnclosedParenthesis = currentBlock.count { it == '(' } > currentBlock.count { it == ')' }
            val isNextStep = !currentHasUnclosedParenthesis && !isAbbreviationDot && !prevWasHyphenated && (hasExplicitStepMarker || currentEndsWithPeriod || (!currentEndsWithConjunction && !lineStartsWithConjunction && (isNewStep(line, vocab) || isNewStep(normalizedLine, vocab))))

            if (currentBlock.isNotEmpty() && !isNextStep) {
                if (prevWasHyphenated) {
                    val blockClean = currentBlock.trimEnd()
                    val charBeforeDash = if (blockClean.endsWith("-")) {
                        if (blockClean.length >= 2) blockClean[blockClean.length - 2] else null
                    } else {
                        blockClean.lastOrNull()
                    }

                    val endsWithLetter = charBeforeDash?.isLetter() == true
                    val startsWithLetter = normalizedLine[0].isLetter()

                    val baseWord = blockClean.dropLast(1).trim().split(TextNormalizer.MULTI_SPACES).last().lowercase()
                    val nextWord = normalizedLine.trim().split(TextNormalizer.MULTI_SPACES).first().lowercase().removeSuffix(".").removeSuffix(",")

                    val isImperativeVerbEz = baseWord.endsWith("ez") || vocab.stepActionKeywords.any { it.lowercase().endsWith(baseWord) && baseWord.length >= 3 }
                    val isPronounClitic = nextWord in vocab.imperativePronounClitics.map { it.trim().lowercase() }.toSet()

                    val candidateHyphenatedWord = "${baseWord}-${nextWord}".lowercase().trim()
                    val isRealCompoundWord = vocab.standaloneHyphenatedWords.any { it.trim().equals(candidateHyphenatedWord, ignoreCase = true) }
                    val isHyphenatedPrefix = baseWord in vocab.hyphenatedPrefixes.map { it.lowercase().trim() }.toSet()
                    val isStandaloneWordHyphenated = isRealCompoundWord || isHyphenatedPrefix || baseWord in HYPHEN_STANDALONE_CONJUNCTIONS

                    if (isImperativeVerbEz && isPronounClitic) {
                        val base = if (blockClean.endsWith("-")) blockClean else "$blockClean-"
                        currentBlock = "${base.trim()}${normalizedLine.trim()}"
                    } else if (isRealCompoundWord || isHyphenatedPrefix) {
                        val base = if (blockClean.endsWith("-")) blockClean else "$blockClean-"
                        currentBlock = "${base.trim()}${normalizedLine.trim()}"
                    } else if (currentHasUnclosedParenthesis) {
                        val base = if (blockClean.endsWith("-")) blockClean else "$blockClean "
                        currentBlock = "${base.trim()} ${normalizedLine.trim()}"
                    } else if (endsWithLetter && startsWithLetter && !isStandaloneWordHyphenated) {
                        val base = if (blockClean.endsWith("-")) blockClean.dropLast(1) else blockClean
                        currentBlock = base.trim() + normalizedLine.trim()
                    } else {
                        val base = if (blockClean.endsWith("-")) blockClean.dropLast(1) else blockClean
                        currentBlock = "${base.trim()} ${normalizedLine.trim()}"
                    }
                } else {
                    val blockClean = currentBlock.trimEnd()
                    val sentenceConjunctions = vocab.ocrSentenceConjunctions
                    val matchesConjDot = sentenceConjunctions.any { conj ->
                        blockClean.endsWith(" ${conj.trim().lowercase()}.")
                    }
                    val isAbbreviationDot = vocab.culinaryMeasurementUnits.any { unit ->
                        unit.endsWith(".") && blockClean.lowercase().endsWith(" ${unit.lowercase()}")
                    }
                    val endsWithConjunctionDot = matchesConjDot || blockClean.endsWith(",.") || (endsWithParasiteArticle && blockClean.endsWith(".")) || isTransitiveVerbParasiteDot || isAbbreviationDot
                    val base = if (endsWithConjunctionDot && !isAbbreviationDot) blockClean.dropLast(1).trimEnd() else blockClean
                    val nextText = if (endsWithConjunctionDot && normalizedLine[0].isUpperCase()) {
                        normalizedLine[0].lowercase() + normalizedLine.substring(1)
                    } else {
                        normalizedLine
                    }
                    currentBlock = "$base ${nextText.trim()}"
                }
            } else {
                if (currentBlock.isNotEmpty()) {
                    resultSentences.addAll(splitIntoSentences(currentBlock))
                }
                currentBlock = normalizedLine
            }
            prevOriginalLine = line
        }

        if (currentBlock.isNotEmpty()) {
            resultSentences.addAll(splitIntoSentences(currentBlock))
        }

        return resultSentences
    }

    /**
     * Découpe un bloc de texte narratif en phrases individuelles d'après les ponctuations fortes (`.`, `!`, `?`).
     *
     * @param text Le bloc de texte narratif.
     * @return La liste des phrases isolées.
     */
    private fun splitIntoSentences(text: String): List<String> {
        return Ocr4MergerSentenceSplitter.splitIntoSentences(text)
    }

    /**
     * Détermine si une ligne d'ingrédient se termine par un mot suspendu ou une quantité incomplète sans nom d'ingrédient.
     *
     * @param text La ligne d'ingrédient à analyser.
     * @param customConnectors Liste de connecteurs personnalisés optionnelle.
     * @return `true` si la ligne est suspendue et doit être fusionnée avec la suivante, `false` sinon.
     */
    internal fun isHanging(text: String, customConnectors: List<String> = emptyList()): Boolean {
        val lower = text.lowercase().trim()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val articles = vocab.standaloneArticles.map { it.lowercase().trim() }
        if (articles.contains(lower)) return true

        // Détection de parenthèse ouverte non refermée ou tiret terminal (ex: "1 citron (1/2 pour le jus -")
        val hasUnclosedParenthesis = text.count { it == '(' } > text.count { it == ')' }
        val endsWithHyphen = text.trimEnd().endsWith("-")
        if (hasUnclosedParenthesis || endsWithHyphen) return true

        val parsed = IngredientParser.parse(text, vocab.culinaryMeasurementUnits)
        if (parsed.quantity != null && (parsed.name.isBlank() || parsed.name.matches(OcrRegexes.Ingredients.HANGING_UNIT_ONLY_NAME))) {
            return true
        }

        val connectors = if (customConnectors.isNotEmpty()) customConnectors else vocab.ingredientConnectors
        val endsWithConnector = connectors.any { lower.endsWith(" $it") || (it.endsWith("'") && lower.endsWith(it)) || lower == it }

        val trailingWord = lower.split(TextNormalizer.MULTI_SPACES).last().removeSuffix(".").removeSuffix(",")
        val isTrailingNumber = vocab.orphanNounNumberWords.any { it.equals(trailingWord, ignoreCase = true) } ||
            trailingWord.matches(OcrRegexes.Quantities.NUMBER_OR_FRACTION)
        val isMultiWordLine = lower.split(TextNormalizer.MULTI_SPACES).size >= 2
        val endsWithNumberWord = isTrailingNumber && isMultiWordLine

        val hangingNouns = (vocab.mandatoryComplementIngredients + vocab.culinaryMeasurementUnits).map { it.lowercase().trim() }
        val endsWithHangingNoun = hangingNouns.any { lower.endsWith(" $it") || lower == it }
        return endsWithConnector || endsWithHangingNoun || endsWithNumberWord
    }

    /**
     * Détermine si le texte commence par un connecteur de liaison d'ingrédients (ex: *"de"*, *"du"*, *"d'"*, *"au"*).
     *
     * @param text La ligne à analyser.
     * @param customConnectors Liste de connecteurs personnalisés optionnelle.
     * @return `true` si la ligne commence par un connecteur, `false` sinon.
     */
    internal fun startsWithConnector(text: String, customConnectors: List<String> = emptyList()): Boolean {
        val connectors = if (customConnectors.isNotEmpty()) customConnectors else OcrVocabularyLoader.loadFromProjectResources().ingredientConnectors
        val lower = text.lowercase().trim()
        return connectors.any { lower.startsWith("$it ") || (it.endsWith("'") && lower.startsWith(it)) || lower == it }
    }

    /**
     * Détermine si une ligne contient uniquement un adjectif de préparation orphelin (ex: *"haché"*, *"émincé"*).
     *
     * @param text La ligne à évaluer.
     * @param preparationModifiers La liste des modificateurs de préparation (`modifiers.xml`).
     * @return `true` s'il s'agit d'un adjectif orphelin devant être rattaché, `false` sinon.
     */
    private fun isOrphanModifier(text: String, preparationModifiers: List<String>): Boolean {
        val lower = text.lowercase().trim()
        if (lower.startsWith(",") || lower.startsWith("(")) return true
        val wordsCount = lower.split(TextNormalizer.MULTI_SPACES).size
        if (wordsCount > 5) return false
        val cleanStart = java.text.Normalizer.normalize(lower.replace(OcrRegexes.Titles.NON_LETTER_PREFIX, ""), java.text.Normalizer.Form.NFC)

        val isPastParticipleQualifier = cleanStart.split(TextNormalizer.WHITESPACE_OR_HYPHEN).all { word ->
            val w = word.trim()
            w.endsWith("é") || w.endsWith("ée") || w.endsWith("és") || w.endsWith("ées") ||
            w.endsWith("i") || w.endsWith("is") || w.endsWith("ie") || w.endsWith("ies")
        }
        if (isPastParticipleQualifier) return true

        return preparationModifiers.any { mod ->
            val cleanMod = java.text.Normalizer.normalize(mod.trim().lowercase(), java.text.Normalizer.Form.NFC)
            cleanStart == cleanMod || cleanStart.startsWith(cleanMod) || cleanMod.startsWith(cleanStart)
        }
    }

    /**
     * Détermine si une ligne commence par une quantité, un article ou une puce typographique.
     *
     * @param line La ligne à analyser.
     * @return `true` si la ligne commence par une quantité ou un article, `false` sinon.
     */
    private fun startsWithQuantity(line: String): Boolean {
        return OcrRegexes.Ingredients.LEADING_QUANTITY_OR_ARTICLE.containsMatchIn(line)
    }

    /**
     * Détermine si la ligne marque le début d'une nouvelle étape de consigne d'instructions.
     *
     * @param line La ligne d'instruction à évaluer.
     * @param vocab Le vocabulaire métier OCR.
     * @return `true` s'il s'agit du début d'une nouvelle étape, `false` sinon.
     */
    private fun isNewStep(line: String, vocab: OcrVocabulary): Boolean {
        val regex = OcrRegexes.getInstructionPrefixPattern(vocab.stepStartVerbs)
        return regex.containsMatchIn(line)
    }
}
