package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityMainBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.ui.adapter.ShoppingListAdapter
import com.chefinventory.app.ui.dialog.BarcodeScannerDialog
import com.chefinventory.app.ui.viewmodel.MainViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.DiagnosticReport
import com.chefinventory.app.utils.ResourceHealthChecker
import com.chefinventory.app.utils.TraceMessages
import com.chefinventory.app.utils.setOnSingleClickListener
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.navigation.NavigationView
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.uException

class MainActivity : AppCompatActivity(), NavigationView.OnNavigationItemSelectedListener {

    private lateinit var binding: ActivityMainBinding
    private lateinit var toggle: ActionBarDrawerToggle
    private var latestTotalIngredientsCount: Int = 0
    private var latestOutOfStockIngredients: List<Ingredient> = emptyList()
    private var latestRecipeShoppingItems: List<RecipeShoppingItem> = emptyList()

    private val viewModel: MainViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_ChefInventory)
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbarAndDrawer()
        setupClickListeners()
        observeViewModel()
        checkResourcesOnStartup()
    }

    internal fun checkResourcesOnStartup(
        healthCheck: () -> DiagnosticReport = { ResourceHealthChecker.check(this) }
    ) {
        val report = try {
            healthCheck()
        } catch (e: Exception) {
            throw LogManager.uException(
                TAG,
                TraceMessages.Main.STARTUP_RESOURCE_CHECK_FAILED_UNEXPECTEDLY,
                e
            )
        }

        if (report.isHealthy) {
            LogManager.i(TAG, TraceMessages.Main.startupResourceCheckOk(report.checkedCount))
            return
        }

        val failedResources = report.issues.joinToString(", ") { it.resourceName }
        LogManager.u(
            TAG,
            TraceMessages.Main.startupResourceCheckFailed(
                issueCount = report.issues.size,
                checkedCount = report.checkedCount,
                failedResources = failedResources
            )
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.main_ocr_incomplete_title)
            .setMessage(R.string.main_ocr_incomplete_message)
            .setCancelable(false)
            .setPositiveButton(R.string.main_ocr_incomplete_action) { dialog, _ ->
                LogManager.i(TAG, TraceMessages.Main.OPENING_RESOURCE_DIAGNOSTIC)
                dialog.dismiss()
                ResourceDiagnosticActivity.start(this)
            }
            .setNegativeButton(R.string.main_ocr_incomplete_continue) { dialog, _ ->
                LogManager.w(TAG, TraceMessages.Main.CONTINUED_DEGRADED_MODE)
                dialog.dismiss()
            }
            .show()
    }

    private fun setupToolbarAndDrawer() {
        setSupportActionBar(binding.toolbar)
        toggle = ActionBarDrawerToggle(this, binding.drawerLayout, binding.toolbar, R.string.open, R.string.close)
        binding.drawerLayout.addDrawerListener(toggle)
        toggle.syncState()
        binding.navView.setNavigationItemSelectedListener(this)
    }

    private fun setupClickListeners() {
        binding.fabAdd.setOnSingleClickListener {
            startActivity(Intent(this, EditIngredientActivity::class.java))
        }

        binding.cardIngredients.setOnSingleClickListener {
            startActivity(Intent(this, IngredientListActivity::class.java))
        }

        binding.cardShoppingList.setOnSingleClickListener {
            startActivity(Intent(this, ShoppingListActivity::class.java))
        }

        binding.cardLocations.setOnSingleClickListener {
            val intent = Intent(this, LocationManagementActivity::class.java).apply {
                putExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, LocationType.INGREDIENT.ordinal)
            }
            startActivity(intent)
        }

        binding.cardRecipes.setOnSingleClickListener {
            startActivity(Intent(this, MatchRecipeInventoryActivity::class.java))
        }
    }

    private fun observeViewModel() {
        viewModel.allIngredients.observe(this) { ingredients ->
            latestTotalIngredientsCount = ingredients?.size ?: 0
            binding.totalIngredientsText.text = getString(R.string.main_card_stock_count, latestTotalIngredientsCount)
            updateShoppingSummaryCard()
        }

        viewModel.outOfStockIngredients.observe(this) { outOfStockList ->
            latestOutOfStockIngredients = outOfStockList ?: emptyList()
            updateShoppingSummaryCard()
        }

        viewModel.recipeShoppingItems?.observe(this) { recipeItems ->
            latestRecipeShoppingItems = (recipeItems ?: emptyList()).filter { !it.isBought }
            updateShoppingSummaryCard()
        }

        viewModel.ingredientLocations?.observe(this) { locations ->
            binding.totalLocationsText.text = formatLocationsSummary(this, locations ?: emptyList())
        }

        viewModel.allRecipes?.observe(this) { recipes ->
            val count = recipes?.size ?: 0
            binding.totalRecipesText.text = getString(R.string.main_card_recipes_count, count)
        }
    }

    private fun updateShoppingSummaryCard() {
        val totalShoppingCount = latestOutOfStockIngredients.size + latestRecipeShoppingItems.size
        binding.totalShoppingItemsText.text = formatShoppingSummary(
            context = this,
            totalIngredientsCount = latestTotalIngredientsCount,
            outOfStockCount = totalShoppingCount
        )
        if (totalShoppingCount > 0) {
            val previewLines = formatShoppingPreviewLines(
                context = this,
                outOfStockIngredients = latestOutOfStockIngredients,
                recipeShoppingItems = latestRecipeShoppingItems
            )
            binding.shoppingPreviewText.text = previewLines.joinToString("\n")
            binding.shoppingPreviewText.isVisible = true
        } else {
            binding.shoppingPreviewText.isVisible = false
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.toolbar_main, menu)
        return true
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        binding.drawerLayout.closeDrawer(GravityCompat.START)
        when (item.itemId) {
            R.id.nav_home -> { /* Already here */ }
            R.id.nav_setup_inventory -> {
                startActivity(Intent(this, SetupInventoryActivity::class.java))
            }
            R.id.nav_update_inventory -> {
                val intent = Intent(this, SetupInventoryActivity::class.java).apply {
                    putExtra("EXTRA_MODE", "UPDATE")
                }
                startActivity(intent)
            }
            R.id.nav_shopping_list -> {
                startActivity(Intent(this, ShoppingListActivity::class.java))
            }
            R.id.nav_match_pantry_recipe -> {
                startActivity(Intent(this, MatchRecipeInventoryActivity::class.java))
            }
            R.id.nav_all_ingredients -> {
                startActivity(Intent(this, IngredientListActivity::class.java))
            }
            R.id.nav_search_recipe -> {
                startActivity(Intent(this, SearchRecipeActivity::class.java))
            }
            R.id.nav_ingredients_locations -> {
                val intent = Intent(this, LocationManagementActivity::class.java).apply {
                    putExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, LocationType.INGREDIENT.ordinal)
                }
                startActivity(intent)
            }
            R.id.nav_off_catalog -> {
                startActivity(Intent(this, OpenFoodFactsCatalogActivity::class.java))
            }
            R.id.nav_all_recipes -> {
                startActivity(Intent(this, RecipeListActivity::class.java))
            }
            R.id.nav_recipe_categories -> {
                startActivity(Intent(this, RecipeCategoryListActivity::class.java))
            }
            R.id.nav_add_recipe -> {
                startActivity(Intent(this, EditRecipeActivity::class.java))
            }
            R.id.nav_import_web_recipe -> {
                startActivity(Intent(this, ImportWebRecipeActivity::class.java))
            }
            R.id.nav_import_recipe_packs -> {
                startActivity(Intent(this, ImportRecipePacksActivity::class.java))
            }
            R.id.nav_backup -> {
                startActivity(Intent(this, BackupActivity::class.java))
            }
            R.id.nav_recipe_audit -> {
                startActivity(Intent(this, RecipeAuditActivity::class.java))
            }
        }
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (toggle.onOptionsItemSelected(item)) return true
        return when (item.itemId) {
            R.id.action_scan_barcode -> {
                BarcodeScannerDialog.show(this, lifecycleScope)
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    companion object {
        private const val TAG = "MainActivity"

        /**
         * Formate le bandeau de synthèse de la liste de courses sur l'écran d'accueil en distinguant
         * un stock non encore initialisé (`totalIngredientsCount == 0`) d'un garde-manger complet.
         */
        fun formatShoppingSummary(context: Context, totalIngredientsCount: Int, outOfStockCount: Int): String {
            return when {
                outOfStockCount > 0 -> context.getString(R.string.main_card_shopping_count, outOfStockCount)
                totalIngredientsCount == 0 -> context.getString(R.string.main_card_shopping_empty_stock)
                else -> context.getString(R.string.main_card_shopping_full)
            }
        }

        /**
         * Formate le résumé de la carte Emplacements sur l'écran d'accueil à partir des ressources localisées.
         */
        fun formatLocationsSummary(context: Context, locations: List<Location>): String {
            if (locations.isEmpty()) return context.getString(R.string.main_card_locations_empty)
            val rootCount = locations.count { it.parentId == null }
            val subCount = locations.size - rootCount
            if (subCount == 0) {
                return context.resources.getQuantityString(R.plurals.main_card_locations_roots, locations.size, locations.size)
            }
            val rootLabel = context.resources.getQuantityString(R.plurals.main_card_locations_roots, rootCount, rootCount)
            val subLabel = context.resources.getQuantityString(R.plurals.main_card_locations_subs, subCount, subCount)
            return context.getString(R.string.main_card_locations_combined, rootLabel, subLabel)
        }

        /**
         * Formate les lignes d'aperçu de la carte Liste de courses sur l'écran d'accueil en réutilisant
         * les formateurs de [ShoppingListAdapter] (quantité + unité pour les ruptures stock et manquants recettes).
         *
         * @param context Contexte Android pour résoudre les ressources localisées.
         * @param outOfStockIngredients Liste des ingrédients du stock permanent en rupture ou stock faible.
         * @param recipeShoppingItems Liste des ingrédients manquants issus des recettes.
         * @return La liste ordonnée des lignes d'aperçu prêtes à l'affichage.
         */
        fun formatShoppingPreviewLines(
            context: Context,
            outOfStockIngredients: List<Ingredient>,
            recipeShoppingItems: List<RecipeShoppingItem>
        ): List<String> {
            return buildList {
                outOfStockIngredients.forEach { ingredient ->
                    add(ShoppingListAdapter.formatStockPreviewLine(context, ingredient))
                }
                recipeShoppingItems.forEach { recipeItem ->
                    add(ShoppingListAdapter.formatRecipePreviewLine(context, recipeItem))
                }
            }
        }
    }
}
