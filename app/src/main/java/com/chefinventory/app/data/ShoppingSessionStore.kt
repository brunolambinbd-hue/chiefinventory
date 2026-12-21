package com.chefinventory.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Snapshot léger d'un article coché (barré) sur la feuille de courses en cours.
 * Permet de garder l'article visible et barré même si l'écran est fermé/rouvert,
 * de figer la quantité affichée sur la ligne, et de restaurer exactement le stock
 * d'origine en cas de décochage.
 */
data class CheckedShoppingEntry(
    val ingredientId: Long,
    val originalQuantity: Double?,
    val boughtQuantityToDisplay: Double,
    val boughtNumPacksToDisplay: Int
)

/**
 * Persistance locale légère (SharedPreferences) de la feuille de courses papier en cours.
 * N'impacte ni le schéma Room ni le backup/restore du garde-manger.
 */
class ShoppingSessionStore(
    private val prefs: SharedPreferences
) {
    constructor(context: Context, prefsName: String = DEFAULT_PREFS_NAME) : this(
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    )

    fun loadCheckedEntries(): Map<Long, CheckedShoppingEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null)
        if (raw.isNullOrBlank()) {
            return emptyMap()
        }
        return try {
            val array = JSONArray(raw)
            val result = LinkedHashMap<Long, CheckedShoppingEntry>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val id = obj.getLong(FIELD_ID)
                val originalQty = if (obj.has(FIELD_ORIGINAL_QTY) && !obj.isNull(FIELD_ORIGINAL_QTY)) {
                    obj.getDouble(FIELD_ORIGINAL_QTY)
                } else {
                    null
                }
                val boughtQty = obj.getDouble(FIELD_BOUGHT_QTY)
                val boughtPacks = obj.getInt(FIELD_BOUGHT_PACKS)
                result[id] = CheckedShoppingEntry(
                    ingredientId = id,
                    originalQuantity = originalQty,
                    boughtQuantityToDisplay = boughtQty,
                    boughtNumPacksToDisplay = boughtPacks
                )
            }
            result
        } catch (_: JSONException) {
            emptyMap()
        }
    }

    fun saveEntry(entry: CheckedShoppingEntry) {
        val updated = loadCheckedEntries().toMutableMap()
        updated[entry.ingredientId] = entry
        persist(updated)
    }

    fun removeEntry(ingredientId: Long) {
        val updated = loadCheckedEntries().toMutableMap()
        if (updated.remove(ingredientId) != null) {
            persist(updated)
        }
    }

    fun clearAll() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    private fun persist(entries: Map<Long, CheckedShoppingEntry>) {
        val array = JSONArray()
        for (entry in entries.values) {
            val obj = JSONObject().apply {
                put(FIELD_ID, entry.ingredientId)
                if (entry.originalQuantity != null) {
                    put(FIELD_ORIGINAL_QTY, entry.originalQuantity)
                } else {
                    put(FIELD_ORIGINAL_QTY, JSONObject.NULL)
                }
                put(FIELD_BOUGHT_QTY, entry.boughtQuantityToDisplay)
                put(FIELD_BOUGHT_PACKS, entry.boughtNumPacksToDisplay)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "shopping_list_session_prefs"
        internal const val KEY_ENTRIES = "checked_entries_json"
        private const val FIELD_ID = "id"
        private const val FIELD_ORIGINAL_QTY = "originalQty"
        private const val FIELD_BOUGHT_QTY = "boughtQty"
        private const val FIELD_BOUGHT_PACKS = "boughtPacks"
    }
}
