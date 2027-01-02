package com.chefinventory.app.utils

import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.network.OpenFoodFactsApiClient
import java.util.Locale

/**
 * Données extraites d'un produit Open Food Facts scanné par code-barres pour pré-remplir un formulaire d'ingrédient.
 */
data class BarcodePrefill(
    val name: String,
    val quantity: Double?,
    val unit: String?,
    val supplementalInfo: String?,
    val imageUrl: String? = null,
    val isOrganic: Boolean = false
)

/**
 * Résultat de la fusion non destructive entre les champs déjà saisis dans le formulaire
 * et les données Open Food Facts d'un produit scanné.
 */
data class MergedBarcodeFields(
    val name: String,
    val quantity: String,
    val unit: String,
    val supplementalInfo: String,
    val imageUrl: String?,
    val isOrganic: Boolean = false
)

/**
 * Helpers purs dédiés au pré-remplissage packaging / codes-barres Open Food Facts :
 * normalisation des unités, déduplication libellé/contenance, fusion non destructive
 * des champs, extraction d'indice de marque, apprentissage local et mise à jour de la ligne `EAN:`.
 */
object BarcodePrefillHelper {

    private val MEASURE_UNIT_ALIASES: Map<String, String> = mapOf(
        "gr" to "g",
        "grs" to "g",
        "lt" to "l"
    )

    /**
     * Extrait le nom, la quantité de départ (`1` unité/paquet scanné), les informations complémentaires
     * (marque + contenance nette, ex. `"A. Barbagallo Di Mauro srl • 250 g"`) et la photo du packaging
     * d'un [OpenFoodFactsProduct] scanné.
     *
     * Lorsqu'un [canonicalResolver] est fourni et que le titre produit est dans une langue étrangère
     * reconnue dans la taxonomie (ex. `"Lasaña integral"`, `"Jacqmotte Koffie Moka 500GR"`),
     * le nom canonique français (`"Lasagnes"`, `"Café"`) est utilisé comme nom principal et
     * le libellé commercial d'origine est préservé dans [BarcodePrefill.supplementalInfo].
     * Retourne `null` si le produit ne comporte ni nom ni marque exploitable.
     */
    fun buildBarcodePrefill(
        product: OpenFoodFactsProduct,
        canonicalResolver: CanonicalIngredientResolver? = null,
        targetLanguage: String = Locale.getDefault().language
    ): BarcodePrefill? {
        val rawName = product.productName.orEmpty().trim()
        val primaryBrand = product.brand.orEmpty()
            .split(",")
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
            .trim()
        val rawResolvedName = when {
            rawName.isNotEmpty() -> rawName
            primaryBrand.isNotEmpty() -> primaryBrand
            else -> return null
        }
        val capitalizedOriginal = capitalizeFirstChar(rawResolvedName)

        val foreignMatch = if (rawName.isNotEmpty() && targetLanguage.equals("fr", ignoreCase = true)) {
            canonicalResolver?.resolveForeignNameToFrench(rawName)
        } else {
            null
        }
        val resolvedName = if (foreignMatch != null) {
            capitalizeFirstChar(foreignMatch.frenchCanonicalName)
        } else {
            capitalizedOriginal
        }
        val originalLabelNote = if (foreignMatch != null && !capitalizedOriginal.equals(resolvedName, ignoreCase = true)) {
            capitalizedOriginal
        } else {
            null
        }

        val brandAlreadyPresent = primaryBrand.isEmpty() ||
            resolvedName.contains(primaryBrand, ignoreCase = true) ||
            (originalLabelNote != null && originalLabelNote.contains(primaryBrand, ignoreCase = true))
        val brandNote = if (!brandAlreadyPresent) primaryBrand else null

        val qtyStr = product.quantityStr.orEmpty()
            .trim()
            .replace(OcrRegexes.Packaging.ESTIMATED_SIGN_SUFFIX, "")
            .trim()
            .ifEmpty { null }

        val (dedupedOriginalNote, effectiveQtyStr) = if (originalLabelNote != null) {
            val (cleanLabel, keptQty) = deduplicateLabelAndQuantity(originalLabelNote, qtyStr)
            cleanLabel.ifBlank { null } to keptQty
        } else {
            null to qtyStr
        }

        val supplemental = listOfNotNull(dedupedOriginalNote, brandNote, effectiveQtyStr)
            .joinToString(" • ")
            .ifBlank { null }

        val cleanImageUrl = product.imageUrl.orEmpty().trim().ifEmpty { null }

        return BarcodePrefill(
            name = resolvedName,
            quantity = 1.0,
            unit = null,
            supplementalInfo = supplemental,
            imageUrl = cleanImageUrl,
            isOrganic = product.isOrganic
        )
    }

