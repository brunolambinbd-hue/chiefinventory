package com.chefinventory.app.utils

import android.content.res.Resources
import com.chefinventory.app.R
import com.chefinventory.app.model.StandardCatalogItem
import com.chefinventory.app.model.StockPolicy
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Chargeur du catalogue d'ingrédients types du garde-manger depuis les ressources XML Android
 * ou depuis un fichier XML externe importé par segment (ex. `congelateur.xml`, `cave.xml`).
 * Provenance : Open Food Facts & ANSES CIQUAL (Adaptation Franco-Belge).
 *
 * @see REQ-4.1.1.1 Garde-manger optimiste 1-tap.
 * @see REQ-4.3.1.1 Catalogue XML au format à 6 champs (SeuilMin non nul).
 */
object StandardCatalogLoader {

    /**
     * Charge l'ensemble des 150 à 200 ingrédients types depuis [R.array] (`standard_catalog_ingredients.xml`).
     *
     * @param res Les ressources de l'application Android.
     * @return La liste complète des objets [StandardCatalogItem] prêts pour la sélection 1-Tap.
     */
    fun loadFromResources(res: Resources): List<StandardCatalogItem> {
        val items = mutableListOf<StandardCatalogItem>()

        val arrayMap = mapOf(
            R.array.catalog_cremerie to "Frigo",
            R.array.catalog_epicerie to "Placard",
            R.array.catalog_epices_condiments to "Placard",
            R.array.catalog_legumes_fruits to "Placard",
            R.array.catalog_surgeles to "Surgélateur",
            R.array.catalog_boissons_cave to "Cave"
        )

        for ((arrayId, defaultLocation) in arrayMap) {
            val array = try { res.getStringArray(arrayId) } catch (_: Exception) { emptyArray() }
            for (raw in array) {
                val parsed = parseRawCatalogLine(raw, defaultLocation)
                if (parsed != null) {
                    items.add(parsed)
                }
            }
        }

        return items
    }

    /**
     * Charge les ingrédients d'un fichier XML externe au même format que `standard_catalog_ingredients.xml`
     * (contenant un ou plusieurs `<string-array name="...">`).
     *
     * Permet d'importer le stock par segments indépendants (`congelateur.xml`, `cave.xml`, `frigo.xml`...).
     *
     * @param inputStream Flux ouvert sur le fichier XML externe.
     * @return La liste des [StandardCatalogItem] valides extraits du fichier.
     */
    fun loadFromInputStream(inputStream: InputStream): List<StandardCatalogItem> {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isExpandEntityReferences = false
            try {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            } catch (_: Exception) {
                // Non supporté sur certaines implémentations XML Android
            }
        }
        val document = factory.newDocumentBuilder().parse(inputStream)
        val arrayNodes = document.getElementsByTagName("string-array")
        val items = mutableListOf<StandardCatalogItem>()

        for (i in 0 until arrayNodes.length) {
            val arrayNode = arrayNodes.item(i) as? Element ?: continue
            val arrayName = arrayNode.getAttribute("name")
            val defaultLocation = resolveLocationForArrayName(arrayName)

            val children = arrayNode.childNodes
            for (j in 0 until children.length) {
                val child = children.item(j)
                if (child.nodeType == Node.ELEMENT_NODE && child.nodeName == "item") {
                    val rawText = (child.textContent ?: "")
                        .replace("\\'", "'")
                        .replace("\\\"", "\"")
                    val parsed = parseRawCatalogLine(rawText, defaultLocation)
                    if (parsed != null) {
                        items.add(parsed)
                    }
                }
            }
        }

        return items
    }

    /**
     * Associe le nom d'un `<string-array>` XML à l'emplacement cible par défaut.
     */
    internal fun resolveLocationForArrayName(arrayName: String): String {
        return when (arrayName.trim().lowercase()) {
            "catalog_cremerie", "catalog_frigo" -> "Frigo"
            "catalog_surgeles", "catalog_congelateur", "catalog_surgelateur" -> "Surgélateur"
            "catalog_boissons_cave", "catalog_cave" -> "Cave"
            "catalog_epicerie", "catalog_epices_condiments", "catalog_legumes_fruits", "catalog_placard" -> "Placard"
            else -> "Placard"
        }
    }

    /**
     * Parse une ligne brute du XML au format `Nom|QuantitéDéfaut|UnitéDéfaut|SousCatégorie`.
     *
     * @param raw Ligne brute du XML.
     * @param defaultLocation Emplacement par défaut selon l'array XML.
     * @return L'objet [StandardCatalogItem] ou null si ligne invalide.
     */
    fun parseRawCatalogLine(raw: String, defaultLocation: String = "Placard"): StandardCatalogItem? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null

        val parts = trimmed.split("|")
        val name = parts[0].trim()
        if (name.isBlank()) return null

        val qty = if (parts.size > 1) parts[1].trim().toDoubleOrNull() ?: 1.0 else 1.0
        val unit = if (parts.size > 2) parts[2].trim().ifBlank { null } else null
        val category = if (parts.size > 3) parts[3].trim().ifBlank { "Épicerie" } else "Épicerie"
        val policyRaw = if (parts.size > 4) parts[4].trim().uppercase() else StockPolicy.PERMANENT
        val stockPolicy = when (policyRaw) {
            StockPolicy.ON_DEMAND -> StockPolicy.ON_DEMAND
            StockPolicy.GARDEN -> StockPolicy.GARDEN
            else -> StockPolicy.PERMANENT
        }
        val thresholdVal = if (parts.size > 5) parts[5].trim().toDoubleOrNull() else null
        val defaultThreshold = if (StockPolicy.requiresRestockPolicy(stockPolicy)) qty / 2.0 else 0.0
        val minThreshold = thresholdVal ?: defaultThreshold
        val packVal = if (parts.size > 6) parts[6].trim().toDoubleOrNull() else null
        val packSize = packVal ?: 1.0

        return StandardCatalogItem(
            name = name,
            defaultQuantity = qty,
            defaultUnit = unit,
            category = category,
            defaultLocationName = defaultLocation,
            stockPolicy = stockPolicy,
            minThreshold = minThreshold,
            packSize = packSize
        )
    }
}
