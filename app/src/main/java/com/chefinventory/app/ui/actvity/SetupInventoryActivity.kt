package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivitySetupInventoryBinding
import com.chefinventory.app.model.StandardCatalogItem
import com.chefinventory.app.ui.adapter.SelectedCatalogEntry
import com.chefinventory.app.ui.adapter.StandardCatalogAdapter
import com.chefinventory.app.ui.viewmodel.SetupInventoryViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TextNormalizer
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.tabs.TabLayout
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

/**
 * Assistant d'initialisation et de mise à jour du stock du garde-manger
 * (import additif de fichiers XML externes et gestion réversible du catalogue standard).
 */
class SetupInventoryActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "SetupInventory"

        internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        internal var mainDispatcher: CoroutineDispatcher = Dispatchers.Main

        internal fun resetTestHooks() {
            ioDispatcher = Dispatchers.IO
            mainDispatcher = Dispatchers.Main
        }

        const val EXTRA_MODE: String = "EXTRA_MODE"
        const val MODE_UPDATE: String = "UPDATE"

        internal const val LOCATION_FRIGO: String = "Frigo"
        internal const val LOCATION_PLACARD: String = "Placard"
        internal const val LOCATION_SURGELATEUR: String = "Surgélateur"
        internal const val LOCATION_CAVE: String = "Cave"

        /**
         * Construit un [Intent] explicite vers [SetupInventoryActivity], avec un [mode] optionnel (`UPDATE`).
         */
        fun createIntent(context: Context, mode: String? = null): Intent =
            Intent(context, SetupInventoryActivity::class.java).apply {
                if (mode != null) {
                    putExtra(EXTRA_MODE, mode)
                }
            }

        /**
         * Détermine si l'activité est ouverte en mode mise à jour du stock.
         */
        internal fun isUpdateMode(mode: String?): Boolean = mode == MODE_UPDATE

        /**
         * Résout le nom d'emplacement filtré pour la position d'onglet [position].
         */
        internal fun resolveLocationForTabPosition(position: Int?): String = when (position) {
            0 -> LOCATION_FRIGO
            1 -> LOCATION_PLACARD
            2 -> LOCATION_SURGELATEUR
            3 -> LOCATION_CAVE
            else -> LOCATION_FRIGO
        }

        /**
         * Filtre les entrées du catalogue standard par emplacement et recherche textuelle insensible aux accents.
         */
        internal fun filterEntries(
            entries: List<SelectedCatalogEntry>,
            locationName: String,
            rawQuery: String
        ): List<SelectedCatalogEntry> {
            val cleanQuery = TextNormalizer.stripAccents(rawQuery)
            return entries.filter { entry ->
                val matchesLocation = entry.item.defaultLocationName.equals(locationName, ignoreCase = true)
                val cleanName = TextNormalizer.stripAccents(entry.item.name)
                val matchesQuery = cleanQuery.isBlank() || cleanName.contains(cleanQuery)
                matchesLocation && matchesQuery
            }
        }

        /**
         * Construit l'[Intent] vers [EditIngredientActivity] pour éditer un ingrédient existant ([existingId])
         * ou pré-remplir la création d'une entrée du catalogue [item].
         */
        internal fun buildEditIngredientIntent(
            context: Context,
            item: StandardCatalogItem,
            existingId: Long?,
            resolvedLocationId: Long?
        ): Intent = if (existingId != null) {
            EditIngredientActivity.createIntent(context = context, ingredientId = existingId)
        } else {
            EditIngredientActivity.createCatalogIntent(
                context = context,
                name = item.name,
                quantity = item.defaultQuantity,
                unit = item.defaultUnit,
                minThreshold = item.minThreshold,
                packSize = item.packSize,
                stockPolicy = item.stockPolicy,
                locationId = resolvedLocationId
            )
        }
    }

    private lateinit var binding: ActivitySetupInventoryBinding
    internal val viewModel: SetupInventoryViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }
    private lateinit var adapter: StandardCatalogAdapter

    private var allEntries: List<SelectedCatalogEntry> = emptyList()
    private var currentFilterLocation: String = LOCATION_FRIGO
    internal var inputStreamOpener: (Uri) -> InputStream? = { uri ->
        contentResolver.openInputStream(uri)
    }

    private val openXmlLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        handleXmlPickerResult(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySetupInventoryBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val mode = intent.getStringExtra(EXTRA_MODE)
        LogManager.i(TAG, TraceMessages.SetupInventory.screenOpened(mode))
        configureToolbar(
            binding.toolbar,
            title = if (isUpdateMode(mode)) {
                getString(R.string.setup_inventory_title_update)
            } else {
                getString(R.string.setup_inventory_title_init)
            }
        )

        adapter = StandardCatalogAdapter(
            onSelectionChanged = { _ ->
                updateValidateButtonText()
            },
            onEditIngredientClicked = { item ->
                openEditIngredientForItem(item)
            }
        )
        binding.rvCatalog.adapter = adapter

        observeViewModel()

        // Le catalogue standard intégré n'est plus chargé automatiquement au démarrage :
        // le stock est construit segment par segment via l'import de fichiers XML externes.
        binding.tilSearchCatalog.visibility = View.GONE
        binding.tabLocations.visibility = View.GONE
        binding.rvCatalog.visibility = View.GONE
        binding.llBottomAction.visibility = View.GONE

        binding.btnImportXml.setOnClickListener {
            LogManager.i(TAG, TraceMessages.SetupInventory.XML_PICKER_LAUNCHED)
            openXmlLauncher.launch(arrayOf("text/xml", "application/xml", "*/*"))
        }

        binding.tabLocations.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                currentFilterLocation = resolveLocationForTabPosition(tab?.position)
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
            LogManager.i(TAG, TraceMessages.SetupInventory.SAVING_SELECTED_STOCK)
            viewModel.saveSelectedIngredients(allEntries)
        }
    }

    private fun observeViewModel() {
        viewModel.catalogEntries.observe(this) { entries ->
            allEntries = entries
            applyFilter()
            updateValidateButtonText()
        }

        viewModel.saveStatus.observe(this) { success ->
            if (success) {
                LogManager.i(TAG, TraceMessages.SetupInventory.SAVE_SUCCEEDED)
                Toast.makeText(this, getString(R.string.setup_inventory_toast_success), Toast.LENGTH_SHORT).show()
                finish()
            }
        }

        viewModel.xmlImportResult.observe(this) { result ->
            if (result == null) return@observe
            viewModel.clearXmlImportResult()
            if (result.errorMessage != null) {
                LogManager.w(TAG, TraceMessages.SetupInventory.xmlImportFailed(result.errorMessage.length))
                AlertDialog.Builder(this)
                    .setTitle(R.string.setup_inventory_import_xml_error_title)
                    .setMessage(result.errorMessage)
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } else {
                LogManager.i(
                    TAG,
                    TraceMessages.SetupInventory.xmlImportSucceeded(result.addedCount, result.skippedCount)
                )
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
    }

    private fun updateValidateButtonText() {
        val totalSelected = allEntries.count { it.isSelected }
        binding.fabValidateStock.text = getString(R.string.setup_inventory_btn_validate, totalSelected)
    }

    private fun applyFilter() {
        val rawQuery = binding.etSearchCatalog.text.toString()
        val filtered = filterEntries(allEntries, currentFilterLocation, rawQuery)
        adapter.submitList(filtered)
    }

    internal fun openEditIngredientForItem(item: StandardCatalogItem) {
        lifecycleScope.launch(mainDispatcher) {
            val (existing, resolvedLocationId) = withContext(ioDispatcher) {
                val db = AppDatabase.getDatabase(applicationContext)
                val found = db.ingredientDao().getAllSync().find { it.name.equals(item.name, ignoreCase = true) }
                val locationId = if (found == null) {
                    val locations = db.locationDao().getAllSync()
                    IngredientListActivity.resolveDefaultLocationIdForFilter(item.defaultLocationName, locations)
                } else {
                    null
                }
                found to locationId
            }
            LogManager.i(
                TAG,
                TraceMessages.SetupInventory.openingEditIngredient(item.name, existing?.id)
            )
            startActivity(
                buildEditIngredientIntent(
                    context = this@SetupInventoryActivity,
                    item = item,
                    existingId = existing?.id,
                    resolvedLocationId = resolvedLocationId
                )
            )
        }
    }

    internal fun handleXmlPickerResult(uri: Uri?) {
        if (uri == null) {
            LogManager.i(TAG, TraceMessages.SetupInventory.XML_PICKER_CANCELED)
            return
        }
        handleSelectedXmlUri(uri)
    }

    internal fun handleSelectedXmlUri(uri: Uri) {
        val stream = try {
            inputStreamOpener(uri)
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.SetupInventory.XML_OPEN_FAILED,
                throwable = e,
                fallbackMessage = TraceMessages.SetupInventory.XML_OPEN_FALLBACK
            )
            showXmlOpenErrorDialog()
            return
        }
        if (stream == null) {
            LogManager.w(TAG, TraceMessages.SetupInventory.XML_STREAM_NULL)
            showXmlOpenErrorDialog()
            return
        }
        LogManager.i(TAG, TraceMessages.SetupInventory.xmlImportStarted(uri.scheme))
        viewModel.importExternalXml(stream)
    }

    private fun showXmlOpenErrorDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.setup_inventory_import_xml_error_title)
            .setMessage(R.string.setup_inventory_import_xml_error_open)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
