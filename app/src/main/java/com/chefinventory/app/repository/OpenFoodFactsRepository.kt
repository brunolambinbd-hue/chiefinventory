package com.chefinventory.app.repository

import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.utils.OcrLevenshteinUtils
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Dépôt unifié de gestion des produits et de la taxonomie Open Food Facts (Niveau 2).
 *
 * Responsabilités :
 * - Gérer la stratégie de cache Offline-First (Recherche locale Room DB -> Fallback API OFF v2 -> Cache local).
 * - Fournir la recherche d'autocomplétion et la pagination dans la taxonomie française d'ingrédients.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
class OpenFoodFactsRepository(
    private val openFoodFactsDao: OpenFoodFactsDao,
    private val apiClient: OpenFoodFactsApiClient = OpenFoodFactsApiClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {

    companion object {
        private const val TAG = "OFFRepository"
        @Volatile
        private var cachedCleanNames: List<String>? = null

        fun clearStaticCache() {
            cachedCleanNames = null
        }
    }

    fun clearCache() {
        clearStaticCache()
    }

    /**
     * Récupère un produit par son code-barres [barcode] en appliquant la stratégie Offline-First :
     * 1. Cherche d'abord dans la base de données Room locale.
     * 2. Si non trouvé localement, interroge l'API REST Open Food Facts v2.
     * 3. Si le produit est trouvé en ligne, l'enregistre automatiquement dans la base locale pour les futurs scans.
     *
     * @param barcode Le code-barres EAN13 / UPC du produit.
     * @return L'objet [OpenFoodFactsProduct] si trouvé localement ou en ligne, `null` sinon.
     */
    suspend fun getProductByBarcode(barcode: String): OpenFoodFactsProduct? {
        val cleanBarcode = OpenFoodFactsApiClient.normalizeBarcode(barcode)
        if (cleanBarcode.isBlank()) return null

        val isInStore = OpenFoodFactsApiClient.isInStoreVariableBarcode(cleanBarcode)
        val lookupKey = OpenFoodFactsApiClient.resolveBarcodeLookupKey(cleanBarcode)

        // 1. Recherche dans la base de données Room locale (code exact, puis préfixe vrac 7 chiffres)
        val localProduct = openFoodFactsDao.getProductByBarcode(cleanBarcode)
            ?: if (lookupKey != cleanBarcode) openFoodFactsDao.getProductByBarcode(lookupKey) else null
        if (localProduct != null) {
            LogManager.d(TAG, "Produit trouvé dans le cache Room local pour barcode '$cleanBarcode' (clé '$lookupKey')")
            return localProduct
        }

        // 2. Codes internes magasin GS1 (20-29) : propres à chaque enseigne -> pas d'appel API mondiale
        if (isInStore) {
            LogManager.d(TAG, "Code vrac / interne magasin '$cleanBarcode' (préfixe '$lookupKey') non encore appris localement")
            return null
        }

        // 3. Interrogation de l'API REST Open*Facts v2 hors thread UI principal (évite NetworkOnMainThreadException)
        LogManager.d(TAG, "Produit non trouvé en local. Interrogation des API Open*Facts pour barcode '$cleanBarcode'")
        val remoteProduct = withContext(ioDispatcher) {
            apiClient.fetchProductByBarcode(cleanBarcode)
        }

        // 4. Mise en cache locale si le produit est trouvé en ligne
        if (remoteProduct != null) {
            try {
                openFoodFactsDao.insertProduct(remoteProduct)
                LogManager.d(TAG, "Produit en ligne enregistré avec succès dans Room local pour barcode '$cleanBarcode'")
            } catch (e: Exception) {
                LogManager.e(TAG, "Erreur lors de la mise en cache locale du produit '$cleanBarcode'", e)
            }
        }

        return remoteProduct
    }

    /**
     * Récupère un ingrédient de taxonomie par son identifiant unique [id].
     */
    suspend fun getTaxonomyById(id: Long): OpenFoodFactsTaxonomy? {
        if (id <= 0) return null
        return openFoodFactsDao.getTaxonomyById(id)
    }

    /**
     * Récupère un ingrédient de taxonomie par son nom exact [cleanName].
     */
    suspend fun getTaxonomyByExactName(cleanName: String): OpenFoodFactsTaxonomy? {
        val name = cleanName.trim()
        if (name.isBlank()) return null
        return openFoodFactsDao.getTaxonomyByExactName(name)
    }

    /**
     * Enregistre un produit manuellement dans la base de données Room locale.
     *
     * @param product Le produit à sauvegarder.
     */
    suspend fun saveProductLocally(product: OpenFoodFactsProduct) {
        val cleanKey = OpenFoodFactsApiClient.resolveBarcodeLookupKey(product.barcode)
        if (cleanKey.isNotBlank()) {
            openFoodFactsDao.insertProduct(product.copy(barcode = cleanKey))
            LogManager.d(TAG, "Produit enregistré manuellement dans Room local pour clé '$cleanKey'")
        }
    }

    /**
     * Effectue une recherche d'autocomplétion d'ingrédients dans la taxonomie française d'Open Food Facts.
     *
     * @param query Le terme de recherche saisi par l'utilisateur.
     * @return La liste des ingrédients correspondants.
     */
    /**
     * Récupère la liste intégrale et distincte de tous les noms d'ingrédients français (de A à Z) de la base Room DB avec cache RAM.
     * Utilisé pour charger en 1 seule fois (40 ms la 1ere fois, puis 0 ms) le dictionnaire de référence RAM pour l'OCR.
     */
    suspend fun getAllCleanNames(): List<String> {
        val cached = cachedCleanNames
        if (cached != null) {
            return cached
        }
        val namesFromDao = try {
            openFoodFactsDao.getAllCleanNames()
        } catch (_: Exception) {
            emptyList()
        }
        val itemsFromDao = try {
            openFoodFactsDao.getAllTaxonomyItems() ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val allNames = mutableSetOf<String>()
        allNames.addAll(namesFromDao)

        for (item in itemsFromDao) {
            val name = item.cleanName.trim()
            if (name.isNotEmpty()) {
                allNames.add(name)
            }
            allNames.addAll(parseSynonyms(item.synonyms))
        }
        val resultList = allNames
            .filter { name -> name.length >= 3 }
            .sortedByDescending { name -> name.length }

        if (resultList.isNotEmpty()) {
            cachedCleanNames = resultList
        }
        return resultList
    }

    /**
     * Parses a comma-separated synonyms string into clean entries, discarding blank tokens
     * and language-prefixed tags containing `":"`.
     *
     * @param syns Raw comma-separated synonyms string from the taxonomy table, or `null`.
     * @return List of sanitized synonym labels.
     */
    internal fun parseSynonyms(syns: String?): List<String> {
        if (syns == null) {
            return emptyList()
        }
        val trimmed = syns.trim()
        if (trimmed.isEmpty()) {
            return emptyList()
        }
        return trimmed.split(",")
            .map { it.trim() }
            .filter { syn -> syn.isNotEmpty() && !syn.contains(":") }
    }

    /**
     * Trims a nullable search/category parameter and converts blank values to `null`.
     *
     * @param raw Raw nullable input string.
     * @return Trimmed non-empty string, or `null` if [raw] is `null` or blank.
     */
    private fun normalizeNullableParam(raw: String?): String? {
        if (raw == null) {
            return null
        }
        val trimmed = raw.trim()
        return if (trimmed.isEmpty()) null else trimmed
    }

    /**
     * Wraps a non-empty search term in SQL `LIKE` wildcards (`%term%`) unless it already
     * starts or ends with `%`.
     *
     * @param cleanQuery Trimmed non-blank query term.
     * @return SQL `LIKE` pattern string.
     */
    private fun formatSqlLikeQuery(cleanQuery: String): String {
        return if (cleanQuery.endsWith("%") || cleanQuery.startsWith("%")) {
            cleanQuery
        } else {
            "%$cleanQuery%"
        }
    }

    suspend fun searchTaxonomy(query: String): List<OpenFoodFactsTaxonomy> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return emptyList()
        }
        return openFoodFactsDao.searchTaxonomy(formatSqlLikeQuery(cleanQuery))
    }

    /**
     * Effectue un rapprochement tolérant Levenshtein d'un mot scanné par l'OCR
     * contre la taxonomie d'ingrédients français stockée dans la base Room DB.
     *
     * @param ocrWord Le mot d'ingrédient scanné (ex: "parmnesan", "courjete").
     * @return Le nom d'ingrédient de référence le plus proche, ou null si aucun match n'est trouvé sous le seuil.
     */
    suspend fun findFuzzyMatchInTaxonomy(ocrWord: String): String? {
        val cleanQuery = ocrWord.trim()
        if (cleanQuery.length <= 3) return null

        val candidateQuery = "%${cleanQuery.take(3)}%"
        val candidateTaxonomies = openFoodFactsDao.searchTaxonomy(candidateQuery)
        val dictNames = candidateTaxonomies.map { it.cleanName }

        return OcrLevenshteinUtils.findBestMatch(cleanQuery, dictNames)
    }

    /**
     * Récupère une page d'ingrédients de la taxonomie Open Food Facts ordonnée alphabétiquement.
     *
     * @param limit Le nombre maximum d'éléments par page (par défaut 50).
     * @param offset L'index d'origine de pagination.
     * @return La liste paginée d'ingrédients.
     */
    suspend fun getTaxonomyPaged(limit: Int = 50, offset: Int = 0): List<OpenFoodFactsTaxonomy> {
        val safeLimit = maxOf(1, limit)
        val safeOffset = maxOf(0, offset)
        return openFoodFactsDao.getTaxonomyPaged(safeLimit, safeOffset)
    }

    /**
     * Recherche de manière paginée dans la taxonomie par nom ou catégorie.
     *
     * @param query Le terme de recherche.
     * @param limit Le nombre maximum d'éléments par page.
     * @param offset L'index d'origine de pagination.
     * @return La liste paginée des ingrédients correspondants.
     */
    suspend fun searchTaxonomyPaged(query: String, limit: Int = 50, offset: Int = 0): List<OpenFoodFactsTaxonomy> {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return getTaxonomyPaged(limit, offset)
        }
        val safeLimit = maxOf(1, limit)
        val safeOffset = maxOf(0, offset)
        return openFoodFactsDao.searchTaxonomyPaged(formatSqlLikeQuery(cleanQuery), safeLimit, safeOffset)
    }

    /**
     * Recherche filtrée par code ID numérique de catégorie (0: Tous, 1: Légumes, 2: Crémerie, 3: Huiles...).
     */
    suspend fun getTaxonomyByCodePaged(
        categoryCode: Int = 0,
        query: String? = null,
        limit: Int = 200,
        offset: Int = 0
    ): List<OpenFoodFactsTaxonomy> {
        val cleanQuery = normalizeNullableParam(query)
        val formattedQuery = if (cleanQuery != null) formatSqlLikeQuery(cleanQuery) else null

        val safeLimit = maxOf(1, limit)
        val safeOffset = maxOf(0, offset)

        val results = openFoodFactsDao.getTaxonomyByCodePaged(categoryCode, formattedQuery, safeLimit, safeOffset)

        LogManager.d(TAG, "🔎 RECHERCHE SQL ROOM PAR CODE : categoryCode=$categoryCode, query='$cleanQuery' ➔ ${results.size} résultats trouvés")
        return results
    }

    /**
     * Recherche filtrée par catégorie et motif de recherche dans la base Room locale.
     *
     * @param category La catégorie optionnelle (ex: "Légumes", "Fruits", "Crémerie").
     * @param query Le motif optionnel de recherche ou de lettre initiale.
     * @param limit Le nombre maximum d'éléments retournés.
     * @param offset L'offset de pagination.
     * @return La liste filtrée des ingrédients de la taxonomie.
     */
    suspend fun getFilteredTaxonomyPaged(
        category: String? = null,
        query: String? = null,
        limit: Int = 200,
        offset: Int = 0
    ): List<OpenFoodFactsTaxonomy> {
        val cleanCat = normalizeNullableParam(category)
        val cleanQuery = normalizeNullableParam(query)

        val formattedCat = if (cleanCat != null) "%$cleanCat%" else null
        val formattedCatNoAccent = if (cleanCat != null) {
            "%" + cleanCat.replace("é", "_")
                .replace("É", "_")
                .replace("è", "_")
                .replace("ê", "_") + "%"
        } else {
            null
        }

        val formattedQuery = if (cleanQuery != null) formatSqlLikeQuery(cleanQuery) else null

        val safeLimit = maxOf(1, limit)
        val safeOffset = maxOf(0, offset)

        val results = openFoodFactsDao.getFilteredTaxonomyPaged(formattedCat, formattedCatNoAccent, formattedQuery, safeLimit, safeOffset)

        LogManager.d(TAG, "🔎 RECHERCHE SQL ROOM : category='$cleanCat', query='$cleanQuery' ➔ ${results.size} résultats trouvés dans la BDD")
        if (results.isNotEmpty()) {
            val preview = results.take(5).joinToString(" | ") { "'${it.cleanName}' [Cat:${it.category}]" }
            LogManager.d(TAG, "   └─ Aperçu des 5 premiers : $preview")
        }

        return results
    }

    /**
     * Recherche des candidats packaging par nom / marque sur Open Food Facts.
     */
    suspend fun searchProductsByName(
        query: String,
        pageSize: Int = 10
    ): OpenFoodFactsApiClient.PackagingSearchResult {
        return apiClient.searchProductsByName(query, pageSize)
    }

    /**
     * Recherche des candidats packaging en combinant produit et marque/producteur optionnelle,
     * avec élargissement automatique en cas de 0 résultat exact.
     */
    suspend fun searchProductsWithBrand(
        productQuery: String,
        brandQuery: String = "",
        pageSize: Int = 10
    ): OpenFoodFactsApiClient.PackagingSearchResult {
        return apiClient.searchProductsWithBrand(productQuery, brandQuery, pageSize)
    }

    /**
     * Récupère la liste distincte de toutes les catégories alimentaires présentes dans la taxonomie locale.
     *
     * @return La liste des catégories triées.
     */
    suspend fun getAllCategories(): List<String> {
        return openFoodFactsDao.getAllCategories()
    }
}
