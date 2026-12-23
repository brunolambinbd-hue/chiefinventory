package com.chefinventory.app.ui.actvity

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
        val categoryId = intent.getLongExtra(EXTRA_CATEGORY_ID, -1L)
        val categoryName = intent.getStringExtra(EXTRA_CATEGORY_NAME)

        if (categoryId != -1L && !categoryName.isNullOrBlank()) {
            supportActionBar?.title = categoryName
            if (!skipAutoLoadForTests) {
                viewModel.setCategoryId(categoryId)
            }
        } else {
            supportActionBar?.title = getString(R.string.recipe_list_title_all)
            if (!skipAutoLoadForTests) {
                viewModel.setCategoryId(-1L)
            }
        }

        setupRecyclerView()
        setupSearch()
        if (!skipAutoLoadForTests) {
            observeViewModel()
        }

        binding.fabAddRecipe.setOnClickListener {
            startActivity(Intent(this, EditRecipeActivity::class.java))
        }
    }

    /**
     * Wires the search input field to update the ViewModel query.
     */
    private fun setupSearch() {
        binding.etSearchRecipe.doAfterTextChanged { text ->
            if (!skipAutoLoadForTests) {
                viewModel.setSearchQuery(text?.toString() ?: "")
            }
        }
    }

    /**
     * Configures the RecyclerView and item click navigation to [EditRecipeActivity].
     */
    private fun setupRecyclerView() {
        adapter = RecipeAdapter { recipe ->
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
        /** Allows layout/inset Robolectric UI tests to skip asynchronous SQLite disk loading. */
        @Volatile
        internal var skipAutoLoadForTests: Boolean = false

        const val EXTRA_RECIPE_ID = "recipe_id"
        // Constantes conservées pour la compatibilité avec le reste du projet
        const val EXTRA_CATEGORY_ID = "category_id"
        const val EXTRA_CATEGORY_NAME = "category_name"
    }
}
