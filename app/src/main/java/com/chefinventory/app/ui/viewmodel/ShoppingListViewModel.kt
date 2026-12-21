package com.chefinventory.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.RecipeShoppingItemDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.CheckedShoppingEntry
import com.chefinventory.app.data.ShoppingSessionStore
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.effectiveMinThreshold
import com.chefinventory.app.model.effectivePackSize
import com.chefinventory.app.model.effectiveQuantity
import com.chefinventory.app.ui.adapter.ShoppingListAdapter
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.ceil

class ShoppingListViewModel(
    application: Application,
    private val ingredientDao: IngredientDao = AppDatabase.getDatabase(application).ingredientDao(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val sessionStore: ShoppingSessionStore = ShoppingSessionStore(application),
    private val recipeShoppingItemDao: RecipeShoppingItemDao? = AppDatabase.getDatabase(application).recipeShoppingItemDao()
) : AndroidViewModel(application) {

    val outOfStockIngredients: LiveData<List<Ingredient>> = ingredientDao.getOutOfStockIngredients()

    private val checkedEntriesState = MutableLiveData<Map<Long, CheckedShoppingEntry>>(emptyMap())
    val checkedEntries: LiveData<Map<Long, CheckedShoppingEntry>> = checkedEntriesState

    private val checkedIngredientsState = MutableLiveData<Map<Long, Ingredient>>(emptyMap())

    private val displayedIngredientsState = MediatorLiveData<List<Ingredient>>()
    val displayedIngredients: LiveData<List<Ingredient>> = displayedIngredientsState

    val recipeShoppingItems: LiveData<List<RecipeShoppingItem>> =
        recipeShoppingItemDao?.getAll() ?: MutableLiveData(emptyList())

    private val hasAnyCheckedItemsState = MediatorLiveData<Boolean>()
    val hasAnyCheckedItems: LiveData<Boolean> = hasAnyCheckedItemsState

    init {
        val outOfStockSource: LiveData<List<Ingredient>>? = outOfStockIngredients
        if (outOfStockSource != null) {
            displayedIngredientsState.addSource(outOfStockSource) { recomputeDisplayedIngredients() }
        }
        displayedIngredientsState.addSource(checkedIngredientsState) { recomputeDisplayedIngredients() }

        hasAnyCheckedItemsState.addSource(checkedEntriesState) { recomputeHasAnyCheckedItems() }
        hasAnyCheckedItemsState.addSource(recipeShoppingItems) { recomputeHasAnyCheckedItems() }
    }

    private fun recomputeDisplayedIngredients() {
        val outOfStock = outOfStockIngredients.value.orEmpty()
        val checked = checkedIngredientsState.value.orEmpty()
        displayedIngredientsState.value = mergeDisplayedIngredients(outOfStock, checked)
    }

    private fun recomputeHasAnyCheckedItems() {
        val hasCheckedStock = !checkedEntriesState.value.isNullOrEmpty()
        val hasCheckedRecipe = recipeShoppingItems.value.orEmpty().any { it.isBought }
        hasAnyCheckedItemsState.value = hasCheckedStock || hasCheckedRecipe
    }

    /**
     * Recharge les articles barrés persistés lors de la session de courses en cours.
     * Purge automatiquement les entrées correspondant à des ingrédients supprimés depuis.
     */
    fun refreshPersistedCheckedItems(): Job =
        viewModelScope.launch(ioDispatcher) {
            val persisted = sessionStore.loadCheckedEntries()
            if (persisted.isEmpty()) {
                checkedEntriesState.postValue(emptyMap())
                checkedIngredientsState.postValue(emptyMap())
                return@launch
            }

            val validEntries = LinkedHashMap<Long, CheckedShoppingEntry>()
            val loadedIngredients = LinkedHashMap<Long, Ingredient>()
            for ((id, entry) in persisted) {
                val ingredient = ingredientDao.getById(id)
                if (ingredient != null) {
                    validEntries[id] = entry
                    loadedIngredients[id] = ingredient
                } else {
                    sessionStore.removeEntry(id)
                }
            }
            checkedEntriesState.postValue(validEntries)
            checkedIngredientsState.postValue(loadedIngredients)
        }

    /**
     * Embellit les articles de recettes déjà persistés en base (`recipe_shopping_items`)
     * via [RecipeShoppingBeautifier] et ne met à jour Room que pour les lignes effectivement modifiées.
     *
     * @return Le [Job] coroutine exécutant le nettoyage en arrière-plan.
     */
    fun beautifyPersistedRecipeItems(): Job =
        viewModelScope.launch(ioDispatcher) {
            val dao = recipeShoppingItemDao
            if (dao == null) {
                return@launch
            }
            val persisted = dao.getAllSync()
            if (persisted.isEmpty()) {
                return@launch
            }
            val units = RecipeShoppingBeautifier.loadCulinaryUnits(getApplication())
            val updated = mutableListOf<RecipeShoppingItem>()
            for (item in persisted) {
                val cleaned = RecipeShoppingBeautifier.beautify(item, units)
                if (cleaned != item) {
                    updated.add(cleaned)
                }
            }
            if (updated.isNotEmpty()) {
                dao.insertAll(updated)
            }
        }

    fun markItemBought(ingredient: Ingredient, isBought: Boolean): Job =
        viewModelScope.launch(ioDispatcher) {
            val currentEntries = checkedEntriesState.value.orEmpty().toMutableMap()
            val currentCheckedIngredients = checkedIngredientsState.value.orEmpty().toMutableMap()

            if (isBought) {
                val (numPacks, qtyToBuy) = calculateShoppingPurchase(ingredient)
                val existingEntry = currentEntries[ingredient.id]
                val originalQty = if (existingEntry != null) {
                    existingEntry.originalQuantity
                } else {
                    ingredient.quantity
                }
                val newQty = ingredient.effectiveQuantity + qtyToBuy
                val updatedIngredient = ingredient.copy(quantity = newQty)
                val entry = CheckedShoppingEntry(
                    ingredientId = ingredient.id,
                    originalQuantity = originalQty,
                    boughtQuantityToDisplay = qtyToBuy,
                    boughtNumPacksToDisplay = numPacks
                )

                sessionStore.saveEntry(entry)
                ingredientDao.update(updatedIngredient)

                currentEntries[ingredient.id] = entry
                currentCheckedIngredients[ingredient.id] = updatedIngredient
                checkedEntriesState.postValue(currentEntries)
                checkedIngredientsState.postValue(currentCheckedIngredients)
            } else {
                val existingEntry = currentEntries.remove(ingredient.id)
                    ?: sessionStore.loadCheckedEntries()[ingredient.id]
                currentCheckedIngredients.remove(ingredient.id)
                sessionStore.removeEntry(ingredient.id)

                val restoredQty = if (existingEntry != null) {
                    existingEntry.originalQuantity
                } else {
                    0.0
                }
                ingredientDao.update(ingredient.copy(quantity = restoredQty))

                checkedEntriesState.postValue(currentEntries)
                checkedIngredientsState.postValue(currentCheckedIngredients)
            }
        }

    fun markRecipeItemBought(item: RecipeShoppingItem, isBought: Boolean): Job =
        viewModelScope.launch(ioDispatcher) {
            recipeShoppingItemDao?.updateBought(item.id, isBought)
        }

    /**
     * Efface tous les articles barrés de la feuille de courses en cours (stock + recettes).
     */
    fun clearCheckedItems(): Job {
        sessionStore.clearAll()
        checkedEntriesState.value = emptyMap()
        checkedIngredientsState.value = emptyMap()
        return viewModelScope.launch(ioDispatcher) {
            recipeShoppingItemDao?.deleteBought()
        }
    }

    companion object {
        fun calculateShoppingPurchase(ingredient: Ingredient): Pair<Int, Double> {
            val currentQty = ingredient.effectiveQuantity
            val targetThreshold = ingredient.effectiveMinThreshold
            val packSize = ingredient.effectivePackSize
            val netMissing = ShoppingListAdapter.calculateNetMissing(currentQty, targetThreshold)
            val numPacks = ceil(netMissing / packSize).toInt().coerceAtLeast(1)
            val qtyToBuy = numPacks * packSize
            return numPacks to qtyToBuy
        }

        fun mergeDisplayedIngredients(
            outOfStock: List<Ingredient>,
            checkedIngredients: Map<Long, Ingredient>
        ): List<Ingredient> {
            val merged = LinkedHashMap<Long, Ingredient>(outOfStock.size + checkedIngredients.size)
            for (item in outOfStock) {
                merged[item.id] = item
            }
            for ((id, item) in checkedIngredients) {
                merged[id] = item
            }
            return merged.values.sortedWith(
                compareBy<Ingredient>(
                    { it.category.orEmpty().lowercase(Locale.ROOT) },
                    { it.name.lowercase(Locale.ROOT) },
                    { it.id }
                )
            )
        }

        fun calculateBoughtQuantity(currentQty: Double?, packSize: Double, isBought: Boolean): Double {
            val pack = if (packSize > 0.0) {
                packSize
            } else {
                1.0
            }

            val current = if (currentQty != null) {
                currentQty
            } else {
                0.0
            }

            if (isBought) {
                return current + pack
            } else {
                return 0.0
            }
        }
    }
}
