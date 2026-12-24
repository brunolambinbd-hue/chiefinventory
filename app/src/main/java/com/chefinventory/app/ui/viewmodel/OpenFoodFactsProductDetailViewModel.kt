package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repository.OpenFoodFactsRepository
import kotlinx.coroutines.launch

/**
 * ViewModel pour l'écran de visualisation détaillée d'une fiche produit ou taxonomie Open Food Facts (Niveau 2)
 * et son importation directe dans le garde-manger.
 *
 * @property offRepository Dépôt Open Food Facts pour rechercher un produit EAN ou une entrée de taxonomie.
 * @property ingredientRepository Dépôt optionnel des ingrédients pour persister un import dans le garde-manger.
 */
class OpenFoodFactsProductDetailViewModel(
    private val offRepository: OpenFoodFactsRepository,
    private val ingredientRepository: IngredientRepository? = null
) : ViewModel() {

    private val _product = MutableLiveData<OpenFoodFactsProduct?>()

    /** Produit Open Food Facts trouvé par code-barres, ou `null` si une fiche taxonomie est affichée. */
    val product: LiveData<OpenFoodFactsProduct?> = _product

    private val _taxonomy = MutableLiveData<OpenFoodFactsTaxonomy?>()

    /** Entrée de taxonomie Open Food Facts chargée en détail, ou `null`. */
    val taxonomy: LiveData<OpenFoodFactsTaxonomy?> = _taxonomy

    private val _isLoading = MutableLiveData<Boolean>()

    /** Indique si la recherche détaillée du produit/taxonomie est en cours. */
    val isLoading: LiveData<Boolean> = _isLoading

    private val _importStatus = MutableLiveData<String?>()

    /** Message de statut (succès ou erreur) suite à l'importation dans le garde-manger. */
    val importStatus: LiveData<String?> = _importStatus

    /**
     * Charge la fiche détaillée par ordre de priorité : code-barres EAN, identifiant de taxonomie,
     * nom exact en taxonomie, recherche floue, puis fiche de repli construite depuis [cleanName].
     *
     * @param barcode Code-barres EAN optionnel.
     * @param cleanName Nom d'aliment optionnel pour la recherche en taxonomie.
     * @param taxonomyId Identifiant Room de la taxonomie (`0L` si non fourni).
     * @param category Catégorie de repli utilisée si aucune entrée existante n'est trouvée.
     * @return Le [kotlinx.coroutines.Job] de la coroutine de chargement.
     */
    fun loadProduct(barcode: String?, cleanName: String?, taxonomyId: Long = 0L, category: String? = null) = viewModelScope.launch {
        _isLoading.value = true
        try {
            val cleanBarcode = barcode?.trim()
            if (!cleanBarcode.isNullOrBlank()) {
                val foundProduct = offRepository.getProductByBarcode(cleanBarcode)
                if (foundProduct != null) {
                    _product.value = foundProduct
                    return@launch
                }
            }

            if (taxonomyId > 0L) {
                val foundTaxonomy = offRepository.getTaxonomyById(taxonomyId)
                if (foundTaxonomy != null) {
                    _taxonomy.value = foundTaxonomy
                    return@launch
                }
            }

            val cleanNameTrimmed = cleanName?.trim()
            if (!cleanNameTrimmed.isNullOrBlank()) {
                val exactMatch = offRepository.getTaxonomyByExactName(cleanNameTrimmed)
                if (exactMatch != null) {
                    _taxonomy.value = exactMatch
                    return@launch
                }

                val matches = offRepository.searchTaxonomy(cleanNameTrimmed)
                if (matches.isNotEmpty()) {
                    _taxonomy.value = matches.first()
                } else {
                    _taxonomy.value = OpenFoodFactsTaxonomy(cleanName = cleanNameTrimmed, category = category)
                }
            }
        } catch (_: Exception) {
            _product.value = null
            _taxonomy.value = null
        } finally {
            _isLoading.value = false
        }
    }

    /**
     * Importe la fiche produit ou taxonomie actuellement affichée dans le garde-manger.
     *
     * @param defaultLocationId Identifiant d'emplacement cible par défaut (`2L` par défaut).
     * @return Le [kotlinx.coroutines.Job] de la coroutine d'importation.
     */
    fun importToPantry(defaultLocationId: Long = 2L) = viewModelScope.launch {
        if (ingredientRepository == null) return@launch
        val currentProd = _product.value
        val currentTax = _taxonomy.value

        val rawName = currentProd?.productName?.trim().takeUnless { it.isNullOrBlank() }
            ?: currentTax?.cleanName?.trim().takeUnless { it.isNullOrBlank() }
            ?: return@launch

        val ingredientName = rawName.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        val ingredientCat = currentProd?.brand?.trim().takeUnless { it.isNullOrBlank() }
            ?: currentTax?.category?.trim().takeUnless { it.isNullOrBlank() }
            ?: "Épicerie"

        try {
            val newIngredient = Ingredient(
                name = ingredientName,
                category = ingredientCat,
                locationId = defaultLocationId,
                quantity = 0.0,
                unit = "unité",
                description = currentProd?.ingredientsText ?: currentTax?.synonyms
            )
            ingredientRepository.insert(newIngredient)
            _importStatus.value = "Ingrédient '$ingredientName' ajouté à votre Garde-Manger !"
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
