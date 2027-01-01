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
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityRecipeCategoryListBinding
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.ui.adapter.RecipeCategoryAdapter
import com.chefinventory.app.ui.viewmodel.RecipeCategoryViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager

/**
 * Activity listing recipe categories (Entrées, Plats, Desserts, etc.)
 * with Edge-to-Edge system bar inset handling.
 */
class RecipeCategoryListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityRecipeCategoryListBinding
    private lateinit var adapter: RecipeCategoryAdapter

    private val viewModel: RecipeCategoryViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    /**
     * Initializes Edge-to-Edge insets, toolbar, category list, and management FAB.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeCategoryListBinding.inflate(layoutInflater)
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
        supportActionBar?.title = getString(R.string.recipe_categories_title)
        LogManager.i(TAG, TraceMessages.RecipeCategoryList.SCREEN_OPENED)

        setupRecyclerView()
        observeViewModel()

        binding.fabManageCategories.setOnClickListener {
            LogManager.i(TAG, TraceMessages.RecipeCategoryList.OPENING_CATEGORY_MANAGEMENT)
            startActivity(createManageCategoriesIntent(this))
        }
    }

    /**
     * Configures the category RecyclerView and click navigation to [RecipeListActivity].
     */
    private fun setupRecyclerView() {
        adapter = RecipeCategoryAdapter { categoryInfo ->
            LogManager.i(
                TAG,
                TraceMessages.RecipeCategoryList.openingCategory(
                    categoryId = categoryInfo.categoryId,
                    categoryName = categoryInfo.categoryName
                )
            )
            startActivity(
                RecipeListActivity.createCategoryIntent(
                    context = this,
                    categoryId = categoryInfo.categoryId,
                    categoryName = categoryInfo.categoryName
                )
            )
        }
        binding.rvRecipeCategories.layoutManager = LinearLayoutManager(this)
        binding.rvRecipeCategories.adapter = adapter
    }

    /**
     * Observes recipe categories LiveData and toggles empty-state visibility.
     */
    private fun observeViewModel() {
        viewModel.recipeCategories.observe(this) { categories ->
            val isEmpty = categories.isNullOrEmpty()
            binding.rvRecipeCategories.isVisible = !isEmpty
            binding.tvEmptyCategories.isVisible = isEmpty
            adapter.submitList(categories)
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
        private const val TAG = "RecipeCategoryListActivity"

        fun createIntent(context: Context): Intent =
            Intent(context, RecipeCategoryListActivity::class.java)

        internal fun createManageCategoriesIntent(context: Context): Intent =
            Intent(context, LocationManagementActivity::class.java).apply {
                putExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, LocationType.RECIPE.ordinal)
            }
    }
}
