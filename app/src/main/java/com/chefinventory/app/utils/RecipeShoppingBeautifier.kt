package com.chefinventory.app.utils

import android.content.Context
import com.chefinventory.app.R
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.parabd.lib.traceability.SatisfiesRequirement
import java.util.Locale

/**
 * Résultat normalisé produit par [RecipeShoppingBeautifier] pour un ingrédient de recette
 * ou un article de liste de courses.
 *
 * @property ingredientName Nom d'ingrédient nettoyé.
 * @property quantity Quantité numérique normalisée (strictement positive), ou `null`.
 * @property unit Unité culinaire extraite/normalisée, ou `null`.
 * @property supplementalInfo Information complémentaire utile conservée, ou `null`.
 */
data class BeautifiedIngredientFields(
    val ingredientName: String,
    val quantity: Double?,
    val unit: String?,
    val supplementalInfo: String?
)

/**
 * Embellisseur réutilisable et idempotent pour nettoyer et structurer les ingrédients de recettes
 * et les articles de liste de courses (y compris les données legacy déjà présentes en base).
 *
 * Exposé à la fois comme classe instanciable (avec unités personnalisées) et via son `companion object`
 * pour être réutilisé partout dans l'application (Liste de courses, Accueil, Fiche recette, etc.).
 *
 * @property culinaryUnits Liste ordonnée des unités culinaires autorisées (*Longest Match First*).
 */
