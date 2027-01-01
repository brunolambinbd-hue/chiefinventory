package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityRecipeListBinding
import com.chefinventory.app.ui.adapter.RecipeAdapter
import com.chefinventory.app.ui.viewmodel.RecipeViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager

/**
 * Activity displaying the full list of recipes (or a single recipe category),
 * with live text search and Edge-to-Edge system bar inset handling.
 */
class RecipeListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecipeListBinding
    private lateinit var adapter: RecipeAdapter

    private val viewModel: RecipeViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    /**
     * Initializes Edge-to-Edge insets, toolbar, recipe list, search filter, and creation FAB.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNightMode
            isAppearanceLightNavigationBars = !isNightMode
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val rawCategoryId = intent.getLongExtra(EXTRA_CATEGORY_ID, ALL_CATEGORIES_ID)
        val rawCategoryName = intent.getStringExtra(EXTRA_CATEGORY_NAME)
        val hasCategoryName = !rawCategoryName.isNullOrBlank()
        if (rawCategoryId != ALL_CATEGORIES_ID && !hasCategoryName) {
            LogManager.w(TAG, TraceMessages.RecipeList.categoryNameMissing(rawCategoryId))
        }

        val effectiveCategoryId = resolveEffectiveCategoryId(rawCategoryId, rawCategoryName)
        supportActionBar?.title = resolveHeaderTitle(
            categoryId = rawCategoryId,
            categoryName = rawCategoryName,
            defaultTitle = getString(R.string.recipe_list_title_all)
        )
        LogManager.i(TAG, TraceMessages.RecipeList.screenOpened(effectiveCategoryId, hasCategoryName))
        viewModel.setCategoryId(effectiveCategoryId)

        setupRecyclerView()
        setupSearch()
        observeViewModel()

        binding.fabAddRecipe.setOnClickListener {
            LogManager.i(TAG, TraceMessages.RecipeList.CREATING_NEW_RECIPE)
            startActivity(Intent(this, EditRecipeActivity::class.java))
        }
    }

    /**
     * Wires the search input field to update the ViewModel query.
     */
    private fun setupSearch() {
        binding.etSearchRecipe.doAfterTextChanged { text ->
            onSearchTextChanged(text)
        }
    }

    internal fun onSearchTextChanged(text: CharSequence?) {
        viewModel.setSearchQuery(text?.toString().orEmpty())
    }

    /**
     * Configures the RecyclerView and item click navigation to [EditRecipeActivity].
     */
    private fun setupRecyclerView() {
        adapter = RecipeAdapter { recipe ->
            LogManager.i(TAG, TraceMessages.RecipeList.openingRecipe(recipe.id))
            val intent = Intent(this, EditRecipeActivity::class.java).apply {
                putExtra(EditRecipeActivity.EXTRA_RECIPE_ID, recipe.id)
            }
            startActivity(intent)
        }
        binding.rvRecipeList.layoutManager = LinearLayoutManager(this)
        binding.rvRecipeList.adapter = adapter
    }

    /**
     * Observes the recipe list LiveData and submits updates to the adapter.
     */
    private fun observeViewModel() {
        viewModel.recipes.observe(this) { recipes ->
            adapter.submitList(recipes)
        }
    }

    /**
     * Handles toolbar Up navigation.
     *
     * @param item Selected menu item.
     * @return `true` if handled, otherwise delegates to superclass.
     */
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "RecipeListActivity"
        const val ALL_CATEGORIES_ID: Long = -1L

        // Constantes conservées pour la compatibilité avec le reste du projet
        const val EXTRA_CATEGORY_ID: String = "category_id"
        const val EXTRA_CATEGORY_NAME: String = "category_name"

        fun createAllRecipesIntent(context: Context): Intent =
            Intent(context, RecipeListActivity::class.java)

        fun createCategoryIntent(
            context: Context,
            categoryId: Long,
            categoryName: String
        ): Intent = Intent(context, RecipeListActivity::class.java).apply {
            putExtra(EXTRA_CATEGORY_ID, categoryId)
            putExtra(EXTRA_CATEGORY_NAME, categoryName)
        }

        internal fun resolveEffectiveCategoryId(categoryId: Long, categoryName: String?): Long =
            if (categoryId != ALL_CATEGORIES_ID && !categoryName.isNullOrBlank()) {
                categoryId
            } else {
                ALL_CATEGORIES_ID
            }

        internal fun resolveHeaderTitle(
            categoryId: Long,
            categoryName: String?,
            defaultTitle: String
        ): String =
            if (categoryId != ALL_CATEGORIES_ID && !categoryName.isNullOrBlank()) {
                categoryName.trim()
            } else {
                defaultTitle
            }
    }
}
