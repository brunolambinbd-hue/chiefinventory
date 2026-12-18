package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.asFlow
import androidx.lifecycle.asLiveData
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.ui.model.DisplayLocation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * ViewModel for the location management screen.
 * Supports filtering by [LocationType] to distinguish between Ingredient and Recipe locations.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocationViewModel(private val repository: LocationRepository) : ViewModel() {

    private val _currentType = MutableStateFlow(LocationType.INGREDIENT)
    val currentType: MutableStateFlow<LocationType> = _currentType

    /** A LiveData list of locations filtered by the current type. */
    val allLocations: LiveData<List<Location>> = _currentType.flatMapLatest { type ->
        repository.getAllByType(type).asFlow()
    }.asLiveData()

    private val _expandedStates = MutableLiveData<Set<Long>>(emptySet())

    /** 
     * The complete hierarchical list of locations. 
     */
    val displayLocations: LiveData<List<DisplayLocation>> = allLocations.asFlow().map { buildDisplayList(it) }.asLiveData()

    /** 
     * Visible locations now simply returns all display locations.
     */
    val visibleLocations: LiveData<List<DisplayLocation>> = displayLocations

    fun setLocationType(type: LocationType) {
        _currentType.value = type
    }

    fun toggleExpansion(locationId: Long) {
        val currentExpanded = _expandedStates.value
        _expandedStates.value = toggleLocationExpandedState(currentExpanded, locationId)
    }

    fun expandAll() {
        val all = displayLocations.value
        if (all != null) {
            _expandedStates.value = extractParentIds(all)
        }
    }

    fun insert(name: String, parentId: Long?): Job = viewModelScope.launch {
        repository.insert(Location(name = name, parentId = parentId, type = _currentType.value))
    }

    fun update(location: Location): Job = viewModelScope.launch {
        repository.update(location)
    }

    fun delete(location: Location): Job = viewModelScope.launch {
        repository.delete(location)
    }

    fun updateLocationParent(locationId: Long, newParentId: Long?): Job = viewModelScope.launch {
        repository.updateLocationParent(locationId, newParentId)
    }

    companion object {
        fun toggleLocationExpandedState(currentExpanded: Set<Long>?, locationId: Long): Set<Long> {
            val set = if (currentExpanded != null) {
                currentExpanded
            } else {
                emptySet()
            }

            if (locationId in set) {
                return set - locationId
            } else {
                return set + locationId
            }
        }

        fun extractParentIds(displayLocations: List<DisplayLocation>): Set<Long> {
            return displayLocations.mapNotNull { displayLocation ->
                displayLocation.location.parentId
            }.toSet()
        }

        fun buildDisplayList(locations: List<Location>): List<DisplayLocation> {
            val displayList = mutableListOf<DisplayLocation>()
            val locationsByParent = locations.groupBy { it.parentId }

            fun addChildren(parentId: Long?, depth: Int) {
                val children = locationsByParent[parentId]
                if (children != null) {
                    children.sortedBy { it.name }.forEach { location ->
                        displayList.add(DisplayLocation(location, depth))
                        addChildren(location.id, depth + 1)
                    }
                }
            }

            addChildren(null, 0)
            return displayList
        }

        /**
         * Calcule pour chaque emplacement le nombre total d'ingrédients qu'il contient,
         * en incluant récursivement tous ses sous-emplacements (ex. `Surgélateur` = somme de tous ses tiroirs).
         */
        fun computeRecursiveItemCounts(
            locations: List<Location>,
            ingredientLocationIds: List<Long?>
        ): Map<Long, Int> {
            val directCounts = mutableMapOf<Long, Int>()
            for (locId in ingredientLocationIds) {
                if (locId != null) {
                    directCounts[locId] = (directCounts[locId] ?: 0) + 1
                }
            }

            val childrenByParent = locations.groupBy { it.parentId }
            val result = mutableMapOf<Long, Int>()

            fun computeFor(locationId: Long, visited: MutableSet<Long>): Int {
                result[locationId]?.let { return it }
                if (!visited.add(locationId)) return 0
                var total = directCounts[locationId] ?: 0
                val children = childrenByParent[locationId].orEmpty()
                for (child in children) {
                    total += computeFor(child.id, visited)
                }
                result[locationId] = total
                return total
            }

            for (loc in locations) {
                computeFor(loc.id, mutableSetOf())
            }
            return result
        }
    }
}
