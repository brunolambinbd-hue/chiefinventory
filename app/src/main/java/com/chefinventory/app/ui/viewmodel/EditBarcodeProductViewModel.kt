package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.repository.OpenFoodFactsRepository
import kotlinx.coroutines.launch

/**
 * ViewModel dédié à la création, au chargement et à la sauvegarde d'un Produit Code-Barres Open Food Facts (Niveau 2).
 *
 * @property offRepository Dépôt Open Food Facts local/distant pour lire et sauvegarder les produits EAN.
 */
class EditBarcodeProductViewModel(
    private val offRepository: OpenFoodFactsRepository
) : ViewModel() {

    private val _product = MutableLiveData<OpenFoodFactsProduct?>()

    /** Produit Open Food Facts chargé pour édition, ou `null` s'il n'existe pas encore. */
    val product: LiveData<OpenFoodFactsProduct?> = _product

    private val _isLoading = MutableLiveData<Boolean>()

    /** Indique si une opération de chargement ou d'enregistrement est en cours. */
    val isLoading: LiveData<Boolean> = _isLoading

    private val _saveStatus = MutableLiveData<String?>()

    /** Message de statut (succès ou erreur) suite à la sauvegarde d'un produit. */
    val saveStatus: LiveData<String?> = _saveStatus

    /**
     * Charge le produit correspondant à [barcode] depuis [offRepository] et alimente [product].
     *
     * @param barcode Code-barres EAN à rechercher (ignoré si nul ou blanc).
     * @return Le [kotlinx.coroutines.Job] de la coroutine de chargement.
     */
    fun loadProduct(barcode: String?) = viewModelScope.launch {
        if (barcode.isNullOrBlank()) return@launch
        _isLoading.value = true
        try {
            _product.value = offRepository.getProductByBarcode(barcode)
        } catch (_: Exception) {
            _product.value = null
        } finally {
            _isLoading.value = false
        }
    }

    /**
     * Valide le code-barres, nettoie les champs saisis et enregistre localement un [OpenFoodFactsProduct].
     *
     * @param barcode Code-barres EAN13 obligatoire.
     * @param productName Nom commercial du produit, optionnel.
     * @param brand Marque du produit, optionnelle.
     * @param quantityStr Contenance nette (ex. `"250 g"`), optionnelle.
     * @param nutriScore Grade Nutri-Score (normalisé en majuscules), optionnel.
     * @param imageUrl URL ou chemin d'image produit, optionnel.
     * @param ingredientsText Liste textuelle des ingrédients, optionnelle.
     * @return Le [kotlinx.coroutines.Job] de la coroutine d'enregistrement.
     */
    fun saveProduct(
        barcode: String,
        productName: String?,
        brand: String?,
        quantityStr: String?,
        nutriScore: String?,
        imageUrl: String?,
        ingredientsText: String?
    ) = viewModelScope.launch {
        val cleanBarcode = barcode.trim()
        if (cleanBarcode.isBlank()) {
            _saveStatus.value = "Erreur : Le code-barres EAN13 est obligatoire"
            return@launch
        }

        _isLoading.value = true
        try {
            val newProduct = OpenFoodFactsProduct(
                barcode = cleanBarcode,
                productName = cleanNullableString(productName),
                brand = cleanNullableString(brand),
                quantityStr = cleanNullableString(quantityStr),
                nutriScore = cleanNullableString(nutriScore)?.uppercase(),
                imageUrl = cleanNullableString(imageUrl),
                ingredientsText = cleanNullableString(ingredientsText),
                timestampAdded = System.currentTimeMillis()
            )
            offRepository.saveProductLocally(newProduct)
            _saveStatus.value = "Produit '$cleanBarcode' enregistré avec succès !"
        } catch (_: Exception) {
            _saveStatus.value = "Erreur lors de l'enregistrement du produit code-barres"
        } finally {
            _isLoading.value = false
        }
    }

    /**
     * Nettoie une chaîne optionnelle en supprimant les espaces périphériques et en retournant `null` si elle est vide.
     *
     * @param input Chaîne brute issue d'un champ de formulaire.
     * @return Chaîne nettoyée non vide, ou `null`.
     */
    private fun cleanNullableString(input: String?): String? {
        if (input == null) return null
        val trimmed = input.trim()
        return if (trimmed.isBlank()) null else trimmed
    }

    /**
     * Efface le dernier message de statut de sauvegarde [saveStatus].
     */
    fun clearSaveStatus() {
        _saveStatus.value = null
    }
}
