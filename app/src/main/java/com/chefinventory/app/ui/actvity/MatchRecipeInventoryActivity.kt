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
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityMatchRecipeInventoryBinding
import com.chefinventory.app.ui.adapter.MatchRecipeAdapter
import com.chefinventory.app.ui.dialog.AddRecipeMissingToShoppingDialog
import com.chefinventory.app.ui.viewmodel.MatchRecipeViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.CategoryMapper
import com.chefinventory.app.utils.RecipeMatchResult
import com.google.android.material.tabs.TabLayout
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Activity displaying recipes ranked by pantry ingredient availability,
 * with text search and course-type tabs.
 */
class MatchRecipeInventoryActivity : AppCompatActivity() {

    companion object {
        /** Allows layout/inset Robolectric UI tests to skip asynchronous SQLite disk loading. */
        @Volatile
        internal var skipAutoLoadForTests: Boolean = false

        internal const val COURSE_ALL: String = "TOUT"
        internal const val COURSE_ENTREE: String = "Entrée"
        internal const val COURSE_PLAT: String = "Plat"
        internal const val COURSE_DESSERT: String = "Dessert"
        internal const val COURSE_BOISSON: String = "Boisson"
        internal const val COURSE_ACCOMPAGNEMENT: String = "Accompagnement"

        private val TOKEN_SPLIT_REGEX = Regex("[,+&]|\\bet\\b")
        private val DIACRITICS_REGEX = Regex("\\p{M}")

        /**
         * Normalizes text to lowercase ASCII without accents or ligatures for accent-insensitive search.
         *
         * @param text Input text to normalize.
         * @return Lowercase, accent-stripped, trimmed string.
         */
        internal fun stripAccents(text: String): String {
            val lower = text.lowercase().replace("œ", "oe").replace("æ", "ae")
            return Normalizer.normalize(lower, Normalizer.Form.NFD)
                .replace(DIACRITICS_REGEX, "")
                .trim()
        }

        /**
         * Filters matched recipes by search query tokens and selected course tab.
         * All recipes (starter packs, web imports, and user-created recipes) are treated equally
         * with no artificial country/cuisine classification.
         *
         * @param matches Ranked list of recipe match results.
         * @param rawQuery Raw text typed in the search field.
         * @param selectedCourseFilter Selected course filter constant (e.g., [COURSE_ALL]).
         * @param locationNamesMap Map of recipe category location IDs to their display names.
         * @return Filtered list of [RecipeMatchResult] preserving input order.
         */
        internal fun filterMatches(
            matches: List<RecipeMatchResult>,
            rawQuery: String,
            selectedCourseFilter: String,
            locationNamesMap: Map<Long, String>
        ): List<RecipeMatchResult> {
            val searchTokens = if (rawQuery.isBlank()) {
                emptyList()
            } else {
                rawQuery.split(TOKEN_SPLIT_REGEX)
                    .map { stripAccents(it) }
                    .filter { it.isNotBlank() }
            }

            if (searchTokens.isEmpty() && selectedCourseFilter == COURSE_ALL) {
                return matches
            }

            return matches.filter { matchResult ->
                val recipe = matchResult.recipe
                val matchesText = if (searchTokens.isEmpty()) {
                    true
                } else {
                    val titleStr = stripAccents(recipe.title)
                    val instStr = stripAccents(if (recipe.instructions != null) recipe.instructions else "")
                    val sourceStr = stripAccents(if (recipe.source != null) recipe.source else "")
                    val diffStr = stripAccents(if (recipe.difficulty != null) recipe.difficulty else "")
                    searchTokens.all { token ->
                        titleStr.contains(token) ||
                            instStr.contains(token) ||
                            sourceStr.contains(token) ||
                            diffStr.contains(token)
                    }
                }

                if (!matchesText) {
                    false
                } else if (selectedCourseFilter == COURSE_ALL) {
                    true
                } else {
                    val locCatName = if (recipe.locationId != null) locationNamesMap[recipe.locationId] else null
                    val effectiveCourse = resolveEffectiveCourse(locCatName, recipe.category, recipe.title)
                    matchesCourseFilter(effectiveCourse, selectedCourseFilter)
                }
            }
        }

        /**
         * Resolves the canonical course category for a recipe from its location, explicit category, or title.
         *
         * @param locationCategoryName Name of the associated recipe location, if any.
         * @param recipeCategory Raw category string on the recipe, if any.
         * @param rawTitle Raw recipe title, normalized only if location and category did not match.
         * @return Normalized course category string.
         */
        private fun resolveEffectiveCourse(
            locationCategoryName: String?,
            recipeCategory: String?,
            rawTitle: String
        ): String {
            val fromLocation = CategoryMapper.normalizeRecipeCategory(locationCategoryName)
            if (fromLocation != null) {
                return fromLocation
            }
            val fromCategory = CategoryMapper.normalizeRecipeCategory(recipeCategory)
            if (fromCategory != null) {
                return fromCategory
            }
            val fromTitle = CategoryMapper.normalizeRecipeCategory(stripAccents(rawTitle))
            if (fromTitle != null) {
                return fromTitle
            }
            return CategoryMapper.CATEGORY_PLAT
        }

        /**
         * Checks whether a resolved recipe course category matches the currently selected tab filter.
         *
         * @param effectiveCourse Canonical course category resolved for the recipe.
         * @param selectedCourseFilter Active tab filter key.
         * @return `true` if the recipe belongs to the selected tab.
         */
        private fun matchesCourseFilter(effectiveCourse: String, selectedCourseFilter: String): Boolean {
            return when (selectedCourseFilter) {
                COURSE_ENTREE -> effectiveCourse == CategoryMapper.CATEGORY_ENTREE
                COURSE_PLAT -> effectiveCourse == CategoryMapper.CATEGORY_PLAT
                COURSE_DESSERT -> effectiveCourse == CategoryMapper.CATEGORY_DESSERT
                COURSE_BOISSON -> effectiveCourse == CategoryMapper.CATEGORY_BOISSON
                COURSE_ACCOMPAGNEMENT -> effectiveCourse == CategoryMapper.CATEGORY_ACCOMPAGNEMENT
                else -> true
            }
        }
    }

