package com.chefinventory.app.ui.actvity

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ConcatAdapter
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityShoppingListBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.ui.adapter.RecipeShoppingItemAdapter
import com.chefinventory.app.ui.adapter.ShoppingListAdapter
import com.chefinventory.app.ui.viewmodel.ShoppingListViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory

class ShoppingListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShoppingListBinding
    private val viewModel: ShoppingListViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }
    private lateinit var stockAdapter: ShoppingListAdapter
    private lateinit var recipeAdapter: RecipeShoppingItemAdapter
    private var latestStockItems: List<Ingredient> = emptyList()
    private var latestRecipeItems: List<RecipeShoppingItem> = emptyList()
    private var hasCheckedItems: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShoppingListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        stockAdapter = ShoppingListAdapter(
            onItemBoughtChanged = { ingredient, isBought ->
                viewModel.markItemBought(ingredient, isBought)
            },
            onPhotoClick = { ingredient ->
                val uri = ingredient.imageUri?.takeIf { it.isNotBlank() } ?: return@ShoppingListAdapter
                val intent = android.content.Intent(this, FullScreenImageActivity::class.java).apply {
                    putExtra(FullScreenImageActivity.EXTRA_IMAGE_URI, uri)
                    putExtra(FullScreenImageActivity.EXTRA_TITLE, ingredient.name)
                }
                startActivity(intent)
            }
        )
        recipeAdapter = RecipeShoppingItemAdapter { item, isBought ->
            viewModel.markRecipeItemBought(item, isBought)
        }
        binding.rvShoppingList.adapter = ConcatAdapter(stockAdapter, recipeAdapter)

        viewModel.checkedEntries.observe(this) { entries ->
            stockAdapter.setCheckedEntries(entries)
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
            stockAdapter.submitList(latestStockItems)
            updateEmptyStateVisibility()
        }

        viewModel.recipeShoppingItems.observe(this) { items ->
            latestRecipeItems = items ?: emptyList()
            recipeAdapter.submitList(latestRecipeItems)
            updateEmptyStateVisibility()
        }

        viewModel.refreshPersistedCheckedItems()
        viewModel.beautifyPersistedRecipeItems()
    }

    private fun updateEmptyStateVisibility() {
        val isEmpty = latestStockItems.isEmpty() && latestRecipeItems.isEmpty()
        binding.tvEmptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
        binding.rvShoppingList.visibility = if (isEmpty) View.GONE else View.VISIBLE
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
                viewModel.clearCheckedItems()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }
}
