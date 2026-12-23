package com.chefinventory.app.ui.actvity

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.MenuItem
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.databinding.ActivitySearchRecipeBinding
import com.chefinventory.app.ui.adapter.RecipeAdapter
import com.chefinventory.app.ui.viewmodel.SearchRecipeViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import java.text.Normalizer

/**
 * Activity allowing instant search across recipes by title or ingredient name,
 * with Edge-to-Edge system bar inset handling.
 */
class SearchRecipeActivity : AppCompatActivity() {

    companion object {
        /** Allows layout/inset Robolectric UI tests to skip asynchronous SQLite disk loading. */
        @Volatile
        internal var skipAutoLoadForTests: Boolean = false
    }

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
        supportActionBar?.title = "🔍 Que cuisiner (par mes Recettes) ?"

        setupRecipeRecyclerView()
        setupSearchFilter()
        if (!skipAutoLoadForTests) {
            observeViewModel()
        }
    }

    /**
     * Configures the search results RecyclerView and click navigation to [EditRecipeActivity].
     */
    private fun setupRecipeRecyclerView() {
        recipeAdapter = RecipeAdapter { recipe ->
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
        binding.etSearchStock.hint = "Rechercher une recette ou un ingrédient..."
        binding.etSearchStock.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterRecipes(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    /**
     * Normalizes text by removing accents and ligatures for accent-insensitive search.
     *
     * @param text Input string to normalize.
     * @return Lowercase ASCII-normalized string.
     */
    private fun stripAccents(text: String): String {
        val lower = text.lowercase().replace("œ", "oe").replace("æ", "ae")
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .trim()
    }

    /**
     * Filters [allRecipesList] by title or ingredient name and updates the list and empty state.
     *
     * @param query Raw user query string.
     */
    private fun filterRecipes(query: String) {
        val cleanQuery = stripAccents(query)
        val filtered = if (cleanQuery.isBlank()) {
            emptyList()
        } else {
            allRecipesList.filter { item ->
                val titleMatch = stripAccents(item.recipe.title).contains(cleanQuery)
                val ingrMatch = item.ingredients.any { stripAccents(it.ingredientName).contains(cleanQuery) }
                titleMatch || ingrMatch
            }.map { it.recipe }
        }

        recipeAdapter.submitList(filtered)
        if (cleanQuery.isBlank()) {
            binding.tvNoResults.visibility = View.GONE
        } else {
            binding.tvNoResults.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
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
}
