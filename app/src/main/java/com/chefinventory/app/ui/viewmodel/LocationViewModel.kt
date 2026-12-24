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
 * ViewModel de l'écran de gestion des emplacements hiérarchiques ([Location]).
 * Permet de filtrer par [LocationType] (ingrédients ou recettes), de manipuler l'arborescence
 * et de calculer les compteurs récursifs d'articles par emplacement.
 *
 * @property repository Dépôt Room des emplacements.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocationViewModel(private val repository: LocationRepository) : ViewModel() {

    private val _currentType = MutableStateFlow(LocationType.INGREDIENT)

    /** Flux d'état exposant le [LocationType] actuellement sélectionné. */
    val currentType: MutableStateFlow<LocationType> = _currentType

    /** Liste LiveData des emplacements filtrés par le type courant [currentType]. */
    val allLocations: LiveData<List<Location>> = _currentType.flatMapLatest { type ->
        repository.getAllByType(type).asFlow()
    }.asLiveData()

    private val _expandedStates = MutableLiveData<Set<Long>>(emptySet())

    /** Liste hiérarchique aplatie de tous les emplacements enrichis de leur profondeur. */
    val displayLocations: LiveData<List<DisplayLocation>> = allLocations.asFlow().map { buildDisplayList(it) }.asLiveData()

    /** Emplacements visibles exposés à l'adaptateur (alias de [displayLocations]). */
    val visibleLocations: LiveData<List<DisplayLocation>> = displayLocations

    /**
     * Modifie le [LocationType] actif afin de basculer entre emplacements d'ingrédients et catégories de recettes.
     *
     * @param type Nouveau type d'emplacement à afficher.
     */
    fun setLocationType(type: LocationType) {
        _currentType.value = type
    }

    /**
     * Bascule l'état d'expansion de l'emplacement identifié par [locationId].
     *
     * @param locationId Identifiant de l'emplacement à déplier ou replier.
     */
    fun toggleExpansion(locationId: Long) {
        val currentExpanded = _expandedStates.value
        _expandedStates.value = toggleLocationExpandedState(currentExpanded, locationId)
    }

    /**
     * Déplie tous les emplacements parents présents dans [displayLocations].
     */
    fun expandAll() {
        val all = displayLocations.value
        if (all != null) {
            _expandedStates.value = extractParentIds(all)
        }
    }

    /**
     * Crée un nouvel emplacement du type actif [currentType] sous [parentId].
     *
     * @param name Nom du nouvel emplacement.
     * @param parentId Identifiant de l'emplacement parent, ou `null` pour un emplacement racine.
     * @return Le [Job] de la coroutine d'insertion.
     */
    fun insert(name: String, parentId: Long?): Job = viewModelScope.launch {
        repository.insert(Location(name = name, parentId = parentId, type = _currentType.value))
    }

    /**
     * Met à jour un emplacement existant en base de données.
     *
     * @param location Emplacement modifié à persister.
     * @return Le [Job] de la coroutine de mise à jour.
     */
    fun update(location: Location): Job = viewModelScope.launch {
        repository.update(location)
    }

    /**
     * Supprime [location] de la base de données.
     *
     * @param location Emplacement à supprimer.
     * @return Le [Job] de la coroutine de suppression.
     */
    fun delete(location: Location): Job = viewModelScope.launch {
        repository.delete(location)
    }

    /**
     * Déplace l'emplacement [locationId] sous un nouveau parent [newParentId].
     *
     * @param locationId Identifiant de l'emplacement à déplacer.
     * @param newParentId Nouvel identifiant parent, ou `null` pour le placer à la racine.
     * @return Le [Job] de la coroutine de mise à jour.
     */
    fun updateLocationParent(locationId: Long, newParentId: Long?): Job = viewModelScope.launch {
        repository.updateLocationParent(locationId, newParentId)
    }

    companion object {
        /**
         * Retourne un nouvel ensemble d'identifiants dépliés après bascule de [locationId].
         *
         * @param currentExpanded Ensemble actuel des identifiants dépliés, ou `null`.
         * @param locationId Identifiant à ajouter ou retirer.
         * @return Nouvel ensemble immuable après bascule.
         */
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

        /**
         * Extrait l'ensemble des identifiants parents non nuls référencés par [displayLocations].
         *
         * @param displayLocations Liste hiérarchique d'emplacements affichés.
         * @return Ensemble des identifiants d'emplacements ayant au moins un enfant.
         */
        fun extractParentIds(displayLocations: List<DisplayLocation>): Set<Long> {
            return displayLocations.mapNotNull { displayLocation ->
                displayLocation.location.parentId
            }.toSet()
        }

        /**
         * Construit la liste aplatie ordonnée par parcours en profondeur (tri alphabétique par niveau)
         * à partir de la liste brute [locations].
         *
         * @param locations Liste non ordonnée des emplacements Room.
         * @return Liste ordonnée de [DisplayLocation] avec leur profondeur hiérarchique.
         */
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
         *
         * @param locations Liste des emplacements formant la hiérarchie.
         * @param ingredientLocationIds Identifiants d'emplacement de chaque ingrédient en base (nullables).
         * @return Map associant chaque identifiant d'emplacement au total récursif d'ingrédients.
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
