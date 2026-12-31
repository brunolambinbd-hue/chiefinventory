package com.chefinventory.app.network

import com.chefinventory.app.model.OpenFoodFactsProduct
import com.parabd.lib.traceability.utils.LogManager
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Client réseau d'interrogation de l'API REST Open Food Facts v2 (Niveau 2).
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object OpenFoodFactsApiClient {

    private const val TAG = "OFFApiClient"
    private const val HTTP_TOO_MANY_REQUESTS = 429

    /**
     * Résultat typé d'une recherche de packagings par nom sur Open Food Facts.
     */
    sealed class PackagingSearchResult {
        /**
         * @property relaxedQuery Non nul lorsque la requête exacte n'a rien donné et qu'une requête élargie
         *   a été automatiquement exécutée pour trouver des résultats proches.
         */
        data class Success(
            val products: List<OpenFoodFactsProduct>,
            val relaxedQuery: String? = null
        ) : PackagingSearchResult()
        data object RateLimited : PackagingSearchResult()
        data object NetworkError : PackagingSearchResult()
    }

    internal val BARCODE_FALLBACK_HOSTS: List<String> = listOf(
        "world.openbeautyfacts.org",
        "world.openproductsfacts.org",
        "world.openpetfoodfacts.org"
    )

    internal val SEARCH_FALLBACK_HOSTS: List<String> = listOf(
        "world.openbeautyfacts.org",
        "world.openproductsfacts.org"
    )

    /**
     * Construit l'URL REST v2 par défaut permettant de récupérer un produit par son code-barres.
     *
     * @param barcode Code-barres EAN/UPC nettoyé.
     * @return L'URL JSON Open Food Facts v2 correspondante.
     */
    internal fun defaultBaseUrl(barcode: String): String = "https://world.openfoodfacts.org/api/v2/product/$barcode.json"

    /**
     * Construit la liste ordonnée des URLs de repli (bases sœurs Open*Facts : beauté/hygiène,
     * produits ménagers/non-alimentaires, alimentation animale) utilisant la même API REST v2.
     */
    internal fun defaultFallbackBaseUrls(barcode: String): List<String> =
        BARCODE_FALLBACK_HOSTS.map { host -> "https://$host/api/v2/product/$barcode.json" }

    internal var baseUrlProvider: (String) -> String = ::defaultBaseUrl
    internal var fallbackBaseUrlsProvider: ((String) -> List<String>)? = null

    fun resetBaseUrlProvider() {
        baseUrlProvider = ::defaultBaseUrl
        fallbackBaseUrlsProvider = null
    }

    private val NON_ALNUM_SLUG_REGEX: Regex = Regex("[^a-z0-9]+")
    private val ORGANIC_CODE_REGEX: Regex = Regex("""\b[a-z]{2}-bio-\d+\b""")
    private val BRAND_LANG_PREFIX_REGEX: Regex = Regex("^[a-z]{2}:")
    private val WHITESPACE_REGEX: Regex = Regex("\\s+")
    private val TOKEN_SPLIT_REGEX: Regex = Regex("[\\s']+")
    private val BARCODE_SEPARATORS_REGEX: Regex = Regex("[\\s-]+")
    private const val EAN13_LENGTH = 13
    private const val IN_STORE_PREFIX_LENGTH = 7
    private const val IN_STORE_WEIGHT_START = 7
    private const val IN_STORE_WEIGHT_END = 12

    /**
     * Nettoie un code-barres saisi ou scanné en supprimant les espaces et tirets parasites
     * (ex. `"3 596200 056116"` → `"3596200056116"`).
     *
     * @param rawBarcode Code-barres brut.
     * @return Code-barres nettoyé prêt pour le cache Room et les appels HTTP.
     */
    fun normalizeBarcode(rawBarcode: String): String =
        BARCODE_SEPARATORS_REGEX.replace(rawBarcode.trim(), "")

    /**
     * Indique si [rawBarcode] est un code-barres interne magasin GS1 à poids ou prix variable
     * (EAN-13 numérique commençant par `2`, plage `20`–`29`, ex. `2720150006308`).
     */
    fun isInStoreVariableBarcode(rawBarcode: String): Boolean {
        val clean = normalizeBarcode(rawBarcode)
        return clean.length == EAN13_LENGTH && clean.startsWith("2") && clean.all { it.isDigit() }
    }

    /**
     * Résout la clé stable d'identification d'un code-barres :
     * - pour un code-barres interne magasin GS1 (`^2\d{12}$`), retourne le préfixe produit fixe
     *   de 7 chiffres (ex. `"2720150006308"` → `"2720150"`) ;
     * - pour tout autre code-barres (EAN-13 fabricant, EAN-8, UPC…), retourne le code nettoyé complet.
     */
    fun resolveBarcodeLookupKey(rawBarcode: String): String {
        val clean = normalizeBarcode(rawBarcode)
        return if (isInStoreVariableBarcode(clean)) {
            clean.substring(0, IN_STORE_PREFIX_LENGTH)
        } else {
            clean
        }
    }

    /**
     * Extrait le poids en grammes encodé dans les positions 8 à 12 d'un code-barres vrac GS1
     * à préfixe `27` (ex. `"2720150006308"` → `630.0`). Retourne `null` sinon ou si la valeur est `<= 0`.
     */
    fun extractInStoreWeightGrams(rawBarcode: String): Double? {
        val clean = normalizeBarcode(rawBarcode)
        if (!isInStoreVariableBarcode(clean) || !clean.startsWith("27")) {
            return null
        }
        val grams = clean.substring(IN_STORE_WEIGHT_START, IN_STORE_WEIGHT_END).toIntOrNull() ?: return null
        return if (grams > 0) grams.toDouble() else null
    }

    /**
     * Construit l'URL Search-a-licious par défaut pour rechercher des produits Open Food Facts.
     *
     * @param query Requête de recherche brute (nettoyée et encodée en UTF-8).
     * @param pageSize Nombre maximal de résultats souhaité (borné entre `1` et `24`).
     * @return L'URL complète prête pour l'appel HTTP.
     */
    internal fun defaultSearchUrl(query: String, pageSize: Int): String {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val safePageSize = pageSize.coerceIn(1, 24)
        val userLang = Locale.getDefault().language.trim().lowercase(Locale.ROOT).takeIf { it.length == 2 } ?: "fr"
        val langs = buildSearchLangs(userLang)
        val nameFields = if (userLang == "fr") {
            "product_name_fr,abbreviated_product_name_fr,generic_name_fr,product_name"
        } else {
            "product_name_$userLang,abbreviated_product_name_$userLang,generic_name_$userLang,product_name_fr,product_name"
        }
        return "https://search.openfoodfacts.org/search" +
            "?q=$encoded" +
            "&langs=$langs" +
            "&page_size=$safePageSize" +
            "&fields=code,$nameFields,brands,quantity,image_url,image_front_url,image_front_small_url,selected_images,labels,labels_tags,images,nutriscore_grade"
    }

    /**
     * Construit le paramètre `langs` multi-langues pour Search-a-licious en plaçant la langue de l'appareil
     * en tête, suivi des langues européennes courantes sur Open Food Facts (indispensable en Belgique FR/NL/DE
     * et pour les produits importés IT/ES/EN dont la fiche n'a pas de `product_name_fr`).
     *
     * @param preferredLanguage Code langue ISO-639-1 à 2 lettres (ex. `"fr"`, `"nl"`), ou `null`.
     * @return Liste de codes langues dédupliquée séparée par des virgules.
     */
    internal fun buildSearchLangs(preferredLanguage: String?): String {
        val primary = if (preferredLanguage != null) {
            val cleaned = preferredLanguage.trim().lowercase(Locale.ROOT)
            if (cleaned.length == 2) cleaned else "fr"
        } else {
            "fr"
        }
        val ordered = LinkedHashSet<String>()
        ordered.add(primary)
        ordered.addAll(listOf("fr", "nl", "en", "de", "es", "it"))
        return ordered.joinToString(",")
    }

    /**
     * Convertit un code pays ISO-3166 alpha-2 (ex. `"BE"`, `"FR"`, `"CH"`) en tag pays Open Food Facts
     * (ex. `"en:belgium"`, `"en:france"`, `"en:switzerland"`). Retourne `null` si vide ou invalide.
     *
     * @param countryCode Code pays ISO-3166 alpha-2 optionnel.
     * @return Le tag pays Open Food Facts (`"en:<slug>"`), ou `null` si le code est invalide ou inconnu.
     */
    internal fun resolveCountryTag(countryCode: String?): String? {
        if (countryCode == null) return null
        val code = countryCode.trim().uppercase(Locale.ROOT)
        if (code.length != 2 || !code.all { it in 'A'..'Z' }) return null

        val mapped = COUNTRY_TAG_OVERRIDES[code]
        if (mapped != null) return mapped

        val englishName = Locale("", code).getDisplayCountry(Locale.ENGLISH).trim()
        if (englishName.equals(code, ignoreCase = true)) return null
        val slug = NON_ALNUM_SLUG_REGEX.replace(englishName.lowercase(Locale.ROOT), "-").trim('-')
        return "en:$slug"
    }

    private val COUNTRY_TAG_OVERRIDES = mapOf(
        "BE" to "en:belgium",
        "FR" to "en:france",
        "CH" to "en:switzerland",
        "LU" to "en:luxembourg",
        "CA" to "en:canada",
        "NL" to "en:netherlands",
        "DE" to "en:germany",
        "IT" to "en:italy",
        "ES" to "en:spain",
        "PT" to "en:portugal",
        "GB" to "en:united-kingdom",
        "US" to "en:united-states",
        "IE" to "en:ireland",
        "AT" to "en:austria"
    )

    /**
     * Construit les URLs de repli de recherche packaging sur les bases sœurs non alimentaires
     * (`Open Beauty Facts` puis `Open Products Facts`).
     */
    internal fun defaultFallbackSearchUrls(query: String, pageSize: Int): List<String> {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val safePageSize = pageSize.coerceIn(1, 24)
        val userLang = Locale.getDefault().language.trim().lowercase(Locale.ROOT).takeIf { it.length == 2 } ?: "fr"
        val nameFields = if (userLang == "fr") {
            "product_name_fr,abbreviated_product_name_fr,generic_name_fr,product_name"
        } else {
            "product_name_$userLang,abbreviated_product_name_$userLang,generic_name_$userLang,product_name_fr,product_name"
        }
        return SEARCH_FALLBACK_HOSTS.map { host ->
            "https://$host/cgi/search.pl" +
                "?search_terms=$encoded" +
                "&search_simple=1" +
                "&action=process" +
                "&json=1" +
                "&page_size=$safePageSize" +
                "&fields=code,$nameFields,brands,quantity,image_url,image_front_url,image_front_small_url,selected_images,labels,labels_tags,images,nutriscore_grade"
        }
    }

    internal var searchUrlProvider: (String, Int) -> String = ::defaultSearchUrl
    internal var fallbackSearchUrlsProvider: ((String, Int) -> List<String>)? = null

    fun resetSearchUrlProvider() {
        searchUrlProvider = ::defaultSearchUrl
        fallbackSearchUrlsProvider = null
    }

    /**
     * Extrait un champ texte multilingue Open*Facts en donnant priorité absolue à la langue active
     * de l'utilisateur (`${baseField}_<lang>`, ex. `product_name_fr`, `product_name_it`, `product_name_en`),
     * puis au champ générique (`baseField`), puis au repli `_fr`.
     */
    internal fun extractLocalizedText(
        obj: JSONObject,
        baseField: String,
        preferredLang: String = Locale.getDefault().language
    ): String? {
        val lang = preferredLang.trim().lowercase(Locale.ROOT).takeIf { it.length == 2 }
        if (lang != null) {
            val localized = obj.optString("${baseField}_$lang", "").trim()
            if (localized.isNotEmpty()) return localized
        }
        val generic = obj.optString(baseField, "").trim()
        if (generic.isNotEmpty()) return generic
        val frFallback = obj.optString("${baseField}_fr", "").trim()
        return frFallback.ifBlank { null }
    }

    /**
     * Extrait le nom produit le mieux adapté à la langue active de l'utilisateur [preferredLang]
     * (essentiel en Belgique bilingue FR/NL où `product_name_fr` est souvent vide alors que
     * `abbreviated_product_name_fr` ou `generic_name_fr` contient le nom français légal) :
     * `product_name_<lang>` → `abbreviated_product_name_<lang>` → `generic_name_<lang>` → `product_name` → `product_name_fr`.
     */
    internal fun extractLocalizedProductName(
        obj: JSONObject,
        preferredLang: String = Locale.getDefault().language
    ): String? {
        val lang = preferredLang.trim().lowercase(Locale.ROOT).takeIf { it.length == 2 }
        if (lang != null) {
            for (field in listOf("product_name_$lang", "abbreviated_product_name_$lang", "generic_name_$lang")) {
                val value = obj.optString(field, "").trim()
                if (value.isNotEmpty()) return value
            }
        }
        val generic = obj.optString("product_name", "").trim()
        if (generic.isNotEmpty()) return generic
        val frFallback = obj.optString("product_name_fr", "").trim()
        return frFallback.ifBlank { null }
    }

    /**
     * Extrait l'URL de la photo packaging en donnant priorité à la face dans la langue de l'utilisateur
     * (`selected_images.front.display.<lang>`, ex. face française d'un emballage belge bilingue FR/NL),
     * puis repli sur `image_url` / `image_front_url`.
     */
    internal fun extractLocalizedProductImageUrl(
        obj: JSONObject,
        preferredLang: String = Locale.getDefault().language
    ): String? {
        val lang = preferredLang.trim().lowercase(Locale.ROOT).takeIf { it.length == 2 }
        if (lang != null) {
            val localizedDisplay = obj.optJSONObject("selected_images")
                ?.optJSONObject("front")
                ?.optJSONObject("display")
                ?.optString(lang, "")
                ?.trim()
                .orEmpty()
            if (localizedDisplay.isNotEmpty()) return localizedDisplay
        }
        return obj.optString("image_url", "")
            .ifBlank { obj.optString("image_front_url", "") }
            .trim()
            .ifBlank { null }
    }

    /**
     * Parse une réponse JSON de l'API Open Food Facts v2 et construit un objet [OpenFoodFactsProduct].
     *
     * @param barcode Le code-barres EAN13 du produit.
     * @param jsonString La chaîne de réponse au format JSON.
     * @param preferredLang Langue prioritaire ISO-639-1 (par défaut la langue active de l'appareil).
     * @return L'objet [OpenFoodFactsProduct] si le produit est trouvé (`status` == 1), ou `null` sinon.
     */
    internal fun parseProductJson(
        barcode: String,
        jsonString: String,
        preferredLang: String = Locale.getDefault().language
    ): OpenFoodFactsProduct? {
        if (jsonString.isBlank() || barcode.isBlank()) return null
        return try {
            val root = JSONObject(jsonString)
            val status = root.optInt("status", 0)
            if (status != 1) {
                LogManager.d(TAG, "Produit non trouvé sur Open Food Facts pour le code-barres '$barcode' (status=$status)")
                return null
            }

            val product = root.optJSONObject("product") ?: return null

            val productName = extractLocalizedProductName(product, preferredLang)

            val brand = product.optString("brands", "").trim().ifBlank { null }
            val quantityStr = product.optString("quantity", "").trim().ifBlank { null }
            val nutriScore = product.optString("nutriscore_grade", "").trim().uppercase().ifBlank { null }

            val imageUrl = extractLocalizedProductImageUrl(product, preferredLang)

            val ingredientsText = extractLocalizedText(product, "ingredients_text", preferredLang)

            val isOrganic = detectOrganic(product)

            OpenFoodFactsProduct(
                barcode = barcode,
                productName = productName,
                brand = brand,
                quantityStr = quantityStr,
                nutriScore = nutriScore,
                imageUrl = imageUrl,
                ingredientsText = ingredientsText,
                isOrganic = isOrganic,
                timestampAdded = System.currentTimeMillis()
            )
        } catch (e: Exception) {
            LogManager.e(TAG, "Erreur lors de l'analyse du JSON produit Open Food Facts", e)
            null
        }
    }

    /**
     * Détermine si un produit Open Food Facts porte un label biologique (`labels_tags` ou `labels`).
     * Compatible à la fois avec l'API v2 (`labels_tags` tableau + `labels` texte) et Search-a-licious (`labels` tableau).
     */
    internal fun detectOrganic(product: JSONObject): Boolean {
        val tagArrays = listOfNotNull(
            product.optJSONArray("labels_tags"),
            product.optJSONArray("labels")
        )
        for (tagsArray in tagArrays) {
            for (i in 0 until tagsArray.length()) {
                val tag = tagsArray.optString(i, "").lowercase()
                if (isOrganicTag(tag)) {
                    return true
                }
            }
        }
        val rawLabels = if (product.optJSONArray("labels") == null) {
            product.optString("labels", "").lowercase()
        } else {
            ""
        }
        return rawLabels.contains("agriculture biologique") ||
            rawLabels.contains("eu-organic") ||
            ORGANIC_CODE_REGEX.containsMatchIn(rawLabels)
    }

    /**
     * Indique si un tag normalisé en minuscules correspond à un label biologique Open Food Facts.
     *
     * @param tag Tag de label en minuscules (ex. `"en:organic"`, `"fr:bio"`, `"be:be-bio-01"`).
     * @return `true` si le tag indique un produit biologique, `false` sinon.
     */
    internal fun isOrganicTag(tag: String): Boolean {
        return tag == "en:organic" ||
            tag == "en:eu-organic" ||
            tag == "fr:bio" ||
            tag == "fr:ab-agriculture-biologique" ||
            tag.contains("organic") ||
            tag.contains("-bio-") ||
            tag.contains("biologique")
    }

    private sealed class BarcodeFetchOutcome {
        data class Found(val product: OpenFoodFactsProduct) : BarcodeFetchOutcome()
        data object NotFound : BarcodeFetchOutcome()
        data object NetworkError : BarcodeFetchOutcome()
    }

    /**
     * Interroge l'API REST v2 d'Open Food Facts pour récupérer les informations d'un produit par son code-barres [barcode].
     * En cas de produit absent sur la base alimentaire (HTTP 404 ou `status != 1`), bascule automatiquement
     * sur les bases sœurs Open*Facts (`Open Beauty Facts`, `Open Products Facts`, `Open Pet Food Facts`).
     * En cas d'erreur réseau (hors ligne / timeout), interrompt immédiatement la cascade.
     *
     * @param barcode Le code-barres EAN13 / EAN8 / UPC à rechercher (espaces et tirets nettoyés).
     * @param timeoutMs Le délai d'expiration de chaque connexion HTTP en millisecondes.
     * @return L'objet [OpenFoodFactsProduct] si le produit existe dans l'une des bases, `null` sinon.
     */
    fun fetchProductByBarcode(barcode: String, timeoutMs: Int = 5000): OpenFoodFactsProduct? {
        val cleanBarcode = normalizeBarcode(barcode)
        if (cleanBarcode.isBlank()) return null

        val primaryUrl = baseUrlProvider(cleanBarcode)
        when (val primaryOutcome = executeBarcodeFetch(primaryUrl, cleanBarcode, timeoutMs)) {
            is BarcodeFetchOutcome.Found -> return primaryOutcome.product
            BarcodeFetchOutcome.NetworkError -> return null
            BarcodeFetchOutcome.NotFound -> { /* Continue vers les bases sœurs Open*Facts */ }
        }

        val fallbackUrls = resolveActiveFallbackBaseUrls(cleanBarcode)
        for (fallbackUrl in fallbackUrls) {
            when (val outcome = executeBarcodeFetch(fallbackUrl, cleanBarcode, timeoutMs)) {
                is BarcodeFetchOutcome.Found -> return outcome.product
                BarcodeFetchOutcome.NetworkError -> return null
                BarcodeFetchOutcome.NotFound -> continue
            }
        }
        return null
    }

    private fun resolveActiveFallbackBaseUrls(cleanBarcode: String): List<String> {
        val customFallbacks = fallbackBaseUrlsProvider
        if (customFallbacks != null) {
            return customFallbacks(cleanBarcode)
        }
        return if (baseUrlProvider == ::defaultBaseUrl) {
            defaultFallbackBaseUrls(cleanBarcode)
        } else {
            emptyList()
        }
    }

    private fun executeBarcodeFetch(
        targetUrl: String,
        cleanBarcode: String,
        timeoutMs: Int
    ): BarcodeFetchOutcome {
        var urlConnection: HttpURLConnection? = null
        return try {
            val url = URL(targetUrl)
            urlConnection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "ChefInventory-App/1.0")
                setRequestProperty("Accept", "application/json")
            }

            when (val responseCode = urlConnection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val jsonString = urlConnection.inputStream.readBytes().toString(Charsets.UTF_8)
                    val parsed = parseProductJson(cleanBarcode, jsonString)
                    if (parsed != null) {
                        BarcodeFetchOutcome.Found(parsed)
                    } else {
                        BarcodeFetchOutcome.NotFound
                    }
                }
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    LogManager.d(TAG, "Produit '$cleanBarcode' absent (HTTP 404) sur $targetUrl")
                    BarcodeFetchOutcome.NotFound
                }
                else -> {
                    LogManager.d(TAG, "API Open*Facts a répondu avec le code HTTP $responseCode pour '$cleanBarcode' sur $targetUrl")
                    BarcodeFetchOutcome.NetworkError
                }
            }
        } catch (e: Exception) {
            LogManager.e(TAG, "Exception réseau lors de la recherche du produit '$cleanBarcode' sur $targetUrl", e)
            BarcodeFetchOutcome.NetworkError
        } finally {
            urlConnection?.disconnect()
        }
    }

    /**
     * Analyse la réponse JSON de recherche Open Food Facts (Search-a-licious `hits: [...]` ou API v2 `products: [...]`).
     * Ne conserve que les candidats disposant d'une photo packaging et d'un nom (ou marque),
     * dédoublonnés par code-barres.
     */
    internal fun parseSearchResultsJson(jsonString: String): List<OpenFoodFactsProduct> {
        if (jsonString.isBlank()) return emptyList()
        return try {
            val root = JSONObject(jsonString)
            val productsArray = root.optJSONArray("hits") ?: root.optJSONArray("products") ?: return emptyList()
            val results = mutableListOf<OpenFoodFactsProduct>()
            val seenBarcodes = HashSet<String>()

            for (i in 0 until productsArray.length()) {
                val item = productsArray.optJSONObject(i) ?: continue
                val barcode = item.optString("code", "").trim()
                if (barcode.isBlank() || !seenBarcodes.add(barcode)) continue

                val imageUrl = extractSearchImageUrl(barcode, item) ?: continue

                val productName = extractLocalizedProductName(item)
                val brand = extractBrands(item)
                if (productName == null && brand == null) continue

                val quantityStr = item.optString("quantity", "").trim().ifBlank { null }
                val nutriScore = item.optString("nutriscore_grade", "").trim().uppercase().ifBlank { null }
                val ingredientsText = extractLocalizedText(item, "ingredients_text")

                results.add(
                    OpenFoodFactsProduct(
                        barcode = barcode,
                        productName = productName,
                        brand = brand,
                        quantityStr = quantityStr,
                        nutriScore = nutriScore,
                        imageUrl = imageUrl,
                        ingredientsText = ingredientsText,
                        isOrganic = detectOrganic(item),
                        timestampAdded = System.currentTimeMillis()
                    )
                )
            }
            results
        } catch (e: Exception) {
            LogManager.e(TAG, "Erreur lors de l'analyse des résultats de recherche Open Food Facts", e)
            emptyList()
        }
    }

    /**
     * Extrait et nettoie les marques d'un objet produit JSON (tableau Search-a-licious avec préfixes
     * langue `xx:` ou chaîne texte API v2).
     *
     * @param item Objet JSON représentant un produit Open Food Facts.
     * @return Les marques séparées par `", "`, ou `null` si aucune marque exploitable n'est présente.
     */
    internal fun extractBrands(item: JSONObject): String? {
        val array = item.optJSONArray("brands")
        if (array != null) {
            val cleaned = mutableListOf<String>()
            for (i in 0 until array.length()) {
                val raw = array.optString(i, "").trim()
                val stripped = BRAND_LANG_PREFIX_REGEX.replace(raw, "").trim()
                if (stripped.isNotBlank()) cleaned.add(stripped)
            }
            return cleaned.joinToString(", ").ifBlank { null }
        }
        return item.optString("brands", "").trim().ifBlank { null }
    }

    /**
     * Extrait l'URL d'image packaging d'un produit de recherche (champ direct prioritaire, puis
     * reconstruction depuis `images.selected.front.<lang>.rev` et [buildOpenFoodFactsBarcodePath]).
     *
     * @param barcode Code-barres du produit.
     * @param item Objet JSON du produit issu de Search-a-licious ou API v2.
     * @return L'URL HTTP de la photo packaging, ou `null` si aucune image n'est exploitable.
     */
    internal fun extractSearchImageUrl(
        barcode: String,
        item: JSONObject,
        preferredLang: String = Locale.getDefault().language
    ): String? {
        val lang = preferredLang.trim().lowercase(Locale.ROOT).takeIf { it.length == 2 }
        if (lang != null) {
            val localizedDisplay = item.optJSONObject("selected_images")
                ?.optJSONObject("front")
                ?.optJSONObject("display")
                ?.optString(lang, "")
                ?.trim()
                .orEmpty()
            if (localizedDisplay.isNotEmpty()) return localizedDisplay
        }

        val direct = item.optString("image_front_url", "")
            .ifBlank { item.optString("image_url", "") }
            .ifBlank { item.optString("image_front_small_url", "") }
            .trim()
            .ifBlank { null }
        if (direct != null) return direct

        val front = item.optJSONObject("images")
            ?.optJSONObject("selected")
            ?.optJSONObject("front")
            ?: return null

        val chosenLang = when {
            lang != null && front.has(lang) -> lang
            front.has("fr") -> "fr"
            front.has("en") -> "en"
            else -> front.keys().asSequence().firstOrNull()
        } ?: return null

        val rev = front.optJSONObject(chosenLang)?.optInt("rev", 0) ?: 0
        if (rev <= 0) return null

        val barcodePath = buildOpenFoodFactsBarcodePath(barcode) ?: return null
        return "https://images.openfoodfacts.org/images/products/$barcodePath/front_$chosenLang.$rev.400.jpg"
    }

    /**
     * Convertit un code-barres numérique en chemin hiérarchique d'images Open Food Facts
     * (identique si `<= 8` chiffres, sinon paddé à 13 chiffres et découpé `AAA/BBB/CCC/DDDD`).
     *
     * @param barcode Code-barres brut.
     * @return Chemin relatif Open Food Facts, ou `null` si [barcode] est vide ou non numérique.
     */
    internal fun buildOpenFoodFactsBarcodePath(barcode: String): String? {
        val digits = barcode.trim()
        if (digits.isBlank() || !digits.all { it.isDigit() }) return null
        if (digits.length <= 8) return digits
        val padded = digits.padStart(13, '0')
        return "${padded.substring(0, 3)}/${padded.substring(3, 6)}/${padded.substring(6, 9)}/${padded.substring(9)}"
    }

    private val PACKAGING_STOPWORDS = setOf(
        // Articles & prépositions (FR / EN / NL)
        "de", "du", "des", "d", "la", "le", "les", "l", "aux", "au", "a", "à",
        "et", "en", "pour", "avec", "sans", "the", "of", "with", "and", "van", "met",
        // Mots génériques de forme / conditionnement absents des titres Open Food Facts
        "feuille", "feuilles", "plaque", "plaques", "tranche", "tranches",
        "boite", "boîte", "boites", "boîtes", "paquet", "paquets",
        "sachet", "sachets", "bouteille", "bouteilles", "bocal", "bocaux",
        "pot", "pots", "pack", "lot", "bidon", "brique", "carton",
        "barquette", "conserve", "tube", "flacon", "verre"
    )

    /**
     * Génère une liste ordonnée et dédoublonnée de requêtes élargies (au plus 3 replis)
     * utilisées automatiquement lorsque la recherche exacte renvoie 0 produit.
     *
     * - Supprime les articles et mots génériques de conditionnement/forme (ex. "feuilles", "de", "boîte").
     * - Si une marque est renseignée, tente dans l'ordre : produit nettoyé + marque, produit nettoyé seul, marque seule.
     * - Sans marque séparée mais avec une requête longue (>= 3 mots significatifs), tente aussi les 2 premiers
     *   puis les 2 derniers mots significatifs (ex. "Lasagnes Bio" / "Bio Idea").
     */
    internal fun buildRelaxedQueries(
        productQuery: String,
        brandQuery: String = ""
    ): List<String> {
        val cleanProduct = WHITESPACE_REGEX.replace(productQuery.trim(), " ")
        val cleanBrand = WHITESPACE_REGEX.replace(brandQuery.trim(), " ")
        val primaryKey = listOf(cleanProduct, cleanBrand)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .lowercase(Locale.ROOT)

        val significantProductTokens = cleanProduct
            .split(TOKEN_SPLIT_REGEX)
            .filter { it.isNotBlank() && it.lowercase(Locale.ROOT) !in PACKAGING_STOPWORDS }
        val simplifiedProduct = significantProductTokens.joinToString(" ").ifBlank { cleanProduct }

        val candidates = LinkedHashMap<String, String>()
        fun addCandidate(raw: String) {
            val normalized = WHITESPACE_REGEX.replace(raw.trim(), " ")
            val key = normalized.lowercase(Locale.ROOT)
            if (key != primaryKey && !candidates.containsKey(key)) {
                candidates[key] = normalized
            }
        }

        if (cleanBrand.isNotBlank()) {
            if (simplifiedProduct.isNotBlank()) {
                addCandidate("$simplifiedProduct $cleanBrand")
                addCandidate(simplifiedProduct)
            }
            addCandidate(cleanBrand)
        } else {
            if (simplifiedProduct.isNotBlank()) {
                addCandidate(simplifiedProduct)
            }
            if (significantProductTokens.size >= 3) {
                addCandidate(significantProductTokens.take(2).joinToString(" "))
                addCandidate(significantProductTokens.takeLast(2).joinToString(" "))
            }
        }

        return candidates.values.take(3)
    }

    /**
     * Recherche de packagings combinant nom de produit et marque/producteur optionnelle,
     * avec assouplissement automatique progressif ([buildRelaxedQueries]) lorsque la requête exacte
     * ne renvoie aucun produit.
     */
    fun searchProductsWithBrand(
        productQuery: String,
        brandQuery: String = "",
        pageSize: Int = 10,
        timeoutMs: Int = 8000,
        countryCode: String = Locale.getDefault().country
    ): PackagingSearchResult {
        val primaryQuery = listOf(productQuery.trim(), brandQuery.trim())
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (primaryQuery.isBlank()) return PackagingSearchResult.Success(emptyList())

        val primaryResult = searchProductsByName(primaryQuery, pageSize, timeoutMs, countryCode)
        if (primaryResult !is PackagingSearchResult.Success || primaryResult.products.isNotEmpty()) {
            return primaryResult
        }

        val relaxedCandidates = buildRelaxedQueries(productQuery, brandQuery)
        for (candidate in relaxedCandidates) {
            val fallbackResult = searchProductsByName(candidate, pageSize, timeoutMs, countryCode)
            if (fallbackResult is PackagingSearchResult.RateLimited) {
                return fallbackResult
            }
            if (fallbackResult is PackagingSearchResult.Success && fallbackResult.products.isNotEmpty()) {
                return PackagingSearchResult.Success(
                    products = fallbackResult.products,
                    relaxedQuery = candidate
                )
            }
        }

        val sisterResult = searchSisterDatabases(primaryQuery, pageSize, timeoutMs)
        if (sisterResult is PackagingSearchResult.Success && sisterResult.products.isNotEmpty()) {
            return sisterResult
        }

        return PackagingSearchResult.Success(emptyList())
    }

    private fun resolveActiveFallbackSearchUrls(query: String, pageSize: Int): List<String> {
        val customFallbacks = fallbackSearchUrlsProvider
        if (customFallbacks != null) {
            return customFallbacks(query, pageSize)
        }
        return if (searchUrlProvider == ::defaultSearchUrl) {
            defaultFallbackSearchUrls(query, pageSize)
        } else {
            emptyList()
        }
    }

    private fun searchSisterDatabases(
        query: String,
        pageSize: Int,
        timeoutMs: Int
    ): PackagingSearchResult {
        val fallbackUrls = resolveActiveFallbackSearchUrls(query, pageSize)
        if (fallbackUrls.isEmpty()) {
            return PackagingSearchResult.Success(emptyList())
        }
        val merged = LinkedHashMap<String, OpenFoodFactsProduct>()
        for (url in fallbackUrls) {
            val result = executeSearchUrl(url, query, timeoutMs)
            if (result is PackagingSearchResult.Success) {
                for (product in result.products) {
                    if (merged.size >= pageSize) break
                    merged.putIfAbsent(product.barcode, product)
                }
                if (merged.size >= pageSize) break
            }
        }
        return PackagingSearchResult.Success(merged.values.take(pageSize))
    }

    /**
     * Recherche des candidats produits avec photo packaging sur Open Food Facts par nom / marque.
     *
     * Priorise automatiquement les produits vendus dans le pays configuré sur l'appareil
     * ([countryCode], par défaut [Locale.getDefault]`.country`, ex. Belgique `BE` → `en:belgium`,
     * France `FR` → `en:france`), puis complète automatiquement avec la recherche mondiale
     * dédoublonnée si trop peu de produits locaux disposent d'une photo.
     *
     * Gère explicitement les erreurs de limitation de débit (HTTP 429 / 503) afin que l'interface
     * puisse informer proprement l'utilisateur.
     */
    fun searchProductsByName(
        query: String,
        pageSize: Int = 10,
        timeoutMs: Int = 8000,
        countryCode: String = Locale.getDefault().country
    ): PackagingSearchResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return PackagingSearchResult.Success(emptyList())

        val countryTag = resolveCountryTag(countryCode)
        if (countryTag == null) {
            return executeSearchQuery(cleanQuery, pageSize, timeoutMs)
        }

        val localQuery = """$cleanQuery countries:"$countryTag""""
        val localResult = executeSearchQuery(localQuery, pageSize, timeoutMs)
        if (localResult !is PackagingSearchResult.Success) {
            return localResult
        }

        val minLocalTarget = minOf(pageSize, 6)
        if (localResult.products.size >= minLocalTarget) {
            return PackagingSearchResult.Success(localResult.products.take(pageSize))
        }

        val globalResult = executeSearchQuery(cleanQuery, pageSize, timeoutMs)
        if (globalResult !is PackagingSearchResult.Success) {
            return if (localResult.products.isNotEmpty()) localResult else globalResult
        }

        val merged = LinkedHashMap<String, OpenFoodFactsProduct>()
        for (p in localResult.products) {
            merged.putIfAbsent(p.barcode, p)
        }
        for (p in globalResult.products) {
            if (merged.size >= pageSize) break
            merged.putIfAbsent(p.barcode, p)
        }
        return PackagingSearchResult.Success(merged.values.take(pageSize))
    }

    /**
     * Exécute un appel HTTP GET vers [searchUrlProvider] pour [effectiveQuery] et mappe le code HTTP
     * (`200`, `429`/`503`, autre ou exception réseau) vers un [PackagingSearchResult].
     *
     * @param effectiveQuery Requête finale éventuellement enrichie du filtre pays.
     * @param pageSize Nombre maximal de résultats demandé.
     * @param timeoutMs Délai d'expiration connexion/lecture en millisecondes.
     * @return Le résultat typé [PackagingSearchResult].
     */
    internal fun executeSearchQuery(
        effectiveQuery: String,
        pageSize: Int,
        timeoutMs: Int
    ): PackagingSearchResult {
        return executeSearchUrl(
            targetUrl = searchUrlProvider(effectiveQuery, pageSize),
            queryLabel = effectiveQuery,
            timeoutMs = timeoutMs
        )
    }

    private fun executeSearchUrl(
        targetUrl: String,
        queryLabel: String,
        timeoutMs: Int
    ): PackagingSearchResult {
        var urlConnection: HttpURLConnection? = null
        return try {
            val url = URL(targetUrl)
            urlConnection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                setRequestProperty("User-Agent", "ChefInventory-App/1.0")
                setRequestProperty("Accept", "application/json")
            }

            when (val responseCode = urlConnection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val jsonString = urlConnection.inputStream.readBytes().toString(Charsets.UTF_8)
                    PackagingSearchResult.Success(parseSearchResultsJson(jsonString))
                }
                HTTP_TOO_MANY_REQUESTS, HttpURLConnection.HTTP_UNAVAILABLE -> {
                    LogManager.d(TAG, "API Open*Facts saturée (HTTP $responseCode) pour la recherche '$queryLabel'")
                    PackagingSearchResult.RateLimited
                }
                else -> {
                    LogManager.d(TAG, "API recherche Open*Facts HTTP $responseCode pour '$queryLabel'")
                    PackagingSearchResult.NetworkError
                }
            }
        } catch (e: Exception) {
            LogManager.e(TAG, "Exception réseau lors de la recherche packaging '$queryLabel'", e)
            PackagingSearchResult.NetworkError
        } finally {
            urlConnection?.disconnect()
        }
    }
}
