package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityIngredientListBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.adapter.IngredientAdapter
import com.chefinventory.app.ui.viewmodel.IngredientViewModel
import com.chefinventory.app.ui.viewmodel.LocationViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TextNormalizer
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.chip.Chip
import com.google.android.material.tabs.TabLayout
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Compteurs d'ingrédients par onglet principal de [IngredientListActivity].
 */
internal data class TabBucketCounts(
    val total: Int,
    val frigo: Int,
    val placard: Int,
    val surgele: Int,
    val cave: Int
)

/**
 * Écran affichant le stock d'ingrédients avec recherche textuelle, onglets par zone de stockage,
 * puces dynamiques par sous-emplacement (tiroirs/étagères) et mode focalisé sur un emplacement.
 */
class IngredientListActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIngredientListBinding
    private lateinit var adapter: IngredientAdapter

    private var allIngredientsList: List<Ingredient> = emptyList()
    private var locationNamesMap: Map<Long, String> = emptyMap()
    private var ingredientLocations: List<Location> = emptyList()
    private var locationsLoaded: Boolean = false
    private var selectedLocationFilter: String = FILTER_ALL
    private var selectedSubLocationId: Long? = null
    private var selectedSubLocationExactOnly: Boolean = false
    private var focusedLocationId: Long? = null
    private var focusedLocationName: String? = null
    private var focusedLocationIds: Set<Long> = emptySet()

    private val viewModel: IngredientViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityIngredientListBinding.inflate(layoutInflater)
        setContentView(binding.root)

        focusedLocationId = intent.getLongExtra(EXTRA_LOCATION_ID, -1L).takeIf { it != -1L }
        focusedLocationName = intent.getStringExtra(EXTRA_LOCATION_NAME)?.takeIf { it.isNotBlank() }
        LogManager.i(TAG, TraceMessages.IngredientList.screenOpened(focusedLocationId))

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = focusedLocationName ?: getString(R.string.ingredient_list_title_default)

        if (focusedLocationId != null) {
            binding.tabLocationFilter.isVisible = false
        }

        viewModel.setLocation(-1L)

        setupRecyclerView()
        setupSearch()
        setupLocationTabs()
        observeViewModel()
        loadLocations()

        binding.fabAddIngredient.setOnClickListener {
            val addIntent = createAddIngredientIntent(
                context = this,
                focusedLocationId = focusedLocationId,
                focusedLocationName = focusedLocationName,
                selectedLocationFilter = selectedLocationFilter,
                selectedSubLocationId = selectedSubLocationId,
                selectedSubLocationExactOnly = selectedSubLocationExactOnly,
                ingredientLocations = ingredientLocations,
                locationNamesMap = locationNamesMap
            )
            val targetLocId = addIntent.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)
                .takeIf { it != -1L }
            val policy = addIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY)
            LogManager.i(TAG, TraceMessages.IngredientList.openingAddIngredient(targetLocId, policy))
            startActivity(addIntent)
        }
    }

    override fun onResume() {
        super.onResume()
        loadLocations()
    }

    private fun loadLocations() {
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(applicationContext)
            val locations = db.locationDao().getAllSync()
            val pathMap = buildLocationPathMap(locations)
            val ingrLocs = locations.filter { it.type == LocationType.INGREDIENT }
            val descendantIds = focusedLocationId?.let { collectDescendantLocationIds(it, ingrLocs) } ?: emptySet()
            withContext(Dispatchers.Main) {
                locationNamesMap = pathMap
                ingredientLocations = ingrLocs
                focusedLocationIds = descendantIds
                locationsLoaded = true
                adapter.setLocationNamesMap(locationNamesMap)
                applyFilters()
            }
        }
    }

    private fun setupLocationTabs() {
        binding.tabLocationFilter.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                selectedLocationFilter = resolveLocationFilterForTabPosition(tab?.position)
                selectedSubLocationId = null
                selectedSubLocationExactOnly = false
                applyFilters()
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupSearch() {
        binding.etSearchIngredient.doAfterTextChanged { _ ->
            applyFilters()
        }
    }

    private fun setupRecyclerView() {
        val openEdit = { ingredient: Ingredient ->
            LogManager.i(TAG, TraceMessages.IngredientList.openingEditIngredient(ingredient.id))
            startActivity(createEditIngredientIntent(this, ingredient.id))
        }

        adapter = IngredientAdapter(
            onClick = openEdit,
            onEditClick = openEdit,
            onDecrementClick = { ingredient -> viewModel.adjustQuantity(ingredient, -1) },
            onIncrementClick = { ingredient -> viewModel.adjustQuantity(ingredient, +1) }
        )
        binding.rvIngredientList.layoutManager = LinearLayoutManager(this)
        binding.rvIngredientList.adapter = adapter
    }

    private fun observeViewModel() {
        viewModel.ingredients.observe(this) { ingredients ->
            allIngredientsList = ingredients
            applyFilters()
        }
    }

    private fun updateTabCounts() {
        val counts = computeTabBucketCounts(allIngredientsList.map { resolveIngredientLocationName(it) })
        binding.tabLocationFilter.getTabAt(0)?.text = getString(R.string.ingredient_list_tab_all_count, counts.total)
        binding.tabLocationFilter.getTabAt(1)?.text = getString(R.string.ingredient_list_tab_frigo_count, counts.frigo)
        binding.tabLocationFilter.getTabAt(2)?.text = getString(R.string.ingredient_list_tab_placard_count, counts.placard)
        binding.tabLocationFilter.getTabAt(3)?.text = getString(R.string.ingredient_list_tab_surgele_count, counts.surgele)
        binding.tabLocationFilter.getTabAt(4)?.text = getString(R.string.ingredient_list_tab_cave_count, counts.cave)
    }

    private fun updateSubLocationChips() {
        if (focusedLocationId != null) {
            binding.hsvSubLocationChips.isVisible = false
            return
        }

        val subLocations = resolveSubLocationsForFilter(
            selectedLocationFilter,
            ingredientLocations,
            locationNamesMap
        )

        if (subLocations.isEmpty()) {
            selectedSubLocationId = null
            selectedSubLocationExactOnly = false
            binding.hsvSubLocationChips.isVisible = false
            return
        }

        val rootLocId = resolveDefaultLocationIdForFilter(selectedLocationFilter, ingredientLocations)
        val recursiveCounts = LocationViewModel.computeRecursiveItemCounts(
            ingredientLocations,
            allIngredientsList.map { it.locationId }
        )

        val tabIngredients = allIngredientsList.filter { ingredient ->
            val locName = resolveIngredientLocationName(ingredient)
            matchesLocationFilter(locName, selectedLocationFilter)
        }
        val rootDirectCount = if (rootLocId != null) {
            tabIngredients.count { it.locationId == rootLocId }
        } else {
            0
        }

        val validIds = buildSet {
            subLocations.forEach { add(it.id) }
            if (rootLocId != null && rootDirectCount > 0) add(rootLocId)
        }
        if (selectedSubLocationId != null && selectedSubLocationId !in validIds) {
            selectedSubLocationId = null
            selectedSubLocationExactOnly = false
        }

        binding.hsvSubLocationChips.isVisible = true
        binding.cgSubLocationChips.removeAllViews()

        fun createFilterChip(label: String, isChecked: Boolean, onClickAction: () -> Unit): Chip {
            return Chip(this).apply {
                text = label
                isCheckable = true
                this.isChecked = isChecked
                setOnClickListener { onClickAction() }
            }
        }

        // 1. Puce "Tous (N)"
        binding.cgSubLocationChips.addView(
            createFilterChip(
                label = getString(R.string.sub_location_chip_all, tabIngredients.size),
                isChecked = selectedSubLocationId == null
            ) {
                selectedSubLocationId = null
                selectedSubLocationExactOnly = false
                applyFilters()
            }
        )

        // 2. Puce "À ranger (M)" si des ingrédients sont posés sur la racine sans tiroir assigné
        if (rootLocId != null && rootDirectCount > 0) {
            binding.cgSubLocationChips.addView(
                createFilterChip(
                    label = getString(R.string.sub_location_chip_unsorted, rootDirectCount),
                    isChecked = selectedSubLocationId == rootLocId && selectedSubLocationExactOnly
                ) {
                    selectedSubLocationId = rootLocId
                    selectedSubLocationExactOnly = true
                    applyFilters()
                }
            )
        }

        // 3. Une puce par sous-emplacement (tiroir / étagère)
        for (subLoc in subLocations) {
            val count = recursiveCounts[subLoc.id] ?: 0
            binding.cgSubLocationChips.addView(
                createFilterChip(
                    label = "${subLoc.name} ($count)",
                    isChecked = selectedSubLocationId == subLoc.id && !selectedSubLocationExactOnly
                ) {
                    selectedSubLocationId = subLoc.id
                    selectedSubLocationExactOnly = false
                    applyFilters()
                }
            )
        }
    }

    private fun resolveIngredientLocationName(ingredient: Ingredient): String {
        return resolveIngredientLocationNameOrFallback(
            locationId = ingredient.locationId,
            locationNamesMap = locationNamesMap,
            category = ingredient.category,
            context = this
        )
    }

    private fun applyFilters() {
        if (!locationsLoaded) return

        if (focusedLocationId == null) {
            updateTabCounts()
            updateSubLocationChips()
        }

        val activeSubLocationIds = selectedSubLocationId?.let { subId ->
            if (selectedSubLocationExactOnly) {
                setOf(subId)
            } else {
                collectDescendantLocationIds(subId, ingredientLocations)
            }
        }

        val filtered = filterIngredients(
            ingredients = allIngredientsList,
            rawQuery = binding.etSearchIngredient.text?.toString(),
            focusedLocationId = focusedLocationId,
            focusedLocationIds = focusedLocationIds,
            selectedLocationFilter = selectedLocationFilter,
            activeSubLocationIds = activeSubLocationIds,
            locationNameResolver = ::resolveIngredientLocationName
        )

        val totalCount = filtered.size
        binding.tvIngredientCountHeader.text = if (totalCount == 0) {
            getString(R.string.ingredient_list_empty_header)
        } else {
            getString(R.string.ingredient_list_count_header, totalCount)
        }

        adapter.submitList(filtered)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "IngredientList"

        const val EXTRA_LOCATION_ID: String = "location_id"
        const val EXTRA_LOCATION_NAME: String = "location_name"
        const val EXTRA_INGREDIENT_ID: String = "ingredient_id"

        const val FILTER_ALL: String = "TOUT"
        const val FILTER_FRIGO: String = "Frigo"
        const val FILTER_PLACARD: String = "Placard"
        const val FILTER_SURGELE: String = "Surgélateur"
        const val FILTER_CAVE: String = "Cave"

        /**
         * Construit un [Intent] explicite vers [IngredientListActivity], éventuellement focalisé sur un emplacement.
         */
        fun createIntent(
            context: Context,
            locationId: Long? = null,
            locationName: String? = null
        ): Intent = Intent(context, IngredientListActivity::class.java).apply {
            if (locationId != null) {
                putExtra(EXTRA_LOCATION_ID, locationId)
            }
            if (locationName != null) {
                putExtra(EXTRA_LOCATION_NAME, locationName)
            }
        }

        /**
         * Construit l'[Intent] d'édition d'un ingrédient existant dans [EditIngredientActivity].
         */
        internal fun createEditIngredientIntent(context: Context, ingredientId: Long): Intent =
            Intent(context, EditIngredientActivity::class.java).apply {
                putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, ingredientId)
            }

        /**
         * Construit l'[Intent] de création d'un ingrédient pré-rempli selon l'onglet, le tiroir ou l'emplacement focalisé.
         */
        internal fun createAddIngredientIntent(
            context: Context,
            focusedLocationId: Long?,
            focusedLocationName: String?,
            selectedLocationFilter: String,
            selectedSubLocationId: Long?,
            selectedSubLocationExactOnly: Boolean,
            ingredientLocations: List<Location>,
            locationNamesMap: Map<Long, String>
        ): Intent = Intent(context, EditIngredientActivity::class.java).apply {
            val activeDrawerId = selectedSubLocationId?.takeIf { !selectedSubLocationExactOnly }
            val targetLocationId = focusedLocationId
                ?: activeDrawerId
                ?: resolveDefaultLocationIdForFilter(selectedLocationFilter, ingredientLocations)
            if (targetLocationId != null) {
                putExtra(EditIngredientActivity.EXTRA_LOCATION_ID, targetLocationId)
            }

            val policyFilter = if (focusedLocationId != null) {
                val focusedPath = locationNamesMap[focusedLocationId] ?: focusedLocationName.orEmpty()
                resolveLocationBucket(focusedPath)
            } else {
                selectedLocationFilter
            }
            resolveDefaultStockPolicyForFilter(policyFilter)?.let { policy ->
                putExtra(EditIngredientActivity.EXTRA_STOCK_POLICY, policy)
            }
        }

        /**
         * Résout le filtre d'emplacement associé à l'index d'onglet [position].
         */
        internal fun resolveLocationFilterForTabPosition(position: Int?): String = when (position) {
            1 -> FILTER_FRIGO
            2 -> FILTER_PLACARD
            3 -> FILTER_SURGELE
            4 -> FILTER_CAVE
            else -> FILTER_ALL
        }

        /**
         * Calcule les compteurs d'ingrédients par onglet principal à partir de leurs noms d'emplacement résolus.
         */
        internal fun computeTabBucketCounts(locationNames: List<String>): TabBucketCounts {
            var frigoCount = 0
            var placardCount = 0
            var surgeleCount = 0
            var caveCount = 0
            for (locName in locationNames) {
                when (resolveLocationBucket(locName)) {
                    FILTER_FRIGO -> frigoCount++
                    FILTER_SURGELE -> surgeleCount++
                    FILTER_CAVE -> caveCount++
                    else -> placardCount++
                }
            }
            return TabBucketCounts(
                total = locationNames.size,
                frigo = frigoCount,
                placard = placardCount,
                surgele = surgeleCount,
                cave = caveCount
            )
        }

        /**
         * Filtre la liste d'[ingredients] selon la requête textuelle, le mode focalisé, le sous-emplacement ou l'onglet.
         */
        internal fun filterIngredients(
            ingredients: List<Ingredient>,
            rawQuery: String?,
            focusedLocationId: Long?,
            focusedLocationIds: Set<Long>,
            selectedLocationFilter: String,
            activeSubLocationIds: Set<Long>?,
            locationNameResolver: (Ingredient) -> String
        ): List<Ingredient> {
            val cleanQuery = stripAccents(rawQuery)
            return ingredients.filter { ingredient ->
                val locName = locationNameResolver(ingredient)
                val matchesText = cleanQuery.isBlank() ||
                    stripAccents(ingredient.name).contains(cleanQuery) ||
                    stripAccents(ingredient.category).contains(cleanQuery) ||
                    stripAccents(ingredient.description).contains(cleanQuery) ||
                    stripAccents(locName).contains(cleanQuery)

                val matchesLocation = when {
                    focusedLocationId != null -> ingredient.locationId != null && ingredient.locationId in focusedLocationIds
                    activeSubLocationIds != null -> ingredient.locationId != null && ingredient.locationId in activeSubLocationIds
                    else -> matchesLocationFilter(locName, selectedLocationFilter)
                }

                matchesText && matchesLocation
            }
        }

        fun stripAccents(text: String?): String =
            TextNormalizer.stripAccents(text)

        /**
         * Construit une map `locationId -> chemin hiérarchique complet`
         * (ex. `"Surgélateur > Tiroir 1 - Légumes"`), avec garde anti-cycle.
         */
        fun buildLocationPathMap(locations: List<Location>): Map<Long, String> {
            val byId = locations.associateBy { it.id }
            return locations.associate { loc ->
                val parts = mutableListOf<String>()
                val visited = mutableSetOf<Long>()
                var current: Location? = loc
                while (current != null && visited.add(current.id)) {
                    parts.add(0, current.name)
                    current = current.parentId?.let { byId[it] }
                }
                loc.id to parts.joinToString(" > ")
            }
        }

        /**
         * Retourne l'ensemble des identifiants composé de [rootId] et de tous ses sous-emplacements descendants.
         */
        fun collectDescendantLocationIds(rootId: Long, locations: List<Location>): Set<Long> {
            val byParent = locations.groupBy { it.parentId }
            val result = mutableSetOf<Long>()
            val queue = ArrayDeque<Long>()
            queue.add(rootId)
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                if (result.add(id)) {
                    byParent[id]?.forEach { child -> queue.add(child.id) }
                }
            }
            return result
        }

        fun isFrigoLocation(locNameLower: String): Boolean {
            return "frigo" in locNameLower || "fridge" in locNameLower || "réfrigérateur" in locNameLower || "refrigerateur" in locNameLower
        }

        fun isSurgeleLocation(locNameLower: String): Boolean {
            return "surgélateur" in locNameLower || "surgelateur" in locNameLower || "congélateur" in locNameLower || "congelateur" in locNameLower || "freezer" in locNameLower || "surgelés" in locNameLower || "surgeles" in locNameLower
        }

        fun isCaveLocation(locNameLower: String): Boolean {
            return "cave" in locNameLower || "cellar" in locNameLower || "boisson" in locNameLower || "boissons" in locNameLower || "drink" in locNameLower || "vin" in locNameLower || "bière" in locNameLower || "biere" in locNameLower || "bieres" in locNameLower || "légume" in locNameLower || "legume" in locNameLower || "vegetable" in locNameLower || "potato" in locNameLower || "pomme de terre" in locNameLower || "oignon" in locNameLower || "onion" in locNameLower || "ail" in locNameLower || "garlic" in locNameLower || "échalote" in locNameLower || "echalote" in locNameLower
        }

        /**
         * Détermine de manière unique l'onglet d'appartenance d'un emplacement (ou chemin hiérarchique).
         * Priorise le segment racine (avant `>`) pour éviter qu'un sous-emplacement comme
         * `Surgélateur > Tiroir 1 - Légumes` ou `Frigo > Bac à légumes` ne fuite vers `Cave`.
         */
        fun resolveLocationBucket(locName: String): String {
            val rootLower = locName.substringBefore(">").trim().lowercase()
            when {
                isFrigoLocation(rootLower) -> return FILTER_FRIGO
                isSurgeleLocation(rootLower) -> return FILTER_SURGELE
                "cave" in rootLower || "cellar" in rootLower -> return FILTER_CAVE
                "placard" in rootLower || "pantry" in rootLower || "armoire" in rootLower -> return FILTER_PLACARD
            }

            val fullLower = locName.lowercase()
            return when {
                isFrigoLocation(fullLower) -> FILTER_FRIGO
                isSurgeleLocation(fullLower) -> FILTER_SURGELE
                isCaveLocation(fullLower) -> FILTER_CAVE
                else -> FILTER_PLACARD
            }
        }

        fun matchesLocationFilter(locName: String, filter: String): Boolean {
            if (filter == FILTER_ALL) return true
            return resolveLocationBucket(locName) == filter
        }

        /**
         * Résout l'identifiant d'emplacement [LocationType.INGREDIENT] à pré-sélectionner lors de l'ajout
         * d'un ingrédient depuis l'onglet actif [filter].
         * Retourne `null` pour l'onglet [FILTER_ALL] ou si aucun emplacement ne correspond.
         */
        fun resolveDefaultLocationIdForFilter(filter: String, locations: List<Location>): Long? {
            if (filter == FILTER_ALL || locations.isEmpty()) return null
            val ingredientLocs = locations.filter { it.type == LocationType.INGREDIENT }
            if (ingredientLocs.isEmpty()) return null

            val cleanFilter = stripAccents(filter)
            val exactRoot = ingredientLocs.firstOrNull { it.parentId == null && stripAccents(it.name) == cleanFilter }
            if (exactRoot != null) return exactRoot.id

            val matchingRoot = ingredientLocs.firstOrNull { it.parentId == null && matchesLocationFilter(it.name, filter) }
            if (matchingRoot != null) return matchingRoot.id

            return ingredientLocs.firstOrNull { matchesLocationFilter(it.name, filter) }?.id
        }

        /**
         * Retourne les sous-emplacements (`parentId != null`) rattachés à l'onglet actif [filter],
         * triés par chemin hiérarchique complet. Retourne une liste vide pour [FILTER_ALL].
         */
        fun resolveSubLocationsForFilter(
            filter: String,
            locations: List<Location>,
            pathMap: Map<Long, String>
        ): List<Location> {
            if (filter == FILTER_ALL || locations.isEmpty()) return emptyList()
            return locations
                .filter { loc ->
                    loc.type == LocationType.INGREDIENT &&
                        loc.parentId != null &&
                        resolveLocationBucket(pathMap[loc.id] ?: loc.name) == filter
                }
                .sortedBy { (pathMap[it.id] ?: it.name).lowercase() }
        }

        /**
         * Résout le nom/chemin d'emplacement d'un ingrédient sans jamais lever d'exception,
         * même si `locationNamesMap` n'est pas encore chargé ou si la catégorie est libre (ex. `"Potager"`).
         */
        fun resolveIngredientLocationNameOrFallback(
            locationId: Long?,
            locationNamesMap: Map<Long, String>,
            category: String?,
            context: Context
        ): String {
            val mapped = locationId?.let { locationNamesMap[it] }
            if (!mapped.isNullOrBlank()) return mapped
            return try {
                IngredientAdapter.resolveLocationName(locationId, locationNamesMap, category, context)
            } catch (_: Exception) {
                context.getString(R.string.location_default_placard)
            }
        }

        /**
         * Résout la politique de stock par défaut à pré-sélectionner selon l'onglet actif [filter] :
         * - `GARDEN` (*Jardin / Maison*) sur l'onglet [FILTER_SURGELE] (produits du jardin congelés sans réassort).
         * - `null` sur les autres onglets (laisse le défaut de [EditIngredientActivity]).
         */
        fun resolveDefaultStockPolicyForFilter(filter: String): String? {
            return if (filter == FILTER_SURGELE) StockPolicy.GARDEN else null
        }
    }
}
