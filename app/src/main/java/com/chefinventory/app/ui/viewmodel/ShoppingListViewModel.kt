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
import com.chefinventory.app.utils.MatchRecipeInventoryEngine
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import com.chefinventory.app.utils.RecipeShoppingPlanner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    private val allIngredientsSource: LiveData<List<Ingredient>>? = ingredientDao.getAll()

    private val linkedIngredientsByIdState = MediatorLiveData<Map<Long, Ingredient>>()
    val linkedIngredientsById: LiveData<Map<Long, Ingredient>> = linkedIngredientsByIdState

    private val hasAnyCheckedItemsState = MediatorLiveData<Boolean>()
    val hasAnyCheckedItems: LiveData<Boolean> = hasAnyCheckedItemsState

    init {
        val outOfStockSource: LiveData<List<Ingredient>>? = outOfStockIngredients
        if (outOfStockSource != null) {
            displayedIngredientsState.addSource(outOfStockSource) { recomputeDisplayedIngredients() }
        }
        displayedIngredientsState.addSource(checkedIngredientsState) { recomputeDisplayedIngredients() }

        val ingredientsLive = allIngredientsSource
        if (ingredientsLive != null) {
            linkedIngredientsByIdState.addSource(ingredientsLive) { ingredients ->
                linkedIngredientsByIdState.value = indexIngredientsById(ingredients)
            }
        } else {
            linkedIngredientsByIdState.value = emptyMap()
        }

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
            val persisted = try {
                dao.getAllSync()
            } catch (_: IllegalStateException) {
                return@launch
            }
            if (persisted.isEmpty()) {
                return@launch
            }
            val rawIngredients: List<Ingredient>? = try {
                ingredientDao.getAllSync()
            } catch (_: IllegalStateException) {
                emptyList()
            }
            val allIngredients = if (rawIngredients != null) {
                rawIngredients
            } else {
                emptyList()
            }
            val units = RecipeShoppingBeautifier.loadCulinaryUnits(getApplication())
            val updated = mutableListOf<RecipeShoppingItem>()
            for (item in persisted) {
                val cleaned = RecipeShoppingBeautifier.beautify(item, units)
                val linked = if (cleaned.linkedIngredientId == null && allIngredients.isNotEmpty()) {
                    val matched = RecipeShoppingPlanner.findMatchingOnDemandIngredient(
                        ingredientName = cleaned.ingredientName,
                        pantryIngredients = allIngredients
                    )
                    if (matched != null) {
                        cleaned.copy(linkedIngredientId = matched.id)
                    } else {
                        cleaned
                    }
                } else {
                    cleaned
                }
                if (linked != item) {
                    updated.add(linked)
                }
            }
            if (updated.isNotEmpty()) {
                dao.insertAll(updated)
            }
        }

    /**
     * Recherche un ingrédient existant dans le garde-manger correspondant à [ingredientName]
     * (correspondance exacte prioritaire, puis correspondance métier [MatchRecipeInventoryEngine]).
     *
     * @param ingredientName Nom de l'ingrédient recherché (ex. issu d'un [RecipeShoppingItem]).
     * @return L'identifiant de l'[Ingredient] trouvé, ou `null` s'il n'existe pas encore en base.
     */
    suspend fun findExistingIngredientIdByName(ingredientName: String): Long? {
        val cleanTarget = ingredientName.trim()
        if (cleanTarget.isEmpty()) {
            return null
        }
        return withContext(ioDispatcher) {
            val allIngredients = ingredientDao.getAllSync()
            val exactMatch = allIngredients.firstOrNull { it.name.trim().equals(cleanTarget, ignoreCase = true) }
            if (exactMatch != null) {
                return@withContext exactMatch.id
            }
            val fuzzyMatch = allIngredients.firstOrNull {
                MatchRecipeInventoryEngine.matchesIngredientName(
                    pantryName = it.name,
                    recipeIngredientName = cleanTarget
                )
            }
            if (fuzzyMatch != null) {
                fuzzyMatch.id
            } else {
                null
            }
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

        /**
         * Indique si un ingrédient de réassort est actuellement coché/acheté (donc grisé en liste de courses).
         *
         * @param ingredient Ingrédient évalué.
         * @param checkedIds Identifiants cochés dans la session de courses en cours.
         * @return `true` si l'ingrédient est coché ou déjà reconstitué au-dessus de son seuil, `false` sinon.
         */
        fun isIngredientCheckedOrBought(ingredient: Ingredient, checkedIds: Set<Long>): Boolean {
            if (ingredient.id in checkedIds) {
                return true
            }
            return ShoppingListAdapter.isItemBought(ingredient.effectiveQuantity, ingredient.effectiveMinThreshold)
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
            val checkedIds = checkedIngredients.keys
            return merged.values.sortedWith(
                compareBy<Ingredient>(
                    { isIngredientCheckedOrBought(it, checkedIds) },
                    { it.category.orEmpty().lowercase(Locale.ROOT) },
                    { it.name.lowercase(Locale.ROOT) },
                    { it.id }
                )
            )
        }

        /**
         * Indexe une liste d'[Ingredient] par son identifiant unique afin d'enrichir en O(1)
         * les articles de recettes liés à une fiche `ON_DEMAND`.
         *
         * @param ingredients Liste des ingrédients issus du garde-manger, ou `null`.
         * @return Une map `id -> Ingredient`.
         */
        fun indexIngredientsById(ingredients: List<Ingredient>?): Map<Long, Ingredient> {
            if (ingredients.isNullOrEmpty()) {
                return emptyMap()
            }
            val map = LinkedHashMap<Long, Ingredient>(ingredients.size)
            for (ingredient in ingredients) {
                map[ingredient.id] = ingredient
            }
            return map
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
