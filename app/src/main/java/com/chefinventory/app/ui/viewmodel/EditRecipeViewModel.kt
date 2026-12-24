package com.chefinventory.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import kotlinx.coroutines.launch

/**
 * ViewModel de l'écran de création, consultation et modification d'une [Recipe] et de ses ingrédients.
 *
 * @property repository Dépôt Room des recettes et ingrédients de recettes.
 * @property locationRepository Dépôt Room des catégories/emplacements de recettes.
 */
class EditRecipeViewModel(
    private val repository: RecipeRepository,
    private val locationRepository: LocationRepository
) : ViewModel() {

    private val _recipe = MutableLiveData<Recipe?>()

    /** Recette actuellement chargée pour édition, ou `null` si introuvable. */
    val recipe: LiveData<Recipe?> = _recipe

    private val _recipeIngredients = MutableLiveData<List<RecipeIngredient>>()

    /** Liste réactive des ingrédients associés à la recette. */
    val recipeIngredients: LiveData<List<RecipeIngredient>> = _recipeIngredients

    private val _imageUri = MutableLiveData<Uri?>()

    /** URI de la photo associée à la recette. */
    val imageUri: LiveData<Uri?> = _imageUri

    /** Catégories de recettes disponibles ([LocationType.RECIPE]). */
    val recipeCategories: LiveData<List<Location>> = locationRepository.getAllByType(LocationType.RECIPE)

    /**
     * Charge de manière asynchrone la recette identifiée par [id] dans [recipe].
     *
     * @param id Identifiant Room de la recette.
     */
    fun loadRecipe(id: Long) {
        viewModelScope.launch {
            val recipeData = repository.getRecipeById(id)
            _recipe.value = recipeData
        }
    }

    /**
     * Retourne le flux LiveData des [RecipeIngredient] rattachés à [recipeId].
     *
     * @param recipeId Identifiant Room de la recette.
     * @return LiveData observant la liste des ingrédients de la recette.
     */
    fun getIngredientsForRecipe(recipeId: Long): LiveData<List<RecipeIngredient>> {
        return repository.getIngredientsForRecipe(recipeId)
    }

    /**
     * Met à jour l'URI de l'image sélectionnée pour la recette.
     *
     * @param uri Nouvelle URI d'image, ou `null` pour la réinitialiser.
     */
    fun setImageUri(uri: Uri?) {
        _imageUri.value = uri
    }

    /**
     * Insère une nouvelle recette puis enregistre ses ingrédients liés à l'identifiant généré.
     *
     * @param recipe Recette à créer.
     * @param ingredients Liste des ingrédients à associer à la recette.
     */
    fun insert(recipe: Recipe, ingredients: List<RecipeIngredient>) {
        viewModelScope.launch {
            val recipeId = repository.insertRecipe(recipe)
            val ingredientsWithId = ingredients.map { it.copy(recipeId = recipeId) }
            repository.insertRecipeIngredients(ingredientsWithId)
        }
    }

    /**
     * Met à jour une recette existante et remplace intégralement ses ingrédients associés.
     *
     * @param recipe Recette mise à jour.
     * @param ingredients Nouvelle liste complète des ingrédients de la recette.
     */
    fun update(recipe: Recipe, ingredients: List<RecipeIngredient>) {
        viewModelScope.launch {
            repository.updateRecipe(recipe)
            repository.deleteIngredientsByRecipeId(recipe.id)
            val ingredientsWithId = ingredients.map { it.copy(recipeId = recipe.id) }
            repository.insertRecipeIngredients(ingredientsWithId)
        }
    }

    /**
     * Supprime les ingrédients rattachés à [recipe] puis supprime la recette elle-même.
     *
     * @param recipe Recette à supprimer.
     */
    fun delete(recipe: Recipe) {
        viewModelScope.launch {
            repository.deleteIngredientsByRecipeId(recipe.id)
            repository.deleteRecipe(recipe)
        }
    }
}
