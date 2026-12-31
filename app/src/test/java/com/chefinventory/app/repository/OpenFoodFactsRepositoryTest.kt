package com.chefinventory.app.repository

import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Suite de tests unitaires de Type B vérifiant le comportement, le cache et la résilience de [OpenFoodFactsRepository]
 * à l'aide des 5 codes-barres réels d'Open Food Facts.
 */
class OpenFoodFactsRepositoryTest {

    private val realBarcodes = listOf(
        "3017620422003", // Nutella
        "3228857000166", // Lait Lactel
        "3083680085304", // Eau Evian
        "3124480183344", // Beurre Président
        "3038350008000"  // Riz Taureau Ailé
    )

    @Before
    fun setUp() {
        OpenFoodFactsRepository.clearStaticCache()
    }

    @After
    fun tearDown() {
        OpenFoodFactsRepository.clearStaticCache()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetProductByBarcode_5RealBarcodes_LocalHitAndRemoteMiss() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            for (barcode in realBarcodes) {
                val prod = OpenFoodFactsProduct(barcode = barcode, productName = "Produit $barcode")
                
                // Cache hit
                whenever(mockDao.getProductByBarcode(barcode)).thenReturn(prod)
                val resultHit = repo.getProductByBarcode(barcode)
                assertThat(resultHit).isEqualTo(prod)

                // Cache miss -> API hit
                whenever(mockDao.getProductByBarcode(barcode)).thenReturn(null)
                whenever(mockApi.fetchProductByBarcode(barcode, 5000)).thenReturn(prod)
                val resultRemote = repo.getProductByBarcode(barcode)
                assertThat(resultRemote).isEqualTo(prod)
                verify(mockDao).insertProduct(prod)
            }
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetProductByBarcode_BlankBarcode_ReturnsNull() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            assertThat(repo.getProductByBarcode("")).isNull()
            assertThat(repo.getProductByBarcode("   ")).isNull()
            verify(mockDao, never()).getProductByBarcode(any())
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetProductByBarcode_LocalCacheMissAndRemoteApiMiss_ReturnsNullWithoutCaching() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            whenever(mockDao.getProductByBarcode("0000000000000")).thenReturn(null)
            whenever(mockApi.fetchProductByBarcode("0000000000000", 5000)).thenReturn(null)

            val result = repo.getProductByBarcode("0000000000000")

            assertThat(result).isNull()
            verify(mockDao, never()).insertProduct(any())
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetProductByBarcode_DaoInsertException_CatchesExceptionAndReturnsRemoteProduct() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            whenever(mockDao.getProductByBarcode("3017620422003")).thenReturn(null)

            val remoteProd = OpenFoodFactsProduct(barcode = "3017620422003", productName = "Nutella")
            whenever(mockApi.fetchProductByBarcode("3017620422003", 5000)).thenReturn(remoteProd)
            whenever(mockDao.insertProduct(remoteProd)).doThrow(RuntimeException("DB Lock"))

            val result = repo.getProductByBarcode("3017620422003")

            assertThat(result).isEqualTo(remoteProd)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveProductLocally_ValidAndBlankBarcode() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            val validProd = OpenFoodFactsProduct(barcode = "3017620422003", productName = "Nutella")
            repo.saveProductLocally(validProd)
            verify(mockDao).insertProduct(validProd)

            val invalidProd = OpenFoodFactsProduct(barcode = "", productName = "Invalide")
            repo.saveProductLocally(invalidProd)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetTaxonomyByIdAndExactName() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            val taxonomy = OpenFoodFactsTaxonomy(id = 10L, cleanName = "courgettes")
            whenever(mockDao.getTaxonomyById(10L)).thenReturn(taxonomy)
            whenever(mockDao.getTaxonomyByExactName("courgettes")).thenReturn(taxonomy)

            assertThat(repo.getTaxonomyById(10L)).isEqualTo(taxonomy)
            assertThat(repo.getTaxonomyById(0L)).isNull()

            assertThat(repo.getTaxonomyByExactName("courgettes")).isEqualTo(taxonomy)
            assertThat(repo.getTaxonomyByExactName("")).isNull()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSearchTaxonomy_BlankAndValidQuery() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            assertThat(repo.searchTaxonomy("")).isEmpty()
            assertThat(repo.searchTaxonomy("   ")).isEmpty()

            val expectedList = listOf(OpenFoodFactsTaxonomy(cleanName = "haricots verts"))
            whenever(mockDao.searchTaxonomy("%haricots%")).thenReturn(expectedList)

            val result = repo.searchTaxonomy("haricots")
            assertThat(result).isEqualTo(expectedList)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetTaxonomyPaged_SearchPaged_GetAllCategories() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            val pagedList = listOf(OpenFoodFactsTaxonomy(cleanName = "pommes"))
            whenever(mockDao.getTaxonomyPaged(50, 0)).thenReturn(pagedList)

            val resultPaged = repo.getTaxonomyPaged(50, 0)
            assertThat(resultPaged).isEqualTo(pagedList)

            // Search paged with blank query -> calls getTaxonomyPaged
            val resultBlankSearch = repo.searchTaxonomyPaged("", 50, 0)
            assertThat(resultBlankSearch).isEqualTo(pagedList)

            // Search paged with query
            whenever(mockDao.searchTaxonomyPaged("%pommes%", 50, 0)).thenReturn(pagedList)
            val resultQuerySearch = repo.searchTaxonomyPaged("pommes", 50, 0)
            assertThat(resultQuerySearch).isEqualTo(pagedList)

            // Categories
            val categories = listOf("Épicerie", "Légumes")
            whenever(mockDao.getAllCategories()).thenReturn(categories)
            assertThat(repo.getAllCategories()).isEqualTo(categories)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetFilteredTaxonomyPaged_AllBranchesAndAccents() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            val expectedList = listOf(OpenFoodFactsTaxonomy(cleanName = "épinards", category = "Légumes"))
            whenever(mockDao.getFilteredTaxonomyPaged(anyOrNull(), anyOrNull(), anyOrNull(), any(), any())).thenReturn(expectedList)

            // 1. With category and query with accents
            val result1 = repo.getFilteredTaxonomyPaged(category = "Légumes", query = "épinards")
            assertThat(result1).isEqualTo(expectedList)

            // 2. With query ending with wildcard %
            val result2 = repo.getFilteredTaxonomyPaged(category = "Épicerie", query = "c%")
            assertThat(result2).isEqualTo(expectedList)

            // 3. With null category and query
            val result3 = repo.getFilteredTaxonomyPaged(category = null, query = null)
            assertThat(result3).isEqualTo(expectedList)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetAllCleanNames_ReturnsAllNamesFromAtoZWithoutTruncation() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            val cleanNames = listOf("Abricot", "Piment", "Zeste")
            whenever(mockDao.getAllCleanNames()).thenReturn(cleanNames)

            val result = repo.getAllCleanNames()
            assertThat(result).containsExactly("Abricot", "Piment", "Zeste")
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindFuzzyMatchInTaxonomy_MatchesTypoedWordAndShortWordExitsEarly() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            // Short word (<= 3 letters) -> returns null
            assertThat(repo.findFuzzyMatchInTaxonomy("sel")).isNull()

            val taxonomyList = listOf(
                OpenFoodFactsTaxonomy(id = 1L, cleanName = "Parmesan"),
                OpenFoodFactsTaxonomy(id = 2L, cleanName = "Courgette")
            )
            whenever(mockDao.searchTaxonomy("%par%")).thenReturn(taxonomyList)

            val match = repo.findFuzzyMatchInTaxonomy("parmnesan")
            assertThat(match).isEqualTo("Parmesan")
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetAllCleanNames_ExceptionBranchesAndSynonymsWithColons() {
        runBlocking {
            // 1. Dao throws exception on getAllCleanNames and getAllTaxonomyItems
            val failingDao = mock<OpenFoodFactsDao>()
            val failingRepo = OpenFoodFactsRepository(failingDao)

            whenever(failingDao.getAllCleanNames()).doThrow(RuntimeException("DB error"))
            whenever(failingDao.getAllTaxonomyItems()).doThrow(RuntimeException("DB error"))

            assertThat(failingRepo.getAllCleanNames()).isEmpty()

            // 2. Synonyms with colons filtered out ("courge, fr:courgette") and blank cleanName
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            whenever(mockDao.getAllCleanNames()).thenReturn(listOf("Courgette"))
            whenever(mockDao.getAllTaxonomyItems()).thenReturn(listOf(
                OpenFoodFactsTaxonomy(cleanName = "   ", synonyms = "courge, fr:courgette"),
                OpenFoodFactsTaxonomy(cleanName = "Poireau", synonyms = null)
            ))

            val names = repo.getAllCleanNames()
            assertThat(names).contains("Courgette")
            assertThat(names).contains("courge")
            assertThat(names).contains("Poireau")
            assertThat(names).doesNotContain("fr:courgette")

            // 3. Second call returns cached clean names
            val cachedNames = repo.getAllCleanNames()
            assertThat(cachedNames).isEqualTo(names)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetTaxonomyByCodePaged_WithQueryAndWildcard() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            val expected = listOf(OpenFoodFactsTaxonomy(cleanName = "pommes", categoryCode = 1))
            whenever(mockDao.getTaxonomyByCodePaged(1, "%pommes%", 200, 0)).thenReturn(expected)

            val result1 = repo.getTaxonomyByCodePaged(1, "pommes")
            assertThat(result1).isEqualTo(expected)

            val result2 = repo.getTaxonomyByCodePaged(1, "%pommes%")
            assertThat(result2).isEqualTo(expected)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testDefaultParametersAndClearCache() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val repo = OpenFoodFactsRepository(mockDao)

            // 1. clearCache instance method
            repo.clearCache()

            // 2. getTaxonomyPaged default args
            whenever(mockDao.getTaxonomyPaged(50, 0)).thenReturn(emptyList())
            assertThat(repo.getTaxonomyPaged()).isEmpty()

            // 3. searchTaxonomyPaged default args and wildcard starting with %
            whenever(mockDao.searchTaxonomyPaged("%pommes%", 50, 0)).thenReturn(emptyList())
            assertThat(repo.searchTaxonomyPaged("pommes")).isEmpty()
            whenever(mockDao.searchTaxonomyPaged("%haricots", 50, 0)).thenReturn(emptyList())
            assertThat(repo.searchTaxonomyPaged("%haricots")).isEmpty()

            // 4. getTaxonomyByCodePaged default args and blank query
            whenever(mockDao.getTaxonomyByCodePaged(0, null, 200, 0)).thenReturn(emptyList())
            assertThat(repo.getTaxonomyByCodePaged()).isEmpty()
            assertThat(repo.getTaxonomyByCodePaged(query = "   ")).isEmpty()

            // 5. getFilteredTaxonomyPaged default args and blank category/query
            whenever(mockDao.getFilteredTaxonomyPaged(null, null, null, 200, 0)).thenReturn(emptyList())
            assertThat(repo.getFilteredTaxonomyPaged()).isEmpty()
            assertThat(repo.getFilteredTaxonomyPaged(category = "   ", query = "   ")).isEmpty()

            // 6. getAllCleanNames when getAllTaxonomyItems returns null
            whenever(mockDao.getAllCleanNames()).thenReturn(listOf("Lait"))
            whenever(mockDao.getAllTaxonomyItems()).thenReturn(null)
            assertThat(repo.getAllCleanNames()).contains("Lait")

            // 7. getAllCleanNames when all items are < 3 characters (resultList.isEmpty())
            repo.clearCache()
            whenever(mockDao.getAllCleanNames()).thenReturn(listOf("a", "12", "Haricots"))
            whenever(mockDao.getAllTaxonomyItems()).thenReturn(listOf(OpenFoodFactsTaxonomy(cleanName = "b", synonyms = "c, d")))
            assertThat(repo.getAllCleanNames()).contains("Haricots")

            // 8. searchTaxonomy with query starting or ending with %
            whenever(mockDao.searchTaxonomy("%haricots")).thenReturn(emptyList())
            assertThat(repo.searchTaxonomy("%haricots")).isEmpty()
            whenever(mockDao.searchTaxonomy("haricots%")).thenReturn(emptyList())
            assertThat(repo.searchTaxonomy("haricots%")).isEmpty()

            // 9. getFilteredTaxonomyPaged with non-empty results preview and all accent replacements
            val previewItem = OpenFoodFactsTaxonomy(cleanName = "Beurre", category = "Crémerie")
            whenever(mockDao.getFilteredTaxonomyPaged(anyOrNull(), anyOrNull(), anyOrNull(), any(), any()))
                .thenReturn(listOf(previewItem))

            assertThat(repo.getFilteredTaxonomyPaged(category = "Crème", query = "%lait%")).contains(previewItem)
            assertThat(repo.getFilteredTaxonomyPaged(category = "Fête", query = "lait%")).contains(previewItem)
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsByName_DelegatesToApiClient() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val expected = OpenFoodFactsApiClient.PackagingSearchResult.Success(
                listOf(
                    OpenFoodFactsProduct(
                        barcode = "5410013100003",
                        productName = "Spa reine",
                        imageUrl = "https://img/spa.jpg"
                    )
                )
            )
            whenever(mockApi.searchProductsByName("spa", 12)).thenReturn(expected)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)
            val result = repo.searchProductsByName("spa", 12)

            assertThat(result).isEqualTo(expected)
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsWithBrand_DelegatesToApiClient() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val expected = OpenFoodFactsApiClient.PackagingSearchResult.Success(
                products = listOf(
                    OpenFoodFactsProduct(
                        barcode = "5400112291115",
                        productName = "Lasagne bolognaise bio",
                        imageUrl = "https://img/delhaize.jpg"
                    )
                ),
                relaxedQuery = "lasagnes bio"
            )
            whenever(mockApi.searchProductsWithBrand("Feuilles de lasagnes bio", "Delhaize", 12)).thenReturn(expected)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)
            val result = repo.searchProductsWithBrand("Feuilles de lasagnes bio", "Delhaize", 12)

            assertThat(result).isEqualTo(expected)
        }
    }

    /**
     * Verifies [OpenFoodFactsRepository.searchProductsByName] uses the default pageSize (10)
     * when omitted and delegates properly to [OpenFoodFactsApiClient].
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsByName_DefaultPageSize_DelegatesWithTen() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val expected = OpenFoodFactsApiClient.PackagingSearchResult.Success(
                listOf(
                    OpenFoodFactsProduct(
                        barcode = "3017620422003",
                        productName = "Nutella",
                        imageUrl = "https://img/nutella.jpg"
                    )
                )
            )
            whenever(mockApi.searchProductsByName("nutella", 10)).thenReturn(expected)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)
            val result = repo.searchProductsByName("nutella")

            assertThat(result).isEqualTo(expected)
            verify(mockApi).searchProductsByName("nutella", 10)
        }
    }

    /**
     * Verifies [OpenFoodFactsRepository.searchProductsByName] propagates API error states
     * ([OpenFoodFactsApiClient.PackagingSearchResult.NetworkError] and
     * [OpenFoodFactsApiClient.PackagingSearchResult.RateLimited]).
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsByName_PropagatesErrorResults() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            whenever(mockApi.searchProductsByName("lait", 10))
                .thenReturn(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
            whenever(mockApi.searchProductsByName("beurre", 5))
                .thenReturn(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            assertThat(repo.searchProductsByName("lait"))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
            assertThat(repo.searchProductsByName("beurre", 5))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
        }
    }

    /**
     * Verifies [OpenFoodFactsRepository.searchProductsWithBrand] applies its default arguments
     * (`brandQuery = ""`, `pageSize = 10`) in all optional combinations.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsWithBrand_DefaultArguments_DelegatesProperly() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val emptySuccess = OpenFoodFactsApiClient.PackagingSearchResult.Success(emptyList())
            val brandSuccess = OpenFoodFactsApiClient.PackagingSearchResult.Success(
                listOf(
                    OpenFoodFactsProduct(
                        barcode = "8076809529433",
                        productName = "Penne rigate",
                        imageUrl = "https://img/barilla.jpg"
                    )
                )
            )
            val sizedSuccess = OpenFoodFactsApiClient.PackagingSearchResult.Success(
                listOf(
                    OpenFoodFactsProduct(
                        barcode = "8015602000466",
                        productName = "Lasagnes",
                        imageUrl = "https://img/lasagnes.jpg"
                    )
                )
            )

            whenever(mockApi.searchProductsWithBrand("lasagnes", "", 10)).thenReturn(emptySuccess)
            whenever(mockApi.searchProductsWithBrand("penne", "Barilla", 10)).thenReturn(brandSuccess)
            whenever(mockApi.searchProductsWithBrand("lasagnes", "", 5)).thenReturn(sizedSuccess)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            assertThat(repo.searchProductsWithBrand("lasagnes")).isEqualTo(emptySuccess)
            assertThat(repo.searchProductsWithBrand("penne", brandQuery = "Barilla")).isEqualTo(brandSuccess)
            assertThat(repo.searchProductsWithBrand("lasagnes", pageSize = 5)).isEqualTo(sizedSuccess)

            verify(mockApi).searchProductsWithBrand("lasagnes", "", 10)
            verify(mockApi).searchProductsWithBrand("penne", "Barilla", 10)
            verify(mockApi).searchProductsWithBrand("lasagnes", "", 5)
        }
    }

    /**
     * Verifies [OpenFoodFactsRepository.searchProductsWithBrand] propagates API error states
     * ([OpenFoodFactsApiClient.PackagingSearchResult.NetworkError] and
     * [OpenFoodFactsApiClient.PackagingSearchResult.RateLimited]).
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSearchProductsWithBrand_PropagatesErrorResults() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            whenever(mockApi.searchProductsWithBrand("passata", "Mutti", 10))
                .thenReturn(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
            whenever(mockApi.searchProductsWithBrand("muesli", "Bjorg", 8))
                .thenReturn(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            assertThat(repo.searchProductsWithBrand("passata", "Mutti"))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.NetworkError)
            assertThat(repo.searchProductsWithBrand("muesli", "Bjorg", 8))
                .isEqualTo(OpenFoodFactsApiClient.PackagingSearchResult.RateLimited)
        }
    }

    /**
     * Verifies [OpenFoodFactsRepository.parseSynonyms] handles `null`, blank strings, empty tokens,
     * language-prefixed tags containing `":"`, and valid synonyms.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testParseSynonyms_HandlesNullBlankEmptyEntriesAndPrefixedTags() {
        val mockDao = mock<OpenFoodFactsDao>()
        val repo = OpenFoodFactsRepository(mockDao)

        assertThat(repo.parseSynonyms(null)).isEmpty()
        assertThat(repo.parseSynonyms("   ")).isEmpty()
        assertThat(repo.parseSynonyms(" , en:tomato , tomate , , fr:pomme , pomme ")).containsExactly("tomate", "pomme")
    }

    /**
     * Verifies that leading `%`, trailing `%`, plain queries, and blank inputs are formatted
     * accurately across [OpenFoodFactsRepository.searchTaxonomyPaged],
     * [OpenFoodFactsRepository.getTaxonomyByCodePaged], and
     * [OpenFoodFactsRepository.getFilteredTaxonomyPaged].
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testTaxonomySearchMethods_PreserveLeadingAndTrailingWildcards() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            whenever(mockDao.searchTaxonomyPaged("%tomate", 50, 0)).thenReturn(emptyList())
            whenever(mockDao.searchTaxonomyPaged("tomate%", 50, 0)).thenReturn(emptyList())
            whenever(mockDao.searchTaxonomyPaged("%tomate%", 50, 0)).thenReturn(emptyList())
            whenever(mockDao.getTaxonomyByCodePaged(1, "%tomate", 200, 0)).thenReturn(emptyList())
            whenever(mockDao.getTaxonomyByCodePaged(1, "tomate%", 200, 0)).thenReturn(emptyList())
            whenever(mockDao.getTaxonomyByCodePaged(1, null, 200, 0)).thenReturn(emptyList())
            whenever(mockDao.getFilteredTaxonomyPaged("%Légumes%", "%L_gumes%", "%tomate", 200, 0)).thenReturn(emptyList())
            whenever(mockDao.getFilteredTaxonomyPaged(null, null, "tomate%", 200, 0)).thenReturn(emptyList())
            whenever(mockDao.getFilteredTaxonomyPaged(null, null, null, 200, 0)).thenReturn(emptyList())

            val repo = OpenFoodFactsRepository(mockDao)

            repo.searchTaxonomyPaged("%tomate")
            repo.searchTaxonomyPaged("tomate%")
            repo.searchTaxonomyPaged("tomate")

            repo.getTaxonomyByCodePaged(1, "%tomate")
            repo.getTaxonomyByCodePaged(1, "tomate%")
            repo.getTaxonomyByCodePaged(1, "   ")

            repo.getFilteredTaxonomyPaged("Légumes", "%tomate")
            repo.getFilteredTaxonomyPaged("   ", "tomate%")
            repo.getFilteredTaxonomyPaged(null, "   ")

            verify(mockDao).searchTaxonomyPaged("%tomate", 50, 0)
            verify(mockDao).searchTaxonomyPaged("tomate%", 50, 0)
            verify(mockDao).searchTaxonomyPaged("%tomate%", 50, 0)
            verify(mockDao).getTaxonomyByCodePaged(1, "%tomate", 200, 0)
            verify(mockDao).getTaxonomyByCodePaged(1, "tomate%", 200, 0)
            verify(mockDao).getTaxonomyByCodePaged(1, null, 200, 0)
            verify(mockDao).getFilteredTaxonomyPaged("%Légumes%", "%L_gumes%", "%tomate", 200, 0)
            verify(mockDao).getFilteredTaxonomyPaged(null, null, "tomate%", 200, 0)
            verify(mockDao).getFilteredTaxonomyPaged(null, null, null, 200, 0)
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testGetProductByBarcodeAndSaveLocally_NormalizesSpacesAndDashes() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val cached = OpenFoodFactsProduct(
                barcode = "3596200056116",
                productName = "Weleda Skin Food Super Serum",
                brand = "Weleda"
            )
            whenever(mockDao.getProductByBarcode("3596200056116")).thenReturn(cached)
            val repo = OpenFoodFactsRepository(mockDao)

            val found = repo.getProductByBarcode("3 596200 056116")
            assertThat(found).isEqualTo(cached)
            verify(mockDao).getProductByBarcode("3596200056116")

            repo.saveProductLocally(cached.copy(barcode = "3 596200-056116"))
            verify(mockDao).insertProduct(cached)
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testGetProductByBarcode_DispatchesRemoteLookupOffCallingThread() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val callerThreadName = Thread.currentThread().name
            var fetchThreadName: String? = null
            val remote = OpenFoodFactsProduct(
                barcode = "3596200056116",
                productName = "Weleda Skin Food Super Serum",
                brand = "Weleda"
            )
            whenever(mockDao.getProductByBarcode("3596200056116")).thenReturn(null)
            whenever(mockApi.fetchProductByBarcode("3596200056116")).thenAnswer {
                fetchThreadName = Thread.currentThread().name
                remote
            }

            val repo = OpenFoodFactsRepository(mockDao, mockApi)
            val result = repo.getProductByBarcode("3596200056116")

            assertThat(result).isEqualTo(remote)
            assertThat(fetchThreadName).isNotNull()
            assertThat(fetchThreadName).isNotEqualTo(callerThreadName)
            verify(mockDao).insertProduct(remote)
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testInStoreVracBarcode_Uses7DigitPrefixInRoomAndNeverCallsOnlineApi() {
        runBlocking {
            val mockDao = mock<OpenFoodFactsDao>()
            val mockApi = mock<OpenFoodFactsApiClient>()
            val learnedVrac = OpenFoodFactsProduct(
                barcode = "2720150",
                productName = "Pommes bio vrac",
                isOrganic = true
            )
            whenever(mockDao.getProductByBarcode("2720150004809")).thenReturn(null)
            whenever(mockDao.getProductByBarcode("2720150")).thenReturn(learnedVrac)
            whenever(mockDao.getProductByBarcode("2726240005001")).thenReturn(null)
            whenever(mockDao.getProductByBarcode("2726240")).thenReturn(null)

            val repo = OpenFoodFactsRepository(mockDao, mockApi)

            // 1. Sauvegarde d'un code vrac 13 chiffres -> stocké sous le préfixe 7 chiffres
            repo.saveProductLocally(learnedVrac.copy(barcode = "2720150006308"))
            verify(mockDao).insertProduct(learnedVrac)

            // 2. Scan ultérieur du même produit à un autre poids (480 g) -> reconnu via préfixe 2720150 sans appel réseau
            val found = repo.getProductByBarcode("2720150004809")
            assertThat(found).isEqualTo(learnedVrac)

            // 3. Scan d'un vrac inconnu -> retourne null immédiatement sans jamais appeler les API mondiales
            val unknownVrac = repo.getProductByBarcode("2726240005001")
            assertThat(unknownVrac).isNull()
            verify(mockApi, never()).fetchProductByBarcode(any(), any())
        }
    }
}
