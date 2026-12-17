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
 * ViewModel for the ingredient list screen.
 */
class IngredientViewModel(
    private val repository: IngredientRepository,
    private val locationRepository: LocationRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private var locationId: Long = -1L

    fun setLocation(id: Long) {
        locationId = id
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    val ingredients: LiveData<List<Ingredient>> = repository.getAll()

    fun delete(ingredient: Ingredient) = viewModelScope.launch {
        repository.delete(ingredient)
    }

    /**
     * Ajuste rapidement la quantité d'un ingrédient depuis la liste du stock (+1 pas ou -1 pas),
     * bornée à >= 0.0, et persiste la mise à jour en base de données.
     */
    fun adjustQuantity(ingredient: Ingredient, deltaSign: Int) = viewModelScope.launch {
        val currentQty = ingredient.quantity ?: 0.0
        val step = EditIngredientActivity.calculateQuantityStep(ingredient.unit.orEmpty())
        val updatedQty = (currentQty + deltaSign * step).coerceAtLeast(0.0)
        if (updatedQty == currentQty && ingredient.quantity != null) return@launch
        repository.update(
            ingredient.copy(
                quantity = updatedQty,
                updatedAt = System.currentTimeMillis()
            )
        )
    }
}
