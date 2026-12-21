package com.chefinventory.app.utils

import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import java.text.Normalizer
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
    taxonomies: List<OpenFoodFactsTaxonomy>
) {
    private val exactIndex = HashMap<String, CanonicalMatch>()
    private val foreignOnlyIndex = HashMap<String, CanonicalMatch>()
    private val parentsByCanonicalId = HashMap<String, Set<String>>()

    init {
        val entries = taxonomies.mapNotNull { item ->
            val clean = item.cleanName.trim()
            if (clean.isBlank()) return@mapNotNull null
            val normClean = normalize(clean)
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
        val frenchCanonicalSet = HashSet<String>()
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
                val normName = normalize(name)
                if (normName.length >= 3 && normName !in IGNORED_SINGLE_TOKENS) {
                    exactIndex.putIfAbsent(normName, match)
                    val singularName = singularizePhrase(normName)
                    if (normName !in frenchCanonicalSet && singularName !in frenchCanonicalSet) {
                        foreignOnlyIndex.putIfAbsent(normName, match)
                        if (singularName != normName && singularName.length >= 3) {
                            foreignOnlyIndex.putIfAbsent(singularName, match)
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
                val normSyn = normalize(syn)
                if (normSyn.length >= 3 && normSyn !in IGNORED_SINGLE_TOKENS) {
                    exactIndex.putIfAbsent(normSyn, match)
                }
            }
        }

        // Passe 3 : formes singularisées simples (ex. "lasagnes" -> "lasagne", "tomates" -> "tomate")
        val singularAdditions = mutableListOf<Pair<String, CanonicalMatch>>()
        for ((key, match) in exactIndex) {
            val singular = singularizePhrase(key)
            if (singular != key && singular.length >= 3 && !exactIndex.containsKey(singular)) {
                singularAdditions.add(singular to match)
            }
        }
        for ((key, match) in singularAdditions) {
            exactIndex.putIfAbsent(key, match)
        }
    }

    /**
     * Résout un libellé brut d'ingrédient (stock ou recette) vers son [CanonicalMatch],
     * en privilégiant toujours la correspondance exacte puis le n-gramme le plus long.
     */
    fun resolve(rawText: String?): CanonicalMatch? {
        if (rawText.isNullOrBlank()) return null
        val norm = normalize(rawText)
        if (norm.isBlank()) return null

        // 1. Correspondance directe exacte ou singularisée
        exactIndex[norm]?.let { return it }
        val singularNorm = singularizePhrase(norm)
        if (singularNorm != norm) {
            exactIndex[singularNorm]?.let { return it }
        }

        // 2. N-grammes les plus longs d'abord : compare la chaîne brute (préserve "huile d'olive",
        //    "lait de coco", "aceite de oliva") et la chaîne filtrée des mots de bruit
        //    (préserve "lait bio demi-écrémé" -> "lait demi ecreme" sur 3 tokens plutôt que "lait" sur 1 token)
        val rawTokens = norm.split(" ").filter { it.isNotBlank() }
        val rawBest = findLongestNgramMatch(rawTokens)
        val strippedTokens = rawTokens.filter { it !in STRIPPED_NOISE_TOKENS }
        val strippedBest = if (strippedTokens.isNotEmpty() && strippedTokens != rawTokens) {
            findLongestNgramMatch(strippedTokens)
        } else {
            null
        }

        return when {
            rawBest == null -> strippedBest?.second
            strippedBest != null && strippedBest.first > rawBest.first -> strippedBest.second
            else -> rawBest.second
        }
    }

    /**
     * Détecte si un libellé commercial Open Food Facts contient un nom canonique exclusivement étranger
     * (NL/ES/IT/DE/EN absent du lexique canonique français, ex. `"Lasaña integral"` → `lasagnes`,
     * `"Jacqmotte Koffie Moka"` → `café`) afin de proposer son équivalent canonique français au scan.
     *
     * Retourne `null` pour les produits déjà nommés en français ou les marques commerciales pures
     * (`"Spa reine"`, `"Nutella"`, `"Farine 6cereales"`), évitant tout faux positif.
     */
    fun resolveForeignNameToFrench(rawName: String?): CanonicalMatch? {
        if (rawName.isNullOrBlank()) return null
        val norm = normalize(rawName)
        if (norm.isBlank()) return null

        foreignOnlyIndex[norm]?.let { return it }

        val tokens = norm.split(" ").filter { it.isNotBlank() }
        val maxWindow = minOf(tokens.size, 4)
        for (window in maxWindow downTo 1) {
            for (start in 0..(tokens.size - window)) {
                val phrase = tokens.subList(start, start + window).joinToString(" ")
                foreignOnlyIndex[phrase]?.let { return it }
                val singular = singularizePhrase(phrase)
                if (singular != phrase) {
                    foreignOnlyIndex[singular]?.let { return it }
                }
            }
        }
        return null
    }

    /**
     * Indique si un ingrédient en stock ([pantryText]) satisfait un ingrédient requis par une recette
     * ([recipeText]) via leur identifiant canonique commun ou un héritage parent culinaire sûr
     * (ex. `en:semi-skimmed-milk` → `en:milk`).
     */
    fun areEquivalent(pantryText: String?, recipeText: String?): Boolean {
        val pantryMatch = resolve(pantryText) ?: return false
        val recipeMatch = resolve(recipeText) ?: return false

        if (pantryMatch.canonicalId == recipeMatch.canonicalId) {
            return true
        }

        val targetId = recipeMatch.canonicalId
        if (targetId in BROAD_NON_SUBSTITUTABLE_PARENTS) {
            return false
        }

        return collectAncestors(pantryMatch.canonicalId).contains(targetId)
    }

    private fun findLongestNgramMatch(tokens: List<String>): Pair<Int, CanonicalMatch>? {
        if (tokens.isEmpty()) return null
        val maxWindow = minOf(tokens.size, 5)
        for (window in maxWindow downTo 1) {
            for (start in 0..(tokens.size - window)) {
                val slice = tokens.subList(start, start + window)
                if (window == 1 && slice[0] in IGNORED_SINGLE_TOKENS) continue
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

    private fun collectAncestors(canonicalId: String): Set<String> {
        val visited = HashSet<String>()
        var frontier = parentsByCanonicalId[canonicalId].orEmpty()
        var depth = 0
        while (frontier.isNotEmpty() && depth < MAX_ANCESTOR_DEPTH) {
            val next = HashSet<String>()
            for (parent in frontier) {
                if (visited.add(parent) && parent !in BROAD_NON_SUBSTITUTABLE_PARENTS) {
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

        /**
         * Normalise un libellé : minuscules, ligatures, suppression des accents (`ñ → n`, `é → e`),
         * remplacement de la ponctuation par des espaces.
         */
        fun normalize(text: String): String {
            val lower = text.lowercase(Locale.ROOT)
                .replace("œ", "oe")
                .replace("æ", "ae")
            val nfd = Normalizer.normalize(lower, Normalizer.Form.NFD)
            return nfd
                .replace(Regex("\\p{M}"), "")
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        private fun singularizePhrase(phrase: String): String {
            return phrase.split(" ").joinToString(" ") { token ->
                when {
                    token.length > 4 && token.endsWith("x") -> token.dropLast(1)
                    token.length > 4 && token.endsWith("s") && !token.endsWith("ss") -> token.dropLast(1)
                    else -> token
                }
            }
        }

        private val STRIPPED_NOISE_TOKENS = setOf(
            "de", "du", "des", "d", "la", "le", "les", "l", "au", "aux", "a", "en", "pour", "avec", "sans",
            "di", "da", "del", "della", "van", "met", "of", "the", "and",
            "bio", "biologique", "organic", "eco", "frais", "fraiche", "fraiches", "surgele", "surgeles",
            "feuille", "feuilles", "plaque", "plaques", "tranche", "tranches",
            "boite", "boites", "paquet", "paquets", "sachet", "sachets",
            "bouteille", "bouteilles", "bocal", "bocaux", "pot", "pots", "pack", "lot", "bidon", "brique",
            "integral", "integrale", "integrales", "complet", "complete", "completes", "entier", "entiere"
        )

        private val IGNORED_SINGLE_TOKENS = STRIPPED_NOISE_TOKENS + setOf(
            "huile", "eau", "pate", "pates", "sauce", "creme", "farine", "jus", "poudre", "extrait",
            "conserve", "passata", "puree", "virgen", "extra", "superieure", "qualite"
        )

        /**
         * Catégories parentes trop génériques pour autoriser une substitution automatique
         * (ex. `en:pasta` ne doit pas permettre à `spaghetti` de remplacer `lasagnes`,
         * ni `en:vegetable-oil` permettre à `tournesol` de remplacer `olive`).
         */
        private val BROAD_NON_SUBSTITUTABLE_PARENTS = setOf(
            "en:food", "en:plant-based-foods", "en:plant-based-foods-and-beverages",
            "en:dairy", "en:vegetable", "en:vegetables", "en:fruit", "en:fruits",
            "en:fruit-vegetable", "en:root-vegetable", "en:leaf-vegetable", "en:squash",
            "en:pasta", "en:pastas", "en:cereal", "en:cereals", "en:cereal-flour", "en:flour",
            "en:oil", "en:vegetable-oil", "en:fat", "en:fats",
            "en:meat", "en:poultry", "en:fish", "en:seafood", "en:cheese", "en:cheeses",
            "en:spice", "en:spices", "en:herb", "en:herbs", "en:condiment", "en:sauce",
            "en:beverage", "en:drink", "en:plant-milk", "en:nut", "en:seed", "en:sugar", "en:sweetener"
        )
    }
}
