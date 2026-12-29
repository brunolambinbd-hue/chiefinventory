package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Analyseur d'ingrédients culinaires data-driven.
 *
 * Responsabilités :
 * - Décomposer une chaîne d'ingrédient brute (ex: "250 g de farine (tamisée)") en ses 4 composants structurés :
 *   nom (`"farine"`), quantité numérique (`250.0`), unité culinaire (`"g"`), information complémentaire (`"tamisée"`).
 * - Prendre en charge les fractions ("1/2"), les plages ("10 à 15"), et les quantificateurs vagues ("quelques").
 * - Consommer les expressions régulières pré-compilées et le cache d'unités de [OcrRegexes].
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object IngredientParser {

    /**
     * Représente le résultat structuré du parsing d'une ligne d'ingrédient.
     *
     * @property name Le nom principal nettoyé de l'aliment (ex: "farine", "beurre", "tomates").
     * @property quantity La quantité numérique extraite (ex: 250.0, 0.5, 1.0). Null si aucune quantité explicite.
     * @property unit L'unité de mesure culinaire identifiée (ex: "g", "c. à soupe", "cl"). Null si sans unité.
     * @property supplementalInfo Les informations de préparation ou précisions secondaires (ex: "haché", "frais", "ou 2 grosses").
     */
    data class ParsedIngredient(
        val name: String,
        val quantity: Double? = null,
        val unit: String? = null,
        val supplementalInfo: String? = null,
    )

    /**
     * Charge la liste des unités culinaires autorisées depuis les ressources XML du projet.
     *
     * @param projectDir Répertoire racine optionnel pour la résolution des ressources (par défaut : dossier courant `"."`).
     * @return La liste des unités culinaires ou une liste vide en cas d'erreur I/O.
     */
    internal fun loadDefaultUnits(projectDir: java.io.File = java.io.File(".")): List<String> {
        return try {
            OcrVocabularyLoader.loadFromProjectResources(projectDir).culinaryMeasurementUnits
        } catch (e: Exception) {
            LogManager.e("IngredientParser", "Failed to load default culinary measurement units", e)
            emptyList()
        }
    }

    /**
     * Unités de mesure culinaires par défaut chargées dynamiquement depuis `R.array.culinary_measurement_units` (`culinary_units.xml`).
     */
    internal val defaultUnits: List<String>
        get() = loadDefaultUnits()

    /**
     * Nettoie et extrait le texte restant après la quantité numérique.
     *
     * @param rawGroup2 Le groupe Regex brut représentant la suite du texte après la quantité.
     * @return Le texte nettoyé ou une chaîne vide si nul ou blanc.
     */
    internal fun extractRestText(rawGroup2: String?): String {
        if (rawGroup2 == null) {
            return ""
        }
        val trimmed = rawGroup2.trim()
        if (trimmed.isEmpty()) {
            return ""
        }
        return trimmed
    }

    /**
     * Décompose une chaîne de texte d'ingrédient brute en un objet structuré [ParsedIngredient].
     *
     * @param input La ligne de texte d'ingrédient brute (ex: "2 c. à soupe de mayonnaise").
     * @param customUnits Liste facultative d'unités de mesure personnalisées (ex: issues de [OcrVocabulary.culinaryMeasurementUnits]).
     * @return L'ingrédient décomposé et structuré.
     */
    fun parse(input: String, customUnits: List<String> = emptyList()): ParsedIngredient {
        val activeUnits = customUnits.ifEmpty { defaultUnits }
        val text = input.trim()
        if (text.isEmpty()) {
            return ParsedIngredient("")
        }

        // 1. Isoler les informations complémentaires entre parenthèses uniquement en début ou fin
        // de ligne (bloc équilibré unique) afin de préserver la position exacte des parenthèses
        // multiples ou médianes (ex. Loukoum, Spritz, Carbonade flamande) et imbriquées (Banana split).
        val (workingText, supplementalInfo) = extractPositionalParenthetical(text)

        // 2. Traiter le cas spécial des fractions pures (ex: "1/2 verre d'eau", "3/4 l", "le jus de 1/2 citron")
        val fractionMatch = OcrRegexes.Quantities.FRACTION.find(workingText)
        if (fractionMatch != null) {
            val prefixBeforeFraction = workingText.substring(0, fractionMatch.range.first).trim()
            val isPrefixEmpty = prefixBeforeFraction.isEmpty()
            val isVaguePrefix = OcrRegexes.Ingredients.VAGUE_QUANTITY.containsMatchIn(prefixBeforeFraction)
            val isJusPrefix = prefixBeforeFraction.lowercase().startsWith("le jus")
            val isCleanPrefix = if (isPrefixEmpty) {
                true
            } else if (isVaguePrefix) {
                true
            } else {
                isJusPrefix
            }

            if (isCleanPrefix) {
                val denominator = fractionMatch.groupValues[2].toDouble()
                if (denominator == 0.0) {
                    return createParsedIngredient(name = workingText, quantity = null, unit = null, supplementalInfo = null)
                } else {
                    val numerator = fractionMatch.groupValues[1].toDouble()
                    val value = numerator / denominator

                    val restText = workingText.substring(fractionMatch.range.last + 1).trim()
                    val unitInfo = findUnit(restText, activeUnits)

                    val combinedInfo = when {
                        prefixBeforeFraction.isEmpty() -> supplementalInfo
                        supplementalInfo == null -> prefixBeforeFraction
                        else -> "$prefixBeforeFraction $supplementalInfo"
                    }

                    return createParsedIngredient(
                        name = unitInfo.remainingText,
                        quantity = value,
                        unit = unitInfo.unit,
                        supplementalInfo = combinedInfo,
                    )
                }
            }
        }

        // 3. Traiter le cas des plages numériques (ex: "10 à 15 min", "1 ou 2 gousses")
        val rangeMatch = OcrRegexes.Quantities.RANGE.find(workingText)
        if (rangeMatch != null) {
            val high = rangeMatch.groupValues[2].toDouble()

            val restText = workingText.substring(rangeMatch.range.last + 1).trim()
            val unitInfo = findUnit(restText, activeUnits)

            return createParsedIngredient(
                name = unitInfo.remainingText,
                quantity = high,
                unit = unitInfo.unit,
                supplementalInfo = supplementalInfo,
            )
        }

        // 3.5. Traiter les quantificateurs vagues (ex: "quelques branches d'aneth", "des petites feuilles de chicon")
        val vagueMatch = OcrRegexes.Ingredients.VAGUE_QUANTITY.find(workingText)
        if (vagueMatch != null) {
            val vagueWord = vagueMatch.groupValues[1].trim()
            var restText = workingText.substring(vagueMatch.range.last + 1).trim()

            val extraInfo: String?
            val adjMatch = OcrRegexes.Ingredients.ADJECTIVE_PREFIX.find(restText)
            if (adjMatch != null) {
                extraInfo = adjMatch.groupValues[1].trim()
                restText = restText.substring(adjMatch.range.last + 1).trim()
            } else {
                extraInfo = null
            }

            val unitInfo = findUnit(restText, activeUnits)

            val combinedInfoList = listOfNotNull(extraInfo, vagueWord, supplementalInfo)
            val finalInfo = combinedInfoList.joinToString(" ")

            return createParsedIngredient(
                name = unitInfo.remainingText,
                quantity = null,
                unit = unitInfo.unit,
                supplementalInfo = finalInfo,
            )
        }

        // 4. Traitement standard des quantités numériques (ex: "250 g de farine", "2 grosses tomates")
        val standardParsed = parseStandardQuantity(workingText, activeUnits)

        // Réassembler supplementalInfo si des qualificatifs supplémentaires étaient en parenthèses
        val finalInfo = when {
            supplementalInfo == null -> standardParsed.supplementalInfo
            standardParsed.supplementalInfo == null -> supplementalInfo
            else -> "$supplementalInfo ${standardParsed.supplementalInfo}"
        }

        return createParsedIngredient(
            name = standardParsed.name,
            quantity = standardParsed.quantity,
            unit = standardParsed.unit,
            supplementalInfo = finalInfo,
        )
    }

    /**
     * Assainit et purge un nom d'ingrédient des scories typographiques OCR
     * (espaces multiples, puces initiales, lettres parasites et ponctuation terminale).
     *
     * @param rawName Le nom brut d'ingrédient à assainir.
     * @return Le nom d'ingrédient nettoyé.
     */
    internal fun sanitizeIngredientName(rawName: String): String {
        return OcrRegexes.Ingredients.sanitizeIngredientName(rawName)
    }

    /**
     * Fabrique un objet [ParsedIngredient] en nettoyant et normalisant les espaces superflus du nom de l'aliment.
     *
     * @param name Le nom brut ou intermédiaire de l'aliment (ex: "  surimi   ou de crabe  ").
     * @param quantity La quantité numérique extraite (ou null si non précisée).
     * @param unit L'unité culinaire identifiée (ou null si sans unité).
     * @param supplementalInfo Les précisions de préparation ou qualificatifs secondaires (ou null si absents).
     * @return L'objet [ParsedIngredient] instancié avec le nom d'aliment purgé des espaces multiples.
     */
    internal fun createParsedIngredient(
        name: String,
        quantity: Double?,
        unit: String?,
        supplementalInfo: String?,
    ): ParsedIngredient {
        val cleanName = sanitizeIngredientName(name)
        return ParsedIngredient(cleanName, quantity, unit, supplementalInfo)
    }

    /**
     * Conteneur interne représentant le résultat de la recherche d'unité culinaire.
     *
     * @property unit L'unité identifiée (ou null si aucune unité ne correspond).
     * @property remainingText Le texte restant de l'ingrédient purgé du préfixe d'unité et des articles.
     */
    internal data class UnitInfo(val unit: String?, val remainingText: String)

    /**
     * Unités culinaires homonymes d'aliments courants (`noisette`/`noisettes`, `noix`) :
     * elles ne sont reconnues comme unité de mesure qu'en contexte `<unité> de/d' <aliment>`.
     */
    private val CONTEXTUAL_FOOD_UNITS: Set<String> = setOf("noisette", "noisettes", "noix")

    /**
     * Noms d'aliments présents dans `culinary_measurement_units` comme fragments d'unités
     * composées (`cuillère à café`, `cuillère à soupe`) : ils doivent rester indexés comme
     * aliments (ex. `"15 cl café très fort"`, `"1 bol de soupe"`) et n'être ignorés qu'en
     * contexte d'unité (`cuillère à café`, `c. à soupe`, `tasse à café`).
     */
    private val SPOON_OR_CUP_FOOD_UNITS: Set<String> = setOf("café", "cafe", "soupe")

    private val HOMONYM_FOOD_UNITS: Set<String> = CONTEXTUAL_FOOD_UNITS + SPOON_OR_CUP_FOOD_UNITS

    /**
     * Détecte un préfixe d'unité de type cuillère/tasse précédant immédiatement `CAFE` ou `SOUPE`
     * dans une ligne normalisée en majuscules sans accents (ex. `"CUILLERE A "`, `"CUIL. A "`, `"C. A "`).
     */
    private val UNIT_A_PREFIX_REGEX: Regex = Regex("(?:CUILLERE?E?S?|CUILLERS?|CUIL\\.?|TASSES?|C\\.?)\\s+A\\s+$")

    /**
     * Caractères de ponctuation, puces, parenthèses, guillemets et symboles de marque (`®`, `™`, `©`)
     * à écarter en bordure de mot lors de l'extraction de spans cliquables.
     */
    private val WORD_TRIM_CHARS: CharArray = charArrayOf(
        '.', ',', ';', ':', '!', '?', '•', '-', '*', '(', ')', '®', '™', '©', '«', '»', '"'
    )

    private val NON_WHITESPACE_TOKEN_REGEX: Regex = Regex("\\S+")

    /**
     * Compléments botaniques ou culinaires formant un aliment composé figé avec `"noix de ..."`
     * (jamais une unité de mesure : ex. `noix de muscade`, `noix de coco`, `noix de pécan`),
     * stockés en MAJUSCULES sans accents pour correspondre à [OcrLevenshteinUtils.stripAccents].
     */
    private val NOIX_COMPOUND_FOOD_COMPLEMENTS: Set<String> = setOf(
        "MUSCADE",
        "COCO",
        "PECAN",
        "CAJOU",
        "MACADAMIA",
        "SAINT-JACQUES",
        "ST-JACQUES",
        "VEAU",
        "JAMBON",
        "ENTRECOTE",
        "JOUE"
    )

    /**
     * Vérifie si une unité candidate issue de `culinary_measurement_units` est valide dans le contexte
     * de [namePart] et [finalName].
     *
     * Pour les unités homonymes d'aliments ([CONTEXTUAL_FOOD_UNITS] : `noisette`, `noisettes`, `noix`),
     * exige une préposition explicite `de`/`d'` suivie d'un nom d'aliment non vide, et rejette les
     * aliments composés figés en `"noix de <complément>"` (`noix de muscade`, `noix de coco`, etc.).
     *
     * @param unit Unité culinaire candidate.
     * @param namePart Texte brut suivant immédiatement l'unité (incluant une éventuelle préposition).
     * @param finalName Nom d'aliment résiduel après suppression de la préposition `de`/`d'`.
     * @return `true` si l'unité est valide dans ce contexte, `false` si elle désigne plutôt l'aliment.
     */
    internal fun isContextualFoodUnitValid(unit: String, namePart: String, finalName: String): Boolean {
        val lowerUnit = unit.lowercase()
        if (lowerUnit !in CONTEXTUAL_FOOD_UNITS) {
            return true
        }
        if (finalName.isEmpty() || !OcrRegexes.Ingredients.DE_PREFIX.containsMatchIn(namePart)) {
            return false
        }
        if (lowerUnit == "noix") {
            val firstComplementWord = OcrLevenshteinUtils.stripAccents(
                finalName.trim().substringBefore(' ')
            )
            if (firstComplementWord in NOIX_COMPOUND_FOOD_COMPLEMENTS) {
                return false
            }
        }
        return true
    }

    /**
     * Recherche la plus longue unité de mesure correspondant au début du texte transmis.
     *
     * @param text Le texte d'ingrédient purgé de sa quantité numérique.
     * @param activeUnits La liste ordonnée des unités culinaires autorisées.
     * @return Un conteneur [UnitInfo] avec l'unité trouvée et le texte du nom restant.
     */
    internal fun findUnit(text: String, activeUnits: List<String> = defaultUnits): UnitInfo {
        for (unit in activeUnits) {
            val unitPattern = OcrRegexes.getUnitPattern(unit)
            val match = unitPattern.find(text)
            if (match != null) {
                val namePart = text.substring(match.range.last + 1).trim()
                val finalName = namePart.replace(OcrRegexes.Ingredients.DE_PREFIX, "").trim()
                if (!isContextualFoodUnitValid(unit, namePart, finalName)) {
                    continue
                }
                return UnitInfo(unit, finalName.ifEmpty { text })
            }
        }
        return UnitInfo(null, text)
    }

    /**
     * Effectue le parsing d'une ligne d'ingrédient à quantité numérique standard (ex: "250 g de farine").
     *
     * @param input La ligne d'ingrédient brute sans parenthèses.
     * @param activeUnits La liste ordonnée des unités culinaires autorisées.
     * @return L'ingrédient décomposé.
     */
    internal fun parseStandardQuantity(input: String, activeUnits: List<String>): ParsedIngredient {
        val matcher = OcrRegexes.Quantities.STANDARD.matcher(input)
        if (matcher.find()) {
            val qtyStr = matcher.group(1)
            val qty = qtyStr!!.replace(',', '.').toDoubleOrNull()

            val rawGroup2 = matcher.group(2)
            var restText = extractRestText(rawGroup2)

            val extraInfo: String?
            val adjMatch = OcrRegexes.Ingredients.ADJECTIVE_PREFIX.find(restText)
            if (adjMatch != null) {
                extraInfo = adjMatch.groupValues[1].trim()
                restText = restText.substring(adjMatch.range.last + 1).trim()
            } else {
                extraInfo = null
            }

            val unitInfo = findUnit(restText, activeUnits)

            return createParsedIngredient(
                name = unitInfo.remainingText,
                quantity = qty,
                unit = unitInfo.unit,
                supplementalInfo = extraInfo,
            )
        }

        val unitInfo = findUnit(input, activeUnits)
        if (unitInfo.unit != null) {
            return createParsedIngredient(
                name = unitInfo.remainingText,
                quantity = null,
                unit = unitInfo.unit,
                supplementalInfo = null,
            )
        }

        return createParsedIngredient(
            name = input,
            quantity = null,
            unit = null,
            supplementalInfo = null,
        )
    }

    /**
     * Tente d'étendre la fin de l'index du mot d'ingrédient [currentEnd] si l'aliment de base est un liquide (ex: "Vinaigre de vin", "Huile d'olive").
     *
     * @param remainingAfterBase La sous-chaîne de texte suivant le nom de l'aliment de base.
     * @param currentEnd L'index de fin actuel du mot d'ingrédient.
     * @param fullDict Le dictionnaire complet des ingrédients connus.
     * @return Le nouvel index de fin étendu au complément, ou [currentEnd] si aucun complément valide n'est trouvé.
     */
    internal fun extendLiquidCompoundEnd(
        remainingAfterBase: String,
        currentEnd: Int,
        fullDict: List<String>
    ): Int {
        val compoundMatch = OcrRegexes.Ingredients.COMPOUND_LIQUID_CONNECTOR.find(remainingAfterBase)
        if (compoundMatch != null) {
            val complementWord = OcrLevenshteinUtils.stripAccents(compoundMatch.groupValues[1].lowercase())
            val isValidComplement = fullDict.any { dict ->
                val cleanDict = OcrLevenshteinUtils.stripAccents(dict.lowercase())
                cleanDict == complementWord || cleanDict.startsWith(complementWord) || cleanDict.endsWith(complementWord)
            }
            if (isValidComplement) {
                return currentEnd + compoundMatch.value.length
            }
        }
        return currentEnd
    }

    /**
     * Recherche un intervalle [IntRange] tolérant aux variations de pluriels (`-s` / `-x`) de
     * [cleanItemNoPrefix] dans [lineAccent], en ignorant la ponctuation périphérique ([WORD_TRIM_CHARS])
     * et les élisions initiales (`d'`, `l'`) tout en renvoyant les bornes exactes sans ponctuation.
     *
     * @param lineAccent La ligne d'ingrédient normalisée sans accents.
     * @param cleanItemNoPrefix L'entrée du dictionnaire d'ingrédients à rechercher sans préfixe d'article.
     * @return L'intervalle [IntRange] exact des caractères correspondants dans la ligne, ou `null` si introuvable.
     */
    internal fun findPluralTolerantSpan(
        lineAccent: String,
        cleanItemNoPrefix: String
    ): IntRange? {
        val trimmedItem = cleanItemNoPrefix.trim()
        if (trimmedItem.isEmpty()) return null
        val lineTokens = NON_WHITESPACE_TOKEN_REGEX.findAll(lineAccent).toList()
        val itemWords = trimmedItem.split(Regex("\\s+"))
        if (lineTokens.size < itemWords.size) return null

        val maxIndex = lineTokens.size - itemWords.size
        for (wIdx in 0..maxIndex) {
            var matchesAllWords = true
            var firstTrimmedStart = -1
            var lastTrimmedEnd = -1
            for (k in itemWords.indices) {
                val tok = lineTokens[wIdx + k]
                val rawTok = tok.value
                val crossesOpeningBoundary = k > 0 && rawTok.startsWith("(")
                val crossesClosingBoundary = k < itemWords.lastIndex && rawTok.last() in "),.;:"
                if (crossesOpeningBoundary || crossesClosingBoundary) {
                    matchesAllWords = false
                    break
                }
                val trimmedTok = rawTok.trim(*WORD_TRIM_CHARS)
                val candidateTok = if (k == 0) {
                    trimmedTok.replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "")
                } else {
                    trimmedTok
                }
                val lw = candidateTok.lowercase().removeSuffix("s").removeSuffix("x")
                val iw = itemWords[k].trim(*WORD_TRIM_CHARS).lowercase().removeSuffix("s").removeSuffix("x")
                if (lw != iw) {
                    matchesAllWords = false
                    break
                }
                if (k == 0) {
                    val leadOffset = rawTok.indexOf(candidateTok)
                    firstTrimmedStart = tok.range.first + leadOffset
                }
                if (k == itemWords.lastIndex) {
                    val leadOffset = rawTok.indexOf(trimmedTok)
                    lastTrimmedEnd = tok.range.first + leadOffset + trimmedTok.length
                }
            }
            if (matchesAllWords) {
                return IntRange(firstTrimmedStart, lastTrimmedEnd)
            }
        }
        return null
    }

    /**
     * Recherche les mots noyaux d'ingrédient mot-à-mot en mode fallback lorsque aucune expression multi-mots n'a été identifiée.
     *
     * @param line La ligne d'ingrédient brute.
     * @param name Le nom nettoyé extrait de l'ingrédient.
     * @param nameStartInLine L'index de début du nom d'ingrédient dans la ligne.
     * @param fullDict Le dictionnaire complet des ingrédients connus.
     * @param ignoreModifiers L'ensemble des mots modificateurs et articles à ignorer.
     * @param spans La liste mutable des intervalles [IntRange] à alimenter.
     */
    internal fun findWordByWordFallbackSpans(
        line: String,
        name: String,
        nameStartInLine: Int,
        fullDict: List<String>,
        ignoreModifiers: Set<String>,
        spans: MutableList<IntRange>
    ) {
        val words = line.split(Regex("\\s+"))
        var searchOffset = nameStartInLine
        words.forEach { word ->
            var cleanW = word.trim().trim(*WORD_TRIM_CHARS)
            cleanW = cleanW.replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
            val cleanWAccent = OcrLevenshteinUtils.stripAccents(cleanW.lowercase())

            val isSpecifier = OcrRegexes.Ingredients.PERCENTAGE_SPECIFIER.containsMatchIn(word) ||
                    OcrRegexes.Ingredients.FAT_OR_VOLUME_SPECIFIER.containsMatchIn(word)

            if (cleanWAccent.length >= 3 && cleanWAccent !in ignoreModifiers && !isSpecifier) {
                val matchesDict = fullDict.any { dictItem ->
                    val cleanItem = OcrLevenshteinUtils.stripAccents(dictItem.lowercase())
                    cleanItem.contains(cleanWAccent) || cleanWAccent.contains(cleanItem)
                }
                if (matchesDict) {
                    val start = line.indexOf(cleanW, searchOffset, ignoreCase = true)
                    if (start >= nameStartInLine && !isSpoonOrCupUnitMatch(cleanWAccent, OcrLevenshteinUtils.stripAccents(line.substring(0, start).lowercase()) + " ", start)) {
                        val end = start + cleanW.length
                        val isOverlapping = isSpanOverlapping(start, end, spans)
                        if (!isOverlapping) {
                            spans.add(IntRange(start, end))
                            searchOffset = end
                        }
                    }
                }
            }
        }

        if (spans.isEmpty()) {
            val rawFallback = name.split(Regex("\\s+")).firstOrNull { w ->
                val cleanCw = OcrLevenshteinUtils.stripAccents(w.lowercase())
                val isSpec = OcrRegexes.Ingredients.PERCENTAGE_SPECIFIER.containsMatchIn(w) ||
                        OcrRegexes.Ingredients.FAT_OR_VOLUME_SPECIFIER.containsMatchIn(w)
                cleanCw.length >= 3 && cleanCw !in ignoreModifiers && !isSpec
            } ?: name
            val trimmedTarget = rawFallback.trim().trim(*WORD_TRIM_CHARS)
            val cleanTarget = OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE.replaceFirst(trimmedTarget, "").trim()
            val start = line.indexOf(cleanTarget, nameStartInLine, ignoreCase = true)
            if (start >= nameStartInLine) {
                spans.add(IntRange(start, start + cleanTarget.length))
            }
        }
    }

    /**
     * Tente d'étendre la fin de l'index du mot d'ingrédient [currentEnd] si l'aliment de base est un alcool ou vin (ex: "Porto ambré", "Vin de Bordeaux").
     *
     * @param remainingAfterBase La sous-chaîne de texte suivant le nom de l'alcool/vin de base.
     * @param currentEnd L'index de fin actuel du mot d'ingrédient.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return Le nouvel index de fin étendu à la couleur, au style ou à l'appellation, ou [currentEnd] sinon.
     */
    internal fun extendWineAppellationEnd(
        remainingAfterBase: String,
        currentEnd: Int,
        vocabulary: OcrVocabulary
    ): Int {
        val wineColors = vocabulary.wineColorQualifiers.map { OcrLevenshteinUtils.stripAccents(it.lowercase()) }
        if (wineColors.isNotEmpty()) {
            val colorRegex = Regex("^\\s+(?:" + wineColors.joinToString("|") { Regex.escape(it) } + ")\\b", RegexOption.IGNORE_CASE)
            colorRegex.find(remainingAfterBase)?.let { colorMatch ->
                return currentEnd + colorMatch.value.length
            }
        }
        val wineAppellationsSet = vocabulary.wineAppellations.map { OcrLevenshteinUtils.stripAccents(it.lowercase()) }.toSet()
        val appMatch = OcrRegexes.Ingredients.WINE_APPELLATION_CONNECTOR.find(remainingAfterBase)
        if (appMatch != null) {
            val appWord = OcrLevenshteinUtils.stripAccents(appMatch.groupValues[1].trim().lowercase())
            val isValidApp = wineAppellationsSet.any { app ->
                val matchesExact = app == appWord
                val matchesPrefix = appWord.startsWith(app)
                val matchesSuffix = app.startsWith(appWord)
                matchesExact || matchesPrefix || matchesSuffix
            }
            if (isValidApp) {
                return currentEnd + appMatch.value.length
            }
        }
        return currentEnd
    }

    /**
     * Entrée de dictionnaire pré-normalisée pour l'index inversé de [findCoreIngredientSpans].
     */
    internal data class PreparedDictEntry(
        val cleanItemNoPrefix: String,
        val upperNoPrefix: String,
        val originalLength: Int
    )

    /**
     * Index inversé et ensembles pré-normalisés pour accélérer [findCoreIngredientSpans]
     * de `O(lignes × 15 000 Regex)` à `O(lignes × ~20 candidats)`.
     */
    internal class CoreSpanDictionaryIndex(
        val vocabulary: OcrVocabulary,
        val normalizedDictItems: List<String>,
        val allSubHeaders: Set<String>,
        val allSubHeaderKeywords: Set<String>,
        val ignoreModifiers: Set<String>,
        val ignoreModifiersExact: Set<String>,
        val nonIngredientExclusions: Set<String>,
        val nonIngredientExclusionsExact: Set<String>,
        val actionVerbs: Set<String>,
        val exactFoodWordsLower: Set<String>,
        val mandatoryBases: Set<String>,
        val alcoholicBases: Set<String>,
        val entriesByFirstToken: Map<String, List<PreparedDictEntry>>
    )

    private val NON_ALNUM_SPLIT_REGEX = Regex("[^a-z0-9]+")
    private val NON_ALNUM_UPPER_SPLIT_REGEX = Regex("[^A-Z0-9]+")

    @Volatile
    private var cachedCoreSpanKeyVocab: OcrVocabulary? = null

    @Volatile
    private var cachedCoreSpanKeyOffList: List<String>? = null

    @Volatile
    private var cachedCoreSpanIndex: CoreSpanDictionaryIndex? = null

    @Volatile
    private var cachedSubHeaderKeyVocab: OcrVocabulary? = null

    @Volatile
    private var cachedSubHeaderSets: Pair<Set<String>, Set<String>>? = null

    private const val SUB_HEADER_MAX_LENGTH = 55
    private val SUB_HEADER_WIKI_REGEX = Regex("^={2,}\\s*(.+?)\\s*={2,}$")
    private val SUB_HEADER_LEADING_QUANTITY_REGEX = Regex("^(?:\\d|[½¼¾⅓⅔⅛])")
    private val SUB_HEADER_POUR_ARTICLE_REGEX = Regex("^pour\\s+(?:la\\s+|le\\s+|les\\s+|l')")

    internal fun clearCoreSpanIndexCache() {
        cachedCoreSpanKeyVocab = null
        cachedCoreSpanKeyOffList = null
        cachedCoreSpanIndex = null
        cachedSubHeaderKeyVocab = null
        cachedSubHeaderSets = null
    }

    private fun getOrBuildSubHeaderSets(vocabulary: OcrVocabulary): Pair<Set<String>, Set<String>> {
        val existing = cachedSubHeaderSets
        if (existing != null && cachedSubHeaderKeyVocab == vocabulary) {
            return existing
        }
        val headers = vocabulary.ingredientSubHeaders
            .map { OcrLevenshteinUtils.stripAccents(it.trim()).lowercase().replace('’', '\'') }
            .filter { it.isNotEmpty() }
            .toSet()
        val keywords = vocabulary.ingredientSubHeaderKeywords
            .map { OcrLevenshteinUtils.stripAccents(it.trim()).lowercase().replace('’', '\'') }
            .filter { it.isNotEmpty() }
            .toSet()
        val pair = headers to keywords
        cachedSubHeaderKeyVocab = vocabulary
        cachedSubHeaderSets = pair
        return pair
    }

    internal fun getOrBuildCoreSpanIndex(
        vocabulary: OcrVocabulary,
        offTaxonomyList: List<String> = emptyList()
    ): CoreSpanDictionaryIndex {
        val currentCached = cachedCoreSpanIndex
        if (currentCached != null &&
            cachedCoreSpanKeyOffList === offTaxonomyList &&
            cachedCoreSpanKeyVocab == vocabulary
        ) {
            return currentCached
        }

        val (allSubHeaders, allSubHeaderKeywords) = getOrBuildSubHeaderSets(vocabulary)

        val articlesAndDeterminers = vocabulary.standaloneArticles
            .map { it.trim().lowercase() }

        val nonIngredientExclusionsExact = vocabulary.nonIngredientSpanExclusions
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val nonIngredientExclusions = vocabulary.nonIngredientSpanExclusions
            .map { OcrLevenshteinUtils.stripAccents(it.trim()).uppercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val nonFoodCulinaryUnits = vocabulary.culinaryMeasurementUnits
            .filter { it.trim().lowercase() !in HOMONYM_FOOD_UNITS }

        val rawModifiers = vocabulary.ingredientPreparationModifiers +
            vocabulary.ingredientPreparationSuffixModifiers +
            vocabulary.ingredientVarietyQualifiers +
            nonFoodCulinaryUnits +
            vocabulary.countableContainerUnits +
            vocabulary.ingredientFillers +
            vocabulary.ingredientMeatCuts +
            articlesAndDeterminers +
            vocabulary.ingredientFruitParts +
            vocabulary.nonIngredientSpanExclusions

        val ignoreModifiersExact = rawModifiers
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val ignoreModifiers = rawModifiers
            .map { OcrLevenshteinUtils.stripAccents(it.trim()).uppercase() }
            .toSet()

        val mandatoryBases = (vocabulary.mandatoryComplementIngredients + vocabulary.compoundIngredientDeBases)
            .map { OcrLevenshteinUtils.stripAccents(it.trim().uppercase()) }
            .toSet()

        val alcoholicBases = vocabulary.alcoholicBaseWords
            .map { OcrLevenshteinUtils.stripAccents(it.trim().uppercase()) }
            .toSet()

        val fullDict = (vocabulary.commonIngredientsNoQty + vocabulary.compoundIngredientDeBases + offTaxonomyList)
            .filter { it.isNotBlank() }
            .distinct()
            .sortedByDescending { it.length }

        val normalizedDictItems = ArrayList<String>(fullDict.size)
        val bucketMap = HashMap<String, MutableList<PreparedDictEntry>>()
        val exactFoodWordsLower = HashSet<String>()
        val seenPrepared = HashSet<String>()

        for (dictItem in fullDict) {
            val lowerItem = dictItem.trim().lowercase()
            val lowerNoPrefix = lowerItem.replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_FULL, "").trim()
            val cleanItem = OcrLevenshteinUtils.stripAccents(lowerItem).replace('’', '\'')
            normalizedDictItems.add(cleanItem)

            val cleanItemNoPrefix = cleanItem.replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_FULL, "").trim()
            val isExcludedModifier = lowerNoPrefix in ignoreModifiersExact
            if (cleanItemNoPrefix.length >= 4 && !isExcludedModifier && cleanItemNoPrefix.any { it.isLetter() }) {
                exactFoodWordsLower.add(lowerNoPrefix)
                if (seenPrepared.add(cleanItemNoPrefix)) {
                    val firstToken = extractFirstTokenRoot(cleanItemNoPrefix)
                    if (firstToken.isNotEmpty()) {
                        val entry = PreparedDictEntry(
                            cleanItemNoPrefix = cleanItemNoPrefix,
                            upperNoPrefix = cleanItemNoPrefix.uppercase(),
                            originalLength = dictItem.length
                        )
                        bucketMap.getOrPut(firstToken) { mutableListOf() }.add(entry)
                    }
                }
            }
        }

        val actionVerbs = vocabulary.stepActionKeywords
            .map { OcrLevenshteinUtils.stripAccents(it.trim()).uppercase() }
            .filter { it.length >= 3 && ' ' !in it }
            .toSet()

        val built = CoreSpanDictionaryIndex(
            vocabulary = vocabulary,
            normalizedDictItems = normalizedDictItems,
            allSubHeaders = allSubHeaders,
            allSubHeaderKeywords = allSubHeaderKeywords,
            ignoreModifiers = ignoreModifiers,
            ignoreModifiersExact = ignoreModifiersExact,
            nonIngredientExclusions = nonIngredientExclusions,
            nonIngredientExclusionsExact = nonIngredientExclusionsExact,
            actionVerbs = actionVerbs,
            exactFoodWordsLower = exactFoodWordsLower,
            mandatoryBases = mandatoryBases,
            alcoholicBases = alcoholicBases,
            entriesByFirstToken = bucketMap
        )
        cachedCoreSpanKeyVocab = vocabulary
        cachedCoreSpanKeyOffList = offTaxonomyList
        cachedCoreSpanIndex = built
        return built
    }

    private fun extractFirstTokenRoot(normalizedPhrase: String): String {
        val rawFirst = normalizedPhrase.lowercase().split(NON_ALNUM_SPLIT_REGEX).first { it.isNotEmpty() }
        return rawFirst.removeSuffix("s").removeSuffix("x")
    }

    private fun extractNormalizedTokenRoots(lineAccent: String): Set<String> {
        val roots = LinkedHashSet<String>()
        for (tok in lineAccent.lowercase().split(NON_ALNUM_SPLIT_REGEX)) {
            if (tok.isNotEmpty()) {
                roots.add(tok.removeSuffix("s").removeSuffix("x"))
            }
        }
        return roots
    }

    private val NON_COMPLEMENT_CONTEXT_WORDS: Set<String> = setOf(
        "CUISSON", "QUALITE", "CHOIX", "FRITURE", "TABLE", "SOURCE",
        "POUR", "AVEC", "SANS", "DANS", "SUR",
        "FOUR", "POELE", "GRILL", "BARBECUE", "BAIN", "FEU", "MICRO",
        "DEMI", "DEUX", "TROIS", "QUATRE", "CINQ", "QUELQUES"
    )

    /**
     * Bases culinaires acceptant une liaison en `au`/`aux`/`à la`/`à l'` (ex. `"gelée au madère"`,
     * `"moutarde au poivre"`, `"mousse au chocolat"`, `"infusion au jasmin"`, `"tisane à la camomille"`),
     * à l'exclusion des plats ou viandes afin de ne jamais capturer un mode de cuisson (`"poulet au four"`).
     */
    private val AU_COMPOUND_BASES: Set<String> = setOf(
        "GELEE", "SAUCE", "MOUSSE", "MOUTARDE", "SIROP", "CREME",
        "BEURRE", "BOUILLON", "VINAIGRE", "HUILE", "LIQUEUR",
        "INFUSION", "TISANE", "GLACE"
    )

    private val NON_NEGATION_PREFIX_REGEX: Regex = Regex("(?i)(?:^|\\s)non\\s+$")
    private val ATTENTION_DISCLAIMER_REGEX: Regex = Regex("(?i)\\battention\\s*:")

    /**
     * Vérifie qu'un mot complément normalisé en majuscules sans accents est un nom alimentaire
     * valide (longueur >= 3, absent de [ignoreModifiers] et de [NON_COMPLEMENT_CONTEXT_WORDS]).
     */
    private fun isValidCompoundComplement(
        complementWord: String,
        ignoreModifiers: Set<String>
    ): Boolean {
        return complementWord.length >= 3 &&
            complementWord !in ignoreModifiers &&
            complementWord !in NON_COMPLEMENT_CONTEXT_WORDS
    }

    /**
     * Extends a mandatory compound base span (e.g. `"sirop"`, `"huile"`, `"jus"`) to include
     * its complement after `de/du/des/d'/d’` when the complement word is a valid noun
     * (length >= 3) excluded from [ignoreModifiers] and [NON_COMPLEMENT_CONTEXT_WORDS].
     *
     * @param remainingAfterBase Accent-stripped substring following the base word.
     * @param currentEnd Current end index of the base word in the line.
     * @param ignoreModifiers Normalized uppercase modifiers, units, and articles to reject.
     * @return Extended end index when a valid complement is matched, or [currentEnd] otherwise.
     */
    internal fun extendLiquidCompoundEndNormalized(
        remainingAfterBase: String,
        currentEnd: Int,
        ignoreModifiers: Set<String> = emptySet()
    ): Int {
        val compoundMatch = OcrRegexes.Ingredients.COMPOUND_LIQUID_CONNECTOR.find(remainingAfterBase)
        if (compoundMatch != null) {
            val complementWord = OcrLevenshteinUtils.stripAccents(compoundMatch.groupValues[1].lowercase())
            if (isValidCompoundComplement(complementWord, ignoreModifiers)) {
                return currentEnd + compoundMatch.value.length
            }
        }
        return currentEnd
    }

    /**
     * Étend un span de base culinaire dédiée ([AU_COMPOUND_BASES], ex. `"gelée"`, `"moutarde"`,
     * `"mousse"`) sur son complément introduit par `au`/`aux` (ex. `"gelée au madère"`),
     * en rejetant les compléments de cuisson ou modificateurs (`"four"`, `"poêle"`, etc.).
     *
     * @param remainingAfterBase Sous-chaîne sans accents suivant immédiatement le mot de base.
     * @param currentEnd Index de fin exclusif actuel du mot de base dans la ligne.
     * @param ignoreModifiers Ensemble normalisé (majuscules sans accents) des modificateurs à ignorer.
     * @return Nouvel index de fin étendu si un complément valide est trouvé, sinon [currentEnd].
     */
    internal fun extendAuCompoundEndNormalized(
        remainingAfterBase: String,
        currentEnd: Int,
        ignoreModifiers: Set<String> = emptySet()
    ): Int {
        val compoundMatch = OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR.find(remainingAfterBase)
        if (compoundMatch != null) {
            val complementWord = OcrLevenshteinUtils.stripAccents(compoundMatch.groupValues[1].lowercase())
            if (isValidCompoundComplement(complementWord, ignoreModifiers)) {
                return currentEnd + compoundMatch.value.length
            }
        }
        return currentEnd
    }

    /**
     * Recherche les composés nominalisés en tête introduits par un participe suivi de `de`/`d'`
     * (ex. `"concassé de tomates"`), sans affecter l'emploi adjectival en suffixe (`"tomates concassées"`).
     *
     * @param lineAccent Ligne normalisée sans accents.
     * @param searchStart Index de départ de la recherche dans [lineAccent].
     * @param ignoreModifiers Modificateurs normalisés à rejeter comme complément.
     * @param maxEnd Borne supérieure exclusive (longueur de la ligne originale).
     * @return Liste d'intervalles demi-ouverts [IntRange] des composés nominalisés trouvés.
     */
    internal fun findNominalizedDeCompoundSpans(
        lineAccent: String,
        searchStart: Int,
        ignoreModifiers: Set<String>,
        maxEnd: Int
    ): List<IntRange> {
        val results = mutableListOf<IntRange>()
        for (match in OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND.findAll(lineAccent, searchStart)) {
            val complementWord = OcrLevenshteinUtils.stripAccents(match.groupValues[2].lowercase())
            if (isValidCompoundComplement(complementWord, ignoreModifiers)) {
                results.add(IntRange(match.range.first, minOf(match.range.last + 1, maxEnd)))
            }
        }
        return results
    }

    /**
     * Fusionne deux spans adjacents séparés uniquement par des espaces lorsqu'ils forment un
     * ingrédient composé unique sans préposition :
     * - catégorie générique `"fromage"` suivie immédiatement d'un fromage spécifique (ex. `"fromage mozzarella"`),
     * - élision `"noix muscade"` (sans préposition `"de"`).
     *
     * @param line Ligne d'ingrédient originale.
     * @param sortedSpans Spans non chevauchants triés par index de début croissant.
     * @return Liste de spans fusionnés le cas échéant.
     */
    internal fun mergeAdjacentCompoundSpans(
        line: String,
        sortedSpans: List<IntRange>
    ): List<IntRange> {
        if (sortedSpans.size < 2) return sortedSpans
        val merged = mutableListOf(sortedSpans[0])
        for (i in 1 until sortedSpans.size) {
            val prev = merged.last()
            val next = sortedSpans[i]
            val gapIsWhitespaceOnly = line.substring(prev.last, next.first).isBlank()
            val shouldMerge = if (gapIsWhitespaceOnly) {
                val prevUpper = OcrLevenshteinUtils.stripAccents(line.substring(prev.first, prev.last).trim())
                val nextUpper = OcrLevenshteinUtils.stripAccents(line.substring(next.first, next.last).trim())
                prevUpper == "FROMAGE" || (prevUpper == "NOIX" && nextUpper == "MUSCADE")
            } else {
                false
            }
            if (shouldMerge) {
                merged[merged.lastIndex] = IntRange(prev.first, next.last)
            } else {
                merged.add(next)
            }
        }
        return merged
    }

    /**
     * Filtre les spans trouvés à l'intérieur de parenthèses `(...)` lorsqu'au moins un ingrédient
     * principal existe déjà hors parenthèses :
     * - écarte les notes contextuelles ou noms de plat (ex. `(crêpe de froment)`, `(crêpe de sarrasin)`,
     *   `(pour la pâte)`),
     * - conserve les alternatives explicites ([OcrRegexes.Ingredients.PARENTHETICAL_ALTERNATIVE],
     *   ex. `(ou lardons non fumés)`, `(remplaçable par de la crème fraîche)`) ainsi que les alias
     *   exacts couvrant tout le contenu de la parenthèse (ex. `(prosciutto cotto)`, `(cassonade)`).
     *
     * @param line Ligne d'ingrédient originale.
     * @param spans Spans candidats triés et fusionnés.
     * @return Liste filtrée des spans cliquables.
     */
    internal fun filterParentheticalSpans(
        line: String,
        spans: List<IntRange>
    ): List<IntRange> {
        if (spans.isEmpty() || !line.contains('(')) {
            return spans
        }
        val parenBlocks = findTopLevelParenthesisBlocks(line).orEmpty().map { range ->
            Triple(range.first, range.last, line.substring(range.first + 1, range.last).trim())
        }
        if (parenBlocks.isEmpty()) {
            return spans
        }

        val hasOutsideSpan = spans.any { span ->
            parenBlocks.none { (openIdx, closeIdx, _) -> span.first >= openIdx && span.last <= closeIdx + 1 }
        }
        if (!hasOutsideSpan) {
            return spans
        }

        return spans.filter { span ->
            val containingBlock = parenBlocks.firstOrNull { (openIdx, closeIdx, _) ->
                span.first >= openIdx && span.last <= closeIdx + 1
            }
            if (containingBlock == null) {
                true
            } else {
                val inner = containingBlock.third
                val spanText = line.substring(span.first, span.last).trim()
                OcrRegexes.Ingredients.PARENTHETICAL_ALTERNATIVE.containsMatchIn(inner) ||
                    spanText.equals(inner, ignoreCase = true)
            }
        }
    }

    /**
     * Checks whether a normalized uppercase candidate word [wordUpper] matches any whole word
     * inside [dictItemUpper], tolerating simple French singular/plural `-S`/`-X` suffixes while
     * rejecting internal substring collisions (e.g. `"GOUT"` inside `"RAGOUT"` or `"GOUTTE"`).
     *
     * @param dictItemUpper Uppercase accent-stripped dictionary entry.
     * @param wordUpper Uppercase accent-stripped candidate word from the ingredient line.
     * @return `true` if [wordUpper] matches a whole word token of [dictItemUpper].
     */
    internal fun matchesDictItemWholeWord(dictItemUpper: String, wordUpper: String): Boolean {
        val wordStem = wordUpper.removeSuffix("S").removeSuffix("X")
        for (token in dictItemUpper.split(NON_ALNUM_UPPER_SPLIT_REGEX)) {
            if (token.isEmpty()) continue
            if (token == wordUpper || token.removeSuffix("S").removeSuffix("X") == wordStem) {
                return true
            }
        }
        return false
    }

    internal fun findWordByWordFallbackSpansNormalized(
        line: String,
        name: String,
        nameStartInLine: Int,
        normalizedDictItems: List<String>,
        ignoreModifiers: Set<String>,
        spans: MutableList<IntRange>,
        ignoreModifiersExact: Set<String> = emptySet(),
        exactFoodWordsLower: Set<String> = emptySet(),
        nonIngredientExclusions: Set<String> = emptySet(),
        nonIngredientExclusionsExact: Set<String> = emptySet(),
        actionVerbs: Set<String> = emptySet()
    ) {
        val words = line.split(Regex("\\s+"))
        var searchOffset = nameStartInLine
        words.forEach { word ->
            var cleanW = word.trim().trim(*WORD_TRIM_CHARS)
            cleanW = cleanW.replace(OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE, "").trim()
            val cleanWLower = cleanW.lowercase()
            val cleanWAccent = OcrLevenshteinUtils.stripAccents(cleanWLower)
            val hasLetters = cleanW.any { it.isLetter() }

            val isSpecifier = OcrRegexes.Ingredients.PERCENTAGE_SPECIFIER.containsMatchIn(word) ||
                OcrRegexes.Ingredients.FAT_OR_VOLUME_SPECIFIER.containsMatchIn(word)
            val isIgnoredModifier = isIgnoredModifierWord(
                cleanWLower,
                cleanWAccent,
                ignoreModifiers,
                ignoreModifiersExact,
                exactFoodWordsLower
            )

            if (hasLetters && cleanWAccent.length >= 3 && !isIgnoredModifier && !isSpecifier) {
                val matchesDict = normalizedDictItems.any { cleanItem ->
                    matchesDictItemWholeWord(cleanItem, cleanWAccent)
                }
                if (matchesDict) {
                    val start = line.indexOf(cleanW, searchOffset, ignoreCase = true)
                    if (start >= nameStartInLine && !isSpoonOrCupUnitMatch(cleanWAccent, OcrLevenshteinUtils.stripAccents(line.substring(0, start).lowercase()) + " ", start)) {
                        val end = start + cleanW.length
                        val isOverlapping = isSpanOverlapping(start, end, spans)
                        if (!isOverlapping) {
                            spans.add(IntRange(start, end))
                            searchOffset = end
                        }
                    }
                }
            }
        }

        if (spans.isEmpty()) {
            val nameTokens = name.split(Regex("\\s+")).map { w ->
                val trimmed = w.trim().trim(*WORD_TRIM_CHARS)
                OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE.replaceFirst(trimmed, "").trim()
            }
            val hasActionVerb = actionVerbs.isNotEmpty() && nameTokens.any { token ->
                val cleanCw = OcrLevenshteinUtils.stripAccents(token.lowercase())
                cleanCw in actionVerbs
            }
            if (hasActionVerb) {
                return
            }

            val nonIgnoredTokens = nameTokens.filterIndexed { index, cleanWord ->
                val cleanLower = cleanWord.lowercase()
                val cleanCw = OcrLevenshteinUtils.stripAccents(cleanLower)
                val isAfterSans = index > 0 && nameTokens[index - 1].equals("sans", ignoreCase = true)
                val isSpec = OcrRegexes.Ingredients.PERCENTAGE_SPECIFIER.containsMatchIn(cleanWord) ||
                    OcrRegexes.Ingredients.FAT_OR_VOLUME_SPECIFIER.containsMatchIn(cleanWord)
                val isIgnored = isIgnoredModifierWord(
                    cleanLower,
                    cleanCw,
                    ignoreModifiers,
                    ignoreModifiersExact,
                    exactFoodWordsLower
                )
                val isExcluded = cleanLower in nonIngredientExclusionsExact ||
                    cleanCw in nonIngredientExclusions
                cleanWord.any { it.isLetter() } && !isAfterSans && !isIgnored && !isSpec && !isExcluded
            }
            if (nonIgnoredTokens.isEmpty()) {
                val cleanNameLower = name.trim().trim(*WORD_TRIM_CHARS).lowercase()
                val cleanNameUpper = OcrLevenshteinUtils.stripAccents(cleanNameLower)
                val isExactFoodEntry = cleanNameUpper.length >= 3 &&
                    cleanNameLower !in nonIngredientExclusionsExact &&
                    cleanNameUpper !in nonIngredientExclusions &&
                    normalizedDictItems.any { it == cleanNameUpper }
                if (!isExactFoodEntry) {
                    return
                }
                val start = line.indexOf(name.trim(), nameStartInLine, ignoreCase = true)
                if (start >= nameStartInLine) {
                    spans.add(IntRange(start, start + name.trim().length))
                }
                return
            }
            val cleanTarget = nonIgnoredTokens.firstOrNull { token ->
                OcrLevenshteinUtils.stripAccents(token.lowercase()).length >= 3
            } ?: nonIgnoredTokens.first()
            val start = line.indexOf(cleanTarget, nameStartInLine, ignoreCase = true)
            if (start >= nameStartInLine) {
                spans.add(IntRange(start, start + cleanTarget.length))
            }
        }
    }

    /**
     * Checks whether a candidate word should be ignored as a modifier/unit/article while
     * preserving real food nouns whose unaccented form collides with an accented modifier
     * (e.g. `"sucre"` vs `"sucré"`, `"crème"` vs `"crémé"`).
     *
     * @param cleanLower Lowercase word with accents preserved.
     * @param cleanUpperAccentStripped Uppercase accent-stripped form of the word.
     * @param ignoreModifiers Accent-stripped uppercase modifier set.
     * @param ignoreModifiersExact Lowercase accented modifier set.
     * @param exactFoodWordsLower Lowercase accented food words present in the dictionary.
     * @return `true` if the word should be skipped as a non-ingredient modifier.
     */
    private fun isIgnoredModifierWord(
        cleanLower: String,
        cleanUpperAccentStripped: String,
        ignoreModifiers: Set<String>,
        ignoreModifiersExact: Set<String>,
        exactFoodWordsLower: Set<String>
    ): Boolean {
        if (cleanLower in ignoreModifiersExact) {
            return true
        }
        return cleanUpperAccentStripped in ignoreModifiers && cleanLower !in exactFoodWordsLower
    }

    /**
     * Localise les intervalles de caractères [IntRange] des mots noyaux d'ingrédients au sein d'une ligne d'ingrédient brute.
     *
     * @param line La ligne d'ingrédient brute (ex: "200 g d'épinards frais", "Sel et poivre").
     * @param vocabulary Le vocabulaire métier OCR.
     * @param offTaxonomyList La liste optionnelle des aliments d'Open Food Facts.
     * @return La liste des intervalles [IntRange] (start..end) des mots noyaux dans la ligne.
     */
    fun findCoreIngredientSpans(
        line: String,
        vocabulary: OcrVocabulary,
        offTaxonomyList: List<String> = emptyList()
    ): List<IntRange> {
        if (line.isBlank()) return emptyList()
        val index = getOrBuildCoreSpanIndex(vocabulary, offTaxonomyList)
        return findCoreIngredientSpansWithIndex(line, index)
    }

    /**
     * Version accélérée de [findCoreIngredientSpans] réutilisant un [CoreSpanDictionaryIndex] pré-calculé
     * sur toutes les lignes d'une même recette.
     */
    internal fun findCoreIngredientSpansWithIndex(
        line: String,
        index: CoreSpanDictionaryIndex
    ): List<IntRange> {
        if (line.isBlank()) return emptyList()

        val vocabulary = index.vocabulary
        if (isIngredientSubHeaderNormalized(line, index.allSubHeaders, index.allSubHeaderKeywords) || isTimeMetadataLine(line)) {
            return emptyList()
        }

        val ignoreModifiers = index.ignoreModifiers

        val parsed = parse(line, vocabulary.culinaryMeasurementUnits)
        val name = parsed.name.trim()
        if (name.isEmpty()) return emptyList()

        val spans = mutableListOf<IntRange>()
        val lineAccent = OcrLevenshteinUtils.stripAccents(line.lowercase()).replace('’', '\'')

        val cleanNameWords = name.split(Regex("\\s+")).filter { word ->
            val cleanWord = word.trim().trim(*WORD_TRIM_CHARS)
            val cleanLower = cleanWord.lowercase()
            val w = OcrLevenshteinUtils.stripAccents(cleanLower)
            val isSpecifier = OcrRegexes.Ingredients.PERCENTAGE_SPECIFIER.containsMatchIn(word) ||
                OcrRegexes.Ingredients.FAT_OR_VOLUME_SPECIFIER.containsMatchIn(word)
            val isIgnored = isIgnoredModifierWord(
                cleanLower,
                w,
                ignoreModifiers,
                index.ignoreModifiersExact,
                index.exactFoodWordsLower
            )
            cleanWord.any { it.isLetter() } && w.length >= 3 && !isIgnored && !isSpecifier
        }
        val parsedNameIdx = lineAccent.indexOf(OcrLevenshteinUtils.stripAccents(name.lowercase()).replace('’', '\''))
        val firstCoreWord = cleanNameWords.firstOrNull()
        val nameStartInLine = if (firstCoreWord != null) {
            val idx = lineAccent.indexOf(OcrLevenshteinUtils.stripAccents(firstCoreWord.lowercase()).replace('’', '\''))
            if (idx > 0) idx else 0
        } else {
            if (parsedNameIdx > 0) parsedNameIdx else 0
        }
        val dictSearchStart = if (parsedNameIdx >= 0) parsedNameIdx else nameStartInLine

        val disclaimerStart = ATTENTION_DISCLAIMER_REGEX.find(line)?.range?.first ?: line.length
        val effectiveLine = if (disclaimerStart < line.length) line.substring(0, disclaimerStart) else line
        val effectiveLineAccent = if (disclaimerStart < lineAccent.length) lineAccent.substring(0, disclaimerStart) else lineAccent

        // 1. Pré-filtrage O(tokens) via l'index inversé : seules les entrées dont le 1er mot figure dans la ligne sont évaluées
        val lineTokenRoots = extractNormalizedTokenRoots(effectiveLineAccent)
        val candidates = mutableListOf<PreparedDictEntry>()
        for (root in lineTokenRoots) {
            index.entriesByFirstToken[root]?.let { candidates.addAll(it) }
        }
        if (candidates.size > 1) {
            candidates.sortByDescending { it.originalLength }
        }

        val candidateSpans = mutableListOf<IntRange>()
        for (entry in candidates) {
            val cleanItemNoPrefix = entry.cleanItemNoPrefix
            val pattern = OcrRegexesDynamicHelpers.getSpellingRepairPattern(cleanItemNoPrefix)
            val match = pattern.find(effectiveLineAccent, dictSearchStart)
            var start = if (match != null) match.range.first else -1
            var end = if (start >= 0) start + cleanItemNoPrefix.length else -1

            if (start < 0) {
                val pluralSpan = findPluralTolerantSpan(effectiveLineAccent, cleanItemNoPrefix)
                if (pluralSpan != null) {
                    start = pluralSpan.first
                    end = pluralSpan.last
                }
            }

            if (start >= dictSearchStart) {
                val clampedEnd = minOf(end, effectiveLineAccent.length)
                val rawMatchedLower = if (start < effectiveLine.length) {
                    effectiveLine.substring(start, minOf(clampedEnd, effectiveLine.length)).lowercase()
                } else {
                    ""
                }
                if (rawMatchedLower in index.ignoreModifiersExact) {
                    continue
                }
                if (isNegatedOrAccentedAdjectiveMatch(rawMatchedLower, effectiveLineAccent, start)) {
                    continue
                }
                val matchedUpper = effectiveLineAccent.substring(start, clampedEnd)
                if (isSpoonOrCupUnitMatch(matchedUpper, effectiveLineAccent, start)) {
                    continue
                }
                val remainingAfterBase = effectiveLineAccent.substring(clampedEnd)
                if (isBaseInSet(matchedUpper, entry.upperNoPrefix, index.mandatoryBases)) {
                    end = extendLiquidCompoundEndNormalized(
                        remainingAfterBase,
                        clampedEnd,
                        ignoreModifiers
                    )
                } else if (isBaseInSet(matchedUpper, entry.upperNoPrefix, index.alcoholicBases)) {
                    end = extendWineAppellationEnd(remainingAfterBase, clampedEnd, vocabulary)
                }
                if (end == clampedEnd && isBaseInSet(matchedUpper, entry.upperNoPrefix, AU_COMPOUND_BASES)) {
                    end = extendAuCompoundEndNormalized(
                        remainingAfterBase,
                        clampedEnd,
                        ignoreModifiers
                    )
                }

                candidateSpans.add(IntRange(start, minOf(end, effectiveLine.length)))
            }
        }

        candidateSpans.addAll(
            findNominalizedDeCompoundSpans(effectiveLineAccent, dictSearchStart, ignoreModifiers, effectiveLine.length)
        )

        if (candidateSpans.isNotEmpty()) {
            candidateSpans.sortWith(compareByDescending<IntRange> { it.last - it.first }.thenBy { it.first })
            for (candidate in candidateSpans) {
                if (!isSpanOverlapping(candidate.first, candidate.last, spans)) {
                    spans.add(candidate)
                }
            }
            val merged = mergeAdjacentCompoundSpans(line, spans.sortedBy { it.first })
            return filterParentheticalSpans(line, merged)
        }

        // 2. Si aucune expression multi-mots n'a été trouvée, évaluer mot par mot en mode fallback
        findWordByWordFallbackSpansNormalized(
            line,
            name,
            nameStartInLine,
            index.normalizedDictItems,
            ignoreModifiers,
            spans,
            index.ignoreModifiersExact,
            index.exactFoodWordsLower,
            index.nonIngredientExclusions,
            index.nonIngredientExclusionsExact,
            index.actionVerbs
        )

        return spans.sortedBy { it.first }
    }

    /**
     * Retourne `true` lorsqu'un match en Passe 1 est précédé de la négation `"non "` (ex.
     * `"non sucré en poudre"`, `"non salé"`) ou débute par l'adjectif accentué `"sucré"`
     * (jamais le nom `"sucre"`), évitant ainsi un faux lien vers `en:sugar` ou `en:salt`.
     */
    private fun isNegatedOrAccentedAdjectiveMatch(
        rawMatchedLower: String,
        lineAccent: String,
        start: Int
    ): Boolean {
        if (rawMatchedLower.startsWith("sucré")) {
            return true
        }
        val prefix = if (start <= lineAccent.length) lineAccent.substring(0, start) else lineAccent
        return NON_NEGATION_PREFIX_REGEX.containsMatchIn(prefix)
    }

    /**
     * Retourne `true` lorsque le terme correspondant (mot simple ou composé débutant par
     * `CAFE`, `CAFES`, `SOUPE`, `SOUPES`, ex. `CAFE EN POUDRE`, `SOUPE DE POISSON`) est
     * immédiatement précédé d'un préfixe d'unité de type cuillère/tasse (`cuillère à café`,
     * `c. à soupe`, `tasse à café`), afin d'éviter un faux lien cliquable sur l'unité.
     */
    private fun isSpoonOrCupUnitMatch(matchedUpper: String, lineAccent: String, start: Int): Boolean {
        val firstWord = matchedUpper.split(NON_ALNUM_UPPER_SPLIT_REGEX).firstOrNull()?.removeSuffix("S")
        if (firstWord != "CAFE" && firstWord != "SOUPE") {
            return false
        }
        val prefix = if (start <= lineAccent.length) lineAccent.substring(0, start) else lineAccent
        return UNIT_A_PREFIX_REGEX.containsMatchIn(prefix)
    }

    /**
     * Localise les blocs parenthésés équilibrés de plus haut niveau `(start..endInclusive)` dans
     * [text], en gérant correctement les parenthèses imbriquées (ex. `"(parfum(s) de votre choix)"`).
     * Retourne `null` si les parenthèses sont déséquilibrées.
     */
    internal fun findTopLevelParenthesisBlocks(text: String): List<IntRange>? {
        if (!text.contains('(') && !text.contains(')')) {
            return emptyList()
        }
        val blocks = mutableListOf<IntRange>()
        var depth = 0
        var openStart = -1
        for (i in text.indices) {
            when (text[i]) {
                '(' -> {
                    if (depth == 0) openStart = i
                    depth++
                }
                ')' -> {
                    if (depth == 0) return null
                    depth--
                    if (depth == 0) {
                        blocks.add(openStart..i)
                        openStart = -1
                    }
                }
            }
        }
        return if (depth == 0) blocks else null
    }

    /**
     * Extrait un bloc parenthésé équilibré **unique** situé en fin de ligne (`"250 g de farine (tamisée)"`,
     * `"glace (parfum(s) de votre choix)"`) ou en tout début de ligne (`"(optionnel) 5 cl d'eau"`).
     * Préserve en revanche les parenthèses à leur place exacte lorsqu'il existe plusieurs blocs
     * (`Loukoum`, `Spritz`), un bloc médian (`Carbonade flamande`, `Americano`) ou des parenthèses
     * déséquilibrées.
     */
    internal fun extractPositionalParenthetical(text: String): Pair<String, String?> {
        val blocks = findTopLevelParenthesisBlocks(text) ?: return text to null
        if (blocks.size != 1) {
            return text to null
        }
        val block = blocks[0]
        val before = text.substring(0, block.first)
        val afterTrimmed = text.substring(block.last + 1).trim()
        val isTrailing = afterTrimmed.isEmpty() || afterTrimmed.all { it == '.' || it == ',' || it == ';' }
        val isLeading = before.isBlank() && afterTrimmed.isNotEmpty()
        if (!isTrailing && !isLeading) {
            return text to null
        }
        val inner = text.substring(block.first + 1, block.last).trim()
        val remaining = if (isLeading) afterTrimmed else before.trim()
        return remaining to inner.takeIf { it.isNotEmpty() }
    }

    /**
     * Retourne `true` lorsque la ligne correspond à une métadonnée de durée (principale via
     * [OcrRegexes.Metadata.ORPHAN_TIME_HEADER] ou secondaire avec durée chiffrée via
     * [OcrRegexes.Metadata.SECONDARY_TIME_METADATA_LINE]) qui ne doit générer aucun lien cliquable.
     *
     * @param line Ligne brute ou affichée de la section ingrédients.
     * @return `true` si la ligne est une métadonnée de temps, `false` sinon.
     */
    internal fun isTimeMetadataLine(line: String): Boolean {
        val trimmed = line.trim()
        return OcrRegexes.Metadata.ORPHAN_TIME_HEADER.containsMatchIn(trimmed) ||
            OcrRegexes.Metadata.SECONDARY_TIME_METADATA_LINE.containsMatchIn(trimmed)
    }

    /**
     * Source de vérité unique déterminant si [line] représente une **sous-catégorie d'ingrédients**
     * (ex. `"Pour la pâte"`, `"Pour la sauce :"`, `"La pommade (le pistou) :"`, `"Génoise :"`,
     * `"=== Pour la gremolata ==="`) afin qu'elle soit conservée sans lien cliquable, mise en gras
     * à l'affichage et ignorée par *Que cuisiner* / la Liste de courses.
     *
     * Garde-fous stricts contre les faux positifs :
     * - rejette les lignes vides ou > [SUB_HEADER_MAX_LENGTH] caractères (textes narratifs) ;
     * - rejette toute ligne commençant par un chiffre/fraction (`1 pâte brisée`, `200 g de sauce`) ;
     * - rejette les métadonnées de temps (`Préparation : 30 min`, `Marinade : 2 h`) ;
     * - rejette les lignes contenant `:` au milieu (`pastis : 2,5 cl`, `Marinade : huile d'olive, thym`) ;
     * - hors préfixe `Pour ...` / correspondance exacte `ingredientSubHeaders`, exige un `:` final
     *   ou une balise `=== ... ===` **et** un mot-clé entier issu de `ingredientSubHeaderKeywords`.
     *
     * @param line Ligne brute ou affichée de la section ingrédients.
     * @param vocabulary Vocabulaire OCR contenant `ingredientSubHeaders` et `ingredientSubHeaderKeywords`.
     * @return `true` si la ligne est une sous-catégorie d'ingrédients, `false` sinon.
     */
    fun isIngredientSubHeader(line: String, vocabulary: OcrVocabulary): Boolean {
        val (subHeaders, keywords) = getOrBuildSubHeaderSets(vocabulary)
        return isIngredientSubHeaderNormalized(line, subHeaders, keywords)
    }

    /**
     * Normalise une sous-catégorie d'ingrédients déjà reconnue par [isIngredientSubHeader] pour
     * persistance dans Room et ré-affichage :
     * - retire les balises Wiki (`=== Pour la gremolata ===`, `=== Pâte ===`) en garantissant un
     *   `:` final (`"Pour la gremolata :"`, `"Pâte :"`) afin que la ligne reste reconnue à la relecture ;
     * - conserve intacte une ligne standard (`"La pommade (le pistou) :"`, `"Pour la sauce"`).
     *
     * @param line Ligne de sous-catégorie brute.
     * @return Libellé nettoyé prêt à être persisté.
     */
    fun normalizeSubHeaderForStorage(line: String): String {
        val trimmed = line.trim().replace(OcrRegexes.Ingredients.MULTI_SPACES, " ")
        val wikiMatch = SUB_HEADER_WIKI_REGEX.matchEntire(trimmed)
        if (wikiMatch != null) {
            val inner = wikiMatch.groupValues[1].trim().removeSuffix(":").trim()
            return "$inner :"
        }
        return trimmed
    }

    private fun isIngredientSubHeaderNormalized(
        line: String,
        subHeadersNormalized: Set<String>,
        subHeaderKeywordsNormalized: Set<String>
    ): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.length > SUB_HEADER_MAX_LENGTH) return false

        val wikiMatch = SUB_HEADER_WIKI_REGEX.matchEntire(trimmed)
        val isWikiHeader = wikiMatch != null
        val rawBody = (wikiMatch?.groupValues?.get(1) ?: trimmed).trim()
        if (rawBody.isEmpty() || SUB_HEADER_LEADING_QUANTITY_REGEX.containsMatchIn(rawBody)) return false
        if (isTimeMetadataLine(rawBody)) return false

        val endsWithColon = rawBody.endsWith(":")
        val cleanBody = OcrLevenshteinUtils.stripAccents(rawBody)
            .lowercase()
            .replace('’', '\'')
            .removeSuffix(":")
            .removeSuffix(".")
            .trim()
        if (cleanBody.isEmpty() || cleanBody.contains(':')) return false

        if (SUB_HEADER_POUR_ARTICLE_REGEX.containsMatchIn(cleanBody) || cleanBody in subHeadersNormalized) {
            return true
        }
        if (!endsWithColon && !isWikiHeader) {
            return false
        }
        return containsWholeSubHeaderKeyword(cleanBody, subHeaderKeywordsNormalized)
    }

    private fun containsWholeSubHeaderKeyword(
        cleanBody: String,
        keywordsNormalized: Set<String>
    ): Boolean {
        for (kw in keywordsNormalized) {
            var idx = cleanBody.indexOf(kw)
            while (idx >= 0) {
                val beforeOk = idx == 0 || !cleanBody[idx - 1].isLetterOrDigit()
                val endIdx = idx + kw.length
                val afterOk = endIdx == cleanBody.length || !cleanBody[endIdx].isLetterOrDigit()
                if (beforeOk && afterOk) return true
                idx = cleanBody.indexOf(kw, idx + 1)
            }
        }
        return false
    }

    /**
     * Checks whether either the matched text in the ingredient line or the dictionary entry
     * belongs to [baseSet], tolerating a plural `"S"` suffix (e.g. `"SIROPS"` matching `"SIROP"`).
     *
     * @param matchedText Uppercase accent-stripped substring actually matched in the line.
     * @param entryUpper Uppercase accent-stripped dictionary entry.
     * @param baseSet Set of uppercase base words requiring compound extension.
     * @return `true` if the matched span is a base word in [baseSet].
     */
    private fun isBaseInSet(
        matchedText: String,
        entryUpper: String,
        baseSet: Set<String>
    ): Boolean {
        if (matchedText in baseSet || entryUpper in baseSet) {
            return true
        }
        return matchedText.removeSuffix("S") in baseSet
    }

    /**
     * Vérifie si l'intervalle `start..end` chevauche un intervalle déjà enregistré dans [spans].
     *
     * @param start L'index de début du candidat intervalle.
     * @param end L'index de fin du candidat intervalle.
     * @param spans La liste des intervalles déjà enregistrés.
     * @return True si le candidat chevauche un intervalle existant, false sinon.
     */
    private fun isSpanOverlapping(start: Int, end: Int, spans: List<IntRange>): Boolean {
        if (spans.isEmpty()) return false
        for (existing in spans) {
            if (start <= existing.last && end >= existing.first) {
                return true
            }
        }
        return false
    }

    /**
     * Alias de rétrocompatibilité pour [findCoreIngredientSpans].
     *
     * @param line La ligne d'ingrédient brute.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param offTaxonomyList La liste optionnelle des aliments d'Open Food Facts.
     * @return Le premier intervalle [IntRange] trouvé (ou null si aucun).
     */
    fun findCoreIngredientSpan(
        line: String,
        vocabulary: OcrVocabulary,
        offTaxonomyList: List<String> = emptyList()
    ): IntRange? {
        return findCoreIngredientSpans(line, vocabulary, offTaxonomyList).firstOrNull()
    }
}