@Suppress("IfThenToElvis", "FoldInitializerAndIfNull", "kotlin:S6529")
class RecipeShoppingBeautifier(
    private val culinaryUnits: List<String> = loadCulinaryUnits(null)
) {

    /**
     * Embellit un [RecipeShoppingItem] en utilisant les unités configurées sur cette instance.
     *
     * @param item Article de liste de courses issu d'une recette.
     * @return Une copie embellie préservant `id`, `recipeId`, `recipeTitle`, `isBought` et `createdAt`.
     */
    @SatisfiesRequirement("4.5.1.2")
    fun beautify(item: RecipeShoppingItem): RecipeShoppingItem {
        return beautify(item, culinaryUnits)
    }

    /**
     * Embellit un [RecipeIngredient] en utilisant les unités configurées sur cette instance.
     *
     * @param ingredient Ingrédient requis d'une recette.
     * @return Une copie embellie préservant `id` et `recipeId`.
     */
    @SatisfiesRequirement("4.5.1.2")
    fun beautifyRecipeIngredient(ingredient: RecipeIngredient): RecipeIngredient {
        return beautifyRecipeIngredient(ingredient, culinaryUnits)
    }

    /**
     * Embellit les 4 champs d'un ingrédient en utilisant les unités configurées sur cette instance.
     *
     * @param name Nom brut de l'ingrédient.
     * @param quantity Quantité numérique existante ou `null`.
     * @param unit Unité existante ou `null`.
     * @param supplementalInfo Information complémentaire existante ou `null`.
     * @return Un [BeautifiedIngredientFields] nettoyé et structuré.
     */
    @SatisfiesRequirement("4.5.1.2")
    fun beautifyFields(
        name: String,
        quantity: Double?,
        unit: String?,
        supplementalInfo: String?
    ): BeautifiedIngredientFields {
        return beautifyFields(name, quantity, unit, supplementalInfo, culinaryUnits)
    }

    companion object {
        private const val SINGULAR_UNIT_QUANTITY = 1.0
        private const val MIN_ADJECTIVE_ARTICLE_TOKENS = 2
        private const val MAX_COMPOUND_LINE_LENGTH = 110
        private const val TRAILING_PUNCTUATION_CHARS = ",;.…"

        private val ELISION_VOWEL_CHARS = setOf(
            'a', 'e', 'i', 'o', 'u',
            'à', 'â', 'ä', 'é', 'è', 'ê', 'ë', 'î', 'ï', 'ô', 'ö', 'ù', 'û', 'ü',
            'œ', 'æ'
        )

        private val SINGULAR_ARTICLES = setOf("un", "une")

        internal class BeautifierRules(
            val aspiratedHCulinaryPrefixes: List<String>,
            val orphanGrammaticalArticles: Set<String>,
            val knownAdjectives: Set<String>,
            val nonExtractablePrefixUnits: Set<String>,
            val shortMetricUnitsRequiringQuantity: Set<String>
        )

        @Volatile
        private var cachedResourceUnits: List<String>? = null

        @Volatile
        private var cachedRulesVocabRef: OcrVocabulary? = null

        @Volatile
        private var cachedRules: BeautifierRules? = null

        /**
         * Réinitialise les caches mémoire (unités et règles XML dérivées), utile pour l'isolation des tests.
         */
        fun clearCache() {
            cachedResourceUnits = null
            cachedRulesVocabRef = null
            cachedRules = null
        }

        internal fun resolveBeautifierRules(vocab: OcrVocabulary): BeautifierRules {
            val existing = cachedRules
            if (existing != null && cachedRulesVocabRef === vocab) {
                return existing
            }
            val built = BeautifierRules(
                aspiratedHCulinaryPrefixes = vocab.beautifierAspiratedHCulinaryPrefixes,
                orphanGrammaticalArticles = vocab.beautifierOrphanGrammaticalArticles.toSet(),
                knownAdjectives = vocab.beautifierKnownAdjectives.toSet(),
                nonExtractablePrefixUnits = vocab.beautifierNonExtractablePrefixUnits.toSet(),
                shortMetricUnitsRequiringQuantity = vocab.beautifierShortMetricUnitsRequiringQuantity.toSet()
            )
            cachedRulesVocabRef = vocab
            cachedRules = built
            return built
        }

        /**
         * Charge les unités culinaires depuis les ressources Android (`R.array.culinary_measurement_units`)
         * lorsque [context] est disponible, avec repli sur [IngredientParser.defaultUnits] en JVM pure.
         *
         * @param context Contexte Android optionnel.
         * @return Liste ordonnée des unités culinaires.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun loadCulinaryUnits(context: Context?): List<String> {
            val cached = cachedResourceUnits
            if (cached != null) {
                return cached
            }
            if (context != null) {
                val fromRes = try {
                    context.resources.getStringArray(R.array.culinary_measurement_units).toList()
                } catch (_: Exception) {
                    emptyList()
                }
                if (fromRes.isNotEmpty()) {
                    cachedResourceUnits = fromRes
                    return fromRes
                }
            }
            return IngredientParser.defaultUnits
        }

        /**
         * Charge le vocabulaire OCR de façon sécurisée (depuis [context] sur Android, ou depuis
         * les ressources XML du projet en tests JVM), en retournant `null` si indisponible.
         *
         * @param context Contexte Android optionnel.
         * @return Le [OcrVocabulary] chargé ou `null`.
         */
        internal fun loadVocabularySafely(context: Context?): OcrVocabulary {
            return if (context != null) {
                OcrVocabularyLoader.loadFromContext(context)
            } else {
                OcrVocabularyLoader.loadFromProjectResources()
            }
        }

        internal fun isSubHeaderLine(line: String, context: Context?): Boolean {
            return IngredientParser.isIngredientSubHeader(line, loadVocabularySafely(context))
        }

        /**
         * Combine une unité culinaire et un nom d'ingrédient en français naturel à l'affichage en
         * ré-insérant la préposition `"de "` ou `"d'"` (avec gestion des `h` aspirés culinaires
         * comme `"haricots"`, `"hachis"`, `"homard"` et de la semi-voyelle `y` comme `"yaourt"`).
         *
         * @param unit Unité culinaire éventuelle (ex. `"cuillère à café"`, `"g"`, `null`).
         * @param ingredientName Nom de l'ingrédient nettoyé en base (ex. `"anis vert en poudre"`).
         * @return Chaîne combinée prête à être affichée (ex. `"cuillère à café d'anis vert en poudre"`).
         */
        @SatisfiesRequirement("4.5.1.2")
        fun formatUnitAndIngredient(unit: String?, ingredientName: String): String {
            val trimmedUnit = unit?.trim().orEmpty()
            val trimmedName = ingredientName.trim()
            if (trimmedUnit.isEmpty()) return trimmedName
            if (trimmedName.isEmpty()) return trimmedUnit
            if (trimmedUnit.equals(trimmedName, ignoreCase = true)) return trimmedUnit

            val lowerUnit = trimmedUnit.lowercase(Locale.FRENCH)
            if (lowerUnit.endsWith(" de") || lowerUnit.endsWith(" d'") || lowerUnit.endsWith(" d’") ||
                RecipeShoppingRegexes.EXISTING_UNIT_PREPOSITION.containsMatchIn(trimmedName)
            ) {
                return "$trimmedUnit $trimmedName"
            }

            val lowerName = trimmedName.lowercase(Locale.FRENCH)
            val firstChar = lowerName.first()
            val rules = resolveBeautifierRules(loadVocabularySafely(null))
            val useElision = firstChar in ELISION_VOWEL_CHARS ||
                (firstChar == 'h' && rules.aspiratedHCulinaryPrefixes.none { lowerName.startsWith(it) })

            return if (useElision) {
                "$trimmedUnit d'$trimmedName"
            } else {
                "$trimmedUnit de $trimmedName"
            }
        }

        /**
         * Embellit un [RecipeShoppingItem] de manière idempotente sans altérer ses métadonnées
         * (`id`, `recipeId`, `recipeTitle`, `isBought`, `createdAt`).
         *
         * @param item Article de liste de courses issu d'une recette.
         * @param culinaryUnits Unités culinaires autorisées pour l'extraction de préfixe.
         * @return L'article normalisé et embellit.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun beautify(
            item: RecipeShoppingItem,
            culinaryUnits: List<String> = loadCulinaryUnits(null)
        ): RecipeShoppingItem {
            val cleaned = beautifyFields(
                name = item.ingredientName,
                quantity = item.quantity,
                unit = item.unit,
                supplementalInfo = item.supplementalInfo,
                culinaryUnits = culinaryUnits
            )
            return item.copy(
                ingredientName = cleaned.ingredientName,
                quantity = cleaned.quantity,
                unit = cleaned.unit,
                supplementalInfo = cleaned.supplementalInfo
            )
        }

        /**
         * Embellit un [RecipeShoppingItem] en chargeant automatiquement les unités depuis [context].
         *
         * @param context Contexte Android pour charger `R.array.culinary_measurement_units`.
         * @param item Article de liste de courses issu d'une recette.
         * @return L'article normalisé et embellit.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun beautify(context: Context?, item: RecipeShoppingItem): RecipeShoppingItem {
            return beautify(item, loadCulinaryUnits(context))
        }

        /**
         * Embellit un [RecipeIngredient] de manière idempotente sans altérer `id` ni `recipeId`.
         *
         * @param ingredient Ingrédient requis d'une recette.
         * @param culinaryUnits Unités culinaires autorisées pour l'extraction de préfixe.
         * @return L'ingrédient normalisé et embellit.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun beautifyRecipeIngredient(
            ingredient: RecipeIngredient,
            culinaryUnits: List<String> = loadCulinaryUnits(null)
        ): RecipeIngredient {
            if (ingredient.quantityRequired == null && ingredient.unit.isNullOrBlank()) {
                if (isSubHeaderLine(ingredient.ingredientName, null)) {
                    return ingredient.copy(
                        ingredientName = IngredientParser.normalizeSubHeaderForStorage(ingredient.ingredientName),
                        supplementalInfo = null
                    )
                }
            }
            val cleaned = beautifyFields(
                name = ingredient.ingredientName,
                quantity = ingredient.quantityRequired,
                unit = ingredient.unit,
                supplementalInfo = ingredient.supplementalInfo,
                culinaryUnits = culinaryUnits
            )
            return ingredient.copy(
                ingredientName = cleaned.ingredientName,
                quantityRequired = cleaned.quantity,
                unit = cleaned.unit,
                supplementalInfo = cleaned.supplementalInfo
            )
        }

        /**
         * Parse une ligne brute d'ingrédient de recette via [IngredientParser.parse] puis l'embellit
         * immédiatement en [RecipeIngredient] avec chargement des unités culinaires depuis [context].
         *
         * @param rawLine Ligne brute d'ingrédient (ex. `"Une boule de  mozzarella"`).
         * @param recipeId Identifiant de la recette parente.
         * @param context Contexte Android optionnel pour résoudre `R.array.culinary_measurement_units`.
         * @param culinaryUnits Liste d'unités culinaires autorisées (*Longest Match First*).
         * @return Un [RecipeIngredient] normalisé prêt à être persisté.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun parseToRecipeIngredient(
            rawLine: String,
            recipeId: Long,
            context: Context? = null,
            culinaryUnits: List<String> = loadCulinaryUnits(context)
        ): RecipeIngredient {
            val normalizedLine = beautifyWikiText(rawLine)
            if (isSubHeaderLine(normalizedLine, context)) {
                return RecipeIngredient(
                    recipeId = recipeId,
                    ingredientName = IngredientParser.normalizeSubHeaderForStorage(normalizedLine),
                    quantityRequired = null,
                    unit = null,
                    supplementalInfo = null
                )
            }
            val parsed = IngredientParser.parse(normalizedLine, culinaryUnits)
            val cleaned = beautifyFields(
                name = parsed.name,
                quantity = parsed.quantity,
                unit = parsed.unit,
                supplementalInfo = parsed.supplementalInfo,
                culinaryUnits = culinaryUnits
            )
            return RecipeIngredient(
                recipeId = recipeId,
                ingredientName = cleaned.ingredientName,
                quantityRequired = cleaned.quantity,
                unit = cleaned.unit,
                supplementalInfo = cleaned.supplementalInfo
            )
        }

        /**
         * Découpe défensivement une ligne brute potentiellement multi-ingrédients
         * (ex. `"Du sel, du poivre et un morceau de sucre"`) via [splitCompoundIngredientLine],
         * puis parse et embellit chaque ingrédient individuel en [RecipeIngredient].
         *
         * @param rawLine Ligne brute d'ingrédient issue d'un pack, d'un import Web ou d'une saisie.
         * @param recipeId Identifiant de la recette parente.
         * @param context Contexte Android optionnel pour charger `R.array.culinary_measurement_units`.
         * @param culinaryUnits Unités culinaires autorisées (*Longest Match First*).
         * @return Liste d'un ou plusieurs [RecipeIngredient] nettoyés prêts à être persistés.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun parseToRecipeIngredients(
            rawLine: String,
            recipeId: Long,
            context: Context? = null,
            culinaryUnits: List<String> = loadCulinaryUnits(context)
        ): List<RecipeIngredient> {
            val normalizedLine = beautifyWikiText(rawLine)
            if (isSubHeaderLine(normalizedLine, context)) {
                return listOf(
                    RecipeIngredient(
                        recipeId = recipeId,
                        ingredientName = IngredientParser.normalizeSubHeaderForStorage(normalizedLine),
                        quantityRequired = null,
                        unit = null,
                        supplementalInfo = null
                    )
                )
            }
            val segments = splitCompoundIngredientLine(rawLine)
            val result = mutableListOf<RecipeIngredient>()
            for (segment in segments) {
                val parsed = parseToRecipeIngredient(segment, recipeId, context, culinaryUnits)
                if (parsed.ingredientName.isNotEmpty()) {
                    result.add(parsed)
                }
            }
            return result
        }

        /**
         * Découpe de manière **défensive et conservatrice** une ligne d'ingrédient énumérant plusieurs
         * ingrédients distincts sur une même ligne (ex. `"Du sel, du poivre et un morceau de sucre"`,
         * `"sel et poivre"`, `"thym, romarin, sel, poivre, basilic, huile d'olive"`), tout en préservant
         * intactes les parenthèses, les décimales (`1,5`), les alternatives (`ou`, `et/ou`), les textes
         * narratifs longs, les participes de préparation (`tomates épluchées et coupées`,
         * `brocciu sec, dessalé puis écrasé`) et les compléments partagés (`500 g de feuilles et tiges`).
         *
         * @param rawLine Ligne brute d'ingrédient.
         * @return Liste ordonnée des lignes d'ingrédients élémentaires (ou liste vide si blanche).
         */
        @SatisfiesRequirement("4.5.1.2")
        fun splitCompoundIngredientLine(rawLine: String): List<String> {
            val cleaned = stripLeadingConjunction(cleanNameText(rawLine))
            if (cleaned.isEmpty()) {
                return emptyList()
            }
            if (isNonSplittableLine(cleaned)) {
                return listOf(cleaned)
            }

            val commaCandidates = splitTopLevelCommas(cleaned)
            val afterComma = if (commaCandidates.size > 1 && areValidCommaSegments(commaCandidates)) {
                commaCandidates
            } else {
                listOf(cleaned)
            }

            val finalParts = mutableListOf<String>()
            for (segment in afterComma) {
                finalParts.addAll(splitTopLevelEt(segment))
            }
            return finalParts
        }

        /**
         * Retire une conjonction `"et "` orpheline en tout début de ligne (ex. `"et 75 g de beurre"`).
         *
         * @param text Ligne déjà trimmée.
         * @return Ligne sans `"et "` initial.
         */
        internal fun stripLeadingConjunction(text: String): String {
            return RecipeShoppingRegexes.LEADING_CONJUNCTION_ET.replaceFirst(text, "").trim()
        }

        /**
         * Indique si la ligne ne doit jamais être découpée (trop longue/narrative, contient `": "` ou
         * une phrase `. `, ou une alternative `ou` / `et/ou` hors parenthèses).
         *
         * @param line Ligne nettoyée.
         * @return `true` si la ligne doit rester d'un seul bloc.
         */
        internal fun isNonSplittableLine(line: String): Boolean {
            if (line.length > MAX_COMPOUND_LINE_LENGTH) {
                return true
            }
            if (line.contains(": ") || line.contains(". ") || RecipeShoppingRegexes.NON_SPLITTABLE_RANGE_OR_NOTE.containsMatchIn(line)) {
                return true
            }
            val topLevelOnly = RecipeShoppingRegexes.PARENTHESES_BLOCK.replace(line, " ")
            return RecipeShoppingRegexes.ALTERNATIVE_OU.containsMatchIn(topLevelOnly)
        }

        /**
         * Découpe [text] sur les virgules hors parenthèses qui ne sont pas des séparateurs décimaux (`1,5`).
         *
         * @param text Texte source.
         * @return Liste des segments trimmés non vides.
         */
        internal fun splitTopLevelCommas(text: String): List<String> {
            val parts = mutableListOf<String>()
            val current = StringBuilder()
            var depth = 0
            for (i in text.indices) {
                val ch = text[i]
                if (ch == '(') {
                    depth++
                    current.append(ch)
                } else if (ch == ')') {
                    if (depth > 0) {
                        depth--
                    }
                    current.append(ch)
                } else if (ch == ',' && depth == 0 && !isDecimalComma(text, i)) {
                    val piece = current.toString().trim()
                    if (piece.isNotEmpty()) {
                        parts.add(piece)
                    }
                    current.setLength(0)
                } else {
                    current.append(ch)
                }
            }
            val lastPiece = current.toString().trim()
            parts.add(lastPiece)
            return parts
        }

        /**
         * Indique si la virgule à l'index [index] dans [text] est un séparateur décimal entouré de chiffres.
         *
         * @param text Texte complet sans virgule terminale.
         * @param index Position de la virgule.
         * @return `true` si précédée et suivie d'un chiffre.
         */
        internal fun isDecimalComma(text: String, index: Int): Boolean {
            if (index == 0) {
                return false
            }
            return text[index - 1].isDigit() && text[index + 1].isDigit()
        }

        /**
         * Vérifie que tous les segments suivant le premier après découpage sur virgule représentent
         * bien des ingrédients autonomes (et non des qualificatifs de préparation ou compléments).
         *
         * @param segments Segments candidats (`size > 1`).
         * @return `true` si tous les segments secondaires sont sûrs à découper.
         */
        internal fun areValidCommaSegments(segments: List<String>): Boolean {
            for (i in 1 until segments.size) {
                if (isModifierOrParticipleSegment(segments[i])) {
                    return false
                }
            }
            return true
        }

        /**
         * Découpe un segment sur la première conjonction `" et "` hors parenthèses lorsque les deux côtés
         * forment des ingrédients distincts sûrs (et non deux adjectifs ou un complément de quantité partagé).
         *
         * @param segment Segment candidat trimmé.
         * @return Liste de 1 ou 2 segments résultants.
         */
        internal fun splitTopLevelEt(segment: String): List<String> {
            val splitIndex = findTopLevelEtIndex(segment)
            if (splitIndex < 0) {
                return listOf(segment)
            }
            val left = segment.substring(0, splitIndex).trim()
            val right = segment.substring(splitIndex + 4).trim()
            if (isModifierOrParticipleSegment(right) || endsWithPreparationParticiple(left)) {
                return listOf(segment)
            }
            if (RecipeShoppingRegexes.QUANTIFIED_SEGMENT_START.containsMatchIn(left) &&
                !RecipeShoppingRegexes.STANDALONE_QTY_OR_ARTICLE_START.containsMatchIn(right)
            ) {
                return listOf(segment)
            }
            return listOf(left, right)
        }

        /**
         * Recherche l'index de la première occurrence de `" et "` (insensible à la casse) hors parenthèses.
         *
         * @param text Texte à parcourir.
         * @return L'index de l'espace précédant `"et "` ou `-1` si absent.
         */
        internal fun findTopLevelEtIndex(text: String): Int {
            var depth = 0
            val lower = text.lowercase(Locale.ROOT)
            for (i in lower.indices) {
                val ch = lower[i]
                if (ch == '(') {
                    depth++
                } else if (ch == ')' && depth > 0) {
                    depth--
                } else if (depth == 0 && lower.startsWith(" et ", i)) {
                    return i
                }
            }
            return -1
        }

        /**
         * Indique si [segment] débute par un préfixe modificatif (`sans`, `non`, `de`, `d'`, `puis`…)
         * ou par un participe/adjectif de préparation (`dessalé`, `grossièrement`, `coupées`…).
         *
         * @param segment Segment trimmé.
         * @return `true` si le segment décrit le précédent plutôt qu'un nouvel ingrédient.
         */
        internal fun isModifierOrParticipleSegment(segment: String): Boolean {
            if (RecipeShoppingRegexes.MODIFIER_SEGMENT_PREFIX.containsMatchIn(segment)) {
                return true
            }
            return RecipeShoppingRegexes.PREPARATION_PARTICIPLE.containsMatchIn(segment)
        }

        /**
         * Indique si le dernier mot de [segment] est un participe/adjectif de préparation
         * (ex. `"3 tomates épluchées"`, `"olives vertes dénoyautées"`).
         *
         * @param segment Segment de gauche avant `" et "`.
         * @return `true` si le dernier token est un participe de préparation.
         */
        internal fun endsWithPreparationParticiple(segment: String): Boolean {
            val lastToken = segment.substringAfterLast(' ').trim()
            return RecipeShoppingRegexes.PREPARATION_PARTICIPLE.containsMatchIn(lastToken)
        }

        /**
         * Applique les règles de nettoyage et de structuration sur les 4 champs d'un ingrédient.
         *
         * @param name Nom brut de l'ingrédient.
         * @param quantity Quantité numérique existante ou `null`.
         * @param unit Unité culinaire existante ou `null`.
         * @param supplementalInfo Information complémentaire existante ou `null`.
         * @param culinaryUnits Unités culinaires autorisées (*Longest Match First*).
         * @return Un [BeautifiedIngredientFields] nettoyé et structuré.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun beautifyFields(
            name: String,
            quantity: Double?,
            unit: String?,
            supplementalInfo: String?,
            culinaryUnits: List<String> = loadCulinaryUnits(null)
        ): BeautifiedIngredientFields {
            var cleanName = cleanNameText(name)
            var cleanUnit = normalizeOptionalText(unit)
            var cleanInfo = normalizeOptionalText(supplementalInfo)
            var cleanQty = if (quantity != null && quantity > 0.0) {
                quantity
            } else {
                null
            }

            // Règle 1 & 3 : Promotion de "un"/"une" en quantité 1 et purge des articles orphelins dans supplementalInfo
            if (cleanInfo != null) {
                val infoResolution = resolveSupplementalInfo(cleanInfo, cleanQty)
                cleanQty = infoResolution.first
                cleanInfo = infoResolution.second
            }

            // Règle 5 : Promotion d'un préfixe verbal introducteur ("Prendre 240 g..."), d'approximation ("Environ 600 g...") ou "un "/"une "
            if (cleanQty == null && cleanUnit == null && cleanName.isNotEmpty()) {
                val verbParsed = extractLeadingActionVerb(cleanName, cleanInfo, culinaryUnits)
                if (verbParsed != null) {
                    return verbParsed
                }
                val approxParsed = extractLeadingApproximation(cleanName, cleanInfo, culinaryUnits)
                if (approxParsed != null) {
                    cleanName = approxParsed.ingredientName
                    cleanQty = approxParsed.quantity
                    cleanUnit = approxParsed.unit
                    cleanInfo = approxParsed.supplementalInfo
                } else {
                    val namePromo = promoteLeadingSingularArticle(cleanName)
                    if (namePromo != null) {
                        cleanQty = SINGULAR_UNIT_QUANTITY
                        cleanName = namePromo
                    }
                }
            }

            // Règle 4 : Extraction d'une unité culinaire résiduelle en préfixe ("boule de mozzarella", "g de bœuf haché")
            if (cleanUnit == null && cleanName.isNotEmpty() && culinaryUnits.isNotEmpty()) {
                val extracted = extractLeadingUnitWithPreposition(cleanName, culinaryUnits, cleanQty != null)
                if (extracted != null) {
                    cleanUnit = extracted.first
                    cleanName = extracted.second
                }
            }

            // Règle 4bis : Évite la duplication unité == nom ("3 feuilles" -> unit=null, name="feuilles" au lieu de "3 feuilles de feuilles")
            if (cleanUnit != null && cleanName.equals(cleanUnit, ignoreCase = true)) {
                cleanUnit = null
            }

            // Règle 6 : Extraction d'une clause finale de transformation "et réduite en poudre" -> supplementalInfo
            if (cleanName.isNotEmpty()) {
                val reduced = extractTrailingReducedToPowder(cleanName, cleanInfo)
                cleanName = reduced.first
                cleanInfo = reduced.second
            }

            return BeautifiedIngredientFields(
                ingredientName = cleanName,
                quantity = cleanQty,
                unit = cleanUnit,
                supplementalInfo = cleanInfo
            )
        }

        /**
         * Harmonise un texte issu de Wikibooks ou d'une saisie brute en remplaçant la graphie
         * archaïque `cuiller`/`cuillers` par `cuillère`/`cuillères` (sans altérer `cuillerée(s)`),
         * en normalisant `oeuf(s)`/`Oeuf(s)`/`Œuf(s)` en `œuf(s)` (la majuscule `Œ` n'étant conservée
         * qu'en tout début de ligne ou après une ponctuation de fin de phrase `. ! ?`), et en
         * supprimant les points de suspension terminaux (`...` ou `…`).
         *
         * @param rawText Texte brut à normaliser.
         * @return Texte harmonisé et trimmé.
         */
        @SatisfiesRequirement("4.5.1.2")
        fun beautifyWikiText(rawText: String): String {
            val normalizedCuiller = RecipeShoppingRegexes.CUILLER_WORD.replace(rawText.trim()) { match ->
                "${match.groupValues[1]}uillère${match.groupValues[2]}"
            }
            val normalizedCuillereAccent = RecipeShoppingRegexes.CUILLERE_A_UNACCENTED.replace(normalizedCuiller) { match ->
                "${match.groupValues[1]}${match.groupValues[2]}à${match.groupValues[3]}"
            }
            val normalizedOeuf = RecipeShoppingRegexes.OEUF_WORD.replace(normalizedCuillereAccent) { match ->
                val firstChar = match.value.first()
                val startsUpper = firstChar == 'O' || firstChar == 'Œ'
                val prefix = normalizedCuillereAccent.substring(0, match.range.first).trimEnd()
                val isSentenceStart = prefix.isEmpty() || prefix.last() in ".!?"
                val ligature = if (startsUpper && isSentenceStart) "Œ" else "œ"
                "${ligature}uf${match.groupValues[1]}"
            }
            return RecipeShoppingRegexes.TRAILING_ELLIPSIS.replace(normalizedOeuf, "").trim()
        }

        /**
         * Nettoie les espaces multiples, harmonise `cuiller(s)` et supprime la ponctuation terminale parasite d'un nom d'ingrédient.
         *
         * @param rawName Nom brut à normaliser.
         * @return Nom nettoyé.
         */
        internal fun cleanNameText(rawName: String): String {
            val collapsed = TextNormalizer.MULTI_SPACES.replace(beautifyWikiText(rawName), " ")
            return collapsed.trimEnd { ch -> ch in TRAILING_PUNCTUATION_CHARS }.trim()
        }

        /**
         * Normalise un champ texte optionnel en réduisant les espaces multiples, harmonisant `cuiller(s)`
         * et retirant les points de suspension terminaux, puis retourne `null` si vide.
         *
         * @param value Valeur optionnelle à normaliser.
         * @return Chaîne normalisée non vide ou `null`.
         */
        internal fun normalizeOptionalText(value: String?): String? {
            if (value == null) {
                return null
            }
            val collapsed = TextNormalizer.MULTI_SPACES.replace(beautifyWikiText(value), " ").trim()
            return if (collapsed.isNotEmpty()) {
                collapsed
            } else {
                null
            }
        }

        /**
         * Analyse `supplementalInfo` pour promouvoir `"un"`/`"une"` en quantité `1.0` (si aucune quantité
         * positive n'est déjà présente) et purger les articles grammaticaux orphelins.
         *
         * @param info Information complémentaire déjà normalisée (non vide).
         * @param currentQty Quantité numérique actuelle ou `null`.
         * @return Paire `(nouvelleQuantité, nouvelleInfo)`.
         */
        internal fun resolveSupplementalInfo(info: String, currentQty: Double?): Pair<Double?, String?> {
            val lower = info.lowercase(Locale.ROOT)
            if (OcrRegexes.Ingredients.PRESERVED_UN_PHRASE.containsMatchIn(lower)) {
                return currentQty to info
            }
            if (lower in SINGULAR_ARTICLES) {
                val promotedQty = if (currentQty != null) {
                    currentQty
                } else {
                    SINGULAR_UNIT_QUANTITY
                }
                return promotedQty to null
            }
            val rules = resolveBeautifierRules(loadVocabularySafely(null))
            if (lower in rules.orphanGrammaticalArticles) {
                return currentQty to null
            }

            val tokens = info.split(" ")
            if (tokens.size >= MIN_ADJECTIVE_ARTICLE_TOKENS) {
                val firstLower = tokens[0].lowercase(Locale.ROOT)
                val secondLower = tokens[1].lowercase(Locale.ROOT)
                if (firstLower in rules.knownAdjectives && secondLower in SINGULAR_ARTICLES) {
                    val promotedQty = if (currentQty != null) {
                        currentQty
                    } else {
                        SINGULAR_UNIT_QUANTITY
                    }
                    val remaining = listOf(tokens[0]) + tokens.drop(MIN_ADJECTIVE_ARTICLE_TOKENS)
                    return promotedQty to remaining.joinToString(" ")
                }
                if (currentQty == null && firstLower in SINGULAR_ARTICLES) {
                    return SINGULAR_UNIT_QUANTITY to tokens.drop(1).joinToString(" ")
                }
            }
            return currentQty to info
        }

        /**
         * Détecte et retire un article singulier initial (`un ` / `une `) du nom d'ingrédient
         * en excluant les locutions figées (`un peu de`, `une poignée de`, etc.).
         *
         * @param name Nom d'ingrédient nettoyé.
         * @return Le nom sans son préfixe `un`/`une` si applicable, sinon `null`.
         */
        internal fun promoteLeadingSingularArticle(name: String): String? {
            if (OcrRegexes.Ingredients.PRESERVED_UN_PHRASE.containsMatchIn(name)) {
                return null
            }
            val match = OcrRegexes.Ingredients.SINGULAR_ARTICLE_PREFIX.find(name)
            if (match == null) {
                return null
            }
            return name.substring(match.range.last + 1).trim()
        }

        /**
         * Extrait un préfixe d'approximation devant une quantité numérique (ex. `"Environ 600 g de coulis de tomates"`),
         * délègue l'extraction quantité/unité/nom à [IngredientParser.parse] et place le préfixe d'approximation
         * tel qu'il apparaît dans la recette dans `supplementalInfo`.
         *
         * @param name Nom d'ingrédient nettoyé.
         * @param currentInfo Information complémentaire existante ou `null`.
         * @param culinaryUnits Unités culinaires autorisées (*Longest Match First*).
         * @return Un [BeautifiedIngredientFields] si une quantité positive et un nom non vide sont extraits, sinon `null`.
         */
        internal fun extractLeadingApproximation(
            name: String,
            currentInfo: String?,
            culinaryUnits: List<String>
        ): BeautifiedIngredientFields? {
            val match = OcrRegexes.Ingredients.APPROXIMATION_PREFIX.find(name)
            if (match == null) {
                return null
            }
            val approxToken = match.groupValues[1].trim()
            val remainder = name.substring(match.range.last + 1).trim()
            val parsed = IngredientParser.parse(remainder, culinaryUnits)
            val parsedQty = parsed.quantity
            val parsedName = cleanNameText(parsed.name)
            if (parsedQty == null || parsedQty <= 0.0 || parsedName.isEmpty()) {
                return null
            }
            val parsedInfo = normalizeOptionalText(parsed.supplementalInfo)
            val combinedInfo = mergeSupplementalParts(approxToken, parsedInfo, currentInfo)
            return BeautifiedIngredientFields(
                ingredientName = parsedName,
                quantity = parsedQty,
                unit = normalizeOptionalText(parsed.unit),
                supplementalInfo = combinedInfo
            )
        }

        /**
         * Retire un verbe introducteur de liste devant une quantité ou un article quantitatif
         * (ex. `"Prendre 240 g de farine de pois chiches"` → `240 g` / `"farine de pois chiches"`,
         * `"ajouter éventuellement un peu de sucre"` → `"sucre"` + `"un peu, éventuellement"`),
         * puis délègue à [IngredientParser.parse] et [beautifyFields] pour garantir la cohérence
         * complète entre fiche recette, « Que cuisiner » et liste de courses.
         *
         * @param name Nom d'ingrédient nettoyé.
         * @param currentInfo Information complémentaire existante ou `null`.
         * @param culinaryUnits Unités culinaires autorisées (*Longest Match First*).
         * @return Un [BeautifiedIngredientFields] structuré si le préfixe est présent et suivi d'un nom non vide, sinon `null`.
         */
        internal fun extractLeadingActionVerb(
            name: String,
            currentInfo: String?,
            culinaryUnits: List<String>
        ): BeautifiedIngredientFields? {
            val match = RecipeShoppingRegexes.LEADING_ACTION_VERB_PREFIX.find(name) ?: return null
            val optionalAdverb = match.groupValues[1].trim().takeIf { it.isNotEmpty() }
            val remainder = name.substring(match.range.last + 1).trim()
            val parsed = IngredientParser.parse(remainder, culinaryUnits)
            val parsedName = cleanNameText(parsed.name)
            if (parsedName.isEmpty()) {
                return null
            }
            val parsedInfo = normalizeOptionalText(parsed.supplementalInfo)
            val infoParts = listOfNotNull(parsedInfo, optionalAdverb, currentInfo)
                .distinctBy { it.lowercase(Locale.ROOT) }
            val mergedInfo = if (infoParts.isNotEmpty()) infoParts.joinToString(", ") else null
            return beautifyFields(
                name = parsedName,
                quantity = parsed.quantity,
                unit = parsed.unit,
                supplementalInfo = mergedInfo,
                culinaryUnits = culinaryUnits
            )
        }

        /**
         * Assemble le préfixe d'approximation issu de la recette avec d'éventuelles informations
         * complémentaires déjà présentes (adjectif ou parenthèses), sans doublon.
         *
         * @param approxToken Préfixe d'approximation tel qu'issu de la recette (ex. `"Environ"`, `"env."`, `"±"`).
         * @param parsedInfo Qualificatif extrait lors du re-parsing (ex. `"grosses"`), ou `null`.
         * @param currentInfo Information complémentaire déjà présente (ex. parenthèses), ou `null`.
         * @return La chaîne assemblée prête pour `supplementalInfo`.
         */
        internal fun mergeSupplementalParts(
            approxToken: String,
            parsedInfo: String?,
            currentInfo: String?
        ): String {
            val parts = mutableListOf(approxToken)
            if (parsedInfo != null && !parsedInfo.equals(approxToken, ignoreCase = true)) {
                parts.add(parsedInfo)
            }
            if (currentInfo != null && !currentInfo.equals(approxToken, ignoreCase = true)) {
                parts.add(currentInfo)
            }
            return parts.joinToString(" ")
        }

        /**
         * Extrait une unité culinaire en début de nom lorsqu'elle est suivie d'une préposition
         * explicite (`de`, `d'`, `du`, `des`, `de la`, `de l'`), afin de ne jamais couper un nom
         * composé (`bouquet garni`, `filet mignon`) ni un aliment ambigu (`soupe`, `noix`, `café`).
         *
         * @param name Nom d'ingrédient nettoyé.
         * @param culinaryUnits Unités culinaires ordonnées (*Longest Match First*).
         * @return Paire `(unitéExtraite, nomRestant)` si correspondance valide, sinon `null`.
         */
        internal fun extractLeadingUnitWithPreposition(
            name: String,
            culinaryUnits: List<String>,
            hasQuantity: Boolean
        ): Pair<String, String>? {
            val rules = resolveBeautifierRules(loadVocabularySafely(null))
            val lowerName = name.lowercase(Locale.ROOT)
            for (rawUnit in culinaryUnits) {
                val candidate = rawUnit.trim()
                val lowerUnit = candidate.lowercase(Locale.ROOT)
                if (lowerUnit.isEmpty() || lowerUnit in rules.nonExtractablePrefixUnits) {
                    continue
                }
                if (!hasQuantity && lowerUnit in rules.shortMetricUnitsRequiringQuantity) {
                    continue
                }
                if (!lowerName.startsWith(lowerUnit)) {
                    continue
                }
                val afterUnit = name.substring(lowerUnit.length)
                if (afterUnit.isEmpty() || !afterUnit[0].isWhitespace()) {
                    continue
                }
                val trimmedAfterUnit = afterUnit.trimStart()
                val prepMatch = RecipeShoppingRegexes.LEADING_PREPOSITION.find(trimmedAfterUnit)
                if (prepMatch == null) {
                    continue
                }
                val remainingName = trimmedAfterUnit.substring(prepMatch.range.last + 1).trim()
                if (remainingName.isNotEmpty() &&
                    IngredientParser.isContextualFoodUnitValid(candidate, trimmedAfterUnit, remainingName)
                ) {
                    return candidate to remainingName
                }
            }
            return null
        }

        /**
         * Déplace une clause finale explicite de transformation `"et réduite en poudre"` /
         * `"réduit(e)(s) en poudre"` vers `supplementalInfo` afin de conserver un nom d'ingrédient
         * propre (ex. `"menthe verte séchée et réduite en poudre"` → `"menthe verte séchée"` +
         * `supplementalInfo = "réduite en poudre"`).
         *
         * @param name Nom d'ingrédient déjà nettoyé.
         * @param currentInfo Information complémentaire existante ou `null`.
         * @return Paire `(nomNettoyé, infoFusionnée)`.
         */
        internal fun extractTrailingReducedToPowder(
            name: String,
            currentInfo: String?
        ): Pair<String, String?> {
            val match = RecipeShoppingRegexes.TRAILING_REDUCED_TO_POWDER.find(name) ?: return name to currentInfo
            val baseName = name.substring(0, match.range.first).trimEnd(',', ' ').trim()
            if (baseName.isEmpty()) {
                return name to currentInfo
            }
            val prepClause = match.groupValues[1].trim()
            val mergedInfo = when {
                currentInfo == null -> prepClause
                currentInfo.contains(prepClause, ignoreCase = true) -> currentInfo
                else -> "$currentInfo, $prepClause"
            }
            return baseName to mergedInfo
        }
    }
}
