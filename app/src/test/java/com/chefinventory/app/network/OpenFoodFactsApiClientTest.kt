package com.chefinventory.app.network

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket

/**
 * Suite de tests unitaires de Type B vérifiant le comportement et la résilience réseau de [OpenFoodFactsApiClient].
 */
class OpenFoodFactsApiClientTest {

    @After
    fun tearDown() {
        OpenFoodFactsApiClient.resetBaseUrlProvider()
        OpenFoodFactsApiClient.resetSearchUrlProvider()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseProductJson_ValidProduct() {
        val json = """
            {
              "status": 1,
              "product": {
                "product_name_fr": "Nutella",
                "brands": "Ferrero",
                "quantity": "400 g",
                "nutriscore_grade": "e",
                "image_url": "https://images.openfoodfacts.org/nutella.jpg",
                "ingredients_text_fr": "Sucre, huile de palme, noisettes"
              }
            }
        """.trimIndent()

        val product = OpenFoodFactsApiClient.parseProductJson("3017620422003", json)

        assertThat(product).isNotNull()
        assertThat(product?.barcode).isEqualTo("3017620422003")
        assertThat(product?.productName).isEqualTo("Nutella")
        assertThat(product?.brand).isEqualTo("Ferrero")
        assertThat(product?.quantityStr).isEqualTo("400 g")
        assertThat(product?.nutriScore).isEqualTo("E")
        assertThat(product?.imageUrl).isEqualTo("https://images.openfoodfacts.org/nutella.jpg")
        assertThat(product?.ingredientsText).isEqualTo("Sucre, huile de palme, noisettes")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseProductJson_AllFieldFallbackBranches() {
        val jsonBlankFields = """
            {
              "status": 1,
              "product": {
                "product_name_fr": "",
                "product_name": "",
                "brands": "   ",
                "quantity": "",
                "nutriscore_grade": " ",
                "image_url": "",
                "image_front_url": "",
                "ingredients_text_fr": "",
                "ingredients_text": ""
              }
            }
        """.trimIndent()

        val prod = OpenFoodFactsApiClient.parseProductJson("123", jsonBlankFields)
        assertThat(prod).isNotNull()
        assertThat(prod?.productName).isNull()
        assertThat(prod?.brand).isNull()
        assertThat(prod?.quantityStr).isNull()
        assertThat(prod?.nutriScore).isNull()
        assertThat(prod?.imageUrl).isNull()
        assertThat(prod?.ingredientsText).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseProductJson_ProductNotFoundAndStatusZero() {
        val jsonNotFound = """{"status": 0, "status_verbose": "product not found"}"""
        val product = OpenFoodFactsApiClient.parseProductJson("0000000000000", jsonNotFound)

        assertThat(product).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseProductJson_EmptyAndBlankGuards() {
        assertThat(OpenFoodFactsApiClient.parseProductJson("", "{}")).isNull()
        assertThat(OpenFoodFactsApiClient.parseProductJson("123", "")).isNull()
        assertThat(OpenFoodFactsApiClient.parseProductJson("123", "   ")).isNull()
        assertThat(OpenFoodFactsApiClient.parseProductJson("123", "{ malformed json }")).isNull()
        assertThat(OpenFoodFactsApiClient.parseProductJson("123", """{"status": 1}""")).isNull()

        // Test default lambda baseUrlProvider execution (L16)
        val defaultUrl = OpenFoodFactsApiClient.baseUrlProvider("123456")
        assertThat(defaultUrl).isEqualTo("https://world.openfoodfacts.org/api/v2/product/123456.json")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseProductJson_FallbackToGenericProductNameAndFrontImageUrl() {
        val json = """
            {
              "status": 1,
              "product": {
                "product_name": "Lait demi-écrémé",
                "image_front_url": "https://images.openfoodfacts.org/lait.jpg",
                "ingredients_text": "Lait de vache"
              }
            }
        """.trimIndent()

        val product = OpenFoodFactsApiClient.parseProductJson("3228857000166", json)

        assertThat(product).isNotNull()
        assertThat(product?.productName).isEqualTo("Lait demi-écrémé")
        assertThat(product?.imageUrl).isEqualTo("https://images.openfoodfacts.org/lait.jpg")
        assertThat(product?.ingredientsText).isEqualTo("Lait de vache")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFetchProductByBarcode_InvalidBarcodeOrOffline_ReturnsNull() {
        assertThat(OpenFoodFactsApiClient.fetchProductByBarcode("")).isNull()
        assertThat(OpenFoodFactsApiClient.fetchProductByBarcode("   ")).isNull()

        // Test default baseUrlProvider lambda execution with short timeout
        val prodDefault = OpenFoodFactsApiClient.fetchProductByBarcode("0000000000000", timeoutMs = 1)
        assertThat(prodDefault).isNull()

        // Point to non-connectable local port
        OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:1/api/v2/product/$it.json" }
        val product = OpenFoodFactsApiClient.fetchProductByBarcode("0000000000000", timeoutMs = 100)
        assertThat(product).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFetchProductByBarcode_MalformedUrlException_NullUrlConnectionDisconnectCoverage() {
        OpenFoodFactsApiClient.baseUrlProvider = { "invalid_protocol_url_string" }
        val product = OpenFoodFactsApiClient.fetchProductByBarcode("123456")
        assertThat(product).isNull()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testFetchProductByBarcode_LocalServerSocket_Http200And404() {
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort

        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val reader = socket.getInputStream().bufferedReader()
                    val requestLine = reader.readLine() ?: ""

                    val responseBody = if (requestLine.contains("404")) {
                        "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    } else {
                        val json = """{"status": 1, "product": {"product_name": "Biscuits"}}"""
                        "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                    }

                    socket.getOutputStream().write(responseBody.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:$port/api/v2/product/$it.json" }

            val prod200 = OpenFoodFactsApiClient.fetchProductByBarcode("123456", timeoutMs = 1000)
            assertThat(prod200?.productName).isEqualTo("Biscuits")

            val prod404 = OpenFoodFactsApiClient.fetchProductByBarcode("404", timeoutMs = 1000)
            assertThat(prod404).isNull()
        } finally {
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseProductJson_DetectsOrganicFromLabelsTagsAndLabels() {
        val organicLasagnaJson = """
            {
              "status": 1,
              "product": {
                "product_name": "Lasaña integral",
                "brands": "A. Barbagallo Di Mauro srl",
                "labels": "EU/non-EU Agriculture, IT-BIO-009",
                "labels_tags": ["en:organic", "en:eu-organic", "en:it-bio-009"]
              }
            }
        """.trimIndent()
        val parsedBio = OpenFoodFactsApiClient.parseProductJson("8015602000466", organicLasagnaJson)
        assertThat(parsedBio).isNotNull()
        assertThat(parsedBio!!.isOrganic).isTrue()

        val abFrenchJson = """
            {
              "status": 1,
              "product": {
                "product_name_fr": "Muesli",
                "labels_tags": ["fr:ab-agriculture-biologique"]
              }
            }
        """.trimIndent()
        val parsedAb = OpenFoodFactsApiClient.parseProductJson("3229820129488", abFrenchJson)
        assertThat(parsedAb!!.isOrganic).isTrue()

        val nonOrganicJson = """
            {
              "status": 1,
              "product": {
                "product_name_fr": "Nutella",
                "labels": "Vegetarian, No gluten",
                "labels_tags": ["en:vegetarian", "en:no-gluten", "fr:triman"]
              }
            }
        """.trimIndent()
        val parsedNonBio = OpenFoodFactsApiClient.parseProductJson("3017620422003", nonOrganicJson)
        assertThat(parsedNonBio!!.isOrganic).isFalse()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseSearchResultsJson_FiltersWithoutImageDeduplicatesAndDetectsOrganic() {
        val searchJson = """
            {
              "count": 4,
              "products": [
                {
                  "code": "8015602000466",
                  "product_name": "Lasaña integral",
                  "brands": "A. Barbagallo Di Mauro srl",
                  "quantity": "250 g",
                  "image_front_url": "https://images.openfoodfacts.org/lasagna.jpg",
                  "labels_tags": ["en:organic", "en:eu-organic"]
                },
                {
                  "code": "8015602000466",
                  "product_name": "Doublon même code-barres",
                  "image_front_url": "https://images.openfoodfacts.org/lasagna.jpg"
                },
                {
                  "code": "9999999999999",
                  "product_name": "Produit sans photo",
                  "brands": "SansImage"
                },
                {
                  "code": "5410013100003",
                  "product_name_fr": "Spa reine",
                  "brands": "spa",
                  "quantity": "1,5 l",
                  "image_url": "https://images.openfoodfacts.org/spa.jpg",
                  "labels_tags": []
                }
              ]
            }
        """.trimIndent()

        val products = OpenFoodFactsApiClient.parseSearchResultsJson(searchJson)
        assertThat(products).hasSize(2)

        assertThat(products[0].barcode).isEqualTo("8015602000466")
        assertThat(products[0].imageUrl).isEqualTo("https://images.openfoodfacts.org/lasagna.jpg")
        assertThat(products[0].isOrganic).isTrue()

        assertThat(products[1].barcode).isEqualTo("5410013100003")
        assertThat(products[1].productName).isEqualTo("Spa reine")
        assertThat(products[1].isOrganic).isFalse()

        assertThat(OpenFoodFactsApiClient.parseSearchResultsJson("")).isEmpty()
        assertThat(OpenFoodFactsApiClient.parseSearchResultsJson("{bad json")).isEmpty()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseSearchResultsJson_SupportsSearchALiciousHitsBrandsArrayLabelsArrayAndSelectedImages() {
        val searchALiciousJson = """
            {
              "count": 2,
              "hits": [
                {
                  "code": "3250392599140",
                  "product_name_fr": "LASAGNES AUX LÉGUMES BIO 500g",
                  "brands": ["xx:Monique ranou"],
                  "quantity": "500 g",
                  "image_front_url": "https://images.openfoodfacts.org/images/products/325/039/259/9140/front_fr.32.400.jpg",
                  "labels": ["en:organic", "fr:ab-agriculture-biologique"]
                },
                {
                  "code": "8076809543002",
                  "product_name_fr": "Emiliane chef barilla lasagne",
                  "brands": ["xx:barilla"],
                  "quantity": "500g",
                  "images": {
                    "selected": {
                      "front": {
                        "fr": { "rev": 20, "imgid": 5 }
                      }
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val products = OpenFoodFactsApiClient.parseSearchResultsJson(searchALiciousJson)
        assertThat(products).hasSize(2)

        assertThat(products[0].barcode).isEqualTo("3250392599140")
        assertThat(products[0].brand).isEqualTo("Monique ranou")
        assertThat(products[0].isOrganic).isTrue()

        assertThat(products[1].barcode).isEqualTo("8076809543002")
        assertThat(products[1].brand).isEqualTo("barilla")
        assertThat(products[1].imageUrl)
            .isEqualTo("https://images.openfoodfacts.org/images/products/807/680/954/3002/front_fr.20.400.jpg")
        assertThat(products[1].isOrganic).isFalse()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsByName_HandlesHttp200RateLimit429And503AndBlankQuery() {
        val blankRes = OpenFoodFactsApiClient.searchProductsByName("   ")
        assertThat(blankRes).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
        assertThat((blankRes as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).isEmpty()

        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val responseBody = when {
                        requestLine.contains("rate429") ->
                            "HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        requestLine.contains("busy503") ->
                            "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        else -> {
                            val json = """{"products":[{"code":"5410013100003","product_name_fr":"Spa reine","brands":"spa","quantity":"1,5 l","image_front_url":"https://img/spa.jpg"}]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                        }
                    }
                    socket.getOutputStream().write(responseBody.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.searchUrlProvider = { q, _ ->
                "http://127.0.0.1:$port/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}"
            }

            val ok = OpenFoodFactsApiClient.searchProductsByName("spa", timeoutMs = 1500, countryCode = "")
            assertThat(ok).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
            assertThat((ok as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).hasSize(1)

            val rl429 = OpenFoodFactsApiClient.searchProductsByName("rate429", timeoutMs = 1500, countryCode = "")
            assertThat(rl429).isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)

            val rl503 = OpenFoodFactsApiClient.searchProductsByName("busy503", timeoutMs = 1500, countryCode = "")
            assertThat(rl503).isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
        } finally {
            OpenFoodFactsApiClient.resetSearchUrlProvider()
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testResolveCountryTag_MapsDeviceCountryToOpenFoodFactsTag() {
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("BE")).isEqualTo("en:belgium")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("be")).isEqualTo("en:belgium")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("FR")).isEqualTo("en:france")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("CH")).isEqualTo("en:switzerland")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("LU")).isEqualTo("en:luxembourg")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("CA")).isEqualTo("en:canada")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("US")).isEqualTo("en:united-states")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("")).isNull()
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("   ")).isNull()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testBuildSearchLangs_PlacesDeviceLangFirstAndCoversMultilingualProducts() {
        val frLangs = OpenFoodFactsApiClient.buildSearchLangs("fr")
        assertThat(frLangs).startsWith("fr,")
        assertThat(frLangs).contains("nl")
        assertThat(frLangs).contains("es")
        assertThat(frLangs).contains("it")
        assertThat(frLangs).contains("en")

        val nlLangs = OpenFoodFactsApiClient.buildSearchLangs("NL")
        assertThat(nlLangs).startsWith("nl,")
        assertThat(nlLangs).contains("fr")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testBuildRelaxedQueries_StripsPackagingStopwordsAndHandlesBrandFallback() {
        // Cas réel Bruno : "Feuilles De Lasagnes Bio Idea" sans champ marque séparé
        val relaxedLong = OpenFoodFactsApiClient.buildRelaxedQueries("Feuilles De Lasagnes Bio Idea")
        assertThat(relaxedLong).isNotEmpty()
        assertThat(relaxedLong.first()).isEqualTo("Lasagnes Bio Idea")
        assertThat(relaxedLong).contains("Lasagnes Bio")

        // Cas "Feuilles de lasagnes bio" -> retire "Feuilles" et "de"
        val relaxedPackaging = OpenFoodFactsApiClient.buildRelaxedQueries("Feuilles de lasagnes bio")
        assertThat(relaxedPackaging).contains("lasagnes bio")

        // Cas Option A avec champ marque séparé : nettoie d'abord produit+marque, puis produit seul, puis marque seule
        val relaxedWithBrand = OpenFoodFactsApiClient.buildRelaxedQueries("Feuilles de lasagnes bio", "Bio Idea")
        assertThat(relaxedWithBrand).contains("lasagnes bio Bio Idea")
        assertThat(relaxedWithBrand).contains("lasagnes bio")
        assertThat(relaxedWithBrand).contains("Bio Idea")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsWithBrand_RelaxesAutomaticallyWhenExactQueryReturnsEmpty() {
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val encodedQuery = requestLine.substringAfter("q=", "").substringBefore(" ")
                    val decodedQuery = java.net.URLDecoder.decode(encodedQuery, "UTF-8").lowercase()

                    val json = if (decodedQuery == "lasagnes bio") {
                        """{"hits":[{"code":"5400112291115","product_name_fr":"Lasagne bolognaise bio","brands":["xx:Delhaize"],"image_front_url":"https://img/delhaize.jpg","labels":["en:organic"]}]}"""
                    } else {
                        """{"hits":[]}"""
                    }
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.searchUrlProvider = { q, _ ->
                "http://127.0.0.1:$port/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}"
            }

            val result = OpenFoodFactsApiClient.searchProductsWithBrand(
                productQuery = "Feuilles de lasagnes bio",
                brandQuery = "Bio Idea",
                pageSize = 10,
                timeoutMs = 1500,
                countryCode = ""
            )
            assertThat(result).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
            val success = result as OpenFoodFactsApiClient.PackagingSearchResult.Success
            assertThat(success.products).hasSize(1)
            assertThat(success.products.first().barcode).isEqualTo("5400112291115")
            assertThat(success.relaxedQuery).isEqualTo("lasagnes bio")
        } finally {
            OpenFoodFactsApiClient.resetSearchUrlProvider()
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsByName_PrioritizesUserCountryThenAppendsGlobalDeduplicated() {
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort
        val receivedQueries = mutableListOf<String>()

        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val encodedQuery = requestLine.substringAfter("q=", "").substringBefore(" ")
                    val decodedQuery = java.net.URLDecoder.decode(encodedQuery, "UTF-8")
                    receivedQueries.add(decodedQuery)

                    val json = when {
                        decodedQuery.contains("""countries:"en:belgium"""") ->
                            """{"hits":[{"code":"5400112233445","product_name_fr":"Lasagne bio Delhaize","brands":["xx:Delhaize"],"image_front_url":"https://img/delhaize.jpg","labels":["en:organic"]}]}"""
                        decodedQuery.contains("""countries:"en:france"""") ->
                            """{"hits":[{"code":"3250392599140","product_name_fr":"Lasagnes bio Monique Ranou","brands":["xx:Monique ranou"],"image_front_url":"https://img/ranou.jpg","labels":["en:organic"]}]}"""
                        else ->
                            """{"hits":[{"code":"5400112233445","product_name_fr":"Lasagne bio Delhaize","brands":["xx:Delhaize"],"image_front_url":"https://img/delhaize.jpg"},{"code":"8015602000466","product_name_fr":"Lasagna Barbagallo","brands":["xx:Barbagallo"],"image_front_url":"https://img/barbagallo.jpg"}]}"""
                    }
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.searchUrlProvider = { q, _ ->
                "http://127.0.0.1:$port/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}"
            }

            // Utilisateur en Belgique -> produit belge en premier, puis complément global dédoublonné
            val beRes = OpenFoodFactsApiClient.searchProductsByName("lasagne bio", pageSize = 10, timeoutMs = 1500, countryCode = "BE")
            val beProducts = (beRes as OpenFoodFactsApiClient.PackagingSearchResult.Success).products
            assertThat(beProducts.map { it.barcode }).containsExactly("5400112233445", "8015602000466").inOrder()
            assertThat(receivedQueries.first()).contains("""countries:"en:belgium"""")

            // Utilisateur en France -> produit français en premier, puis complément global
            receivedQueries.clear()
            val frRes = OpenFoodFactsApiClient.searchProductsByName("lasagne bio", pageSize = 10, timeoutMs = 1500, countryCode = "FR")
            val frProducts = (frRes as OpenFoodFactsApiClient.PackagingSearchResult.Success).products
            assertThat(frProducts.first().barcode).isEqualTo("3250392599140")
            assertThat(receivedQueries.first()).contains("""countries:"en:france"""")
        } finally {
            OpenFoodFactsApiClient.resetSearchUrlProvider()
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    /**
     * Vérifie la construction d'URL [OpenFoodFactsApiClient.defaultSearchUrl], [OpenFoodFactsApiClient.buildSearchLangs],
     * la résolution dynamique anglaise dans [OpenFoodFactsApiClient.resolveCountryTag] ainsi que
     * toutes les branches de [OpenFoodFactsApiClient.detectOrganic] et [OpenFoodFactsApiClient.isOrganicTag].
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testDefaultSearchUrlBuildLangsResolveCountryTagAndOrganicDetectionBranches() {
        // 1. defaultSearchUrl & searchUrlProvider (lignes 44-50 et 104)
        OpenFoodFactsApiClient.resetSearchUrlProvider()
        val urlViaProvider = OpenFoodFactsApiClient.searchUrlProvider("  lasagnes bio  ", 12)
        val urlClampedLow = OpenFoodFactsApiClient.defaultSearchUrl("tomate", 0)
        val urlClampedHigh = OpenFoodFactsApiClient.defaultSearchUrl("tomate", 99)

        assertThat(urlViaProvider).startsWith("https://search.openfoodfacts.org/search?q=lasagnes+bio")
        assertThat(urlViaProvider).contains("&langs=")
        assertThat(urlViaProvider).contains("&page_size=12&fields=")
        assertThat(urlClampedLow).contains("&page_size=1&fields=")
        assertThat(urlClampedHigh).contains("&page_size=24&fields=")

        // 2. buildSearchLangs (ligne 60)
        assertThat(OpenFoodFactsApiClient.buildSearchLangs(null)).startsWith("fr,")
        assertThat(OpenFoodFactsApiClient.buildSearchLangs("   ")).startsWith("fr,")
        assertThat(OpenFoodFactsApiClient.buildSearchLangs("fra")).startsWith("fr,")
        assertThat(OpenFoodFactsApiClient.buildSearchLangs("  NL  ")).startsWith("nl,fr,")
        assertThat(OpenFoodFactsApiClient.buildSearchLangs("pl")).startsWith("pl,fr,nl,en,de,es,it")

        // 3. resolveCountryTag : invalides, overrides et résolution anglaise Locale.ENGLISH (lignes 72-84)
        assertThat(OpenFoodFactsApiClient.resolveCountryTag(null)).isNull()
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("B")).isNull()
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("1A")).isNull()
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("A[")).isNull()
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("BE")).isEqualTo("en:belgium")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("JP")).isEqualTo("en:japan")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("ZA")).isEqualTo("en:south-africa")
        assertThat(OpenFoodFactsApiClient.resolveCountryTag("XX")).isNull()

        // 4. detectOrganic : tableau JSON sans label bio + chaque branche texte rawLabels (lignes 184-191)
        assertThat(OpenFoodFactsApiClient.detectOrganic(org.json.JSONObject("""{"labels":["en:vegan"]}"""))).isFalse()
        assertThat(OpenFoodFactsApiClient.detectOrganic(org.json.JSONObject("""{"labels":"Agriculture Biologique"}"""))).isTrue()
        assertThat(OpenFoodFactsApiClient.detectOrganic(org.json.JSONObject("""{"labels":"Certified EU-Organic"}"""))).isTrue()
        assertThat(OpenFoodFactsApiClient.detectOrganic(org.json.JSONObject("""{"labels":"Certifié BE-BIO-01"}"""))).isTrue()
        assertThat(OpenFoodFactsApiClient.detectOrganic(org.json.JSONObject("""{"labels":"Sans gluten"}"""))).isFalse()

        // 5. isOrganicTag : toutes les branches true et false (lignes 196-201)
        assertThat(OpenFoodFactsApiClient.isOrganicTag("en:organic")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("en:eu-organic")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("fr:bio")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("fr:ab-agriculture-biologique")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("de:organic-quality")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("be:be-bio-01")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("fr:certifie-biologique")).isTrue()
        assertThat(OpenFoodFactsApiClient.isOrganicTag("en:vegan")).isFalse()
    }

    /**
     * Teste unitairement [OpenFoodFactsApiClient.defaultBaseUrl], [OpenFoodFactsApiClient.extractBrands],
     * [OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath] et [OpenFoodFactsApiClient.extractSearchImageUrl].
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testInternalHelpers_DefaultBaseUrlExtractBrandsBarcodePathAndExtractSearchImageUrl() {
        // 1. defaultBaseUrl
        assertThat(OpenFoodFactsApiClient.defaultBaseUrl("3017620422003"))
            .isEqualTo("https://world.openfoodfacts.org/api/v2/product/3017620422003.json")

        // 2. extractBrands (tableau avec préfixes langue, tableau vide/blanc, chaîne texte, absent)
        assertThat(
            OpenFoodFactsApiClient.extractBrands(
                org.json.JSONObject("""{"brands":["fr:Barilla","  ","en: ","De Cecco"]}""")
            )
        ).isEqualTo("Barilla, De Cecco")
        assertThat(
            OpenFoodFactsApiClient.extractBrands(org.json.JSONObject("""{"brands":[" ","fr:"]}"""))
        ).isNull()
        assertThat(
            OpenFoodFactsApiClient.extractBrands(org.json.JSONObject("""{"brands":"  Mutti  "}"""))
        ).isEqualTo("Mutti")
        assertThat(
            OpenFoodFactsApiClient.extractBrands(org.json.JSONObject("""{"brands":"   "}"""))
        ).isNull()
        assertThat(OpenFoodFactsApiClient.extractBrands(org.json.JSONObject("{}"))).isNull()

        // 3. buildOpenFoodFactsBarcodePath (blanc, non numérique, <= 8 chiffres, 9..12 chiffres, EAN-13)
        assertThat(OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath("   ")).isNull()
        assertThat(OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath("1234A")).isNull()
        assertThat(OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath("  5410  ")).isEqualTo("5410")
        assertThat(OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath("12345678")).isEqualTo("12345678")
        assertThat(OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath("123456789")).isEqualTo("000/012/345/6789")
        assertThat(OpenFoodFactsApiClient.buildOpenFoodFactsBarcodePath("8015602000466")).isEqualTo("801/560/200/0466")

        // 4. extractSearchImageUrl : champs directs (priorité front > url > small)
        assertThat(
            OpenFoodFactsApiClient.extractSearchImageUrl(
                "8015602000466",
                org.json.JSONObject("""{"image_front_url":"https://img/front.jpg","image_url":"https://img/main.jpg"}""")
            )
        ).isEqualTo("https://img/front.jpg")
        assertThat(
            OpenFoodFactsApiClient.extractSearchImageUrl(
                "8015602000466",
                org.json.JSONObject("""{"image_front_url":" ","image_url":"https://img/main.jpg"}""")
            )
        ).isEqualTo("https://img/main.jpg")
        assertThat(
            OpenFoodFactsApiClient.extractSearchImageUrl(
                "8015602000466",
                org.json.JSONObject("""{"image_front_small_url":"https://img/small.jpg"}""")
            )
        ).isEqualTo("https://img/small.jpg")

        // 5. extractSearchImageUrl : reconstruction via images.selected.front (fr, en, autre langue, cas invalides)
        val frontFr = org.json.JSONObject("""{"images":{"selected":{"front":{"fr":{"rev":4},"en":{"rev":2}}}}}""")
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", frontFr))
            .isEqualTo("https://images.openfoodfacts.org/images/products/801/560/200/0466/front_fr.4.400.jpg")

        val frontEn = org.json.JSONObject("""{"images":{"selected":{"front":{"en":{"rev":2},"it":{"rev":5}}}}}""")
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("12345678", frontEn))
            .isEqualTo("https://images.openfoodfacts.org/images/products/12345678/front_en.2.400.jpg")

        val frontIt = org.json.JSONObject("""{"images":{"selected":{"front":{"it":{"rev":7}}}}}""")
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", frontIt))
            .isEqualTo("https://images.openfoodfacts.org/images/products/801/560/200/0466/front_it.7.400.jpg")

        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", org.json.JSONObject("{}"))).isNull()
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", org.json.JSONObject("""{"images":{}}"""))).isNull()
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", org.json.JSONObject("""{"images":{"selected":{}}}"""))).isNull()
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", org.json.JSONObject("""{"images":{"selected":{"front":{}}}}"""))).isNull()
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", org.json.JSONObject("""{"images":{"selected":{"front":{"fr":{"rev":0}}}}}"""))).isNull()
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("8015602000466", org.json.JSONObject("""{"images":{"selected":{"front":{"fr":"not_obj"}}}}"""))).isNull()
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("invalid_code", frontFr)).isNull()
    }

    /**
     * Teste unitairement [OpenFoodFactsApiClient.executeSearchQuery] sur tous les codes HTTP
     * (`200`, `429`, `503`, `500`) et sur une exception réseau / URL malformée.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testExecuteSearchQuery_HandlesHttp200_429_503_500AndExceptions() {
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort

        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val resp = when {
                        requestLine.contains("mode=200") -> {
                            val body = """{"hits":[{"code":"5400112233445","product_name_fr":"Pâtes bio","brands":["fr:Bio"],"image_front_url":"https://img/pates.jpg"}]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        requestLine.contains("mode=429") ->
                            "HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        requestLine.contains("mode=503") ->
                            "HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        else ->
                            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    }
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.searchUrlProvider = { q, _ -> "http://127.0.0.1:$port/search?mode=$q" }

            val okRes = OpenFoodFactsApiClient.executeSearchQuery("200", 10, 1500)
            assertThat(okRes).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
            assertThat((okRes as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).hasSize(1)

            assertThat(OpenFoodFactsApiClient.executeSearchQuery("429", 10, 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
            assertThat(OpenFoodFactsApiClient.executeSearchQuery("503", 10, 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
            assertThat(OpenFoodFactsApiClient.executeSearchQuery("500", 10, 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)

            // Exception avant ouverture de connexion (urlConnection == null dans finally)
            OpenFoodFactsApiClient.searchUrlProvider = { _, _ -> "not-a-valid-url" }
            assertThat(OpenFoodFactsApiClient.executeSearchQuery("bad", 10, 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
        } finally {
            OpenFoodFactsApiClient.resetSearchUrlProvider()
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    /**
     * Couvre toutes les branches de [OpenFoodFactsApiClient.parseSearchResultsJson]
     * et [OpenFoodFactsApiClient.buildRelaxedQueries] :
     * tableau `products` v2, éléments non-objets, codes vides/doublons, marque seule, champs optionnels,
     * stopwords seuls, apostrophes, doublons de candidats et requêtes vides.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseSearchResultsJsonAndBuildRelaxedQueries_AllEdgeBranches() {
        // 1. parseSearchResultsJson : JSON vide / sans hits ni products / invalide
        assertThat(OpenFoodFactsApiClient.parseSearchResultsJson("   ")).isEmpty()
        assertThat(OpenFoodFactsApiClient.parseSearchResultsJson("{}")).isEmpty()
        assertThat(OpenFoodFactsApiClient.parseSearchResultsJson("not-json")).isEmpty()

        // 2. parseSearchResultsJson via API v2 "products" avec tous les cas de filtrage et champs
        val v2Json = """
            {
              "products": [
                "not_an_object",
                {"code": "   ", "product_name": "Sans code", "image_url": "https://img/1.jpg"},
                {"code": "111", "product_name": "Sans photo"},
                {"code": "222", "image_url": "https://img/2.jpg"},
                {
                  "code": "333",
                  "product_name_fr": "",
                  "product_name": "Pasta Integrale",
                  "brands": "Barilla",
                  "quantity": "500 g",
                  "nutriscore_grade": "a",
                  "image_url": "https://img/3.jpg",
                  "ingredients_text_fr": "Semoule de blé complet"
                },
                {
                  "code": "333",
                  "product_name": "Doublon ignoré",
                  "image_url": "https://img/dup.jpg"
                },
                {
                  "code": "444",
                  "brands": "Mutti",
                  "image_url": "https://img/4.jpg",
                  "ingredients_text_fr": "   ",
                  "ingredients_text": "Tomatoes 99%"
                }
              ]
            }
        """.trimIndent()
        val parsed = OpenFoodFactsApiClient.parseSearchResultsJson(v2Json)
        assertThat(parsed).hasSize(2)
        assertThat(parsed[0].barcode).isEqualTo("333")
        assertThat(parsed[0].productName).isEqualTo("Pasta Integrale")
        assertThat(parsed[0].quantityStr).isEqualTo("500 g")
        assertThat(parsed[0].nutriScore).isEqualTo("A")
        assertThat(parsed[0].ingredientsText).isEqualTo("Semoule de blé complet")
        assertThat(parsed[1].barcode).isEqualTo("444")
        assertThat(parsed[1].productName).isNull()
        assertThat(parsed[1].brand).isEqualTo("Mutti")
        assertThat(parsed[1].ingredientsText).isEqualTo("Tomatoes 99%")

        // 3. buildRelaxedQueries : stopwords seuls, apostrophes, marque seule, vide, doublons & >= 3 mots
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("   ", "   ")).isEmpty()
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("de la boîte", "")).isEmpty()
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("   ", "Mutti")).isEmpty()
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("'lasagnes'", "Bio"))
            .containsExactly("lasagnes Bio", "lasagnes", "Bio").inOrder()
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("tomates bio bio"))
            .containsExactly("tomates bio", "bio bio").inOrder()
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("lasagnes bio"))
            .isEmpty()
        assertThat(OpenFoodFactsApiClient.buildRelaxedQueries("lasagnes bio", "lasagnes bio"))
            .containsExactly("lasagnes bio")
    }

    /**
     * Couvre toutes les branches restantes de [OpenFoodFactsApiClient.searchProductsWithBrand]
     * et [OpenFoodFactsApiClient.searchProductsByName] : requêtes vides, erreurs locales/globales,
     * seuil local suffisant, repli local quand global échoue, troncature à `pageSize`,
     * `RateLimited` en fallback et épuisement complet des candidats.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsWithBrandAndByName_AllBranches() {
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort

        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val encodedQuery = requestLine.substringAfter("q=", "").substringBefore(" ")
                    val decoded = java.net.URLDecoder.decode(encodedQuery, "UTF-8")

                    val resp = when {
                        decoded.contains("local_rate") && decoded.contains("countries:") ->
                            "HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        decoded.contains("local_enough") && decoded.contains("countries:") -> {
                            val body = """{"hits":[
                                {"code":"101","product_name":"P1","image_url":"https://img/1.jpg"},
                                {"code":"102","product_name":"P2","image_url":"https://img/2.jpg"}
                            ]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        decoded.contains("global_fails_with_local") && decoded.contains("countries:") -> {
                            val body = """{"hits":[{"code":"201","product_name":"LocalOne","image_url":"https://img/1.jpg"}]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        decoded.contains("global_fails_with_local") ->
                            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        decoded.contains("global_fails_no_local") && decoded.contains("countries:") -> {
                            val body = """{"hits":[]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        decoded.contains("global_fails_no_local") ->
                            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        decoded.contains("merge_cap") && decoded.contains("countries:") -> {
                            val body = """{"hits":[{"code":"301","product_name":"L1","image_url":"https://img/1.jpg"}]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        decoded.contains("merge_cap") -> {
                            val body = """{"hits":[
                                {"code":"302","product_name":"G1","image_url":"https://img/2.jpg"},
                                {"code":"303","product_name":"G2","image_url":"https://img/3.jpg"}
                            ]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        decoded == "fallback_rate" ->
                            "HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        decoded == "fallback_error" ->
                            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        decoded.contains("primary_error") ->
                            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        decoded.contains("primary_hit") -> {
                            val body = """{"hits":[{"code":"401","product_name":"Direct","image_url":"https://img/1.jpg"}]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                        else -> {
                            val body = """{"hits":[]}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                        }
                    }
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.searchUrlProvider = { q, _ ->
                "http://127.0.0.1:$port/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}"
            }

            // 1. Requêtes vides -> Success(emptyList()) immédiat
            val emptyBrand = OpenFoodFactsApiClient.searchProductsWithBrand("  ", "  ", countryCode = "")
            assertThat((emptyBrand as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).isEmpty()
            val emptyName = OpenFoodFactsApiClient.searchProductsByName("   ", countryCode = "BE")
            assertThat((emptyName as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).isEmpty()

            // 2. searchProductsByName : erreur locale (RateLimited)
            assertThat(OpenFoodFactsApiClient.searchProductsByName("local_rate", pageSize = 4, timeoutMs = 1500, countryCode = "BE"))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)

            // 3. searchProductsByName : seuil local atteint (2 >= min(2, 6)) -> pas d'appel global
            val localEnough = OpenFoodFactsApiClient.searchProductsByName("local_enough", pageSize = 2, timeoutMs = 1500, countryCode = "BE")
            assertThat((localEnough as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).hasSize(2)

            // 4. searchProductsByName : global échoue mais local non vide -> retourne local
            val localFallback = OpenFoodFactsApiClient.searchProductsByName("global_fails_with_local", pageSize = 4, timeoutMs = 1500, countryCode = "BE")
            assertThat((localFallback as OpenFoodFactsApiClient.PackagingSearchResult.Success).products.map { it.barcode })
                .containsExactly("201")

            // 5. searchProductsByName : global échoue et local vide -> retourne NetworkError
            assertThat(OpenFoodFactsApiClient.searchProductsByName("global_fails_no_local", pageSize = 4, timeoutMs = 1500, countryCode = "BE"))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)

            // 6. searchProductsByName : fusion local + global coupée à pageSize (break ligne 521)
            val mergeCap = OpenFoodFactsApiClient.searchProductsByName("merge_cap", pageSize = 2, timeoutMs = 1500, countryCode = "BE")
            assertThat((mergeCap as OpenFoodFactsApiClient.PackagingSearchResult.Success).products.map { it.barcode })
                .containsExactly("301", "302").inOrder()

            // 7. searchProductsWithBrand : succès direct, erreur primaire, RateLimited sur fallback, épuisement total
            val directHit = OpenFoodFactsApiClient.searchProductsWithBrand("primary_hit", timeoutMs = 1500, countryCode = "")
            assertThat((directHit as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).hasSize(1)
            assertThat(directHit.relaxedQuery).isNull()

            assertThat(OpenFoodFactsApiClient.searchProductsWithBrand("primary_error", timeoutMs = 1500, countryCode = ""))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)

            assertThat(
                OpenFoodFactsApiClient.searchProductsWithBrand(
                    productQuery = "boîte de fallback_rate",
                    brandQuery = "Marque",
                    timeoutMs = 1500,
                    countryCode = ""
                )
            ).isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)

            val fallbackError = OpenFoodFactsApiClient.searchProductsWithBrand(
                productQuery = "boîte de fallback_error",
                brandQuery = "Marque",
                timeoutMs = 1500,
                countryCode = ""
            )
            assertThat((fallbackError as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).isEmpty()

            val allEmpty = OpenFoodFactsApiClient.searchProductsWithBrand(
                productQuery = "boîte de rien",
                brandQuery = "Inconnue",
                timeoutMs = 1500,
                countryCode = ""
            )
            assertThat((allEmpty as OpenFoodFactsApiClient.PackagingSearchResult.Success).products).isEmpty()

            // 8. executeSearchQuery : URL malformée -> exception avant openConnection (urlConnection == null dans finally)
            OpenFoodFactsApiClient.searchUrlProvider = { _, _ -> "not_a_valid_url" }
            assertThat(OpenFoodFactsApiClient.executeSearchQuery("tomate", pageSize = 5, timeoutMs = 1000))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)

            // 9. executeSearchQuery : port local fermé -> ConnectException après openConnection (urlConnection != null dans catch -> finally)
            val closedPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            OpenFoodFactsApiClient.searchUrlProvider = { _, _ -> "http://127.0.0.1:$closedPort/search" }
            assertThat(OpenFoodFactsApiClient.executeSearchQuery("tomate", pageSize = 5, timeoutMs = 500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
        } finally {
            OpenFoodFactsApiClient.resetSearchUrlProvider()
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testNormalizeBarcodeAndDefaultSisterDatabaseUrls() {
        assertThat(OpenFoodFactsApiClient.normalizeBarcode("3 596200 056116")).isEqualTo("3596200056116")
        assertThat(OpenFoodFactsApiClient.normalizeBarcode("  359-6200-056116  ")).isEqualTo("3596200056116")
        assertThat(OpenFoodFactsApiClient.normalizeBarcode("   ")).isEmpty()

        val fallbackBarcodeUrls = OpenFoodFactsApiClient.defaultFallbackBaseUrls("3596200056116")
        assertThat(fallbackBarcodeUrls).containsExactly(
            "https://world.openbeautyfacts.org/api/v2/product/3596200056116.json",
            "https://world.openproductsfacts.org/api/v2/product/3596200056116.json",
            "https://world.openpetfoodfacts.org/api/v2/product/3596200056116.json"
        ).inOrder()

        val fallbackSearchUrls = OpenFoodFactsApiClient.defaultFallbackSearchUrls("Weleda", 10)
        assertThat(fallbackSearchUrls).hasSize(2)
        assertThat(fallbackSearchUrls[0]).startsWith("https://world.openbeautyfacts.org/cgi/search.pl?search_terms=Weleda")
        assertThat(fallbackSearchUrls[1]).startsWith("https://world.openproductsfacts.org/cgi/search.pl?search_terms=Weleda")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testFetchProductByBarcode_CascadesToSisterDatabasesOn404OrStatusZeroAndStopsOnNetworkError() {
        val requestedPaths = java.util.Collections.synchronizedList(mutableListOf<String>())
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort

        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val path = requestLine.split(" ").getOrNull(1).orEmpty()
                    requestedPaths.add(path)

                    val resp = when {
                        path == "/beauty/3596200056116.json" -> {
                            val json = """{"status":1,"product":{"product_name":"Weleda Skin Food Super Serum","brands":"Weleda","quantity":"30ml","image_front_url":"https://images.openbeautyfacts.org/weleda.jpg"}}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                        }
                        path == "/food/9999999999999.json" -> {
                            val json = """{"status":0,"status_verbose":"product not found"}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                        }
                        path == "/products/9999999999999.json" -> {
                            val json = """{"status":1,"product":{"product_name":"Lame De Rasoir","brands":"Wilkinson"}}"""
                            "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${json.toByteArray().size}\r\nConnection: close\r\n\r\n$json"
                        }
                        path == "/food/500500.json" ->
                            "HTTP/1.1 500 Internal Server Error\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        else ->
                            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    }
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:$port/food/$it.json" }
            OpenFoodFactsApiClient.fallbackBaseUrlsProvider = {
                listOf(
                    "http://127.0.0.1:$port/beauty/$it.json",
                    "http://127.0.0.1:$port/products/$it.json"
                )
            }

            // 1. Alimentaire 404 -> trouvé sur Open Beauty Facts (avec normalisation des espaces dans le code-barres)
            val weleda = OpenFoodFactsApiClient.fetchProductByBarcode("3 596200 056116", timeoutMs = 1500)
            assertThat(weleda).isNotNull()
            assertThat(weleda?.barcode).isEqualTo("3596200056116")
            assertThat(weleda?.productName).isEqualTo("Weleda Skin Food Super Serum")
            assertThat(weleda?.brand).isEqualTo("Weleda")
            assertThat(weleda?.quantityStr).isEqualTo("30ml")
            assertThat(requestedPaths).containsExactly("/food/3596200056116.json", "/beauty/3596200056116.json").inOrder()

            // 2. Alimentaire status=0 -> Beauty 404 -> trouvé sur Open Products Facts
            requestedPaths.clear()
            val razor = OpenFoodFactsApiClient.fetchProductByBarcode("9999999999999", timeoutMs = 1500)
            assertThat(razor?.productName).isEqualTo("Lame De Rasoir")
            assertThat(requestedPaths).containsExactly(
                "/food/9999999999999.json",
                "/beauty/9999999999999.json",
                "/products/9999999999999.json"
            ).inOrder()

            // 3. Erreur réseau / HTTP 500 sur la base principale -> interrompt immédiatement la cascade
            requestedPaths.clear()
            assertThat(OpenFoodFactsApiClient.fetchProductByBarcode("500500", timeoutMs = 1500)).isNull()
            assertThat(requestedPaths).containsExactly("/food/500500.json")
        } finally {
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsWithBrand_FallsBackToSisterDatabasesWhenFoodSearchIsEmpty() {
        val serverSocket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port = serverSocket.localPort

        val thread = Thread {
            try {
                while (!serverSocket.isClosed) {
                    val socket = try { serverSocket.accept() } catch (_: Exception) { break }
                    val requestLine = socket.getInputStream().bufferedReader().readLine() ?: ""
                    val path = requestLine.split(" ").getOrNull(1).orEmpty()

                    val body = if (path.startsWith("/beauty/")) {
                        """{"products":[{"code":"3596200056116","product_name":"Weleda Skin Food","brands":"Weleda","quantity":"30ml","image_front_url":"https://images.openbeautyfacts.org/weleda.jpg"}]}"""
                    } else {
                        """{"hits":[]}"""
                    }
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            } catch (_: Exception) {}
        }
        thread.start()

        try {
            OpenFoodFactsApiClient.searchUrlProvider = { q, _ ->
                "http://127.0.0.1:$port/food/?q=${java.net.URLEncoder.encode(q, "UTF-8")}"
            }
            OpenFoodFactsApiClient.fallbackSearchUrlsProvider = { q, _ ->
                listOf("http://127.0.0.1:$port/beauty/?q=${java.net.URLEncoder.encode(q, "UTF-8")}")
            }

            val result = OpenFoodFactsApiClient.searchProductsWithBrand(
                productQuery = "Skin Food",
                brandQuery = "Weleda",
                timeoutMs = 1500,
                countryCode = ""
            )
            assertThat(result).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
            val products = (result as OpenFoodFactsApiClient.PackagingSearchResult.Success).products
            assertThat(products).hasSize(1)
            assertThat(products.first().barcode).isEqualTo("3596200056116")
            assertThat(products.first().brand).isEqualTo("Weleda")
        } finally {
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testInStoreVariableBarcode_DetectsPrefixAndExtractsWeightGrams() {
        // 1. Détection codes internes magasin GS1 (EAN-13 commençant par 2)
        assertThat(OpenFoodFactsApiClient.isInStoreVariableBarcode("2720150006308")).isTrue()
        assertThat(OpenFoodFactsApiClient.isInStoreVariableBarcode("2726240 012501")).isTrue()
        assertThat(OpenFoodFactsApiClient.isInStoreVariableBarcode("2720150")).isFalse()
        assertThat(OpenFoodFactsApiClient.isInStoreVariableBarcode("5407007650477")).isFalse()

        // 2. Clé stable sur 7 chiffres quel que soit le poids pesé
        assertThat(OpenFoodFactsApiClient.resolveBarcodeLookupKey("2720150006308")).isEqualTo("2720150")
        assertThat(OpenFoodFactsApiClient.resolveBarcodeLookupKey("2720150004809")).isEqualTo("2720150")
        assertThat(OpenFoodFactsApiClient.resolveBarcodeLookupKey("2720150")).isEqualTo("2720150")
        assertThat(OpenFoodFactsApiClient.resolveBarcodeLookupKey("5407007650477")).isEqualTo("5407007650477")

        // 3. Extraction du poids en grammes pour le préfixe vrac 27
        assertThat(OpenFoodFactsApiClient.extractInStoreWeightGrams("2720150006308")).isEqualTo(630.0)
        assertThat(OpenFoodFactsApiClient.extractInStoreWeightGrams("2720150012502")).isEqualTo(1250.0)
        assertThat(OpenFoodFactsApiClient.extractInStoreWeightGrams("2720150000000")).isNull()
        assertThat(OpenFoodFactsApiClient.extractInStoreWeightGrams("2820150006308")).isNull()
        assertThat(OpenFoodFactsApiClient.extractInStoreWeightGrams("5407007650477")).isNull()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseProductJson_PrioritizesUserActiveLanguage() {
        val multiLangJson = """
            {
              "status": 1,
              "product": {
                "product_name": "Emmental",
                "product_name_fr": "Emmental Râpé",
                "product_name_it": "Emmental Grattugiato",
                "product_name_en": "Grated Emmental",
                "ingredients_text_fr": "Lait de vache pasteurisé",
                "ingredients_text_it": "Latte vaccino pastorizzato",
                "brands": "Bonneterre",
                "quantity": "400 g"
              }
            }
        """.trimIndent()

        val frProduct = OpenFoodFactsApiClient.parseProductJson("3396410012345", multiLangJson, preferredLang = "fr")
        assertThat(frProduct?.productName).isEqualTo("Emmental Râpé")
        assertThat(frProduct?.ingredientsText).isEqualTo("Lait de vache pasteurisé")

        val itProduct = OpenFoodFactsApiClient.parseProductJson("3396410012345", multiLangJson, preferredLang = "it")
        assertThat(itProduct?.productName).isEqualTo("Emmental Grattugiato")
        assertThat(itProduct?.ingredientsText).isEqualTo("Latte vaccino pastorizzato")

        val enProduct = OpenFoodFactsApiClient.parseProductJson("3396410012345", multiLangJson, preferredLang = "en")
        assertThat(enProduct?.productName).isEqualTo("Grated Emmental")

        // Langue sans champ dédié (ex. "de") -> repli sur product_name générique
        val deProduct = OpenFoodFactsApiClient.parseProductJson("3396410012345", multiLangJson, preferredLang = "de")
        assertThat(deProduct?.productName).isEqualTo("Emmental")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseProductJson_BelgianBilingualUsesGenericNameAndLocalizedFrontImageBeforeNlFallback() {
        // Cas réel belge (ex. Boni / Colruyt) : product_name est en néerlandais, product_name_fr est vide,
        // mais generic_name_fr et selected_images.front.display.fr contiennent la version française !
        val belgianBoniJson = """
            {
              "status": 1,
              "product": {
                "product_name": "Luikse wafels",
                "product_name_fr": "",
                "generic_name_fr": "Gaufres de Liège",
                "generic_name_nl": "Luikse wafels",
                "brands": "Boni Selection",
                "quantity": "550 g",
                "image_url": "https://images.openfoodfacts.org/images/products/540/014/123/4567/front_nl.12.400.jpg",
                "selected_images": {
                  "front": {
                    "display": {
                      "fr": "https://images.openfoodfacts.org/images/products/540/014/123/4567/front_fr.15.400.jpg",
                      "nl": "https://images.openfoodfacts.org/images/products/540/014/123/4567/front_nl.12.400.jpg"
                    }
                  }
                }
              }
            }
        """.trimIndent()

        // 1. Utilisateur FR (fr_BE) -> récupère generic_name_fr ("Gaufres de Liège") et la face FR de la photo
        val frProduct = OpenFoodFactsApiClient.parseProductJson("5400141234567", belgianBoniJson, preferredLang = "fr")
        assertThat(frProduct?.productName).isEqualTo("Gaufres de Liège")
        assertThat(frProduct?.imageUrl).contains("front_fr.15.400.jpg")

        // 2. Utilisateur NL (nl_BE) -> récupère le nom néerlandais et la face NL de la photo
        val nlProduct = OpenFoodFactsApiClient.parseProductJson("5400141234567", belgianBoniJson, preferredLang = "nl")
        assertThat(nlProduct?.productName).isEqualTo("Luikse wafels")
        assertThat(nlProduct?.imageUrl).contains("front_nl.12.400.jpg")

        // 3. Priorité abbreviated_product_name_<lang> avant generic_name_<lang>
        val abbreviatedJson = """
            {
              "status": 1,
              "product": {
                "product_name": "Luikse wafels",
                "abbreviated_product_name_fr": "Gaufres Boni",
                "generic_name_fr": "Gaufres de Liège au sucre perlé"
              }
            }
        """.trimIndent()
        val abbrProduct = OpenFoodFactsApiClient.parseProductJson("5400141234567", abbreviatedJson, preferredLang = "fr")
        assertThat(abbrProduct?.productName).isEqualTo("Gaufres Boni")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testCoverageEdgeCases_ProvidersLanguageFieldsLocalizedFallbacksAndSisterDatabases() {
        // 1. Getters des providers de fallback + résolution par défaut des URLs sœurs de recherche
        OpenFoodFactsApiClient.resetBaseUrlProvider()
        OpenFoodFactsApiClient.resetSearchUrlProvider()
        assertThat(OpenFoodFactsApiClient.fallbackBaseUrlsProvider).isNull()
        assertThat(OpenFoodFactsApiClient.fallbackSearchUrlsProvider).isNull()
        val defaultSisterSearchUrls = OpenFoodFactsApiClient.resolveActiveFallbackSearchUrls("Weleda", 5)
        assertThat(defaultSisterSearchUrls).hasSize(2)
        assertThat(defaultSisterSearchUrls.first()).contains("openbeautyfacts.org")

        // 2. isInStoreVariableBarcode rejette un code de 13 caractères commençant par 2 avec une lettre
        assertThat(OpenFoodFactsApiClient.isInStoreVariableBarcode("272015000630A")).isFalse()

        // 3. resolveSearchLanguage & buildSearchNameFields (fr vs non-fr vs vide/invalide)
        assertThat(OpenFoodFactsApiClient.resolveSearchLanguage("fr")).isEqualTo("fr")
        assertThat(OpenFoodFactsApiClient.resolveSearchLanguage("IT")).isEqualTo("it")
        assertThat(OpenFoodFactsApiClient.resolveSearchLanguage("")).isEqualTo("fr")
        assertThat(OpenFoodFactsApiClient.resolveSearchLanguage("fra")).isEqualTo("fr")
        assertThat(OpenFoodFactsApiClient.buildSearchNameFields("fr"))
            .isEqualTo("product_name_fr,abbreviated_product_name_fr,generic_name_fr,product_name")
        assertThat(OpenFoodFactsApiClient.buildSearchNameFields("it"))
            .contains("product_name_it,abbreviated_product_name_it,generic_name_it,product_name_fr")

        // 4. Replis multilingues (preferredLang invalide, repli product_name_fr, selected_images partiel & extractSearchImageUrl)
        val frOnlyObj = org.json.JSONObject("""{"product_name_fr": "Beurre salé", "ingredients_text_fr": "Crème"}""")
        assertThat(OpenFoodFactsApiClient.extractLocalizedProductName(frOnlyObj, preferredLang = "it"))
            .isEqualTo("Beurre salé")
        assertThat(OpenFoodFactsApiClient.extractLocalizedProductName(frOnlyObj, preferredLang = ""))
            .isEqualTo("Beurre salé")
        assertThat(OpenFoodFactsApiClient.extractLocalizedText(frOnlyObj, "ingredients_text", preferredLang = ""))
            .isEqualTo("Crème")
        assertThat(OpenFoodFactsApiClient.extractLocalizedProductImageUrl(frOnlyObj, preferredLang = ""))
            .isNull()

        // selected_images présent mais sous-objets incomplets ou chaîne vide
        val partialSelected1 = org.json.JSONObject("""{"selected_images": {}}""")
        val partialSelected2 = org.json.JSONObject("""{"selected_images": {"front": {}}}""")
        val partialSelected3 = org.json.JSONObject("""{"selected_images": {"front": {"display": {"fr": "  "}}}}""")
        assertThat(OpenFoodFactsApiClient.extractLocalizedProductImageUrl(partialSelected1, "fr")).isNull()
        assertThat(OpenFoodFactsApiClient.extractLocalizedProductImageUrl(partialSelected2, "fr")).isNull()
        assertThat(OpenFoodFactsApiClient.extractLocalizedProductImageUrl(partialSelected3, "fr")).isNull()

        // extractSearchImageUrl : selected_images.front.display.<lang> + fallback images.selected.front avec lang invalide / absent
        val searchLocalizedImg = org.json.JSONObject(
            """{"selected_images":{"front":{"display":{"fr":"https://img.example/fr.jpg"}}}}"""
        )
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("3017620422003", searchLocalizedImg, "fr"))
            .isEqualTo("https://img.example/fr.jpg")
        val searchImagesRevFallback = org.json.JSONObject(
            """{"images":{"selected":{"front":{"fr":{"rev":7}}}}}"""
        )
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("3017620422003", searchImagesRevFallback, ""))
            .contains("front_fr.7.400.jpg")
        assertThat(OpenFoodFactsApiClient.extractSearchImageUrl("3017620422003", searchImagesRevFallback, "de"))
            .contains("front_fr.7.400.jpg")

        // 5. fetchProductByBarcode : 404 sur base principale puis erreur réseau sur 1re base sœur -> arrêt immédiat
        val serverSocket = ServerSocket(0)
        val port = serverSocket.localPort
        var requestCount = 0
        val thread = Thread {
            try {
                // Requête 1 : base principale -> HTTP 404
                serverSocket.accept().use { client ->
                    requestCount++
                    val reader = client.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val resp = "HTTP/1.1 404 Not Found\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}"
                    client.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                }
            } catch (_: Exception) {
            }
        }
        thread.start()
        try {
            OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:$port/primary" }
            // 1re base sœur sur un port fermé (erreur réseau), 2e base sœur ne doit jamais être appelée
            val closedSocket = ServerSocket(0)
            val closedPort = closedSocket.localPort
            closedSocket.close()
            OpenFoodFactsApiClient.fallbackBaseUrlsProvider = {
                listOf(
                    "http://127.0.0.1:$closedPort/sister-down",
                    "http://127.0.0.1:$port/sister-never-called"
                )
            }
            val found = OpenFoodFactsApiClient.fetchProductByBarcode("3596200056116", timeoutMs = 1000)
            assertThat(found).isNull()
            assertThat(requestCount).isEqualTo(1)
        } finally {
            try { serverSocket.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
            OpenFoodFactsApiClient.resetBaseUrlProvider()
        }

        // 6. searchSisterDatabases : 1re base sœur en erreur réseau (ignorée) + 2e base sœur saturant pageSize = 1 (break)
        val searchServer = ServerSocket(0)
        val searchPort = searchServer.localPort
        val searchThread = Thread {
            try {
                // Requête 1 : base principale -> 0 résultat
                searchServer.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val body = """{"hits":[]}"""
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body"
                    client.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                }
                // Requête 2 : 2e base sœur -> 2 produits (pageSize = 1 -> déclenche les breaks)
                searchServer.accept().use { client ->
                    val reader = client.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val body = """{"products":[
                        {"code":"3596200056116","product_name_fr":"Crème A","brands":"Weleda","image_front_url":"https://img/a.jpg"},
                        {"code":"3596200056123","product_name_fr":"Crème B","brands":"Weleda","image_front_url":"https://img/b.jpg"}
                    ]}"""
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    client.getOutputStream().write(resp.toByteArray(Charsets.UTF_8))
                    client.getOutputStream().write(bytes)
                }
            } catch (_: Exception) {
            }
        }
        searchThread.start()
        try {
            val closedSocket = ServerSocket(0)
            val closedPort = closedSocket.localPort
            closedSocket.close()

            OpenFoodFactsApiClient.searchUrlProvider = { _, _ -> "http://127.0.0.1:$searchPort/primary" }
            OpenFoodFactsApiClient.fallbackSearchUrlsProvider = { _, _ ->
                listOf(
                    "http://127.0.0.1:$closedPort/sister-down",
                    "http://127.0.0.1:$searchPort/sister-ok",
                    "http://127.0.0.1:$searchPort/sister-not-needed"
                )
            }
            val result = OpenFoodFactsApiClient.searchProductsWithBrand(
                productQuery = "Crème",
                brandQuery = "",
                pageSize = 1,
                timeoutMs = 1500,
                countryCode = ""
            )
            assertThat(result).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
            val products = (result as OpenFoodFactsApiClient.PackagingSearchResult.Success).products
            assertThat(products).hasSize(1)
            assertThat(products.first().barcode).isEqualTo("3596200056116")
        } finally {
            try { searchServer.close() } catch (_: Exception) {}
            try { searchThread.join(1000) } catch (_: Exception) {}
            OpenFoodFactsApiClient.resetSearchUrlProvider()
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testNormalizeLanguageCode_Intensive() {
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode(null)).isNull()
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("")).isNull()
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("   ")).isNull()
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("f")).isNull()
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("fra")).isNull()
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("fr-BE")).isNull()

        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("fr")).isEqualTo("fr")
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("  FR  ")).isEqualTo("fr")
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("NL")).isEqualTo("nl")
        assertThat(OpenFoodFactsApiClient.normalizeLanguageCode("It")).isEqualTo("it")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testExtractSelectedFrontDisplayUrl_Intensive() {
        val fullObj = org.json.JSONObject(
            """
            {
              "selected_images": {
                "front": {
                  "display": {
                    "fr": "  https://images.example/front_fr.jpg  ",
                    "nl": "https://images.example/front_nl.jpg",
                    "de": "   "
                  }
                }
              }
            }
            """.trimIndent()
        )
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(fullObj, null)).isNull()
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(fullObj, "fr"))
            .isEqualTo("https://images.example/front_fr.jpg")
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(fullObj, "nl"))
            .isEqualTo("https://images.example/front_nl.jpg")
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(fullObj, "de")).isNull()
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(fullObj, "it")).isNull()

        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(org.json.JSONObject("{}"), "fr")).isNull()
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(org.json.JSONObject("""{"selected_images":{}}"""), "fr")).isNull()
        assertThat(OpenFoodFactsApiClient.extractSelectedFrontDisplayUrl(org.json.JSONObject("""{"selected_images":{"front":{}}}"""), "fr")).isNull()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testResolveActiveFallbackBaseUrls_Intensive() {
        // 1. Par défaut -> 3 bases sœurs (beauty, products, petfood)
        OpenFoodFactsApiClient.resetBaseUrlProvider()
        val defaultUrls = OpenFoodFactsApiClient.resolveActiveFallbackBaseUrls("3596200056116")
        assertThat(defaultUrls).containsExactly(
            "https://world.openbeautyfacts.org/api/v2/product/3596200056116.json",
            "https://world.openproductsfacts.org/api/v2/product/3596200056116.json",
            "https://world.openpetfoodfacts.org/api/v2/product/3596200056116.json"
        ).inOrder()

        // 2. baseUrlProvider personnalisé sans fallbackBaseUrlsProvider -> liste vide (évite appels réseau réels en test)
        OpenFoodFactsApiClient.baseUrlProvider = { "http://localhost:8080/$it" }
        assertThat(OpenFoodFactsApiClient.resolveActiveFallbackBaseUrls("3596200056116")).isEmpty()

        // 3. fallbackBaseUrlsProvider explicite -> prioritaire
        OpenFoodFactsApiClient.fallbackBaseUrlsProvider = { code -> listOf("http://mock-sister/$code") }
        assertThat(OpenFoodFactsApiClient.resolveActiveFallbackBaseUrls("3596200056116"))
            .containsExactly("http://mock-sister/3596200056116")

        OpenFoodFactsApiClient.resetBaseUrlProvider()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testExecuteBarcodeFetch_Intensive() {
        val responses = listOf(
            "HTTP/1.1 200 OK" to """{"status":1,"product":{"product_name_fr":"Crème Weleda","brands":"Weleda"}}""",
            "HTTP/1.1 200 OK" to """{"status":0}""",
            "HTTP/1.1 200 OK" to """not-valid-json""",
            "HTTP/1.1 404 Not Found" to """{}""",
            "HTTP/1.1 500 Internal Server Error" to """{}"""
        )
        val server = ServerSocket(0)
        val port = server.localPort
        val thread = Thread {
            try {
                for ((statusLine, body) in responses) {
                    server.accept().use { client ->
                        val reader = client.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val header = "$statusLine\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        client.getOutputStream().write(header.toByteArray(Charsets.UTF_8))
                        client.getOutputStream().write(bytes)
                    }
                }
            } catch (_: Exception) {
            }
        }
        thread.start()
        try {
            val baseUrl = "http://127.0.0.1:$port/product"

            // 1. HTTP 200 + status=1 -> Found
            val found = OpenFoodFactsApiClient.executeBarcodeFetch(baseUrl, "3596200056116", 1500)
            assertThat(found).isInstanceOf(OpenFoodFactsApiClient.BarcodeFetchOutcome.Found::class.java)
            assertThat((found as OpenFoodFactsApiClient.BarcodeFetchOutcome.Found).product.productName)
                .isEqualTo("Crème Weleda")

            // 2. HTTP 200 + status=0 -> NotFound
            assertThat(OpenFoodFactsApiClient.executeBarcodeFetch(baseUrl, "3596200056116", 1500))
                .isEqualTo(OpenFoodFactsApiClient.BarcodeFetchOutcome.NotFound)

            // 3. HTTP 200 + JSON invalide -> NotFound
            assertThat(OpenFoodFactsApiClient.executeBarcodeFetch(baseUrl, "3596200056116", 1500))
                .isEqualTo(OpenFoodFactsApiClient.BarcodeFetchOutcome.NotFound)

            // 4. HTTP 404 -> NotFound
            assertThat(OpenFoodFactsApiClient.executeBarcodeFetch(baseUrl, "3596200056116", 1500))
                .isEqualTo(OpenFoodFactsApiClient.BarcodeFetchOutcome.NotFound)

            // 5. HTTP 500 -> NetworkError
            assertThat(OpenFoodFactsApiClient.executeBarcodeFetch(baseUrl, "3596200056116", 1500))
                .isEqualTo(OpenFoodFactsApiClient.BarcodeFetchOutcome.NetworkError)

            // 6. URL invalide -> NetworkError
            assertThat(OpenFoodFactsApiClient.executeBarcodeFetch("invalid://[bad-url", "3596200056116", 1500))
                .isEqualTo(OpenFoodFactsApiClient.BarcodeFetchOutcome.NetworkError)
        } finally {
            try { server.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testExecuteSearchUrlAndSearchSisterDatabases_Intensive() {
        val responses = listOf(
            "HTTP/1.1 200 OK" to """{"hits":[{"code":"1111111111111","product_name_fr":"Savon Doux","image_front_url":"https://img/1.jpg"}]}""",
            "HTTP/1.1 429 Too Many Requests" to """{}""",
            "HTTP/1.1 503 Service Unavailable" to """{}""",
            "HTTP/1.1 500 Internal Server Error" to """{}""",
            // Pour searchSisterDatabases : 2 bases sœurs retournant un doublon + un 2e produit distinct
            "HTTP/1.1 200 OK" to """{"products":[{"code":"1111111111111","product_name_fr":"Savon A","image_front_url":"https://img/a.jpg"}]}""",
            "HTTP/1.1 200 OK" to """{"products":[{"code":"1111111111111","product_name_fr":"Savon A bis","image_front_url":"https://img/a2.jpg"},{"code":"2222222222222","product_name_fr":"Shampoing B","image_front_url":"https://img/b.jpg"}]}"""
        )
        val server = ServerSocket(0)
        val port = server.localPort
        val thread = Thread {
            try {
                for ((statusLine, body) in responses) {
                    server.accept().use { client ->
                        val reader = client.getInputStream().bufferedReader()
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val bytes = body.toByteArray(Charsets.UTF_8)
                        val header = "$statusLine\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                        client.getOutputStream().write(header.toByteArray(Charsets.UTF_8))
                        client.getOutputStream().write(bytes)
                    }
                }
            } catch (_: Exception) {
            }
        }
        thread.start()
        try {
            val url = "http://127.0.0.1:$port/search"

            // 1. executeSearchUrl : HTTP 200, 429, 503, 500 et URL invalide
            val ok = OpenFoodFactsApiClient.executeSearchUrl(url, "Savon", 1500)
            assertThat(ok).isInstanceOf(OpenFoodFactsApiClient.PackagingSearchResult.Success::class.java)
            assertThat((ok as OpenFoodFactsApiClient.PackagingSearchResult.Success).products.map { it.barcode })
                .containsExactly("1111111111111")

            assertThat(OpenFoodFactsApiClient.executeSearchUrl(url, "Savon", 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
            assertThat(OpenFoodFactsApiClient.executeSearchUrl(url, "Savon", 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
            assertThat(OpenFoodFactsApiClient.executeSearchUrl(url, "Savon", 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
            assertThat(OpenFoodFactsApiClient.executeSearchUrl("not-a-valid-url", "Savon", 1500))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)

            // 2. searchSisterDatabases sans URLs -> liste vide
            OpenFoodFactsApiClient.fallbackSearchUrlsProvider = { _, _ -> emptyList() }
            assertThat(OpenFoodFactsApiClient.searchSisterDatabases("Savon", 5, 1500)).isEmpty()

            // 3. searchSisterDatabases fusionne et dédoublonne par code-barres sur 2 bases sœurs
            OpenFoodFactsApiClient.fallbackSearchUrlsProvider = { _, _ -> listOf("$url?s=1", "$url?s=2") }
            val merged = OpenFoodFactsApiClient.searchSisterDatabases("Savon", 5, 1500)
            assertThat(merged.map { it.barcode }).containsExactly("1111111111111", "2222222222222").inOrder()
            assertThat(merged.first().productName).isEqualTo("Savon A")
        } finally {
            try { server.close() } catch (_: Exception) {}
            try { thread.join(1000) } catch (_: Exception) {}
            OpenFoodFactsApiClient.resetSearchUrlProvider()
        }
    }
}
