package com.chefinventory.app.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.data.CheckedShoppingEntry
import com.chefinventory.app.data.ShoppingSessionStore
import com.chefinventory.app.model.Ingredient
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShoppingListViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var app: Application
    private lateinit var mockIngrDao: IngredientDao
    private lateinit var sessionStore: ShoppingSessionStore
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.getSharedPreferences(ShoppingSessionStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        mockIngrDao = mock()
        sessionStore = ShoppingSessionStore(app)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testDefaultConstructors_InstantiatesWithDefaultParameters() {
        val defaultVm1 = ShoppingListViewModel(app)
        assertThat(defaultVm1).isNotNull()

        val defaultVm2 = ShoppingListViewModel(app, mockIngrDao)
        assertThat(defaultVm2).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMarkItemBought_UpdatesQuantityInDao() = runTest(testDispatcher) {
        val ingr = Ingredient(id = 1L, name = "Beurre", quantity = 0.0, packSize = 1.0)
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(listOf(ingr)))

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore)
        assertThat(viewModel.outOfStockIngredients.value).containsExactly(ingr)

        viewModel.markItemBought(ingr, isBought = true).join()
        verify(mockIngrDao).update(any())
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCalculateBoughtQuantity_HandlesBoughtUnboughtNullQuantityAndPackSizes() {
        // Is bought = true
        assertThat(ShoppingListViewModel.calculateBoughtQuantity(currentQty = 0.0, packSize = 6.0, isBought = true)).isEqualTo(6.0)
        assertThat(ShoppingListViewModel.calculateBoughtQuantity(currentQty = null, packSize = 1.0, isBought = true)).isEqualTo(1.0)
        assertThat(ShoppingListViewModel.calculateBoughtQuantity(currentQty = 2.0, packSize = -1.0, isBought = true)).isEqualTo(3.0)

        // Is bought = false
        assertThat(ShoppingListViewModel.calculateBoughtQuantity(currentQty = 5.0, packSize = 1.0, isBought = false)).isEqualTo(0.0)
    }

    @Test
    fun `checking item keeps it visible in displayedIngredients and unchecking restores exact original stock`() = runTest(testDispatcher) {
        val water = Ingredient(
            id = 10L,
            name = "Eau plate",
            quantity = 2.0,
            unit = "L",
            minThreshold = 6.0,
            packSize = 6.0,
            category = "Boissons"
        )
        val flour = Ingredient(
            id = 11L,
            name = "Farine",
            quantity = 0.0,
            unit = "kg",
            minThreshold = 1.0,
            packSize = 1.0,
            category = "Épicerie"
        )
        val outOfStockLiveData = MutableLiveData(listOf(water, flour))
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(outOfStockLiveData)

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore)
        val observedLists = mutableListOf<List<Ingredient>>()
        viewModel.displayedIngredients.observeForever { observedLists.add(it) }

        // 1. Cocher Eau plate : stock passe de 2 L à 8 L (2 + 6), Room retire Eau plate de outOfStock
        // Eau plate (coché/grisé) passe en bas de liste, après Farine (encore à acheter)
        viewModel.markItemBought(water, isBought = true).join()
        outOfStockLiveData.value = listOf(flour)

        val afterCheck = observedLists.last()
        assertThat(afterCheck.map { it.id }).containsExactly(11L, 10L).inOrder()
        val checkedWater = afterCheck.last()
        assertThat(checkedWater.quantity).isEqualTo(8.0)
        val persistedEntry = sessionStore.loadCheckedEntries()[10L]
        assertThat(persistedEntry).isEqualTo(
            CheckedShoppingEntry(
                ingredientId = 10L,
                originalQuantity = 2.0,
                boughtQuantityToDisplay = 6.0,
                boughtNumPacksToDisplay = 1
            )
        )

        // Re-cocher le même item conserve son originalQuantity d'origine (2.0)
        viewModel.markItemBought(checkedWater, isBought = true).join()
        assertThat(sessionStore.loadCheckedEntries()[10L]?.originalQuantity).isEqualTo(2.0)

        // 2. Décocher Eau plate : le stock d'origine (2.0 L, et non 0.0 !) est restauré
        viewModel.markItemBought(checkedWater, isBought = false).join()

        val captor = argumentCaptor<Ingredient>()
        verify(mockIngrDao, times(3)).update(captor.capture())
        assertThat(captor.firstValue.quantity).isEqualTo(8.0)
        assertThat(captor.lastValue.quantity).isEqualTo(2.0)
        assertThat(sessionStore.loadCheckedEntries()).isEmpty()
    }

    @Test
    fun `unchecking item not in memory falls back to persisted store or zero`() = runTest(testDispatcher) {
        val milk = Ingredient(id = 30L, name = "Lait", quantity = 7.0, minThreshold = 6.0, packSize = 6.0)
        val salt = Ingredient(id = 31L, name = "Sel", quantity = 1.0, minThreshold = 0.0, packSize = 1.0)
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))

        sessionStore.saveEntry(CheckedShoppingEntry(30L, 1.0, 6.0, 1))
        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore)

        // Cas 1 : absent de la mémoire, présent dans le store persisté -> restaure 1.0
        viewModel.markItemBought(milk, isBought = false).join()
        // Cas 2 : absent partout -> repli sur 0.0
        viewModel.markItemBought(salt, isBought = false).join()

        val captor = argumentCaptor<Ingredient>()
        verify(mockIngrDao, times(2)).update(captor.capture())
        assertThat(captor.firstValue.quantity).isEqualTo(1.0)
        assertThat(captor.secondValue.quantity).isEqualTo(0.0)
    }

    @Test
    fun `refreshPersistedCheckedItems reloads existing items purges deleted ones and clearCheckedItems clears list`() = runTest(testDispatcher) {
        val outOfStockLiveData = MutableLiveData<List<Ingredient>>(emptyList())
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(outOfStockLiveData)

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, null)
        viewModel.displayedIngredients.observeForever {}

        // Cas vide au départ
        viewModel.refreshPersistedCheckedItems().join()
        assertThat(viewModel.checkedEntries.value).isEmpty()
        assertThat(viewModel.displayedIngredients.value).isEmpty()

        // Persistance de 2 articles dont 1 supprimé depuis
        val keptIngredient = Ingredient(id = 40L, name = "Café", quantity = 2.0, category = "Boissons")
        sessionStore.saveEntry(CheckedShoppingEntry(40L, 1.0, 1.0, 1))
        sessionStore.saveEntry(CheckedShoppingEntry(41L, 0.0, 1.0, 1))
        whenever(mockIngrDao.getById(40L)).thenReturn(keptIngredient)
        whenever(mockIngrDao.getById(41L)).thenReturn(null)

        viewModel.refreshPersistedCheckedItems().join()
        assertThat(viewModel.checkedEntries.value?.keys).containsExactly(40L)
        assertThat(viewModel.displayedIngredients.value).containsExactly(keptIngredient)
        assertThat(sessionStore.loadCheckedEntries().keys).containsExactly(40L)

        // Effacer les barrés
        viewModel.clearCheckedItems()
        assertThat(viewModel.checkedEntries.value).isEmpty()
        assertThat(viewModel.displayedIngredients.value).isEmpty()
        assertThat(sessionStore.loadCheckedEntries()).isEmpty()
    }

    @Test
    fun `mergeDisplayedIngredients deduplicates and sorts unbought before bought then category name and id`() {
        val itemA = Ingredient(id = 2L, name = "Beurre", quantity = 0.0, category = null)
        val itemB = Ingredient(id = 1L, name = "Beurre", quantity = 0.0, category = null)
        val itemC = Ingredient(id = 3L, name = "Lait", quantity = 0.0, category = "Crèmerie")
        val itemCUpdated = itemC.copy(quantity = 6.0)
        val itemDChecked = Ingredient(id = 4L, name = "Abricots", quantity = 0.0, category = "A-Fruits")
        val itemEUnbought = Ingredient(id = 5L, name = "Yaourt", quantity = 0.0, category = "Z-Frais")

        val merged = ShoppingListViewModel.mergeDisplayedIngredients(
            outOfStock = listOf(itemEUnbought, itemC, itemA, itemB),
            checkedIngredients = mapOf(3L to itemCUpdated, 4L to itemDChecked)
        )

        // Non cochés d'abord (triés par catégorie, nom, id), puis cochés/achetés en bas de liste
        assertThat(merged).containsExactly(itemB, itemA, itemEUnbought, itemDChecked, itemCUpdated).inOrder()
        assertThat(ShoppingListViewModel.isIngredientCheckedOrBought(itemCUpdated, emptySet())).isTrue()
        assertThat(ShoppingListViewModel.isIngredientCheckedOrBought(itemA, emptySet())).isFalse()
    }

    @Test
    fun `recipe shopping items update hasAnyCheckedItems toggle bought and deleteBought on clearCheckedItems`() = runTest(testDispatcher) {
        val mockRecipeShoppingDao = mock<com.chefinventory.app.dao.RecipeShoppingItemDao>()
        val recipeItemsLive = MutableLiveData<List<com.chefinventory.app.model.RecipeShoppingItem>>(emptyList())
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockRecipeShoppingDao.getAll()).thenReturn(recipeItemsLive)

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, mockRecipeShoppingDao)
        val hasCheckedValues = mutableListOf<Boolean>()
        viewModel.hasAnyCheckedItems.observeForever { hasCheckedValues.add(it) }

        val ricotta = com.chefinventory.app.model.RecipeShoppingItem(
            id = 55L,
            recipeId = 9L,
            recipeTitle = "Lasagnes",
            ingredientName = "Ricotta",
            isBought = false
        )
        recipeItemsLive.value = listOf(ricotta)
        assertThat(hasCheckedValues.last()).isFalse()

        viewModel.markRecipeItemBought(ricotta, true).join()
        verify(mockRecipeShoppingDao).updateBought(55L, true)

        recipeItemsLive.value = listOf(ricotta.copy(isBought = true))
        assertThat(hasCheckedValues.last()).isTrue()

        viewModel.clearCheckedItems().join()
        verify(mockRecipeShoppingDao).deleteBought()

        // Cocher un article stock alors que les articles recette sont non cochés -> hasCheckedStock == true (L123 & L125)
        recipeItemsLive.value = listOf(ricotta)
        assertThat(hasCheckedValues.last()).isFalse()
        val milk = Ingredient(id = 56L, name = "Lait", quantity = 0.0, packSize = 1.0)
        viewModel.markItemBought(milk, isBought = true).join()
        assertThat(hasCheckedValues.last()).isTrue()
        viewModel.clearCheckedItems().join()
        assertThat(hasCheckedValues.last()).isFalse()

        // Cas recipeShoppingItemDao == null (fallback sécurisé)
        val vmNoDao = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, null)
        assertThat(vmNoDao.recipeShoppingItems.value).isEmpty()
        vmNoDao.markRecipeItemBought(ricotta, false).join()
        vmNoDao.clearCheckedItems().join()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautifyPersistedRecipeItems_UpdatesOnlyLegacyRowsAndHandlesEmptyOrNullDao() = runTest(testDispatcher) {
        val mockRecipeShoppingDao = mock<com.chefinventory.app.dao.RecipeShoppingItemDao>()
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockRecipeShoppingDao.getAll()).thenReturn(MutableLiveData(emptyList()))

        val legacyMozza = com.chefinventory.app.model.RecipeShoppingItem(
            id = 101L,
            recipeId = 5L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "boule de mozzarella",
            quantity = null,
            unit = null,
            supplementalInfo = "Une",
            isBought = false,
            createdAt = 1000L
        )
        val cleanRicotta = com.chefinventory.app.model.RecipeShoppingItem(
            id = 102L,
            recipeId = 5L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Ricotta",
            quantity = 250.0,
            unit = "g",
            supplementalInfo = "fraîche",
            isBought = false,
            createdAt = 1001L
        )

        // 1. Liste contenant 1 ligne legacy et 1 ligne déjà propre -> seule la ligne legacy est réécrite
        whenever(mockRecipeShoppingDao.getAllSync()).thenReturn(listOf(legacyMozza, cleanRicotta))
        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, mockRecipeShoppingDao)
        viewModel.beautifyPersistedRecipeItems().join()

        val captor = argumentCaptor<List<com.chefinventory.app.model.RecipeShoppingItem>>()
        verify(mockRecipeShoppingDao, times(1)).insertAll(captor.capture())
        assertThat(captor.firstValue).containsExactly(
            legacyMozza.copy(
                ingredientName = "mozzarella",
                quantity = 1.0,
                unit = "boule",
                supplementalInfo = null
            )
        )

        // 2. Tous les items déjà propres -> aucune écriture supplémentaire
        whenever(mockRecipeShoppingDao.getAllSync()).thenReturn(listOf(cleanRicotta))
        viewModel.beautifyPersistedRecipeItems().join()
        verify(mockRecipeShoppingDao, times(1)).insertAll(any())

        // 3. Liste vide -> retour immédiat sans écriture
        whenever(mockRecipeShoppingDao.getAllSync()).thenReturn(emptyList())
        viewModel.beautifyPersistedRecipeItems().join()
        verify(mockRecipeShoppingDao, times(1)).insertAll(any())

        // 4. Base déjà fermée (IllegalStateException) -> retour silencieux sans crash
        whenever(mockRecipeShoppingDao.getAllSync()).thenThrow(IllegalStateException("db closed"))
        viewModel.beautifyPersistedRecipeItems().join()
        verify(mockRecipeShoppingDao, times(1)).insertAll(any())

        // 5. DAO null -> ne plante pas
        val vmNoDao = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, null)
        vmNoDao.beautifyPersistedRecipeItems().join()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testFindExistingIngredientIdByName_HandlesExactFuzzyMissingAndBlank() = runTest(testDispatcher) {
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockIngrDao.getAllSync()).thenReturn(
            listOf(
                Ingredient(id = 10L, name = "Lait demi-écrémé"),
                Ingredient(id = 20L, name = "Poivre noir")
            )
        )

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, null)

        assertThat(viewModel.findExistingIngredientIdByName("  lait demi-écrémé  ")).isEqualTo(10L)
        assertThat(viewModel.findExistingIngredientIdByName("Poivre")).isEqualTo(20L)
        assertThat(viewModel.findExistingIngredientIdByName("Mozzarella")).isNull()
        assertThat(viewModel.findExistingIngredientIdByName("   ")).isNull()
    }

    /**
     * Vérifie l'exposition en direct de `linkedIngredientsById` (avec et sans fiche `ON_DEMAND`)
     * ainsi que l'auto-liaison rétroactive dans `beautifyPersistedRecipeItems()`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testLinkedIngredientsLiveMapAndAutoLinkingOfLegacyRecipeItems() = runTest(testDispatcher) {
        val allIngredientsLive = MutableLiveData<List<Ingredient>>(emptyList())
        val mockRecipeShoppingDao = mock<com.chefinventory.app.dao.RecipeShoppingItemDao>()
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockIngrDao.getAll()).thenReturn(allIngredientsLive)
        whenever(mockRecipeShoppingDao.getAll()).thenReturn(MutableLiveData(emptyList()))

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, mockRecipeShoppingDao)
        val observedMaps = mutableListOf<Map<Long, Ingredient>>()
        viewModel.linkedIngredientsById.observeForever { observedMaps.add(it) }

        // 1. Cas sans aucun ingrédient en base -> map vide
        assertThat(observedMaps.last()).isEmpty()
        assertThat(ShoppingListViewModel.indexIngredientsById(null)).isEmpty()
        assertThat(ShoppingListViewModel.indexIngredientsById(emptyList())).isEmpty()

        // 2. Ajout et mise à jour live d'une fiche ON_DEMAND (marque + Bio + photo)
        val mozzaOnDemand = Ingredient(
            id = 301L,
            name = "Mozzarella",
            quantity = 0.0,
            unit = "boule",
            supplementalInfo = "Galbani • 125 g",
            imageUri = "content://photos/mozza.jpg",
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            isOrganic = true
        )
        allIngredientsLive.value = listOf(mozzaOnDemand)
        assertThat(observedMaps.last()[301L]).isEqualTo(mozzaOnDemand)

        val mozzaUpdated = mozzaOnDemand.copy(supplementalInfo = "Bufala • 150 g")
        allIngredientsLive.value = listOf(mozzaUpdated)
        assertThat(observedMaps.last()[301L]?.supplementalInfo).isEqualTo("Bufala • 150 g")

        // 3. Auto-liaison rétroactive : ligne legacy sans linkedIngredientId -> liée si ON_DEMAND existe,
        //    non liée si absent, et ligne déjà liée conservée intacte
        val unlinkedMatched = com.chefinventory.app.model.RecipeShoppingItem(
            id = 1L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "mozzarella",
            quantity = 1.0,
            unit = "boule",
            linkedIngredientId = null
        )
        val unlinkedNoMatch = com.chefinventory.app.model.RecipeShoppingItem(
            id = 2L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "coulis de tomates",
            quantity = 600.0,
            unit = "g",
            supplementalInfo = "Environ",
            linkedIngredientId = null
        )
        val alreadyLinked = com.chefinventory.app.model.RecipeShoppingItem(
            id = 3L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "mozzarella",
            quantity = 1.0,
            unit = "boule",
            linkedIngredientId = 301L
        )
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(mozzaUpdated))
        whenever(mockRecipeShoppingDao.getAllSync()).thenReturn(
            listOf(unlinkedMatched, unlinkedNoMatch, alreadyLinked)
        )

        viewModel.beautifyPersistedRecipeItems().join()

        val captor = argumentCaptor<List<com.chefinventory.app.model.RecipeShoppingItem>>()
        verify(mockRecipeShoppingDao, times(1)).insertAll(captor.capture())
        assertThat(captor.firstValue).containsExactly(unlinkedMatched.copy(linkedIngredientId = 301L))
    }

    /**
     * Vérifie les branches limites de [ShoppingListViewModel] :
     * - `outOfStockIngredients.value == null` et `recipeShoppingItems.value == null` lors du recalcul ;
     * - `hasAnyCheckedItems == true` uniquement grâce à un article recette coché (`hasCheckedStock == false`) ;
     * - exception [IllegalStateException] dans `ingredientDao.getAllSync()` durant `beautifyPersistedRecipeItems()`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testUninitializedLiveDataRecipeOnlyCheckedAndBeautifyIngredientDaoClosed() = runTest(testDispatcher) {
        val uninitializedOutOfStock = MutableLiveData<List<Ingredient>>()
        val uninitializedRecipeItems = MutableLiveData<List<com.chefinventory.app.model.RecipeShoppingItem>>()
        val mockRecipeShoppingDao = mock<com.chefinventory.app.dao.RecipeShoppingItemDao>()
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(uninitializedOutOfStock)
        whenever(mockIngrDao.getAll()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockRecipeShoppingDao.getAll()).thenReturn(uninitializedRecipeItems)

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, mockRecipeShoppingDao)
        viewModel.displayedIngredients.observeForever {}
        viewModel.hasAnyCheckedItems.observeForever {}

        // 1. Déclenchement avec outOfStockIngredients.value == null et recipeShoppingItems.value == null
        viewModel.clearCheckedItems().join()
        assertThat(viewModel.displayedIngredients.value).isEmpty()
        assertThat(viewModel.hasAnyCheckedItems.value).isFalse()

        // 2. Aucun article stock coché, mais un article recette acheté -> hasAnyCheckedItems = true
        val boughtRecipeItem = com.chefinventory.app.model.RecipeShoppingItem(
            id = 77L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "g de bœuf haché",
            quantity = 500.0,
            unit = null,
            isBought = true
        )
        uninitializedRecipeItems.value = listOf(boughtRecipeItem)
        assertThat(viewModel.hasAnyCheckedItems.value).isTrue()

        // 3. ingredientDao.getAllSync() lève IllegalStateException dans beautifyPersistedRecipeItems()
        whenever(mockRecipeShoppingDao.getAllSync()).thenReturn(listOf(boughtRecipeItem))
        whenever(mockIngrDao.getAllSync()).thenThrow(IllegalStateException("Database closed"))
        viewModel.beautifyPersistedRecipeItems().join()
        verify(mockRecipeShoppingDao, times(1)).insertAll(any())
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMarkItemBought_ClearsToBuyFlagAndRestoresItOnUncheckForOnDemand() = runTest(testDispatcher) {
        val milk = Ingredient(
            id = 88L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            packSize = 1.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = true
        )
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(MutableLiveData(listOf(milk)))
        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore)

        // 1. Achat -> quantité passe à 1.0 et toBuy repasse à false
        viewModel.markItemBought(milk, isBought = true).join()
        // 2. Décochage en session -> quantité revient à 0.0 et toBuy est restauré à true pour l'article ponctuel
        viewModel.markItemBought(milk.copy(quantity = 1.0, toBuy = false), isBought = false).join()

        // 3. Décochage d'un article ON_DEMAND dont originalQuantity était null -> toBuy restauré à true (L305)
        val nullQtyItem = Ingredient(
            id = 89L,
            name = "Basilic frais",
            quantity = null,
            packSize = 1.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = true
        )
        viewModel.markItemBought(nullQtyItem, isBought = true).join()
        viewModel.markItemBought(nullQtyItem.copy(quantity = 1.0, toBuy = false), isBought = false).join()

        // 4. Décochage d'un article ON_DEMAND dont originalQuantity était > 0 -> toBuy reste false (L305)
        val positiveOrigQtyItem = Ingredient(
            id = 90L,
            name = "Crème liquide",
            quantity = 1.0,
            packSize = 1.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = false
        )
        sessionStore.saveEntry(CheckedShoppingEntry(90L, 1.0, 2.0, 1))
        viewModel.markItemBought(positiveOrigQtyItem.copy(quantity = 2.0), isBought = false).join()

        val captor = argumentCaptor<Ingredient>()
        verify(mockIngrDao, times(5)).update(captor.capture())
        assertThat(captor.allValues[0].quantity).isEqualTo(1.0)
        assertThat(captor.allValues[0].toBuy).isFalse()
        assertThat(captor.allValues[1].quantity).isEqualTo(0.0)
        assertThat(captor.allValues[1].toBuy).isTrue()
        assertThat(captor.allValues[2].quantity).isEqualTo(1.0)
        assertThat(captor.allValues[2].toBuy).isFalse()
        assertThat(captor.allValues[3].quantity).isNull()
        assertThat(captor.allValues[3].toBuy).isTrue()
        assertThat(captor.allValues[4].quantity).isEqualTo(1.0)
        assertThat(captor.allValues[4].toBuy).isFalse()
    }

    @Test
    @CoveredRequirement("4.5.1.1")
    fun testRefreshPersistedCheckedItems_PurgesItemsThatBecameOutOfStockAgainAndKeepsItemsAtThreshold() = runTest(testDispatcher) {
        val outOfStockLiveData = MutableLiveData<List<Ingredient>>(emptyList())
        whenever(mockIngrDao.getOutOfStockIngredients()).thenReturn(outOfStockLiveData)

        val viewModel = ShoppingListViewModel(app, mockIngrDao, testDispatcher, sessionStore, null)
        viewModel.displayedIngredients.observeForever {}

        // 1. Sauce Tomate (PERMANENT, qty=1, seuil=1) : seuil atteint -> reste barré en session
        val tomatoSauceHealthy = Ingredient(
            id = 60L,
            name = "Sauce Tomate Petit Pot",
            quantity = 1.0,
            minThreshold = 1.0,
            packSize = 1.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.PERMANENT
        )
        // 2. Article PERMANENT dont l'utilisateur a relevé le seuil (qty=1 < seuil=2) -> doit être purgé
        val raisedThresholdItem = Ingredient(
            id = 61L,
            name = "Lait",
            quantity = 1.0,
            minThreshold = 2.0,
            packSize = 1.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.PERMANENT
        )
        // 3. Article ON_DEMAND redescendu à 0 avec toBuy = true -> doit être purgé
        val reflaggedOnDemand = Ingredient(
            id = 62L,
            name = "Skyr",
            quantity = 0.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = true
        )
        // 4. Article ON_DEMAND consommé jusqu'à 0 sans toBuy = true -> !isIngredientNeedingPurchase mais qty <= 0 -> purgé (L152 & L371)
        val consumedOnDemand = Ingredient(
            id = 63L,
            name = "Avocat",
            quantity = 0.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = false
        )
        // 5. Article ON_DEMAND avec toBuy = true mais déjà en stock (qty > 0) -> ne nécessite pas d'achat (L371)
        val stockedFlaggedOnDemand = Ingredient(
            id = 64L,
            name = "Burrata",
            quantity = 1.0,
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = true
        )

        sessionStore.saveEntry(CheckedShoppingEntry(60L, 0.0, 1.0, 1))
        sessionStore.saveEntry(CheckedShoppingEntry(61L, 0.0, 1.0, 1))
        sessionStore.saveEntry(CheckedShoppingEntry(62L, 0.0, 1.0, 1))
        sessionStore.saveEntry(CheckedShoppingEntry(63L, 0.0, 1.0, 1))
        whenever(mockIngrDao.getById(60L)).thenReturn(tomatoSauceHealthy)
        whenever(mockIngrDao.getById(61L)).thenReturn(raisedThresholdItem)
        whenever(mockIngrDao.getById(62L)).thenReturn(reflaggedOnDemand)
        whenever(mockIngrDao.getById(63L)).thenReturn(consumedOnDemand)

        viewModel.refreshPersistedCheckedItems().join()

        // Seul l'article ayant atteint son seuil reste barré ; les autres sont purgés du store
        assertThat(viewModel.checkedEntries.value?.keys).containsExactly(60L)
        assertThat(sessionStore.loadCheckedEntries().keys).containsExactly(60L)
        assertThat(ShoppingListViewModel.isIngredientNeedingPurchase(tomatoSauceHealthy)).isFalse()
        assertThat(ShoppingListViewModel.isIngredientNeedingPurchase(raisedThresholdItem)).isTrue()
        assertThat(ShoppingListViewModel.isIngredientNeedingPurchase(reflaggedOnDemand)).isTrue()
        assertThat(ShoppingListViewModel.isIngredientNeedingPurchase(consumedOnDemand)).isFalse()
        assertThat(ShoppingListViewModel.isIngredientNeedingPurchase(stockedFlaggedOnDemand)).isFalse()
    }
}
