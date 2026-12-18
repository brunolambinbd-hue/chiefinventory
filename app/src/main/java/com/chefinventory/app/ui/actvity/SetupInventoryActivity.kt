package com.chefinventory.app.ui.actvity

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivitySetupInventoryBinding
import com.chefinventory.app.ui.adapter.SelectedCatalogEntry
import com.chefinventory.app.ui.adapter.StandardCatalogAdapter
import com.chefinventory.app.ui.viewmodel.SetupInventoryViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SetupInventoryActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupInventoryBinding
    private val viewModel: SetupInventoryViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }
    private lateinit var adapter: StandardCatalogAdapter

    private var allEntries: List<SelectedCatalogEntry> = emptyList()
    private var currentFilterLocation: String = "Frigo"

    private val openXmlLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { handleSelectedXmlUri(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySetupInventoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val mode = intent.getStringExtra("EXTRA_MODE")
        if (mode == "UPDATE") {
            supportActionBar?.title = getString(R.string.setup_inventory_title_update)
        } else {
            supportActionBar?.title = getString(R.string.setup_inventory_title_init)
        }

        adapter = StandardCatalogAdapter(
            onSelectionChanged = { _ ->
                val totalSelected = allEntries.count { it.isSelected }
                binding.fabValidateStock.text = getString(R.string.setup_inventory_btn_validate, totalSelected)
            },
            onEditIngredientClicked = { item ->
                lifecycleScope.launch(Dispatchers.IO) {
                    val db = com.chefinventory.app.data.AppDatabase.getDatabase(applicationContext)
                    val existing = db.ingredientDao().getAllSync().find { it.name.equals(item.name, ignoreCase = true) }
                    val resolvedLocationId = if (existing == null) {
                        val locations = db.locationDao().getAllSync()
                        IngredientListActivity.resolveDefaultLocationIdForFilter(item.defaultLocationName, locations)
                    } else {
                        null
                    }
                    withContext(Dispatchers.Main) {
                        val intent = Intent(this@SetupInventoryActivity, EditIngredientActivity::class.java).apply {
                            if (existing != null) {
                                putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, existing.id)
                            } else {
                                putExtra(EditIngredientActivity.EXTRA_NAME, item.name)
                                putExtra(EditIngredientActivity.EXTRA_QTY, item.defaultQuantity)
                                putExtra(EditIngredientActivity.EXTRA_UNIT, item.defaultUnit)
                                putExtra(EditIngredientActivity.EXTRA_THRESHOLD, item.minThreshold)
                                putExtra(EditIngredientActivity.EXTRA_PACK_SIZE, item.packSize)
                                putExtra(EditIngredientActivity.EXTRA_STOCK_POLICY, item.stockPolicy)
                                resolvedLocationId?.let { locId ->
                                    putExtra(EditIngredientActivity.EXTRA_LOCATION_ID, locId)
                                }
                            }
                        }
                        startActivity(intent)
                    }
                }
            }
        )
        binding.rvCatalog.adapter = adapter

        viewModel.catalogEntries.observe(this) { entries ->
            allEntries = entries
            applyFilter()
            val totalSelected = allEntries.count { it.isSelected }
            binding.fabValidateStock.text = getString(R.string.setup_inventory_btn_validate, totalSelected)
        }

        viewModel.saveStatus.observe(this) { success ->
            if (success) {
                Toast.makeText(this, getString(R.string.setup_inventory_toast_success), Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        viewModel.xmlImportResult.observe(this) { result ->
            if (result == null) return@observe
            viewModel.clearXmlImportResult()
            if (result.errorMessage != null) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.setup_inventory_import_xml_error_title)
                    .setMessage(result.errorMessage)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } else {
                AlertDialog.Builder(this)
                    .setTitle(R.string.setup_inventory_import_xml_success_title)
                    .setMessage(
                        getString(
                            R.string.setup_inventory_import_xml_success_message,
                            result.addedCount,
                            result.skippedCount
                        )
                    )
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            }
        }

        // Le catalogue standard intégré n'est plus chargé automatiquement au démarrage :
        // le stock est construit segment par segment via l'import de fichiers XML externes.
        binding.tilSearchCatalog.visibility = android.view.View.GONE
        binding.tabLocations.visibility = android.view.View.GONE
        binding.rvCatalog.visibility = android.view.View.GONE
        binding.llBottomAction.visibility = android.view.View.GONE

        binding.btnImportXml.setOnClickListener {
            openXmlLauncher.launch(arrayOf("text/xml", "application/xml", "*/*"))
        }

        binding.tabLocations.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                currentFilterLocation = when (tab?.position) {
                    0 -> "Frigo"
                    1 -> "Placard"
                    2 -> "Surgélateur"
                    3 -> "Cave"
                    else -> "Frigo"
                }
                applyFilter()
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })

        binding.etSearchCatalog.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter()
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        binding.fabValidateStock.setOnClickListener {
            viewModel.saveSelectedIngredients(allEntries)
        }
    }

    private fun stripAccents(text: String): String {
        val lower = text.lowercase().replace("œ", "oe").replace("æ", "ae")
        return java.text.Normalizer.normalize(lower, java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .trim()
    }

    private fun applyFilter() {
        val rawQuery = binding.etSearchCatalog.text.toString()
        val cleanQuery = stripAccents(rawQuery)
        val filtered = allEntries.filter { entry ->
            val matchesLocation = entry.item.defaultLocationName.equals(currentFilterLocation, ignoreCase = true)
            val cleanName = stripAccents(entry.item.name)
            val matchesQuery = cleanQuery.isBlank() || cleanName.contains(cleanQuery)
            matchesLocation && matchesQuery
        }
        adapter.submitList(filtered)
    }

    private fun handleSelectedXmlUri(uri: Uri) {
        val stream = contentResolver.openInputStream(uri)
        if (stream == null) {
            AlertDialog.Builder(this)
                .setTitle(R.string.setup_inventory_import_xml_error_title)
                .setMessage(R.string.setup_inventory_import_xml_error_open)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        viewModel.importExternalXml(stream)
    }

    override fun onOptionsItemSelected(item: android.view.MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }
}