    internal fun capitalizeFirstChar(value: String): String =
        value.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }

    private fun formatQuantity(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

    private fun normalizeMeasureUnit(rawUnit: String): String {
        val lower = rawUnit.lowercase(Locale.ROOT)
        return MEASURE_UNIT_ALIASES.getOrDefault(lower, lower)
    }

    private fun extractMeasure(match: MatchResult): Pair<Double, String> {
        val value = match.groupValues[1].replace(",", ".").toDouble()
        val unit = normalizeMeasureUnit(match.groupValues[2])
        return value to unit
    }

    private fun parseQuantityMeasure(raw: String): Pair<Double, String>? {
        val match = OcrRegexes.Packaging.MEASURE.matchEntire(raw.trim()) ?: return null
        return extractMeasure(match)
    }

    /**
     * Évite la répétition du grammage/volume entre un libellé commercial d'origine et la contenance
     * (ex. `"Jacqmotte Koffie Moka 500GR"` + `"500 g"` → `"Jacqmotte Koffie Moka"` + `"500 g"`).
     *
     * - Si une contenance équivalente termine le libellé, retire ce suffixe brut pour garder la contenance propre à droite.
     * - Si elle apparaît au milieu du libellé, omet la contenance redondante (`null`).
     */
    fun deduplicateLabelAndQuantity(label: String, quantityStr: String?): Pair<String, String?> {
        val cleanQty = quantityStr.orEmpty().trim()
        if (cleanQty.isEmpty()) return label to null
        val targetMeasure = parseQuantityMeasure(cleanQty) ?: return label to cleanQty

        val matchingOccurrences = OcrRegexes.Packaging.MEASURE.findAll(label).filter { match ->
            extractMeasure(match) == targetMeasure
        }.toList()

        if (matchingOccurrences.isEmpty()) {
            return label to cleanQty
        }

        val lastMatch = matchingOccurrences.last()
        val trailingText = label.substring(lastMatch.range.last + 1).trim(' ', '-', '•', ',', ')')
        return if (trailingText.isEmpty()) {
            val strippedLabel = label.substring(0, lastMatch.range.first).trimEnd(' ', '-', '•', ',', '(')
            strippedLabel to cleanQty
        } else {
            label to null
        }
    }

    /**
     * Fusionne un [BarcodePrefill] dans le formulaire sans jamais écraser un champ déjà rempli par l'utilisateur
     * (nom français, quantité en stock, unité, statut Bio déjà coché), tout en enrichissant `supplementalInfo`
     * avec la contenance packaging lorsqu'elle manquait encore, et en appliquant toujours la photo du packaging.
     */
    fun mergeBarcodePrefill(
        currentName: String,
        currentQuantity: String,
        currentUnit: String,
        currentSupplementalInfo: String,
        currentIsOrganic: Boolean = false,
        prefill: BarcodePrefill
    ): MergedBarcodeFields {
        val finalName = currentName.trim().ifEmpty { prefill.name }
        val finalQuantity = currentQuantity.trim().ifEmpty {
            prefill.quantity?.let { formatQuantity(it) }.orEmpty()
        }
        val finalUnit = currentUnit.trim().ifEmpty { prefill.unit.orEmpty() }
        val finalSupplemental = mergeSupplementalInfo(currentSupplementalInfo, prefill.supplementalInfo)

        return MergedBarcodeFields(
            name = finalName,
            quantity = finalQuantity,
            unit = finalUnit,
            supplementalInfo = finalSupplemental,
            imageUrl = prefill.imageUrl,
            isOrganic = currentIsOrganic || prefill.isOrganic
        )
    }

    /**
     * Enrichit [currentSupplementalInfo] avec les informations packaging issues d'Open Food Facts
     * sans jamais écraser une note ou une contenance déjà présente :
     * - si [currentSupplementalInfo] est vide -> applique [prefillSupplemental] ;
     * - si [prefillSupplemental] englobe déjà [currentSupplementalInfo] (ex. `"Campina"` -> `"Campina • 500 ml"`)
     *   -> adopte la version enrichie ;
     * - si [currentSupplementalInfo] ne contient pas encore de contenance mesurable (`g`, `ml`, `cl`, `l`…)
     *   et que [prefillSupplemental] en fournit une -> ajoute uniquement cette contenance (`" • 500 ml"`).
     */
    fun mergeSupplementalInfo(currentSupplementalInfo: String, prefillSupplemental: String?): String {
        val cleanCurrent = currentSupplementalInfo.trim()
        val cleanPrefill = prefillSupplemental?.trim().orEmpty()
        if (cleanCurrent.isEmpty()) return cleanPrefill
        if (cleanPrefill.isEmpty()) return cleanCurrent

        if (cleanPrefill.contains(cleanCurrent, ignoreCase = true) && cleanPrefill.length > cleanCurrent.length) {
            return cleanPrefill
        }
        if (!OcrRegexes.Packaging.MEASURE.containsMatchIn(cleanCurrent)) {
            val measureSegment = cleanPrefill
                .split("•")
                .map { it.trim() }
                .lastOrNull { OcrRegexes.Packaging.MEASURE.containsMatchIn(it) }
            if (measureSegment != null) {
                return "$cleanCurrent • $measureSegment"
            }
        }
        return cleanCurrent
    }

    /**
     * Extrait un indice de marque / producteur depuis le champ d'information supplémentaire
     * (ex. `"La Bio Idea • 250 g"` → `"La Bio Idea"`), en ignorant les pures contenances
     * numériques (ex. `"500 g"`, `"1,5 L"`, `"6 x 1 L"`).
     */
    fun extractBrandHint(supplementalInfo: String?): String {
        val firstSegment = supplementalInfo.orEmpty().substringBefore("•").trim()
        if (firstSegment.isEmpty()) return ""
        return if (OcrRegexes.Packaging.PURE_QUANTITY_SEGMENT.matches(firstSegment)) "" else firstSegment
    }

    /**
     * Construit une fiche locale [OpenFoodFactsProduct] à enregistrer dans Room lorsqu'un code-barres
     * inconnu en ligne est associé manuellement à un ingrédient, permettant une reconnaissance
     * instantanée (et hors-ligne) lors des scans ultérieurs.
     */
    fun buildLocalBarcodeProduct(
        barcode: String?,
        name: String,
        supplementalInfo: String?,
        imageUri: String?,
        isOrganic: Boolean
    ): OpenFoodFactsProduct? {
        val cleanBarcode = OpenFoodFactsApiClient.resolveBarcodeLookupKey(barcode.orEmpty())
        if (cleanBarcode.isBlank()) return null
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return null

        val segments = supplementalInfo
            .orEmpty()
            .split("•")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val (brand, quantityStr) = when {
            segments.isEmpty() -> null to null
            segments.size == 1 -> {
                val only = segments.first()
                if (extractBrandHint(only).isNotEmpty()) only to null else null to only
            }
            else -> segments.dropLast(1).joinToString(" • ") to segments.last()
        }

        return OpenFoodFactsProduct(
            barcode = cleanBarcode,
            productName = cleanName,
            brand = brand,
            quantityStr = quantityStr,
            imageUrl = imageUri.orEmpty().trim().ifEmpty { null },
            isOrganic = isOrganic,
            timestampAdded = System.currentTimeMillis()
        )
    }

    /**
     * Met à jour la ligne `EAN: <clé>` (7 chiffres pour un code vrac GS1 `20`–`29`, code complet sinon)
     * dans le champ Description / Notes afin qu'il reste visible, recherchable dans le garde-manger
     * et reconnu automatiquement par le Mode Sortie du scanner.
     *
     * Toute ancienne ligne `EAN: …` est remplacée pour ne conserver que le dernier code scanné,
     * tout en préservant intégralement les autres notes de l'utilisateur.
     */
    fun mergeBarcodeIntoDescription(currentDescription: String, barcode: String?): String {
        val cleanCurrent = currentDescription.trim()
        val cleanBarcode = OpenFoodFactsApiClient.resolveBarcodeLookupKey(barcode.orEmpty())
        if (cleanBarcode.isBlank()) return cleanCurrent
        val remainingLines = cleanCurrent
            .lines()
            .map { it.trimEnd() }
            .filter { line -> !OcrRegexes.Packaging.EAN_LINE.matches(line.trim()) }
            .dropLastWhile { it.isBlank() }
        val eanLine = "EAN: $cleanBarcode"
        return if (remainingLines.isEmpty()) {
            eanLine
        } else {
            (remainingLines + eanLine).joinToString("\n")
        }
    }
}
