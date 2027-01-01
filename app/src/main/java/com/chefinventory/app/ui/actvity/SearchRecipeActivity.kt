package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.databinding.ActivitySearchRecipeBinding
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.ui.adapter.RecipeAdapter
import com.chefinventory.app.ui.viewmodel.SearchRecipeViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TextNormalizer
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager

/**
 * Activity allowing instant search across recipes by title or ingredient name,
 * with Edge-to-Edge system bar inset handling.
 */
class SearchRecipeActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySearchRecipeBinding
    private lateinit var recipeAdapter: RecipeAdapter

    private var allRecipesList: List<RecipeWithIngredients> = emptyList()

    private val viewModel: SearchRecipeViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    /**
     * Initializes Edge-to-Edge insets, toolbar, recipe search field, and results list.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchRecipeBinding.inflate(layoutInflater)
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
        supportActionBar?.title = getString(R.string.search_recipe_title)
        LogManager.i(TAG, TraceMessages.SearchRecipe.SCREEN_OPENED)

        setupRecipeRecyclerView()
        setupSearchFilter()
        observeViewModel()
    }

    /**
     * Configures the search results RecyclerView and click navigation to [EditRecipeActivity].
     */
    private fun setupRecipeRecyclerView() {
        recipeAdapter = RecipeAdapter { recipe ->
            LogManager.i(TAG, TraceMessages.SearchRecipe.openingRecipe(recipe.id))
            val intent = Intent(this, EditRecipeActivity::class.java).apply {
                putExtra(EditRecipeActivity.EXTRA_RECIPE_ID, recipe.id)
            }
            startActivity(intent)
        }
        binding.rvSearchResults.layoutManager = LinearLayoutManager(this)
        binding.rvSearchResults.adapter = recipeAdapter
    }

    /**
     * Wires the search input field to filter recipes on each text change.
     */
    private fun setupSearchFilter() {
        binding.etSearchStock.doAfterTextChanged { text ->
            onSearchQueryChanged(text)
        }
    }

    internal fun onSearchQueryChanged(text: CharSequence?) {
        filterRecipes(text?.toString().orEmpty())
    }

    /**
     * Filters [allRecipesList] by title or ingredient name and updates the list and empty state.
     *
     * @param query Raw user query string.
     */
    private fun filterRecipes(query: String) {
        val cleanQuery = TextNormalizer.stripAccents(query)
        val filtered = filterRecipesByQuery(allRecipesList, query)

        recipeAdapter.submitList(filtered)
        binding.tvNoResults.visibility = if (cleanQuery.isNotBlank() && filtered.isEmpty()) {
            View.VISIBLE
        } else {
            View.GONE
        }
    }

    /**
     * Observes recipes with ingredients from the ViewModel and refreshes the filtered list.
     */
    private fun observeViewModel() {
        viewModel.recipesWithIngredients.observe(this) { recipesWithIngr ->
            allRecipesList = recipesWithIngr ?: emptyList()
            filterRecipes(binding.etSearchStock.text.toString())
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
        private const val TAG = "SearchRecipeActivity"

        fun createIntent(context: Context): Intent =
            Intent(context, SearchRecipeActivity::class.java)

        internal fun filterRecipesByQuery(
            recipes: List<RecipeWithIngredients>,
            query: String?
        ): List<Recipe> {
            val cleanQuery = TextNormalizer.stripAccents(query.orEmpty())
            if (cleanQuery.isBlank()) {
                return emptyList()
            }
            return recipes.filter { item ->
                val titleMatch = TextNormalizer.stripAccents(item.recipe.title).contains(cleanQuery)
                val ingrMatch = item.ingredients.any {
                    TextNormalizer.stripAccents(it.ingredientName).contains(cleanQuery)
                }
                titleMatch || ingrMatch
            }.map { it.recipe }
        }
    }
}
