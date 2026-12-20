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
 * Boîte de dialogue de recherche visuelle de packagings sur Open Food Facts Belgique.
 *
 * Permet à l'utilisateur de choisir concrètement le packaging qu'il achète sans avoir à scanner
 * physiquement le code-barres.
 */
object PackagingSearchDialog {

    fun show(
        activity: AppCompatActivity,
        offRepository: OpenFoodFactsRepository,
        initialQuery: String,
        onProductSelected: (OpenFoodFactsProduct) -> Unit
    ) {
        val binding = DialogPackagingSearchBinding.inflate(LayoutInflater.from(activity))
        var activeSearchJob: Job? = null
        var dialogRef: AlertDialog? = null

        val adapter = PackagingCandidateAdapter { chosenProduct ->
            dialogRef?.dismiss()
            onProductSelected(chosenProduct)
        }

        binding.rvPackagingCandidates.layoutManager = GridLayoutManager(activity, 2)
        binding.rvPackagingCandidates.adapter = adapter

        fun runSearch(rawQuery: String) {
            val cleanQuery = rawQuery.trim()
            if (cleanQuery.isBlank()) {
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
                    offRepository.searchProductsByName(cleanQuery, pageSize = 12)
                }
                binding.progressPackagingSearch.isVisible = false
                when (result) {
                    is OpenFoodFactsApiClient.PackagingSearchResult.Success -> {
                        if (result.products.isEmpty()) {
                            binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_no_results)
                            binding.tvPackagingStatus.isVisible = true
                        } else {
                            binding.tvPackagingStatus.isVisible = false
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

        binding.etPackagingQuery.setText(initialQuery.trim())
        binding.btnRunPackagingSearch.setOnClickListener {
            runSearch(binding.etPackagingQuery.text?.toString().orEmpty())
        }
        binding.etPackagingQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                runSearch(binding.etPackagingQuery.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.packaging_search_dialog_title)
            .setView(binding.root)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        dialog.setOnDismissListener {
            activeSearchJob?.cancel()
        }
        dialogRef = dialog
        dialog.show()

        if (initialQuery.isNotBlank()) {
            runSearch(initialQuery)
        } else {
            binding.tvPackagingStatus.text = activity.getString(R.string.packaging_search_empty_prompt)
            binding.tvPackagingStatus.isVisible = true
        }
    }
}
