package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityOpenFoodFactsCatalogBinding
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.adapter.OpenFoodFactsCatalogAdapter
import com.chefinventory.app.ui.viewmodel.OpenFoodFactsCatalogViewModel
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager

/**
 * Écran d'IHM de consultation et recherche dans le Catalogue Open Food Facts (Niveau 2).
 */
class OpenFoodFactsCatalogActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "OpenFoodFactsCatalog"
        internal const val ALL_LETTERS_SYMBOL = "★"

        /**
         * Construit un [Intent] explicite pour ouvrir [OpenFoodFactsCatalogActivity].
         */
        fun createIntent(context: Context): Intent =
            Intent(context, OpenFoodFactsCatalogActivity::class.java)

        /**
         * Construit l'[Intent] de navigation vers [OpenFoodFactsProductDetailActivity] pour [item].
         */
        internal fun createProductDetailIntent(
            context: Context,
            item: OpenFoodFactsTaxonomy
        ): Intent = OpenFoodFactsProductDetailActivity.createIntentForTaxonomy(
            context = context,
            taxonomyId = item.id,
            cleanName = item.cleanName,
            category = item.category
        )

        /**
         * Convertit le symbole sélectionné dans la barre latérale A-Z en filtre lettre (`null` pour [ALL_LETTERS_SYMBOL]).
         */
        internal fun resolveAlphabetFilter(letter: String): String? =
            if (letter == ALL_LETTERS_SYMBOL) null else letter

        /**
         * Vérifie si un statut d'importation est `null`, vide ou égal au jeton littéral `"null"`.
         */
        internal fun isBlankImportStatus(status: String?): Boolean =
            status == null || status.trim().isEmpty() || status == "null"

        /**
         * Normalise une requête de recherche nullable issue de `SearchView`.
         */
        internal fun normalizeSearchQuery(query: String?): String = query.orEmpty()
    }

    private lateinit var binding: ActivityOpenFoodFactsCatalogBinding
    private lateinit var viewModel: OpenFoodFactsCatalogViewModel
    private lateinit var adapter: OpenFoodFactsCatalogAdapter
    private lateinit var selectedLetterTextView: TextView

    /**
     * Initializes Edge-to-Edge insets, toolbar, search, category chips, alphabet sidebar, and catalog loading.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOpenFoodFactsCatalogBinding.inflate(layoutInflater)
        setContentView(binding.root)
        LogManager.i(TAG, TraceMessages.OpenFoodFactsCatalog.SCREEN_OPENED)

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

        setupToolbar()
        setupRecyclerView()
        setupAlphabetSidebar()

        val database = AppDatabase.getDatabase(this)
        val offRepository = OpenFoodFactsRepository(database.openFoodFactsDao())
        val ingredientRepository = IngredientRepository(database.ingredientDao())
        viewModel = OpenFoodFactsCatalogViewModel(offRepository, ingredientRepository)

        setupCategoryChips()
        setupSearchView()
        observeViewModel()
        viewModel.loadInitialData(this)
    }

    /**
     * Configures the toolbar as the support action bar and wires its Up navigation click listener.
     */
    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }
    }

    /**
     * Configures the catalog RecyclerView with item detail navigation and quick import-to-pantry action.
     */
    private fun setupRecyclerView() {
        adapter = OpenFoodFactsCatalogAdapter(
            onItemClick = { taxonomyItem ->
                LogManager.i(
                    TAG,
                    TraceMessages.OpenFoodFactsCatalog.openingProductDetail(
                        taxonomyItem.id,
                        taxonomyItem.cleanName
                    )
                )
                startActivity(createProductDetailIntent(this, taxonomyItem))
            },
            onAddToPantryClick = { taxonomyItem ->
                LogManager.i(
                    TAG,
                    TraceMessages.OpenFoodFactsCatalog.importingToPantry(taxonomyItem.cleanName)
                )
                viewModel.importToPantry(taxonomyItem)
            }
        )
        binding.recyclerViewCatalog.layoutManager = LinearLayoutManager(this)
        binding.recyclerViewCatalog.adapter = adapter
    }

    /**
     * Wires each EcoBalyse category chip to filter the catalog by its corresponding category code.
     */
    private fun setupCategoryChips() {
        val chipMap = mapOf(
            binding.chipCatAll to 0,
            binding.chipCatLegumes to 1,
            binding.chipCatCremerie to 2,
            binding.chipCatHuiles to 3,
            binding.chipCatViandes to 4,
            binding.chipCatVolailles to 5,
            binding.chipCatPoissons to 6,
            binding.chipCatEpices to 7,
            binding.chipCatCereales to 8,
            binding.chipCatBoissons to 9,
            binding.chipCatEpicerie to 10
        )

        for ((chip, code) in chipMap) {
            chip.setOnClickListener {
                viewModel.filterByCategoryCode(code)
            }
        }
    }

    /**
     * Populates the A-Z (plus "★" all-items) vertical index sidebar and highlights the active letter.
     */
    private fun setupAlphabetSidebar() {
        binding.layoutAlphabetSidebar.removeAllViews()

        val activeColor = ContextCompat.getColor(this, R.color.colorPrimary)
        val inactiveColor = ContextCompat.getColor(this, android.R.color.darker_gray)

        val letters = listOf(ALL_LETTERS_SYMBOL) + ('A'..'Z').map { it.toString() }
        for (letter in letters) {
            val tv = TextView(this).apply {
                text = letter
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setPadding(4, 2, 4, 2)
                setTextColor(if (letter == ALL_LETTERS_SYMBOL) activeColor else inactiveColor)
                setOnClickListener {
                    selectedLetterTextView.setTextColor(inactiveColor)
                    selectedLetterTextView = this
                    this.setTextColor(activeColor)
                    viewModel.filterByLetter(resolveAlphabetFilter(letter))
                }
            }
            if (letter == ALL_LETTERS_SYMBOL) {
                selectedLetterTextView = tv
            }
            binding.layoutAlphabetSidebar.addView(tv)
        }
    }

    /**
     * Connects the search view query listener to trigger live catalog searches in the ViewModel.
     */
    private fun setupSearchView() {
        binding.searchView.setOnQueryTextListener(object : androidx.appcompat.widget.SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                viewModel.search(normalizeSearchQuery(query))
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                viewModel.search(normalizeSearchQuery(newText))
                return true
            }
        })
    }

    /**
     * Observes catalog entries, loading state, and pantry import status messages from the ViewModel.
     */
    private fun observeViewModel() {
        viewModel.taxonomyList.observe(this) { list ->
            adapter.submitList(list)
        }

        viewModel.isLoading.observe(this) { isLoading ->
            binding.progressBar.isVisible = isLoading
        }

        viewModel.importStatus.observe(this) { status ->
            if (!isBlankImportStatus(status)) {
                Toast.makeText(this, status, Toast.LENGTH_SHORT).show()
                viewModel.clearImportStatus()
            }
        }
    }
}
