package com.chefinventory.app.utils

import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import java.util.Locale

/**
 * Résultat de résolution d'un libellé d'ingrédient vers son identifiant canonique Open Food Facts.
 *
 * @property canonicalId Identifiant canonique unique (ex. `"en:lasagne"`, `"en:milk"`).
 * @property frenchCanonicalName Nom français canonique issu de la taxonomie (ex. `"lasagnes"`, `"lait"`).
 * @property parentIds Identifiants canoniques parents directs (ex. `setOf("en:milk")`).
 */
data class CanonicalMatch(
    val canonicalId: String,
    val frenchCanonicalName: String,
    val parentIds: Set<String>
)

/**
 * Résolveur 100 % hors-ligne reliant tout libellé d'ingrédient (FR, NL, EN, DE, ES, IT,
 * variantes d'emballage ou pluriels) à son identifiant canonique Open Food Facts (`canonicalId`).
 */
class CanonicalIngredientResolver(
    taxonomies: List<OpenFoodFactsTaxonomy>,
    vocabulary: OcrVocabulary = OcrVocabularyLoader.loadFromProjectResources()
) {
    private val preparedHeadWords: Set<String> = buildPreparedHeadStemSet(vocabulary.canonicalPreparedHeadWords)
    private val strippedNoiseTokens: Set<String> = vocabulary.canonicalStrippedNoiseTokens
        .map { TextNormalizer.normalize(it) }
        .filter { it.isNotEmpty() }
        .toSet()
    private val ignoredSingleTokens: Set<String> = strippedNoiseTokens +
        vocabulary.canonicalIgnoredSingleExtraTokens
            .map { TextNormalizer.normalize(it) }
            .filter { it.isNotEmpty() }
    private val broadNonSubstitutableParents: Set<String> = vocabulary.canonicalBroadNonSubstitutableParents
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() }
        .toSet()

    private val exactIndex = HashMap<String, CanonicalMatch>()
    private val foldedExactIndex = HashMap<String, CanonicalMatch>()
    private val frenchCanonicalSet = HashSet<String>()
    private val foreignOnlyIndex = HashMap<String, CanonicalMatch>()
    private val foreignRawFormsByNorm = HashMap<String, MutableSet<String>>()
    private val parentsByCanonicalId = HashMap<String, Set<String>>()

    init {
        val entries = taxonomies.mapNotNull { item ->
            val clean = item.cleanName.trim()
            if (clean.isBlank()) return@mapNotNull null
            val normClean = TextNormalizer.normalize(clean)
            if (normClean.isBlank()) return@mapNotNull null

            val canonicalId = item.canonicalId?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                ?: "fr:$normClean"
            val parents = item.parentsStr
                ?.split(",")
                ?.map { it.trim().lowercase(Locale.ROOT) }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                .orEmpty()

            if (parents.isNotEmpty()) {
                val existing = parentsByCanonicalId[canonicalId]
                parentsByCanonicalId[canonicalId] = if (existing == null) parents else existing + parents
            }
            Triple(item, normClean, CanonicalMatch(canonicalId, clean, parents))
        }

        // Passe 1 : noms canoniques français exacts (priorité absolue)
        for ((_, normClean, match) in entries) {
            exactIndex.putIfAbsent(normClean, match)
            frenchCanonicalSet.add(normClean)
            frenchCanonicalSet.add(singularizePhrase(normClean))
        }

        // Passe 2 : noms canoniques multilingues officiels (FR/NL/EN/DE/ES/IT)
        for ((item, _, match) in entries) {
            val rawMulti = item.multilingualNames ?: continue
            for (rawName in rawMulti.split(",")) {
                val name = rawName.trim()
                if (name.length !in 3..60 || name.contains(":")) continue
                val normName = TextNormalizer.normalize(name)
                if (normName.length >= 3 && normName !in ignoredSingleTokens) {
                    exactIndex.putIfAbsent(normName, match)
                    val singularName = singularizePhrase(normName)
                    if (normName !in frenchCanonicalSet && singularName !in frenchCanonicalSet) {
                        val rawLower = name.lowercase(Locale.ROOT)
                        foreignOnlyIndex.putIfAbsent(normName, match)
                        foreignRawFormsByNorm.getOrPut(normName) { HashSet() }.add(rawLower)
                        if (singularName != normName) {
                            foreignOnlyIndex.putIfAbsent(singularName, match)
                            foreignRawFormsByNorm.getOrPut(singularName) { HashSet() }.add(rawLower)
                        }
                    }
                }
            }
        }

        // Passe 3 : synonymes existants
        for ((item, _, match) in entries) {
            val rawSyns = item.synonyms ?: continue
            for (rawSyn in rawSyns.split(",")) {
                val syn = rawSyn.trim()
                if (syn.length < 3 || syn.length > 60 || syn.contains(":")) continue
                val normSyn = TextNormalizer.normalize(syn)
                if (normSyn.length >= 3 && normSyn !in ignoredSingleTokens) {
                    exactIndex.putIfAbsent(normSyn, match)
                }
            }
        }

        // Passe 3 : formes singularisées simples (ex. "lasagnes" -> "lasagne", "tomates" -> "tomate")
        val singularAdditions = mutableListOf<Pair<String, CanonicalMatch>>()
        for ((key, match) in exactIndex) {
            val singular = singularizePhrase(key)
            if (singular != key && !exactIndex.containsKey(singular)) {
                singularAdditions.add(singular to match)
            }
        }
        for ((key, match) in singularAdditions) {
            exactIndex.putIfAbsent(key, match)
        }

        // Passe 4 : index secondaire à lettres doublées réduites (repli orthographique ex. "mozarella" -> "mozzarella")
        for ((key, match) in exactIndex) {
            val folded = TextNormalizer.foldDoubleLetters(key)
            if (folded != key) {
                foldedExactIndex.putIfAbsent(folded, match)
            }
        }
    }

    /**
     * Résout un libellé brut d'ingrédient (stock ou recette) vers son [CanonicalMatch],
     * en privilégiant toujours la correspondance exacte, puis le n-gramme le plus long,
     * puis le repli orthographique sur lettres doublées.
     */
    fun resolve(rawText: String?): CanonicalMatch? {
        if (rawText.isNullOrBlank()) return null
        val norm = TextNormalizer.normalize(rawText)
        if (norm.isBlank()) return null

        // 1. Correspondance directe exacte ou singularisée
        exactIndex[norm]?.let { return it }
        val singularNorm = singularizePhrase(norm)
        if (singularNorm != norm) {
            exactIndex[singularNorm]?.let { return it }
        }

        // 2. N-grammes les plus longs d'abord : compare la chaîne brute (préserve "huile d'olive",
        //    "lait de coco", "aceite de oliva") et la chaîne filtrée des mots de bruit
        //    (préserve "lait bio demi-écrémé" -> "lait demi ecreme" sur 3 tokens plutôt que "lait" sur 1 token).
        //    Si le libellé commence par un mot-tête de plat préparé / produit transformé ("soupe",
        //    "tarte", "confiture", "huile"...), on ancre le n-gramme à l'index 0 pour éviter qu'une
        //    "Soupe d'oignons maison" ne se réduise à son complément "oignon".
        val rawTokens = norm.split(" ")
        val requireRawHead = startsWithPreparedHead(rawTokens)
        val rawBest = findLongestNgramMatch(rawTokens, requireRawHead)
        val strippedTokens = rawTokens.filter { it !in strippedNoiseTokens }
        val strippedBest = if (strippedTokens.isNotEmpty() && strippedTokens != rawTokens) {
            findLongestNgramMatch(strippedTokens, startsWithPreparedHead(strippedTokens))
        } else {
            null
        }

        val ngramResult = when {
            rawBest == null -> strippedBest?.second
            strippedBest != null && strippedBest.first > rawBest.first -> strippedBest.second
            else -> rawBest.second
        }
        if (ngramResult != null) {
            return ngramResult
        }

        // 3. Repli orthographique sur lettres consécutives doublées ("Mozarella" -> "mozzarella", "canelle" -> "cannelle")
        return resolveFoldedFallback(norm, singularNorm, strippedTokens)
    }

    /**
     * Recherche un [CanonicalMatch] dans [foldedExactIndex] après réduction des lettres doublées,
     * sur la forme normalisée, sa forme singularisée, puis la forme filtrée des mots de bruit.
     *
     * @param norm Libellé normalisé.
     * @param singularNorm Libellé singularisé.
     * @param strippedTokens Tokens filtrés des mots de bruit.
     * @return Le [CanonicalMatch] trouvé ou `null`.
     */
    internal fun resolveFoldedFallback(
        norm: String,
        singularNorm: String,
        strippedTokens: List<String>
    ): CanonicalMatch? {
        val foldedNorm = TextNormalizer.foldDoubleLetters(norm)
        val directMatch = foldedExactIndex[foldedNorm]
        if (directMatch != null) {
            return directMatch
        }
        val foldedSingular = TextNormalizer.foldDoubleLetters(singularNorm)
        if (foldedSingular != foldedNorm) {
            val singularMatch = foldedExactIndex[foldedSingular]
            if (singularMatch != null) {
                return singularMatch
            }
        }
        if (strippedTokens.isNotEmpty()) {
            val strippedPhrase = strippedTokens.joinToString(" ")
            if (strippedPhrase != norm) {
                val foldedStripped = TextNormalizer.foldDoubleLetters(singularizePhrase(strippedPhrase))
                return foldedExactIndex[foldedStripped]
            }
        }
        return null
    }

    /**
     * Détecte si un libellé commercial Open Food Facts contient un nom canonique exclusivement étranger
     * (NL/ES/IT/DE/EN absent du lexique canonique français, ex. `"Lasaña integral"` → `lasagnes`,
     * `"Jacqmotte Koffie Moka"` → `café`) afin de proposer son équivalent canonique français au scan.
     *
     * Donne priorité absolue au français déjà présent dans le titre (un libellé comme `"Emmental Râpé"`
     * ou `"Beurre salé"` contenant déjà un ingrédient français connu ou des accents français incompatibles
     * avec le faux ami étranger `rape`/`sale` retourne `null`), tout en autorisant un composé étranger
     * strictement plus long (ex. `"Organic olive oil extra"` → `huile d'olive` sur 2 tokens > `"olive"` sur 1).
     */
    fun resolveForeignNameToFrench(rawName: String?): CanonicalMatch? {
        if (rawName.isNullOrBlank()) return null
        val norm = TextNormalizer.normalize(rawName)
        if (norm.isBlank()) return null

        val tokens = norm.split(" ")
        val rawAccentedTokens = tokenizePreservingAccents(rawName)
        val bestFrenchLen = findLongestFrenchCanonicalLength(tokens)
        val maxWindow = minOf(tokens.size, 4)

        for (window in maxWindow downTo 1) {
            if (window <= bestFrenchLen) {
                return null
            }
            for (start in 0..<(tokens.size - window + 1)) {
                val phrase = tokens.subList(start, start + window).joinToString(" ")
                val matchedKey = when {
                    foreignOnlyIndex.containsKey(phrase) -> phrase
                    else -> {
                        val singular = singularizePhrase(phrase)
                        if (singular != phrase && foreignOnlyIndex.containsKey(singular)) singular else null
                    }
                } ?: continue

                if (window == 1) {
                    val rawToken = rawAccentedTokens.getOrNull(start)
                    if (rawToken != null && !isAccentCompatibleSingleForeignToken(rawToken, matchedKey)) {
                        continue
                    }
                }
                return foreignOnlyIndex[matchedKey]
            }
        }
        return null
    }

    internal fun findLongestFrenchCanonicalLength(tokens: List<String>): Int {
        val maxWindow = minOf(tokens.size, 4)
        for (window in maxWindow downTo 1) {
            for (start in 0..<(tokens.size - window + 1)) {
                val phrase = tokens.subList(start, start + window).joinToString(" ")
                if (phrase in frenchCanonicalSet) {
                    return window
                }
                val singular = singularizePhrase(phrase)
                if (singular != phrase && singular in frenchCanonicalSet) {
                    return window
                }
            }
        }
        return 0
    }

    internal fun tokenizePreservingAccents(rawText: String): List<String> {
        val cleaned = rawText
            .lowercase(Locale.ROOT)
            .replace(NON_LETTER_DIGIT_ACCENT_REGEX, " ")
            .trim()
        return if (cleaned.isEmpty()) emptyList() else TextNormalizer.MULTI_SPACES.split(cleaned)
    }

    internal fun isAccentCompatibleSingleForeignToken(
        rawTokenLower: String,
        normalizedKey: String
    ): Boolean {
        val rawForms = foreignRawFormsByNorm[normalizedKey].orEmpty()
        if (rawForms.isEmpty()) return true
        if (TextNormalizer.stripAccents(rawTokenLower) == rawTokenLower) {
            return true
        }
        val rawSingular = singularizePhrase(rawTokenLower)
        return rawForms.any { form ->
            form == rawTokenLower || form == rawSingular || singularizePhrase(form) == rawSingular
        }
    }

    /**
     * Index pré-calculé en $O(P)$ des identifiants canoniques et ancêtres sûrs disponibles
     * dans le garde-manger, permettant de tester en $O(1)$ si un ingrédient requis est satisfait.
     *
     * @property exactIds Identifiants canoniques directement présents en stock.
     * @property ancestorIds Identifiants canoniques ancêtres sûrs dérivés du stock.
     */
    class PantryCanonicalIndex(
        private val exactIds: Set<String>,
        private val ancestorIds: Set<String>,
        private val broadNonSubstitutableParents: Set<String>
    ) {
        /**
         * Indique en $O(1)$ si au moins un article canonique du garde-manger satisfait [recipeMatch].
         *
         * @param recipeMatch Résolution canonique de l'ingrédient requis par la recette.
         * @return `true` si une correspondance exacte ou un ancêtre sûr existe en stock.
         */
        fun satisfies(recipeMatch: CanonicalMatch): Boolean {
            val targetId = recipeMatch.canonicalId
            if (exactIds.contains(targetId)) {
                return true
            }
            if (targetId in broadNonSubstitutableParents) {
                return false
            }
            return ancestorIds.contains(targetId)
        }
    }

    /**
     * Construit un [PantryCanonicalIndex] en $O(P)$ à partir des résolutions canoniques du garde-manger.
     *
     * @param pantryMatches Collection des [CanonicalMatch] des articles disponibles en stock.
     * @return Index pré-calculé permettant des requêtes [PantryCanonicalIndex.satisfies] en $O(1)$.
     */
    fun buildPantryCanonicalIndex(pantryMatches: Collection<CanonicalMatch>): PantryCanonicalIndex {
        val exactIds = HashSet<String>(pantryMatches.size * 2)
        val ancestorIds = HashSet<String>()
        for (match in pantryMatches) {
            if (exactIds.add(match.canonicalId)) {
                ancestorIds.addAll(collectAncestors(match.canonicalId))
            }
        }
        return PantryCanonicalIndex(exactIds, ancestorIds, broadNonSubstitutableParents)
    }

    /**
     * Indique si un [CanonicalMatch] du garde-manger satisfait un [CanonicalMatch] de recette
     * sans re-résoudre les chaînes brutes.
     *
     * @param pantryMatch Résolution canonique de l'article du garde-manger.
     * @param recipeMatch Résolution canonique de l'ingrédient requis par la recette.
     * @return `true` s'ils partagent le même identifiant canonique ou un ancêtre culinaire sûr.
     */
    fun areMatchesEquivalent(pantryMatch: CanonicalMatch, recipeMatch: CanonicalMatch): Boolean {
        if (pantryMatch.canonicalId == recipeMatch.canonicalId) {
            return true
        }
        val targetId = recipeMatch.canonicalId
        if (targetId in broadNonSubstitutableParents) {
            return false
        }
        return collectAncestors(pantryMatch.canonicalId).contains(targetId)
    }

    /**
     * Indique si un ingrédient en stock ([pantryText]) satisfait un ingrédient requis par une recette
     * ([recipeText]) via leur identifiant canonique commun ou un héritage parent culinaire sûr
     * (ex. `en:semi-skimmed-milk` → `en:milk`).
     */
    fun areEquivalent(pantryText: String?, recipeText: String?): Boolean {
        val pantryMatch = resolve(pantryText) ?: return false
        val recipeMatch = resolve(recipeText) ?: return false
        return areMatchesEquivalent(pantryMatch, recipeMatch)
    }

    /**
     * Recherche dans [exactIndex] le n-gramme le plus long (jusqu'à 5 tokens) présent dans [tokens],
     * en ancrant éventuellement la fenêtre à l'index 0 lorsque [requireHeadAnchor] vaut `true`.
     *
     * @param tokens Liste de tokens normalisés.
     * @param requireHeadAnchor Si `true`, seuls les n-grammes démarrant au premier token sont acceptés.
     * @return Paire `(tailleFenetre, match)` trouvée, ou `null` si aucune correspondance n'existe.
     */
    internal fun findLongestNgramMatch(
        tokens: List<String>,
        requireHeadAnchor: Boolean = false
    ): Pair<Int, CanonicalMatch>? {
        if (tokens.isEmpty()) return null
        val maxWindow = minOf(tokens.size, 5)
        for (window in maxWindow downTo 1) {
            val startLimit = if (requireHeadAnchor) 1 else tokens.size - window + 1
            for (start in 0..<startLimit) {
                val slice = tokens.subList(start, start + window)
                if (window == 1 && slice[0] in ignoredSingleTokens) continue
                val phrase = slice.joinToString(" ")
                exactIndex[phrase]?.let { return window to it }
                val singular = singularizePhrase(phrase)
                if (singular != phrase) {
                    exactIndex[singular]?.let { return window to it }
                }
            }
        }
        return null
    }

    /**
     * Indique si [tokens] commence par un mot-tête de plat préparé ou produit transformé
     * (`soupe`, `confiture`, `tarte`, `sauce`, `huile`, `jus`…), configuré dans
     * `canonical_resolver_rules.xml`.
     *
     * @param tokens Tokens normalisés.
     * @return `true` si le premier token (ou son radical singulier) appartient à [preparedHeadWords].
     */
    internal fun startsWithPreparedHead(tokens: List<String>): Boolean {
        if (tokens.isEmpty()) return false
        val head = tokens[0]
        return head in preparedHeadWords || preparedHeadStem(head) in preparedHeadWords
    }

    internal fun collectAncestors(canonicalId: String): Set<String> {
        val visited = HashSet<String>()
        var frontier = parentsByCanonicalId[canonicalId].orEmpty()
        var depth = 0
        while (frontier.isNotEmpty() && depth < MAX_ANCESTOR_DEPTH) {
            val next = HashSet<String>()
            for (parent in frontier) {
                if (visited.add(parent) && parent !in broadNonSubstitutableParents) {
                    parentsByCanonicalId[parent]?.let { next.addAll(it) }
                }
            }
            frontier = next
            depth++
        }
        return visited
    }

    companion object {
        private const val MAX_ANCESTOR_DEPTH = 2
        private val NON_LETTER_DIGIT_ACCENT_REGEX = Regex("[^\\p{L}\\p{Nd}]+")

        internal fun singularizePhrase(phrase: String): String {
            return phrase.split(" ").joinToString(" ") { token ->
                when {
                    token.length > 4 && token.endsWith("x") -> token.dropLast(1)
                    token.length > 4 && token.endsWith("s") && !token.endsWith("ss") -> token.dropLast(1)
                    else -> token
                }
            }
        }

        /**
         * Construit l'ensemble normalisé des radicaux de mots-têtes préparés/dérivés à partir
         * des entrées XML (`canonical_prepared_head_words`), en conservant à la fois la forme
         * normalisée et son radical [preparedHeadStem] (pour les invariables en `-s` comme `coulis`).
         *
         * @param rawWords Liste issue de [OcrVocabulary.canonicalPreparedHeadWords].
         * @return Ensemble prêt pour des recherches O(1).
         */
        internal fun buildPreparedHeadStemSet(rawWords: Collection<String>): Set<String> {
            val result = HashSet<String>(rawWords.size * 2)
            for (raw in rawWords) {
                val norm = TextNormalizer.normalize(raw)
                if (norm.isNotEmpty()) {
                    result.add(norm)
                    result.add(preparedHeadStem(norm))
                }
            }
            return result
        }

        /**
         * Retourne la forme singulière de base d'un mot-tête préparé/dérivé pour comparer
         * `"soupes"` et `"soupe"` ou `"gateaux"` et `"gateau"`.
         *
         * @param token Token déjà normalisé (minuscules sans accents).
         * @return Radical singulier du token.
         */
        internal fun preparedHeadStem(token: String): String {
            if (token.length > 4 && (token.endsWith("s") || token.endsWith("x"))) {
                return token.dropLast(1)
            }
            return token
        }
    }
}
