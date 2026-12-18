package com.chefinventory.app.ui.viewmodel

import android.app.Application
import android.content.res.Resources
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.adapter.SelectedCatalogEntry
import com.chefinventory.app.utils.StandardCatalogLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.InputStream

/**
 * Résultat d'un import ciblé de fichier XML externe par segment.
 */
data class XmlImportResult(
    val addedCount: Int = 0,
    val skippedCount: Int = 0,
    val errorMessage: String? = null
)

class SetupInventoryViewModel(
    application: Application,
    private val ingredientDao: IngredientDao = AppDatabase.getDatabase(application).ingredientDao(),
    private val locationDao: LocationDao = AppDatabase.getDatabase(application).locationDao(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    private val _catalogEntries = MutableLiveData<List<SelectedCatalogEntry>>()
    val catalogEntries: LiveData<List<SelectedCatalogEntry>> = _catalogEntries

    private val _saveStatus = MutableLiveData<Boolean>()
    val saveStatus: LiveData<Boolean> = _saveStatus

    private val _xmlImportResult = MutableLiveData<XmlImportResult?>()
    val xmlImportResult: LiveData<XmlImportResult?> = _xmlImportResult

    fun clearXmlImportResult() {
        _xmlImportResult.value = null
    }

    fun loadCatalog(res: Resources, forceSelectAll: Boolean = false): Job =
        viewModelScope.launch(ioDispatcher) {
            val items = StandardCatalogLoader.loadFromResources(res)
            val existing = ingredientDao.getAllSync()

            val isFreshSetup = if (forceSelectAll) {
                true
            } else {
                existing.isEmpty()
            }

            val entries = items.map { item ->
                val match = existing.find { it.name.equals(item.name, ignoreCase = true) }
                val isSelected = determineEntrySelection(
                    isFreshSetup = isFreshSetup,
                    stockPolicy = item.stockPolicy,
                    hasMatch = match != null,
                    matchQuantity = match?.quantity
                )
                val currentQty = determineEntryQuantity(
                    matchQuantity = match?.quantity,
                    defaultQuantity = item.defaultQuantity
                )
                SelectedCatalogEntry(item, isSelected = isSelected, currentQuantity = currentQty)
            }
            _catalogEntries.postValue(entries)
        }

    /**
     * Importe un fichier XML externe (ex. `congelateur.xml`, `cave.xml`) en mode strictement additif :
     * - les ingrédients déjà présents en base (même nom, insensible à la casse) sont ignorés sans écrasement ;
     * - les autres segments déjà en base ne sont jamais touchés.
     */
    fun importExternalXml(inputStream: InputStream): Job = viewModelScope.launch(ioDispatcher) {
        try {
            val loadResult = inputStream.use { StandardCatalogLoader.loadFromInputStreamWithDiagnostics(it) }
            if (loadResult.errorMessage != null) {
                _xmlImportResult.postValue(XmlImportResult(errorMessage = loadResult.errorMessage))
                return@launch
            }
            val items = loadResult.items

            val locations = ensureDefaultLocations()
            val existingNames = ingredientDao.getAllSync()
                .map { it.name.lowercase().trim() }
                .toMutableSet()

            var addedCount = 0
            var skippedCount = 0

            for (item in items) {
                val cleanName = item.name.lowercase().trim()
                if (cleanName in existingNames) {
                    skippedCount++
                    continue
                }

                val loc = locations.find { location ->
                    location.type == LocationType.INGREDIENT &&
                        location.name.contains(item.defaultLocationName, ignoreCase = true)
                }
                val requiresRestock = StockPolicy.requiresRestockPolicy(item.stockPolicy)
                val targetThreshold = if (requiresRestock) item.minThreshold else 0.0
                val targetPackSize = if (requiresRestock) item.packSize else 1.0

                val ingredient = Ingredient(
                    name = item.name,
                    quantity = item.defaultQuantity,
                    unit = item.defaultUnit,
                    category = item.category,
                    locationId = loc?.id,
                    stockPolicy = item.stockPolicy,
                    minThreshold = targetThreshold,
                    packSize = targetPackSize
                )
                ingredientDao.insert(ingredient)
                existingNames.add(cleanName)
                addedCount++
            }

            _xmlImportResult.postValue(XmlImportResult(addedCount = addedCount, skippedCount = skippedCount))
        } catch (e: Exception) {
            _xmlImportResult.postValue(
                XmlImportResult(errorMessage = e.message ?: "Erreur lors de la lecture du fichier XML.")
            )
        }
    }

    private suspend fun ensureDefaultLocations(): List<Location> {
        var locations = locationDao.getAllSync()
        if (locations.isEmpty()) {
            locationDao.insert(Location(name = "Frigo", parentId = null, type = LocationType.INGREDIENT))
            locationDao.insert(Location(name = "Placard", parentId = null, type = LocationType.INGREDIENT))
            locationDao.insert(Location(name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT))
            locationDao.insert(Location(name = "Cave", parentId = null, type = LocationType.INGREDIENT))
            locations = locationDao.getAllSync()
        }
        return locations
    }

    fun saveSelectedIngredients(catalogEntries: List<SelectedCatalogEntry>): Job? {
        if (catalogEntries.isEmpty()) {
            return null
        }

        return viewModelScope.launch(ioDispatcher) {
            val locations = ensureDefaultLocations()

            val existingList = ingredientDao.getAllSync()

            for (entry in catalogEntries) {
                val cleanName = entry.item.name.lowercase().trim()
                val targetLocName = entry.item.defaultLocationName
                val loc = locations.find { location ->
                    location.type == LocationType.INGREDIENT &&
                        location.name.contains(targetLocName, ignoreCase = true)
                }

                val targetQty = calculateTargetQuantity(
                    isSelected = entry.isSelected,
                    currentQuantity = entry.currentQuantity
                )
                val requiresRestock = StockPolicy.requiresRestockPolicy(entry.item.stockPolicy)
                val targetThreshold = if (requiresRestock) entry.item.minThreshold else 0.0
                val targetPackSize = if (requiresRestock) entry.item.packSize else 1.0

                val matches = existingList.filter { it.name.lowercase().trim() == cleanName }

                if (matches.isNotEmpty()) {
                    val primary = matches.first()
                    val targetLocationId = if (loc != null) {
                        loc.id
                    } else {
                        primary.locationId
                    }

                    ingredientDao.update(primary.copy(
                        name = entry.item.name,
                        quantity = targetQty,
                        unit = entry.item.defaultUnit,
                        category = entry.item.category,
                        locationId = targetLocationId,
                        stockPolicy = entry.item.stockPolicy,
                        minThreshold = targetThreshold,
                        packSize = targetPackSize
                    ))

                    for (duplicate in matches.drop(1)) {
                        ingredientDao.delete(duplicate)
                    }
                } else if (targetQty > 0.0) {
                    val targetLocationId = if (loc != null) {
                        loc.id
                    } else {
                        null
                    }

                    val ingredient = Ingredient(
                        name = entry.item.name,
                        quantity = targetQty,
                        unit = entry.item.defaultUnit,
                        category = entry.item.category,
                        locationId = targetLocationId,
                        stockPolicy = entry.item.stockPolicy,
                        minThreshold = targetThreshold,
                        packSize = targetPackSize
                    )
                    ingredientDao.insert(ingredient)
                }
            }
            _saveStatus.postValue(true)
        }
    }

    companion object {
        fun determineEntrySelection(
            isFreshSetup: Boolean,
            stockPolicy: String,
            hasMatch: Boolean,
            matchQuantity: Double?
        ): Boolean {
            if (isFreshSetup) {
                return stockPolicy.equals(StockPolicy.PERMANENT, ignoreCase = true) ||
                    stockPolicy.equals(StockPolicy.GARDEN, ignoreCase = true)
            } else {
                return hasMatch && matchQuantity != null && matchQuantity > 0.0
            }
        }

        fun determineEntryQuantity(matchQuantity: Double?, defaultQuantity: Double): Double {
            if (matchQuantity != null && matchQuantity > 0.0) {
                return matchQuantity
            } else {
                return defaultQuantity
            }
        }

        fun calculateTargetQuantity(isSelected: Boolean, currentQuantity: Double): Double {
            if (isSelected && currentQuantity > 0.0) {
                return currentQuantity
            } else {
                return 0.0
            }
        }
    }
}
