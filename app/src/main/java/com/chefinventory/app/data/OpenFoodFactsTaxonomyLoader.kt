package com.chefinventory.app.data

import android.content.Context
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.utils.IngredientParser
import com.parabd.lib.traceability.utils.LogManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Chargeur et alimentateur de la taxonomie française d'Open Food Facts dans la base Room locale (Niveau 2).
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object OpenFoodFactsTaxonomyLoader {

    private const val TAG = "OFFTaxonomyLoader"
    private const val ASSET_FILE_NAME = "off_french_taxonomy.json"
    internal const val OVERRIDES_ASSET_FILE_NAME = "custom_taxonomy_overrides.json"
    internal const val TAXONOMY_SEED_PREFS_NAME = "off_taxonomy_seed_prefs"
    internal const val KEY_TAXONOMY_SEED_VERSION = "taxonomy_seed_version"
    internal const val CURRENT_TAXONOMY_SEED_VERSION = 9

    /**
     * Enrichissement de synonymes à fusionner sur un taxon OFF existant identifié par [canonicalId].
     *
     * @property canonicalId Identifiant canonique cible dans `off_french_taxonomy.json` (ex. `"en:brown-sugar"`).
     * @property addSynonyms Synonymes français à ajouter (dédupliqués insensiblement à la casse).
     */
    internal data class TaxonomyEnrichment(
        val canonicalId: String,
        val addSynonyms: List<String>
    )

    /**
     * Représentation parsée du fichier overlay `custom_taxonomy_overrides.json`.
     *
     * @property version Numéro de version logique de l'overlay.
     * @property enrichExisting Enrichissements de synonymes à appliquer aux taxons OFF existants.
     * @property addEntries Nouveaux taxons absents d'OFF à ajouter lors de la fusion.
     */
    internal data class TaxonomyOverrides(
        val version: Int = 0,
        val enrichExisting: List<TaxonomyEnrichment> = emptyList(),
        val addEntries: List<OpenFoodFactsTaxonomy> = emptyList()
    )

    /**
     * Parse un objet JSON individuel en [OpenFoodFactsTaxonomy], ou `null` si `cleanName` est vide.
     */
    private fun parseTaxonomyObject(obj: JSONObject): OpenFoodFactsTaxonomy? {
        val cleanName = optCleanString(obj, "cleanName")
        if (cleanName.isBlank()) {
            return null
        }
        val rawCategory = optCleanString(obj, "category")
        val rawCategoryCode = optInt(obj, "categoryCode", 10)
        val rawSynonyms = optCleanString(obj, "synonyms")
        val rawWeight = optCleanString(obj, "averageWeightStr")
        val rawSeason = optCleanString(obj, "seasonStr")
        val rawCarbon = optCleanString(obj, "carbonFootprintStr")
        val rawCiqual = optCleanString(obj, "ciqualName")
        val rawEcobalyse = optCleanString(obj, "ecobalyseCategory")
        val rawParents = optCleanString(obj, "parentsStr")
        val rawChildren = optCleanString(obj, "childrenStr")
        val rawCanonicalId = optCleanString(obj, "canonicalId")
        val rawMultilingualNames = optCleanString(obj, "multilingualNames")

        return OpenFoodFactsTaxonomy(
            cleanName = cleanName,
            category = rawCategory.ifBlank { null },
            categoryCode = rawCategoryCode,
            synonyms = rawSynonyms.ifBlank { null },
            averageWeightStr = rawWeight.ifBlank { null },
            seasonStr = rawSeason.ifBlank { null },
            carbonFootprintStr = rawCarbon.ifBlank { null },
            ciqualName = rawCiqual.ifBlank { null },
            ecobalyseCategory = rawEcobalyse.ifBlank { null },
            parentsStr = rawParents.ifBlank { null },
            childrenStr = rawChildren.ifBlank { null },
            canonicalId = rawCanonicalId.ifBlank { null },
            multilingualNames = rawMultilingualNames.ifBlank { null }
        )
    }

    /**
     * Parse une chaîne JSON représentant une liste d'ingrédients de taxonomie Open Food Facts.
     *
     * @param jsonString La chaîne de caractères au format JSON.
     * @return La liste des objets [OpenFoodFactsTaxonomy] analysés.
     */
    internal fun parseTaxonomyJson(jsonString: String): List<OpenFoodFactsTaxonomy> {
        if (jsonString.isBlank()) return emptyList()
        return try {
            val list = mutableListOf<OpenFoodFactsTaxonomy>()
            val jsonArray = JSONArray(jsonString)
            for (i in 0 until jsonArray.length()) {
                val parsed = parseTaxonomyObject(jsonArray.getJSONObject(i))
                if (parsed != null) {
                    list.add(parsed)
                }
            }
            list
        } catch (e: Exception) {
            LogManager.e(TAG, "Erreur d'analyse JSON de la taxonomie", e)
            emptyList()
        }
    }

    /**
     * Parse le fichier JSON overlay `custom_taxonomy_overrides.json` en [TaxonomyOverrides].
     * Retourne un [TaxonomyOverrides] vide en cas de chaîne blanche ou de JSON malformé.
     *
     * @param jsonString Contenu JSON brut de l'overlay.
     * @return L'objet [TaxonomyOverrides] parsé.
     */
    internal fun parseOverridesJson(jsonString: String): TaxonomyOverrides {
        if (jsonString.isBlank()) return TaxonomyOverrides()
        return try {
            val root = JSONObject(jsonString)
            val version = optInt(root, "version", 0)
            val enrichments = mutableListOf<TaxonomyEnrichment>()
            val enrichArray = root.optJSONArray("enrichExisting")
            if (enrichArray != null) {
                for (i in 0 until enrichArray.length()) {
                    val obj = enrichArray.getJSONObject(i)
                    val canonicalId = optCleanString(obj, "canonicalId")
                    val synArray = obj.optJSONArray("addSynonyms")
                    if (canonicalId.isNotBlank() && synArray != null) {
                        val synonyms = mutableListOf<String>()
                        for (j in 0 until synArray.length()) {
                            val syn = synArray.optString(j, "").trim()
                            if (syn.isNotBlank()) {
                                synonyms.add(syn)
                            }
                        }
                        if (synonyms.isNotEmpty()) {
                            enrichments.add(TaxonomyEnrichment(canonicalId, synonyms))
                        }
                    }
                }
            }
            val addedEntries = mutableListOf<OpenFoodFactsTaxonomy>()
            val addArray = root.optJSONArray("addEntries")
            if (addArray != null) {
                for (i in 0 until addArray.length()) {
                    val parsed = parseTaxonomyObject(addArray.getJSONObject(i))
                    if (parsed != null) {
                        addedEntries.add(parsed)
                    }
                }
            }
            TaxonomyOverrides(
                version = version,
                enrichExisting = enrichments,
                addEntries = addedEntries
            )
        } catch (e: Exception) {
            LogManager.e(TAG, "Erreur d'analyse JSON de l'overlay taxonomie", e)
            TaxonomyOverrides()
        }
    }

    /**
     * Fusionne de manière pure la taxonomie de base [baseItems] avec les enrichissements et
     * ajouts de [overrides] :
     * - les synonymes de [TaxonomyOverrides.enrichExisting] sont ajoutés aux taxons correspondants
     *   par `canonicalId` sans doublon (insensible à la casse),
     * - les nouveaux taxons de [TaxonomyOverrides.addEntries] sont ajoutés s'ils n'entrent pas en
     *   collision avec un `canonicalId` ou `cleanName` déjà présent.
     *
     * @param baseItems Liste de base issue de `off_french_taxonomy.json`.
     * @param overrides Overlay parsé issu de `custom_taxonomy_overrides.json`.
     * @return Nouvelle liste fusionnée prête à être indexée ou persistée.
     */
    internal fun mergeTaxonomyWithOverrides(
        baseItems: List<OpenFoodFactsTaxonomy>,
        overrides: TaxonomyOverrides
    ): List<OpenFoodFactsTaxonomy> {
        if (overrides.enrichExisting.isEmpty() && overrides.addEntries.isEmpty()) {
            return baseItems
        }

        val enrichByCanonicalId = LinkedHashMap<String, MutableList<String>>()
        for (enrichment in overrides.enrichExisting) {
            val key = enrichment.canonicalId.lowercase(Locale.ROOT)
            enrichByCanonicalId.getOrPut(key) { mutableListOf() }.addAll(enrichment.addSynonyms)
        }

        val existingCanonicalIds = HashSet<String>(baseItems.size * 2)
        val existingCleanNames = HashSet<String>(baseItems.size * 2)
        val merged = ArrayList<OpenFoodFactsTaxonomy>(baseItems.size + overrides.addEntries.size)

        for (item in baseItems) {
            val idKey = item.canonicalId?.trim()?.lowercase(Locale.ROOT)
            if (idKey != null) {
                existingCanonicalIds.add(idKey)
            }
            existingCleanNames.add(item.cleanName.trim().lowercase(Locale.ROOT))

            val extraSynonyms = if (idKey != null) enrichByCanonicalId[idKey] else null
            if (extraSynonyms != null) {
                val combinedSynonyms = mergeSynonymStrings(item.cleanName, item.synonyms, extraSynonyms)
                merged.add(item.copy(synonyms = combinedSynonyms))
            } else {
                merged.add(item)
            }
        }

        for (entry in overrides.addEntries) {
            val idKey = entry.canonicalId?.trim()?.lowercase(Locale.ROOT)
            val nameKey = entry.cleanName.trim().lowercase(Locale.ROOT)
            val idExists = idKey != null && idKey in existingCanonicalIds
            if (!idExists && nameKey !in existingCleanNames) {
                merged.add(entry)
                if (idKey != null) {
                    existingCanonicalIds.add(idKey)
                }
                existingCleanNames.add(nameKey)
            }
        }

        return merged
    }

    /**
     * Extrait l'ensemble des termes français (noms propres et synonymes) définis par [overrides],
     * dédupliqués insensiblement à la casse, afin d'alimenter les dictionnaires OCR et la recherche.
     *
     * @param overrides Overlay parsé issu de `custom_taxonomy_overrides.json`.
     * @return Liste ordonnée des termes français uniques de l'overlay.
     */
    internal fun extractOverlayFrenchTerms(overrides: TaxonomyOverrides): List<String> {
        val seenLower = LinkedHashSet<String>()
        val terms = mutableListOf<String>()

        fun addTerm(raw: String) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty() && seenLower.add(trimmed.lowercase(Locale.ROOT))) {
                terms.add(trimmed)
            }
        }

        for (enrichment in overrides.enrichExisting) {
            for (syn in enrichment.addSynonyms) {
                addTerm(syn)
            }
        }
        for (entry in overrides.addEntries) {
            addTerm(entry.cleanName)
            val rawSyns = entry.synonyms
            if (rawSyns != null) {
                for (syn in rawSyns.split(",")) {
                    addTerm(syn)
                }
            }
        }
        return terms
    }

    private fun mergeSynonymStrings(
        cleanName: String,
        existingSynonyms: String?,
        extraSynonyms: List<String>
    ): String {
        val seenLower = LinkedHashSet<String>()
        seenLower.add(cleanName.trim().lowercase(Locale.ROOT))
        val ordered = mutableListOf<String>()

        if (existingSynonyms != null) {
            for (raw in existingSynonyms.split(",")) {
                val trimmed = raw.trim()
                if (trimmed.isNotEmpty() && seenLower.add(trimmed.lowercase(Locale.ROOT))) {
                    ordered.add(trimmed)
                }
            }
        }
        for (raw in extraSynonyms) {
            val trimmed = raw.trim()
            if (trimmed.isNotEmpty() && seenLower.add(trimmed.lowercase(Locale.ROOT))) {
                ordered.add(trimmed)
            }
        }
        return ordered.joinToString(", ")
    }

    private fun optCleanString(obj: JSONObject, key: String): String {
        if (!obj.has(key)) {
            return ""
        } else if (obj.isNull(key)) {
            return ""
        } else {
            return obj.optString(key, "").trim()
        }
    }

    private fun optInt(obj: JSONObject, key: String, defaultVal: Int): Int {
        if (!obj.has(key)) {
            return defaultVal
        } else if (obj.isNull(key)) {
            return defaultVal
        } else {
            return obj.optInt(key, defaultVal)
        }
    }

    /**
     * Lit la version de seeding de taxonomie persistée en `SharedPreferences`, ou `0` si absente.
     */
    internal fun getStoredSeedVersion(context: Context): Int {
        return try {
            context.getSharedPreferences(TAXONOMY_SEED_PREFS_NAME, Context.MODE_PRIVATE)
                ?.getInt(KEY_TAXONOMY_SEED_VERSION, 0) ?: 0
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Enregistre la version de seeding de taxonomie en `SharedPreferences`.
     */
    internal fun saveStoredSeedVersion(context: Context, version: Int) {
        try {
            val prefs = context.getSharedPreferences(TAXONOMY_SEED_PREFS_NAME, Context.MODE_PRIVATE)
                ?: return
            val editor = prefs.edit()
            editor.putInt(KEY_TAXONOMY_SEED_VERSION, version)
            editor.apply()
        } catch (_: Exception) {
            // Toléré dans les tests unitaires à Context mocké minimal
        }
    }

    /**
     * Charge l'overlay `custom_taxonomy_overrides.json` depuis les assets, ou retourne un overlay
     * vide si l'asset est absent ou illisible.
     */
    internal fun loadOverridesFromAssets(context: Context): TaxonomyOverrides {
        return try {
            val stream = context.assets?.open(OVERRIDES_ASSET_FILE_NAME) ?: return TaxonomyOverrides()
            stream.use { inputStream ->
                parseOverridesJson(inputStream.readBytes().toString(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            LogManager.w(TAG, "Overlay taxonomie absent ou illisible ($OVERRIDES_ASSET_FILE_NAME) : ${e.message}")
            TaxonomyOverrides()
        }
    }

    /**
     * Invalide tous les caches RAM liés à la taxonomie OFF après un re-seeding :
     * - cache unifié sur [ChefInventoryApplication] (resolver + liste des noms + repository + index OCR),
     * - ou repli direct sur [OpenFoodFactsRepository] et [IngredientParser] si le contexte n'est pas une [ChefInventoryApplication].
     */
    internal fun invalidateTaxonomyCaches(context: Context) {
        val appContext = try {
            context.applicationContext
        } catch (_: Exception) {
            null
        }
        if (appContext is ChefInventoryApplication) {
            appContext.clearTaxonomyCaches()
        } else {
            OpenFoodFactsRepository.clearStaticCache()
            IngredientParser.clearCoreSpanIndexCache()
        }
    }

    /**
     * Alimente ou met à jour la table `openfoodfacts_taxonomy` à partir de `off_french_taxonomy.json`
     * fusionné avec `custom_taxonomy_overrides.json` si la table est vide, incomplète ou dans une
     * version antérieure à [CURRENT_TAXONOMY_SEED_VERSION].
     *
     * @param context Le contexte Android.
     * @param database L'instance de la base de données Room [AppDatabase].
     * @return Le nombre d'ingrédients insérés dans la base de données (`0` si déjà à jour).
     */
    suspend fun seedTaxonomyIfEmpty(context: Context, database: AppDatabase): Int {
        val dao = database.openFoodFactsDao()
        val currentCount = dao.getTaxonomyCount()
        val synonymsCount = dao.getSynonymsCount()
        val canonicalCount = if (currentCount > 0 && synonymsCount >= 100) {
            dao.getCanonicalIdCount()
        } else {
            0
        }
        val storedVersion = getStoredSeedVersion(context)
        val isUpToDate = currentCount > 0 &&
            synonymsCount >= 100 &&
            canonicalCount >= 100 &&
            storedVersion >= CURRENT_TAXONOMY_SEED_VERSION

        if (isUpToDate) {
            LogManager.d(
                TAG,
                "Taxonomie Open Food Facts déjà à jour (v$storedVersion, count=$currentCount, synonymsCount=$synonymsCount, canonicalCount=$canonicalCount). Seeding ignoré."
            )
            return 0
        } else {
            LogManager.d(
                TAG,
                "Ré-initialisation de la taxonomie (v$storedVersion -> v$CURRENT_TAXONOMY_SEED_VERSION, count=$currentCount, synonymsCount=$synonymsCount, canonicalCount=$canonicalCount)"
            )
            dao.clearTaxonomy()
        }

        return try {
            val baseItems = context.assets.open(ASSET_FILE_NAME).use { inputStream ->
                val jsonString = inputStream.readBytes().toString(Charsets.UTF_8)
                parseTaxonomyJson(jsonString)
            }
            if (baseItems.isNotEmpty()) {
                val overrides = loadOverridesFromAssets(context)
                val mergedItems = mergeTaxonomyWithOverrides(baseItems, overrides)
                dao.insertAllTaxonomy(mergedItems)
                saveStoredSeedVersion(context, CURRENT_TAXONOMY_SEED_VERSION)
                invalidateTaxonomyCaches(context)
                LogManager.d(
                    TAG,
                    "Seeding de la taxonomie Open Food Facts v$CURRENT_TAXONOMY_SEED_VERSION réussi (${mergedItems.size} entrées insérées dont ${overrides.addEntries.size} ajouts overlay)."
                )
                mergedItems.size
            } else {
                0
            }
        } catch (e: Exception) {
            LogManager.e(TAG, "Erreur lors du seeding de la taxonomie Open Food Facts", e)
            0
        }
    }
}
