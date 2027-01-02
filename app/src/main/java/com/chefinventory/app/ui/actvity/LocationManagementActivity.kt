package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.widget.ArrayAdapter
import android.widget.EditText
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityLocationManagementBinding
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.ui.adapter.LocationAdapter
import com.chefinventory.app.ui.model.DisplayLocation
import com.chefinventory.app.ui.viewmodel.LocationViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TraceMessages
import com.chefinventory.app.utils.observeOnce
import com.parabd.lib.traceability.utils.LogManager

/**
 * An activity for managing the hierarchical structure of storage locations.
 * Supports different [LocationType]s (Ingredient, Recipe).
 */
class LocationManagementActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "LocationManagement"
        const val EXTRA_LOCATION_TYPE: String = "location_type"

        /**
         * Construit un [Intent] explicite vers [LocationManagementActivity] pour un [type] donné.
         */
        fun createIntent(context: Context, type: LocationType = LocationType.INGREDIENT): Intent =
            Intent(context, LocationManagementActivity::class.java).apply {
                putExtra(EXTRA_LOCATION_TYPE, type.ordinal)
            }

        /**
         * Construit l'[Intent] vers [IngredientListActivity] filtré sur [locationId] / [locationName].
         */
        internal fun createIngredientListIntent(
            context: Context,
            locationId: Long,
            locationName: String
        ): Intent = IngredientListActivity.createIntent(context, locationId, locationName)

        /**
         * Résout en sécurité un ordinal de [LocationType] (repli sur [LocationType.INGREDIENT] si hors bornes).
         */
        internal fun resolveLocationType(ordinal: Int): LocationType {
            val resolved = LocationType.entries.getOrNull(ordinal)
            if (resolved == null) {
                LogManager.w(TAG, TraceMessages.LocationManagement.invalidLocationTypeOrdinal(ordinal))
                return LocationType.INGREDIENT
            }
            return resolved
        }

        /**
         * Vérifie si [potentialChild] est un descendant de [locationToMove] dans [locationMap]
         * (protégé contre les cycles).
         */
        internal fun isDescendant(
            potentialChild: Location,
            locationToMove: Location,
            locationMap: Map<Long, DisplayLocation>
        ): Boolean {
            var current: Location? = potentialChild
            val visited = mutableSetOf<Long>()
            while (current != null && visited.add(current.id)) {
                val parentId = current.parentId ?: return false
                if (parentId == locationToMove.id) return true
                current = locationMap[parentId]?.location
            }
            return false
        }

        /**
         * Retourne la liste des parents candidats valides pour déplacer [locationToMove]
         * (exclut lui-même et tous ses descendants).
         */
        internal fun filterPossibleParents(
            locationToMove: Location,
            allLocations: List<DisplayLocation>
        ): List<DisplayLocation> {
            val locationMap = allLocations.associateBy { it.location.id }
            return allLocations.filter {
                it.location.id != locationToMove.id && !isDescendant(it.location, locationToMove, locationMap)
            }
        }

        /**
         * Construit les libellés indentés des choix de parent, précédés de [rootLabel].
         */
        internal fun formatParentChoiceLabels(
            possibleParents: List<DisplayLocation>,
            rootLabel: String
        ): List<String> {
            val labels = mutableListOf(rootLabel)
            labels.addAll(possibleParents.map { "    ".repeat(it.depth) + it.location.name })
            return labels
        }

        /**
         * Reconstruit le chemin hiérarchique complet (`Parent > Enfant`) d'un emplacement
         * (protégé contre les cycles).
         */
        internal fun getFullPath(
            locationId: Long,
            allLocations: List<DisplayLocation>,
            unknownLabel: String = "Unknown"
        ): String {
            val locationMap = allLocations.associateBy { it.location.id }
            val pathParts = mutableListOf<String>()
            val visited = mutableSetOf<Long>()
            var currentId: Long? = locationId
            while (currentId != null && visited.add(currentId)) {
                val currentLocation = locationMap[currentId]?.location
                if (currentLocation == null) {
                    pathParts.add(0, unknownLabel)
                    currentId = null
                } else {
                    pathParts.add(0, currentLocation.name)
                    currentId = currentLocation.parentId
                }
            }
            return pathParts.joinToString(" > ")
        }
    }

    private lateinit var binding: ActivityLocationManagementBinding
    private lateinit var locationAdapter: LocationAdapter
    private var currentType: LocationType = LocationType.INGREDIENT

    private val viewModel: LocationViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLocationManagementBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val typeOrdinal = intent.getIntExtra(EXTRA_LOCATION_TYPE, LocationType.INGREDIENT.ordinal)
        currentType = resolveLocationType(typeOrdinal)
        LogManager.i(TAG, TraceMessages.LocationManagement.screenOpened(currentType.name))
        viewModel.setLocationType(currentType)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            title = when (currentType) {
                LocationType.INGREDIENT -> getString(R.string.ingredients_management_title)
                LocationType.RECIPE -> getString(R.string.recipes_management_title)
            }
        }

        setupRecyclerView()

        binding.fabAddLocation.setOnClickListener {
            showAddLocationDialog(null)
        }

        var latestLocations: List<Location> = emptyList()
        var latestIngredientLocationIds: List<Long?> = emptyList()

        fun refreshItemCounts() {
            if (currentType == LocationType.INGREDIENT && latestLocations.isNotEmpty()) {
                val counts = LocationViewModel.computeRecursiveItemCounts(
                    latestLocations,
                    latestIngredientLocationIds
                )
                locationAdapter.setItemCounts(counts)
            }
        }

        viewModel.allLocations.observe(this) { locations ->
            latestLocations = locations
            refreshItemCounts()
        }

        if (currentType == LocationType.INGREDIENT) {
            val app = application as ChefInventoryApplication
            app.ingredientRepository.getAll().observe(this) { ingredients ->
                latestIngredientLocationIds = ingredients.map { it.locationId }
                refreshItemCounts()
            }
        }

        viewModel.visibleLocations.observe(this) {
            locationAdapter.submitList(it)
        }

        viewModel.displayLocations.observeOnce(this) { locations ->
            if (locations.isNotEmpty()) {
                viewModel.expandAll()
            }
        }
    }

    private fun showLocationOptionsDialog(location: Location) {
        val options = arrayOf(
            getString(R.string.modifier_le_nom),
            getString(R.string.ajouter_un_sous_emplacement),
            getString(R.string.changer_de_parent),
            getString(R.string.supprimer)
        )

        AlertDialog.Builder(this)
            .setTitle(location.name)
            .setItems(options) { dialog, which ->
                when (which) {
                    0 -> showEditLocationDialog(location)
                    1 -> showAddLocationDialog(location)
                    2 -> showChangeParentDialog(location)
                    3 -> showDeleteConfirmationDialog(location)
                }
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.annuler), null)
            .show()
    }

    private fun showChangeParentDialog(locationToMove: Location) {
        viewModel.displayLocations.observeOnce(this) { allLocations ->
            val possibleParents = filterPossibleParents(locationToMove, allLocations)
            val displayItems = formatParentChoiceLabels(possibleParents, getString(R.string.la_racine))
            val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, displayItems)

            AlertDialog.Builder(this)
                .setTitle(getString(R.string.move_location_to_title, locationToMove.name))
                .setAdapter(adapter) { dialog, which ->
                    val newParentId = if (which == 0) null else possibleParents[which - 1].location.id
                    LogManager.i(
                        TAG,
                        TraceMessages.LocationManagement.locationParentChanged(
                            locationToMove.id,
                            newParentId != null
                        )
                    )
                    viewModel.updateLocationParent(locationToMove.id, newParentId)
                    dialog.dismiss()
                }
                .setNegativeButton(getString(R.string.annuler), null)
                .show()
        }
    }

    private fun showAddLocationDialog(parentLocation: Location?) {
        val editText = EditText(this)
        val title = if (parentLocation == null) {
            getString(R.string.nouvel_emplacement)
        } else {
            getString(R.string.nouveau_sous_emplacement_pour, parentLocation.name)
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(editText)
            .setPositiveButton(getString(R.string.ajouter)) { dialog, _ ->
                val name = editText.text.toString()
                if (name.isNotBlank()) {
                    LogManager.i(TAG, TraceMessages.LocationManagement.locationAdded(parentLocation != null))
                    viewModel.insert(name, parentLocation?.id)
                }
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.annuler), null)
            .show()
    }

    private fun showEditLocationDialog(location: Location) {
        val editText = EditText(this)
        editText.setText(location.name)

        AlertDialog.Builder(this)
            .setTitle(getString(R.string.modifier_l_emplacement))
            .setView(editText)
            .setPositiveButton(getString(R.string.modifier)) { dialog, _ ->
                val newName = editText.text.toString()
                if (newName.isNotBlank()) {
                    LogManager.i(TAG, TraceMessages.LocationManagement.locationRenamed(location.id))
                    viewModel.update(location.copy(name = newName))
                }
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.annuler), null)
            .show()
    }

    private fun showDeleteConfirmationDialog(location: Location) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.supprimer_l_emplacement))
            .setMessage(getString(R.string.delete_location_confirmation_message, location.name))
            .setPositiveButton(getString(R.string.supprimer)) { dialog, _ ->
                LogManager.i(TAG, TraceMessages.LocationManagement.locationDeleted(location.id))
                viewModel.delete(location)
                dialog.dismiss()
            }
            .setNegativeButton(getString(R.string.annuler), null)
            .show()
    }

    internal fun onEditLocationRequested(locationId: Long) {
        val displayLocation = locationAdapter.currentList.find { it.location.id == locationId } ?: return
        showLocationOptionsDialog(displayLocation.location)
    }

    private fun setupRecyclerView() {
        locationAdapter = LocationAdapter(
            onToggleExpand = { locationId -> viewModel.toggleExpansion(locationId) },
            onEdit = ::onEditLocationRequested,
            onItemCountClick = { locationId ->
                if (currentType == LocationType.INGREDIENT) {
                    viewModel.displayLocations.observeOnce(this) { allDisplayLocations ->
                        val fullPath = getFullPath(
                            locationId = locationId,
                            allLocations = allDisplayLocations,
                            unknownLabel = getString(R.string.location_unknown)
                        )
                        LogManager.i(
                            TAG,
                            TraceMessages.LocationManagement.openingIngredientsForLocation(locationId)
                        )
                        startActivity(createIngredientListIntent(this, locationId, fullPath))
                    }
                }
            }
        )
        binding.rvLocations.apply {
            adapter = locationAdapter
            layoutManager = LinearLayoutManager(this@LocationManagementActivity)
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
