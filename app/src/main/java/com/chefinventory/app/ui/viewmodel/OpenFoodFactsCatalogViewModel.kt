package com.chefinventory.app.ui.viewmodel

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repository.OpenFoodFactsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel pour l'écran de consultation et recherche du Catalogue Open Food Facts (Niveau 2).
 *
 * Gère la recherche filtrée dans la taxonomie locale et l'importation optionnelle vers le Garde-Manger.
 *
 * @property offRepository Dépôt Open Food Facts donnant accès à la taxonomie locale paginée.
 * @property ingredientRepository Dépôt optionnel des ingrédients pour importer une fiche dans le stock.
 */
class OpenFoodFactsCatalogViewModel(
    private val offRepository: OpenFoodFactsRepository,
    private val ingredientRepository: IngredientRepository? = null
) : ViewModel() {

    private val _taxonomyList = MutableLiveData<List<OpenFoodFactsTaxonomy>>()

    /** Liste courante des entrées de taxonomie correspondant aux filtres actifs. */
    val taxonomyList: LiveData<List<OpenFoodFactsTaxonomy>> = _taxonomyList

    private val _isLoading = MutableLiveData<Boolean>()

    /** Indique si un chargement initial ou un filtrage de la taxonomie est en cours. */
    val isLoading: LiveData<Boolean> = _isLoading

    private val _importStatus = MutableLiveData<String?>()

    /** Message de retour affiché après l'import d'un aliment dans le garde-manger, ou `null`. */
    val importStatus: LiveData<String?> = _importStatus

    private var currentQuery: String = ""
    private var selectedCategoryCode: Int = 0
    private var selectedLetter: String? = null

    /**
     * Initialise la taxonomie locale (seeding sur [Dispatchers.IO] si [context] est fourni)
     * puis applique les filtres courants pour alimenter [taxonomyList].
     *
     * @param context Contexte Android optionnel permettant de déclencher le seeding Room initial.
     * @return Le [kotlinx.coroutines.Job] de la coroutine de chargement initial.
     */
    fun loadInitialData(context: Context? = null) = viewModelScope.launch {
        _isLoading.value = true
        try {
            if (context != null) {
                withContext(Dispatchers.IO) {
                    val database = AppDatabase.getDatabase(context)
                    OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(context, database)
                }
            }
            applyFilters()
        } catch (_: Exception) {
            _taxonomyList.value = emptyList()
        } finally {
            _isLoading.value = false
        }
    }

    /**
     * Met à jour le texte de recherche courant et relance le filtrage de la taxonomie.
     *
     * @param query Terme de recherche saisi par l'utilisateur.
     */
    fun search(query: String) {
        currentQuery = query.trim()
        applyFilters()
    }

    /**
     * Filtre le catalogue par code numérique de catégorie (`0` pour toutes les catégories).
     *
     * @param code Code de catégorie (borné à `>= 0`).
     */
    fun filterByCategoryCode(code: Int) {
        selectedCategoryCode = maxOf(0, code)
        applyFilters()
    }

    /**
     * Filtre le catalogue par libellé de catégorie Open Food Facts (résolu en code numérique interne).
     *
     * @param category Libellé de catégorie sélectionné, ou `null` pour réinitialiser le filtre.
     */
    fun filterByCategory(category: String?) {
        val cleanCat = category?.trim()
        selectedCategoryCode = when (cleanCat) {
            "Fruits & Légumes" -> 1
            "Produits Laitiers & Crémerie" -> 2
            "Huiles & Graisses" -> 3
            "Viandes Rouges" -> 4
            "Volailles" -> 5
            "Poissons & Crustacés" -> 6
            "Épices & Condiments" -> 7
            "Céréales & Farines" -> 8
            "Boissons" -> 9
            "Épicerie & Divers" -> 10
            else -> 0
        }
        applyFilters()
    }

    /**
     * Filtre le catalogue par lettre initiale (`"TOUS"` ou valeur vide/nulle pour désactiver le filtre).
     *
     * @param letter Lettre sélectionnée dans l'index alphabétique, ou `null`.
     */
    fun filterByLetter(letter: String?) {
        val cleanLetter = letter?.trim()
        selectedLetter = if (cleanLetter.isNullOrBlank() || cleanLetter.equals("TOUS", ignoreCase = true)) {
            null
        } else {
            cleanLetter.uppercase()
        }
        applyFilters()
    }

    /**
     * Combine les filtres actifs (catégorie, lettre initiale, requête textuelle) et interroge
     * [offRepository] pour rafraîchir [taxonomyList].
     *
     * @return Le [kotlinx.coroutines.Job] de la coroutine de requête.
     */
    private fun applyFilters() = viewModelScope.launch {
        _isLoading.value = true
        try {
            val letter = selectedLetter
            val searchPattern = when {
                letter != null && currentQuery.isNotBlank() -> "$letter%$currentQuery"
                letter != null -> "$letter%"
                else -> currentQuery
            }

            _taxonomyList.value = offRepository.getTaxonomyByCodePaged(
                categoryCode = selectedCategoryCode,
                query = searchPattern,
                limit = 200,
                offset = 0
            )
        } catch (_: Exception) {
            _taxonomyList.value = emptyList()
        } finally {
            _isLoading.value = false
        }
    }

    /**
     * Importe une entrée [taxonomy] dans le garde-manger sous forme d'[Ingredient] à quantité initiale `0.0`.
     *
     * @param taxonomy Entrée Open Food Facts sélectionnée.
     * @param defaultLocationId Identifiant d'emplacement par défaut (`2L` par défaut).
     * @return Le [kotlinx.coroutines.Job] de la coroutine d'insertion.
     */
    fun importToPantry(taxonomy: OpenFoodFactsTaxonomy, defaultLocationId: Long = 2L) = viewModelScope.launch {
        if (ingredientRepository == null) return@launch
        try {
            val categoryName = if (taxonomy.category.isNullOrBlank()) "Épicerie" else taxonomy.category.trim()
            val rawName = taxonomy.cleanName
            val formattedName = if (rawName.isEmpty()) {
                ""
            } else if (rawName[0].isLowerCase()) {
                rawName[0].titlecase() + rawName.substring(1)
            } else {
                rawName
            }
            val newIngredient = Ingredient(
                name = formattedName,
                category = categoryName,
                locationId = defaultLocationId,
                quantity = 0.0,
                unit = "unité"
            )
            ingredientRepository.insert(newIngredient)
            _importStatus.value = "Ingrédient '${newIngredient.name}' ajouté à votre Garde-Manger !"
        } catch (_: Exception) {
            _importStatus.value = "Erreur lors de l'ajout de l'ingrédient"
        }
    }

    /**
     * Efface le dernier message de statut d'importation [importStatus].
     */
    fun clearImportStatus() {
        _importStatus.value = null
    }
}
