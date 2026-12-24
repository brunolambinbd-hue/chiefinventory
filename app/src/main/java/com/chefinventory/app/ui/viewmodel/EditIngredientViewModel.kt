package com.chefinventory.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import kotlinx.coroutines.launch

/**
 * ViewModel de l'écran de création et d'édition d'un [Ingredient] du garde-manger.
 *
 * @param application Instance [Application] hôte.
 * @property repository Dépôt Room des ingrédients.
 * @property locationRepository Dépôt Room des emplacements de stockage.
 */
class EditIngredientViewModel(
    application: Application,
    private val repository: IngredientRepository,
    private val locationRepository: LocationRepository
) : AndroidViewModel(application) {

    private val _ingredient = MutableLiveData<Ingredient>()

    /** Ingrédient chargé pour l'édition courante. */
    val ingredient: LiveData<Ingredient> = _ingredient

    private val _imageUri = MutableLiveData<Uri?>()

    /** URI de la photo associée à l'ingrédient en cours d'édition. */
    val imageUri: LiveData<Uri?> = _imageUri

    /** Liste des emplacements disponibles de type [LocationType.INGREDIENT]. */
    val ingredientCategories: LiveData<List<Location>> = locationRepository.getAllByType(LocationType.INGREDIENT)

    /**
     * Charge un ingrédient par son identifiant [id] et initialise [ingredient] ainsi que [imageUri].
     *
     * @param id Identifiant Room de l'ingrédient à charger.
     */
    fun loadIngredient(id: Long) {
        viewModelScope.launch {
            val ingr = repository.getById(id)
            if (ingr != null) {
                _ingredient.value = ingr
                val uriStr = ingr.imageUri
                if (uriStr != null) {
                    _imageUri.value = Uri.parse(uriStr)
                }
            }
        }
    }

    /**
     * Met à jour l'URI de la photo sélectionnée pour l'ingrédient courant.
     *
     * @param uri Nouvelle URI d'image, ou `null` pour effacer la photo.
     */
    fun setImageUri(uri: Uri?) {
        _imageUri.value = uri
    }

    /**
     * Insère un nouvel ingrédient en base de données.
     *
     * @param ingredient L'ingrédient à créer.
     * @return Le [kotlinx.coroutines.Job] de la coroutine d'insertion.
     */
    fun insert(ingredient: Ingredient) = viewModelScope.launch {
        repository.insert(ingredient)
    }

    /**
     * Met à jour un ingrédient existant en base de données.
     *
     * @param ingredient L'ingrédient modifié à persister.
     * @return Le [kotlinx.coroutines.Job] de la coroutine de mise à jour.
     */
    fun update(ingredient: Ingredient) = viewModelScope.launch {
        repository.update(ingredient)
    }

    /**
     * Supprime définitivement [ingredient] du garde-manger.
     *
     * @param ingredient L'ingrédient à supprimer.
     * @return Le [kotlinx.coroutines.Job] de la coroutine de suppression.
     */
    fun delete(ingredient: Ingredient) = viewModelScope.launch {
        repository.delete(ingredient)
    }
}
