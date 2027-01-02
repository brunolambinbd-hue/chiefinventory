package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.CheckedShoppingEntry
import com.chefinventory.app.databinding.ActivityShoppingListBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.ui.adapter.RecipeShoppingItemAdapter
import com.chefinventory.app.ui.adapter.ShoppingListAdapter
import com.chefinventory.app.ui.viewmodel.ShoppingListViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.launch

class ShoppingListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShoppingListBinding
    private val viewModel: ShoppingListViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }
    private lateinit var unboughtStockAdapter: ShoppingListAdapter
    private lateinit var unboughtRecipeAdapter: RecipeShoppingItemAdapter
    private lateinit var boughtStockAdapter: ShoppingListAdapter
    private lateinit var boughtRecipeAdapter: RecipeShoppingItemAdapter
    private var latestStockItems: List<Ingredient> = emptyList()
    private var latestRecipeItems: List<RecipeShoppingItem> = emptyList()
    private var latestCheckedEntries: Map<Long, CheckedShoppingEntry> = emptyMap()
    private var hasCheckedItems: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShoppingListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        LogManager.i(TAG, TraceMessages.ShoppingList.SCREEN_OPENED)

        unboughtStockAdapter = createStockAdapter()
        unboughtRecipeAdapter = createRecipeAdapter()
        boughtStockAdapter = createStockAdapter()
        boughtRecipeAdapter = createRecipeAdapter()
        binding.rvShoppingList.adapter = ConcatAdapter(
            unboughtStockAdapter,
            unboughtRecipeAdapter,
            boughtStockAdapter,
            boughtRecipeAdapter
        )

        viewModel.checkedEntries.observe(this) { entries ->
            latestCheckedEntries = entries ?: emptyMap()
            unboughtStockAdapter.setCheckedEntries(latestCheckedEntries)
            boughtStockAdapter.setCheckedEntries(latestCheckedEntries)
            submitStockLists()
        }

        viewModel.hasAnyCheckedItems.observe(this) { nowHasChecked ->
            val checked = nowHasChecked == true
            if (hasCheckedItems != checked) {
                hasCheckedItems = checked
                invalidateOptionsMenu()
            }
        }

        viewModel.displayedIngredients.observe(this) { ingredients ->
            latestStockItems = ingredients ?: emptyList()
            submitStockLists()
            updateEmptyStateVisibility()
        }

        viewModel.recipeShoppingItems.observe(this) { items ->
            latestRecipeItems = items ?: emptyList()
            submitRecipeLists()
            updateEmptyStateVisibility()
        }

        viewModel.linkedIngredientsById.observe(this) { ingredientsById ->
            val map = ingredientsById ?: emptyMap()
            unboughtRecipeAdapter.setLinkedIngredients(map)
            boughtRecipeAdapter.setLinkedIngredients(map)
        }

        viewModel.beautifyPersistedRecipeItems()
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPersistedCheckedItems()
    }

    /**
     * Crée un [ShoppingListAdapter] configuré avec les callbacks de réassort, d'édition et de photo.
     *
     * @return Une instance de [ShoppingListAdapter] prête à être attachée au [ConcatAdapter].
     */
    private fun createStockAdapter(): ShoppingListAdapter {
        return ShoppingListAdapter(
            onItemBoughtChanged = { ingredient, isBought ->
                LogManager.i(TAG, TraceMessages.ShoppingList.stockItemToggled(ingredient.id, isBought))
                viewModel.markItemBought(ingredient, isBought)
            },
            onIngredientClick = { ingredient -> openIngredientDetail(ingredient.id) },
            onPhotoClick = { ingredient -> openIngredientPhoto(ingredient) }
        )
    }

    /**
     * Crée un [RecipeShoppingItemAdapter] configuré avec les callbacks recette, ingrédient, photo et coche.
     *
     * @return Une instance de [RecipeShoppingItemAdapter] prête à être attachée au [ConcatAdapter].
     */
    private fun createRecipeAdapter(): RecipeShoppingItemAdapter {
        return RecipeShoppingItemAdapter(
            onRecipeClick = { item -> openRecipeDetail(item.recipeId) },
            onIngredientClick = { item -> openRecipeIngredientDetail(item) },
            onPhotoClick = { ingredient -> openIngredientPhoto(ingredient) },
            onItemBoughtChanged = { item, isBought ->
                LogManager.i(TAG, TraceMessages.ShoppingList.recipeItemToggled(item.id, isBought))
                viewModel.markRecipeItemBought(item, isBought)
            }
        )
    }

    /**
     * Répartit les ingrédients de réassort entre le haut de liste (encore à acheter)
     * et le bas de liste (cochés/grisés).
     */
    private fun submitStockLists() {
        val (unbought, bought) = partitionStockItems(latestStockItems, latestCheckedEntries.keys)
        unboughtStockAdapter.submitList(unbought)
        boughtStockAdapter.submitList(bought)
    }

    /**
     * Répartit les ingrédients de recettes entre le haut de liste (encore à acheter)
     * et le bas de liste (cochés/grisés).
     */
    private fun submitRecipeLists() {
        val (unbought, bought) = partitionRecipeItems(latestRecipeItems)
        unboughtRecipeAdapter.submitList(unbought)
        boughtRecipeAdapter.submitList(bought)
    }

    private fun updateEmptyStateVisibility() {
        val isEmpty = latestStockItems.isEmpty() && latestRecipeItems.isEmpty()
        binding.tvEmptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvShoppingList.visibility = if (isEmpty) View.GONE else View.VISIBLE
    }

    /**
     * Ouvre la fiche de la recette correspondant à [recipeId] dans [EditRecipeActivity].
     *
     * @param recipeId Identifiant unique de la recette à ouvrir.
     */
    internal fun openRecipeDetail(recipeId: Long) {
        LogManager.i(TAG, TraceMessages.ShoppingList.openingRecipe(recipeId))
        val intent = Intent(this, EditRecipeActivity::class.java).apply {
            putExtra(EditRecipeActivity.EXTRA_RECIPE_ID, recipeId)
        }
        startActivity(intent)
    }

    /**
     * Ouvre directement la fiche d'un ingrédient existant dans [EditIngredientActivity].
     *
     * @param ingredientId Identifiant unique de l'ingrédient en base.
     */
    internal fun openIngredientDetail(ingredientId: Long) {
        LogManager.i(TAG, TraceMessages.ShoppingList.openingIngredient(ingredientId))
        val intent = Intent(this, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, ingredientId)
        }
        startActivity(intent)
    }

    /**
     * Ouvre la photo d'un ingrédient (stock permanent ou fiche `ON_DEMAND` liée) en plein écran.
     *
     * @param ingredient Ingrédient dont la photo doit être affichée.
     */
    internal fun openIngredientPhoto(ingredient: Ingredient) {
        val rawUri = ingredient.imageUri
        if (rawUri == null || rawUri.isBlank()) {
            LogManager.w(TAG, TraceMessages.ShoppingList.PHOTO_SKIPPED_EMPTY_URI)
            return
        }
        startActivity(
            FullScreenImageActivity.createIngredientIntent(
                context = this,
                ingredient = ingredient,
                imageUri = rawUri
            )
        )
    }

    /**
     * Ouvre la fiche d'un ingrédient issu d'une recette : directement via `linkedIngredientId` s'il est lié,
     * sinon en modification s'il existe déjà dans le stock, sinon en création pré-remplie (nom, quantité, unité).
     *
     * @param item Article de recette sur lequel l'utilisateur a cliqué.
     */
    internal fun openRecipeIngredientDetail(item: RecipeShoppingItem) {
        val linkedId = item.linkedIngredientId
        if (linkedId != null) {
            openIngredientDetail(linkedId)
            return
        }
        lifecycleScope.launch {
            val existingId = viewModel.findExistingIngredientIdByName(item.ingredientName)
            startActivity(buildRecipeIngredientIntent(item, existingId))
        }
    }

    /**
     * Construit l'[Intent] vers [EditIngredientActivity] pour un [RecipeShoppingItem]
     * selon qu'un ingrédient correspondant existe déjà (`existingIngredientId != null`) ou non.
     *
     * @param item Article de recette embelli.
     * @param existingIngredientId Identifiant d'un ingrédient existant en base, ou `null` pour une création pré-remplie.
     * @return L'[Intent] configuré vers [EditIngredientActivity].
     */
    internal fun buildRecipeIngredientIntent(item: RecipeShoppingItem, existingIngredientId: Long?): Intent {
        return Intent(this, EditIngredientActivity::class.java).apply {
            if (existingIngredientId != null) {
                putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, existingIngredientId)
            } else {
                putExtra(EditIngredientActivity.EXTRA_NAME, item.ingredientName)
                val qty = item.quantity
                if (qty != null && qty > 0.0) {
                    putExtra(EditIngredientActivity.EXTRA_QTY, qty)
                }
                val unit = item.unit
                if (!unit.isNullOrBlank()) {
                    putExtra(EditIngredientActivity.EXTRA_UNIT, unit.trim())
                }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.shopping_list_menu, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_clear_checked)?.isVisible = hasCheckedItems
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            android.R.id.home -> {
                finish()
                true
            }
            R.id.action_clear_checked -> {
                LogManager.i(TAG, TraceMessages.ShoppingList.CLEARING_CHECKED_ITEMS)
                viewModel.clearCheckedItems()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {
        private const val TAG = "ShoppingListActivity"

        fun createIntent(context: Context): Intent =
            Intent(context, ShoppingListActivity::class.java)
        /**
         * Sépare les ingrédients de réassort entre articles encore à acheter (`first`)
         * et articles cochés/grisés à déplacer en bas de liste (`second`).
         *
         * @param items Liste triée des ingrédients de réassort.
         * @param checkedIds Identifiants des ingrédients cochés dans la session de courses en cours.
         * @return Paire `(àAcheter, achetésGrisés)`.
         */
        fun partitionStockItems(
            items: List<Ingredient>,
            checkedIds: Set<Long>
        ): Pair<List<Ingredient>, List<Ingredient>> {
            val unbought = mutableListOf<Ingredient>()
            val bought = mutableListOf<Ingredient>()
            for (item in items) {
                if (ShoppingListViewModel.isIngredientCheckedOrBought(item, checkedIds)) {
                    bought.add(item)
                } else {
                    unbought.add(item)
                }
            }
            return unbought to bought
        }

        /**
         * Sépare les ingrédients de recettes entre articles encore à acheter (`first`)
         * et articles cochés/grisés à déplacer en bas de liste (`second`).
         *
         * @param items Liste des ingrédients de recettes.
         * @return Paire `(àAcheter, achetésGrisés)`.
         */
        fun partitionRecipeItems(
            items: List<RecipeShoppingItem>
        ): Pair<List<RecipeShoppingItem>, List<RecipeShoppingItem>> {
            val unbought = mutableListOf<RecipeShoppingItem>()
            val bought = mutableListOf<RecipeShoppingItem>()
            for (item in items) {
                if (item.isBought) {
                    bought.add(item)
                } else {
                    unbought.add(item)
                }
            }
            return unbought to bought
        }
    }
}
