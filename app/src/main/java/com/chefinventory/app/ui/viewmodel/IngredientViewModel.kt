package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.ui.actvity.EditIngredientActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel de l'écran listant les ingrédients du garde-manger avec suppression et ajustement rapide du stock.
 *
 * @property repository Dépôt Room des ingrédients.
 * @property locationRepository Dépôt Room des emplacements de stockage.
 */
class IngredientViewModel(
    private val repository: IngredientRepository,
    private val locationRepository: LocationRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private var locationId: Long = -1L

    /**
     * Définit l'identifiant de l'emplacement actif utilisé comme filtre de liste.
     *
     * @param id Identifiant de l'emplacement, ou `-1L` pour afficher tout le garde-manger.
     */
    fun setLocation(id: Long) {
        locationId = id
    }

    /**
     * Met à jour le terme de recherche courant dans la liste des ingrédients.
     *
     * @param query Texte recherché par l'utilisateur.
     */
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** Flux LiveData exposant l'ensemble des ingrédients du garde-manger. */
    val ingredients: LiveData<List<Ingredient>> = repository.getAll()

    /**
     * Supprime [ingredient] du garde-manger en arrière-plan.
     *
     * @param ingredient L'ingrédient à supprimer.
     * @return Le [kotlinx.coroutines.Job] de la coroutine de suppression.
     */
    fun delete(ingredient: Ingredient) = viewModelScope.launch {
        repository.delete(ingredient)
    }

    /**
     * Ajuste rapidement la quantité d'un ingrédient depuis la liste du stock (`+1` pas ou `-1` pas),
     * bornée à `>= 0.0`, et persiste la mise à jour en base de données.
     *
     * @param ingredient L'ingrédient dont la quantité doit être ajustée.
     * @param deltaSign Sens d'ajustement (`+1` pour incrémenter, `-1` pour décrémenter).
     * @return Le [kotlinx.coroutines.Job] de la coroutine de mise à jour.
     */
    fun adjustQuantity(ingredient: Ingredient, deltaSign: Int) = viewModelScope.launch {
        val currentQty = ingredient.quantity ?: 0.0
        val step = EditIngredientActivity.calculateQuantityStep(ingredient.unit.orEmpty())
        val updatedQty = (currentQty + deltaSign * step).coerceAtLeast(0.0)
        if (updatedQty == currentQty && ingredient.quantity != null) return@launch
        repository.update(
            ingredient.copy(
                quantity = updatedQty,
                toBuy = if (updatedQty > 0.0) false else ingredient.toBuy,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
