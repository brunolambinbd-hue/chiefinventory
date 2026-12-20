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
}
