package com.chefinventory.app.ui.dialog

import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.chefinventory.app.R
import com.chefinventory.app.databinding.DialogPackagingSearchBinding
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.adapter.PackagingCandidateAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Boîte de dialogue de recherche visuelle de packagings sur Open Food Facts.
 *
 * Propose un champ Produit et un champ Marque / Producteur (optionnel) pleine largeur
 * avec bouton d'effacement rapide, et applique automatiquement un élargissement de recherche
 * si la requête exacte ne renvoie aucun résultat.
 */
object PackagingSearchDialog {

    /**
     * Affiche la boîte de dialogue de recherche visuelle de packagings Open Food Facts.
     *
     * @param activity Activité hôte fournissant le contexte, le thème et le `lifecycleScope`.
     * @param offRepository Dépôt Open Food Facts utilisé pour exécuter la recherche produit/marque.
     * @param initialQuery Nom de produit pré-rempli dans le champ de recherche.
     * @param initialBrand Marque pré-remplie (optionnelle, vide par défaut).
     * @param onProductSelected Callback invoqué lorsque l'utilisateur sélectionne un packaging candidat.
     */
    fun show(
        activity: AppCompatActivity,
        offRepository: OpenFoodFactsRepository,
        initialQuery: String,
        initialBrand: String = "",
        onProductSelected: (OpenFoodFactsProduct) -> Unit,
    ) {
        val binding = DialogPackagingSearchBinding.inflate(LayoutInflater.from(activity))
        var activeSearchJob: Job? = null
        lateinit var dialog: AlertDialog

        val adapter = PackagingCandidateAdapter { chosenProduct ->
            dialog.dismiss()
            onProductSelected(chosenProduct)
        }

        binding.rvPackagingCandidates.layoutManager = GridLayoutManager(activity, 2)
        binding.rvPackagingCandidates.adapter = adapter

        fun runSearch(rawProduct: String, rawBrand: String) {
            val cleanProduct = rawProduct.trim()
            val cleanBrand = rawBrand.trim()
            if (cleanProduct.isBlank() && cleanBrand.isBlank()) {
                adapter.submitList(emptyList())
                binding.progressPackagingSearch.isVisible = false
                binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_empty_prompt)
                binding.tvPackagingStatus.isVisible = true
                return
            }

            activeSearchJob?.cancel()
            binding.progressPackagingSearch.isVisible = true
            binding.tvPackagingStatus.isVisible = false
            adapter.submitList(emptyList())

            activeSearchJob = activity.lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    offRepository.searchProductsWithBrand(cleanProduct, cleanBrand, pageSize = 12)
                }
                binding.progressPackagingSearch.isVisible = false
                when (result) {
                    is OpenFoodFactsApiClient.PackagingSearchResult.Success -> {
                        if (result.products.isEmpty()) {
                            binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_no_results)
                            binding.tvPackagingStatus.isVisible = true
                        } else {
                            if (!result.relaxedQuery.isNullOrBlank()) {
                                binding.tvPackagingStatus.text = activity.getString(
                                    R.string.packaging_search_relaxed_notice,
                                    result.relaxedQuery
                                )
                                binding.tvPackagingStatus.isVisible = true
                            } else {
                                binding.tvPackagingStatus.isVisible = false
                            }
                            adapter.submitList(result.products)
                        }
                    }
                    OpenFoodFactsApiClient.PackagingSearchResult.RateLimited -> {
                        binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_rate_limited)
                        binding.tvPackagingStatus.isVisible = true
                    }
                    OpenFoodFactsApiClient.PackagingSearchResult.NetworkError -> {
                        binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_network_error)
                        binding.tvPackagingStatus.isVisible = true
                    }
                }
            }
        }

        fun triggerCurrentSearch() {
            runSearch(
                rawProduct = binding.etPackagingQuery.text?.toString().orEmpty(),
                rawBrand = binding.etPackagingBrand.text?.toString().orEmpty()
            )
        }

        binding.etPackagingQuery.setText(initialQuery.trim())
        binding.etPackagingBrand.setText(initialBrand.trim())
        binding.btnRunPackagingSearch.setOnClickListener { triggerCurrentSearch() }

        val searchActionListener = android.widget.TextView.OnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                triggerCurrentSearch()
                true
            } else {
                false
            }
        }
        binding.etPackagingQuery.setOnEditorActionListener(searchActionListener)
        binding.etPackagingBrand.setOnEditorActionListener(searchActionListener)

        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.packaging_search_dialog_title)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnDismissListener {
            activeSearchJob?.cancel()
        }
        dialog.show()

        if (initialQuery.isNotBlank() || initialBrand.isNotBlank()) {
            runSearch(initialQuery, initialBrand)
        } else {
            binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_empty_prompt)
            binding.tvPackagingStatus.isVisible = true
        }
    }
}