    private lateinit var binding: ActivityMatchRecipeInventoryBinding
    private val viewModel: MatchRecipeViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }
    private lateinit var adapter: MatchRecipeAdapter

    private var allMatchResults: List<RecipeMatchResult> = emptyList()
    private var locationNamesMap: Map<Long, String> = emptyMap()
    private var selectedCourseFilter: String = COURSE_ALL
    private var hasLoadedMatches: Boolean = false

    /**
     * Initializes the Edge-to-Edge layout, toolbar, recipe adapter, search input, course tabs, and live matching.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMatchRecipeInventoryBinding.inflate(layoutInflater)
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

        adapter = MatchRecipeAdapter(
            onAddMissingClicked = { matchResult ->
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = this,
                    recipe = matchResult.recipe
                )
            },
            onRecipeClicked = { matchResult ->
                val intent = Intent(this, EditRecipeActivity::class.java).apply {
                    putExtra(EditRecipeActivity.EXTRA_RECIPE_ID, matchResult.recipe.id)
                }
                startActivity(intent)
            }
        )
        binding.rvMatchRecipes.adapter = adapter

        setupCourseTabs()
        setupTextSearch()

        if (!skipAutoLoadForTests) {
            setLoadingVisible(true)
            viewModel.matchedRecipes.observe(this) { matches ->
                allMatchResults = if (matches != null) matches else emptyList()
                hasLoadedMatches = true
                setLoadingVisible(false)
                applyFilters()
            }

            lifecycleScope.launch(Dispatchers.IO) {
                val db = AppDatabase.getDatabase(applicationContext)
                val locations = db.locationDao().getAllSync()
                locationNamesMap = locations.associate { it.id to it.name }
                withContext(Dispatchers.Main) {
                    if (hasLoadedMatches && selectedCourseFilter != COURSE_ALL) {
                        applyFilters()
                    }
                }
            }

            viewModel.calculateMatches()
        }
    }

    /**
     * Toggles the initial loading indicator visibility while stock matching is running.
     *
     * @param isLoading `true` while waiting for initial matches, `false` once results are ready.
     */
    private fun setLoadingVisible(isLoading: Boolean) {
        if (isLoading) {
            binding.layoutMatchLoading.visibility = View.VISIBLE
            binding.tvMatchCountHeader.visibility = View.GONE
            binding.tvEmptyState.visibility = View.GONE
            binding.rvMatchRecipes.visibility = View.GONE
        } else {
            binding.layoutMatchLoading.visibility = View.GONE
            binding.tvMatchCountHeader.visibility = View.VISIBLE
        }
    }

    /**
     * Wires the search input field to re-apply filters on every text change.
     */
    private fun setupTextSearch() {
        binding.etMatchSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    /**
     * Wires the course-type tab bar to update [selectedCourseFilter] and re-apply filters.
     */
    private fun setupCourseTabs() {
        binding.tabCourseFilter.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                selectedCourseFilter = when (tab?.position) {
                    1 -> COURSE_ENTREE
                    2 -> COURSE_PLAT
                    3 -> COURSE_DESSERT
                    4 -> COURSE_BOISSON
                    5 -> COURSE_ACCOMPAGNEMENT
                    else -> COURSE_ALL
                }
                applyFilters()
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    /**
     * Applies current text search and course tab filters to [allMatchResults] and updates the UI.
     */
    private fun applyFilters() {
        if (!hasLoadedMatches) {
            return
        }
        val rawQuery = binding.etMatchSearch.text?.toString() ?: ""
        val filtered = filterMatches(
            matches = allMatchResults,
            rawQuery = rawQuery,
            selectedCourseFilter = selectedCourseFilter,
            locationNamesMap = locationNamesMap
        )

        val totalCount = filtered.size
        val readyCount = filtered.count { it.matchPercentage == 100.0 }

        if (totalCount == 0) {
            binding.tvMatchCountHeader.text = getString(R.string.search_no_results)
            binding.tvEmptyState.visibility = View.VISIBLE
            binding.rvMatchRecipes.visibility = View.GONE
        } else {
            binding.tvMatchCountHeader.text = getString(R.string.match_count_header_format, totalCount, readyCount)
            binding.tvEmptyState.visibility = View.GONE
            binding.rvMatchRecipes.visibility = View.VISIBLE
        }
        adapter.submitList(filtered)
    }

    /**
     * Handles Up navigation in the toolbar.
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
