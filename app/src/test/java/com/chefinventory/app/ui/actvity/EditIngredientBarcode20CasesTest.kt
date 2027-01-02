package com.chefinventory.app.ui.actvity

import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.utils.BarcodePrefillHelper
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Suite TDD data-driven chargeant les 20 cas réels de codes-barres Open Food Facts
 * depuis `app/src/test/resources/testfiles/test_barcodes_20.csv`.
 *
 * Couvre notamment :
 * - Le code-barres réel de lasagnes Bio scanné en cave (`8015602000466`)
 * - Un code EAN-8 (`54008304`)
 * - La détection Bio (`labels_tags`) sur les produits biologiques vs conventionnels
 * - Les nettoyages (1re marque, majuscule initiale, suppression du `e` final)
 * - Protection non destructive contre l'écrasement lors de la modification d'un ingrédient existant
 */
class EditIngredientBarcode20CasesTest {

    companion object {
        private const val CSV_RESOURCE_PATH = "testfiles/test_barcodes_20.csv"
        private const val EXPECTED_COLUMN_COUNT = 9
    }

    data class RealBarcodeCase(
        val barcode: String,
        val productNameFr: String?,
        val productName: String?,
        val brands: String?,
        val quantity: String?,
        val imageUrl: String,
        val expectedName: String,
        val expectedSupplementalContains: String?,
        val expectedOrganic: Boolean
    )

    private fun loadCasesFromCsv(): List<RealBarcodeCase> {
        val stream = javaClass.classLoader?.getResourceAsStream(CSV_RESOURCE_PATH)
        assertWithMessage("Le fichier CSV de test '$CSV_RESOURCE_PATH' doit être présent dans les ressources de test")
            .that(stream)
            .isNotNull()

        val lines = stream!!.bufferedReader(Charsets.UTF_8).use { reader ->
            reader.readLines().filter { it.isNotBlank() }
        }
        assertWithMessage("Le CSV doit contenir une ligne d'en-tête suivie de cas de test")
            .that(lines.size)
            .isGreaterThan(1)

        return lines.drop(1).mapIndexed { index, line ->
            val cols = line.split(";")
            assertWithMessage("Ligne ${index + 2} du CSV doit contenir exactement $EXPECTED_COLUMN_COUNT colonnes")
                .that(cols)
                .hasSize(EXPECTED_COLUMN_COUNT)

            RealBarcodeCase(
                barcode = cols[0].trim(),
                productNameFr = cols[1].trim().ifEmpty { null },
                productName = cols[2].trim().ifEmpty { null },
                brands = cols[3].trim().ifEmpty { null },
                quantity = cols[4].trim().ifEmpty { null },
                imageUrl = cols[5].trim(),
                expectedName = cols[6].trim(),
                expectedSupplementalContains = cols[7].trim().ifEmpty { null },
                expectedOrganic = cols[8].trim().equals("true", ignoreCase = true)
            )
        }
    }

    private val canonicalResolver: CanonicalIngredientResolver by lazy {
        val projectRoot = java.io.File(System.getProperty("user.dir") ?: ".").let { dir ->
            if (dir.name == "app") dir.parentFile else dir
        }
        val taxonomyFile = java.io.File(projectRoot, "app/src/main/assets/off_french_taxonomy.json")
        val json = taxonomyFile.readText(Charsets.UTF_8)
        CanonicalIngredientResolver(OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(json))
    }

    @Test
    fun `20 codes-barres reels Open Food Facts charges depuis le CSV extraient photo packaging, bio, quantite 1 et infos nettes`() {
        val cases = loadCasesFromCsv()
        assertWithMessage("Le fichier CSV doit couvrir exactement 20 codes-barres réels")
            .that(cases)
            .hasSize(20)

        cases.forEach { case ->
            val json = buildJsonPayload(case)
            val parsed = OpenFoodFactsApiClient.parseProductJson(case.barcode, json)
            assertWithMessage("Le parsing JSON doit réussir pour ${case.barcode}")
                .that(parsed)
                .isNotNull()

            val prefill = BarcodePrefillHelper.buildBarcodePrefill(parsed!!, canonicalResolver)
            assertWithMessage("buildBarcodePrefill ne doit pas être null pour ${case.barcode}")
                .that(prefill)
                .isNotNull()

            assertWithMessage("Nom extrait pour ${case.barcode}")
                .that(prefill!!.name)
                .isEqualTo(case.expectedName)

            assertWithMessage("Un produit scanné démarre à quantité 1 (pas au poids en grammes) pour ${case.barcode}")
                .that(prefill.quantity)
                .isEqualTo(1.0)

            assertWithMessage("Photo packaging obligatoire extraite pour ${case.barcode}")
                .that(prefill.imageUrl)
                .isEqualTo(case.imageUrl)

            assertWithMessage("Statut Bio attendu (${case.expectedOrganic}) pour ${case.barcode}")
                .that(prefill.isOrganic)
                .isEqualTo(case.expectedOrganic)

            if (case.expectedSupplementalContains != null) {
                assertWithMessage("Info supplémentaire (marque/contenance) pour ${case.barcode}")
                    .that(prefill.supplementalInfo)
                    .contains(case.expectedSupplementalContains)
            }
        }
    }

    @Test
    fun `mergeBarcodePrefill remplit tout en creation et preserve nom, stock et bio existants en modification`() {
        val lasagnaCase = loadCasesFromCsv().first { it.barcode == "8015602000466" }
        val lasagnaProduct = OpenFoodFactsProduct(
            barcode = lasagnaCase.barcode,
            productName = lasagnaCase.productNameFr ?: lasagnaCase.productName,
            brand = lasagnaCase.brands,
            quantityStr = lasagnaCase.quantity,
            imageUrl = lasagnaCase.imageUrl,
            isOrganic = lasagnaCase.expectedOrganic
        )
        val prefill = BarcodePrefillHelper.buildBarcodePrefill(lasagnaProduct)!!

        // Cas 1 : Création d'un nouvel ingrédient Bio (champs vides)
        val created = BarcodePrefillHelper.mergeBarcodePrefill(
            currentName = "",
            currentQuantity = "",
            currentUnit = "",
            currentSupplementalInfo = "",
            currentIsOrganic = false,
            prefill = prefill
        )
        assertWithMessage("En création, le nom scanné est pré-rempli").that(created.name).isEqualTo("Lasaña integral")
        assertWithMessage("En création, la quantité démarre à 1").that(created.quantity).isEqualTo("1")
        assertWithMessage("En création, la marque et le poids net vont en info supplémentaire")
            .that(created.supplementalInfo)
            .isEqualTo("A. Barbagallo Di Mauro srl • 250 g")
        assertWithMessage("En création, la photo packaging est récupérée")
            .that(created.imageUrl)
            .isEqualTo(lasagnaProduct.imageUrl)
        assertWithMessage("En création, le drapeau Bio est automatiquement coché")
            .that(created.isOrganic)
            .isTrue()

        // Cas 2 : Enrichissement d'un ingrédient existant (nom français + stock déjà renseignés)
        val enriched = BarcodePrefillHelper.mergeBarcodePrefill(
            currentName = "Feuilles de lasagnes",
            currentQuantity = "3",
            currentUnit = "boîtes",
            currentSupplementalInfo = "",
            currentIsOrganic = false,
            prefill = prefill
        )
        assertWithMessage("Le nom français existant ne doit pas être écrasé par 'Lasaña integral'")
            .that(enriched.name)
            .isEqualTo("Feuilles de lasagnes")
        assertWithMessage("La quantité en stock existante ne doit pas être écrasée")
            .that(enriched.quantity)
            .isEqualTo("3")
        assertWithMessage("L'unité existante ne doit pas être écrasée")
            .that(enriched.unit)
            .isEqualTo("boîtes")
        assertWithMessage("L'info supplémentaire vide est complétée")
            .that(enriched.supplementalInfo)
            .isEqualTo("A. Barbagallo Di Mauro srl • 250 g")
        assertWithMessage("La photo packaging est toujours ajoutée")
            .that(enriched.imageUrl)
            .isEqualTo(lasagnaProduct.imageUrl)
        assertWithMessage("Le statut Bio détecté par le scan active le drapeau Bio")
            .that(enriched.isOrganic)
            .isTrue()

        // Cas 3 : Un article déjà marqué Bio manuellement reste Bio même si un produit OFF n'a pas le tag
        val nonBioPrefill = prefill.copy(isOrganic = false)
        val preservedBio = BarcodePrefillHelper.mergeBarcodePrefill(
            currentName = "Miel du voisin",
            currentQuantity = "2",
            currentUnit = "pots",
            currentSupplementalInfo = "",
            currentIsOrganic = true,
            prefill = nonBioPrefill
        )
        assertWithMessage("Un statut Bio déjà coché ne doit pas être décoché automatiquement")
            .that(preservedBio.isOrganic)
            .isTrue()
    }

    @Test
    fun `buildBarcodePrefill applique les 3 nettoyages (1re marque, majuscule initiale, suppression du e final)`() {
        val barilla = OpenFoodFactsProduct(
            barcode = "8076809529433",
            productName = "penne rigate",
            brand = "Barilla, Barilla G. e R. Fratelli SpA",
            quantityStr = "500 g e",
            imageUrl = "https://example.com/barilla.jpg",
            isOrganic = false
        )
        val prefill = BarcodePrefillHelper.buildBarcodePrefill(barilla)!!
        assertWithMessage("Majuscule initiale appliquée sur le nom")
            .that(prefill.name)
            .isEqualTo("Penne rigate")
        assertWithMessage("Seule la 1re marque doit être conservée et le 'e' final supprimé")
            .that(prefill.supplementalInfo)
            .isEqualTo("Barilla • 500 g")
        assertWithMessage("Un produit non bio reste isOrganic = false")
            .that(prefill.isOrganic)
            .isFalse()
    }

    @Test
    fun `genere le rapport de lecture reel des 20 codes-barres CSV pour revue visuelle`() {
        val cases = loadCasesFromCsv()
        val sb = StringBuilder()
        sb.appendLine("# 📋 Rapport de lecture des 20 codes-barres (Résultat réel de l'application)")
        sb.appendLine()
        sb.appendLine("Généré automatiquement depuis `app/src/test/resources/testfiles/test_barcodes_20.csv` via `OpenFoodFactsApiClient.parseProductJson` + `EditIngredientActivity.buildBarcodePrefill` + `EditIngredientActivity.mergeBarcodePrefill`.")
        sb.appendLine()
        sb.appendLine("## 1. Mode Création (nouvel ingrédient — tous champs vides)")
        sb.appendLine()
        sb.appendLine("| # | Code-barres | Entrée OFF (Marque / Contenance) | Nom rempli | Qté | Unité | Bio | Info supplémentaire | Photo packaging |")
        sb.appendLine("| :-: | :--- | :--- | :--- | :-: | :-: | :-: | :--- | :---: |")

        cases.forEachIndexed { idx, c ->
            val parsed = OpenFoodFactsApiClient.parseProductJson(c.barcode, buildJsonPayload(c))!!
            val prefill = BarcodePrefillHelper.buildBarcodePrefill(parsed, canonicalResolver)!!
            val created = BarcodePrefillHelper.mergeBarcodePrefill(
                currentName = "",
                currentQuantity = "",
                currentUnit = "",
                currentSupplementalInfo = "",
                currentIsOrganic = false,
                prefill = prefill
            )
            val offInput = listOfNotNull(c.brands, c.quantity).joinToString(" / ").ifBlank { "*(aucune)*" }
            val unitCell = created.unit.ifBlank { "*(libre)*" }
            val bioCell = if (created.isOrganic) "🌿 Bio" else "—"
            val infoCell = created.supplementalInfo.ifBlank { "*(vide)*" }
            val photoCell = if (!created.imageUrl.isNullOrBlank()) "[🖼️ Voir](${created.imageUrl})" else "❌"

            sb.appendLine(
                "| ${idx + 1} | `${c.barcode}` | $offInput | ${created.name} | `${created.quantity}` | $unitCell | $bioCell | $infoCell | $photoCell |"
            )
        }

        sb.appendLine()
        sb.appendLine("## 2. Mode Modification (ingrédient existant : `Eau plate`, `6`, `l`, info vide)")
        sb.appendLine()
        sb.appendLine("Vérifie que scanner un code-barres sur une fiche existante **n'écrase jamais** le nom français ni le stock, tout en ajoutant la photo packaging, le statut Bio et l'info supplémentaire si vide :")
        sb.appendLine()
        sb.appendLine("| # | Code-barres scanné | Nom après scan | Stock après scan | Bio | Info supplémentaire | Photo ajoutée |")
        sb.appendLine("| :-: | :--- | :--- | :-: | :-: | :--- | :---: |")

        cases.take(5).forEachIndexed { idx, c ->
            val parsed = OpenFoodFactsApiClient.parseProductJson(c.barcode, buildJsonPayload(c))!!
            val prefill = BarcodePrefillHelper.buildBarcodePrefill(parsed, canonicalResolver)!!
            val enriched = BarcodePrefillHelper.mergeBarcodePrefill(
                currentName = "Eau plate",
                currentQuantity = "6",
                currentUnit = "l",
                currentSupplementalInfo = "",
                currentIsOrganic = false,
                prefill = prefill
            )
            val bioCell = if (enriched.isOrganic) "🌿 Bio" else "—"
            val infoCell = enriched.supplementalInfo.ifBlank { "*(vide)*" }
            val photoCell = if (!enriched.imageUrl.isNullOrBlank()) "[🖼️ Voir](${enriched.imageUrl})" else "❌"
            sb.appendLine(
                "| ${idx + 1} | `${c.barcode}` | **${enriched.name}** *(conservé)* | `${enriched.quantity} ${enriched.unit}` *(conservé)* | $bioCell | $infoCell | $photoCell |"
            )
        }

        val projectRoot = java.io.File(System.getProperty("user.dir") ?: ".").let { dir ->
            if (dir.name == "app") dir.parentFile else dir
        }
        val reportFile = java.io.File(projectRoot, "docs/rapport_test_barcodes_20.md")
        reportFile.parentFile?.mkdirs()
        reportFile.writeText(sb.toString(), Charsets.UTF_8)

        assertWithMessage("Le rapport généré doit exister et contenir les 20 lignes")
            .that(reportFile.exists())
            .isTrue()
        assertWithMessage("Le rapport doit inclure le 1er code-barres Bio")
            .that(reportFile.readText(Charsets.UTF_8))
            .contains("🌿 Bio")
    }

    private fun buildJsonPayload(c: RealBarcodeCase): String {
        fun jsonStr(v: String?): String =
            if (v == null) "null" else "\"${v.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        val labelsTagsJson = if (c.expectedOrganic) """["en:organic","en:eu-organic"]""" else """[]"""
        return """
            {
              "status": 1,
              "product": {
                "product_name_fr": ${jsonStr(c.productNameFr)},
                "product_name": ${jsonStr(c.productName)},
                "brands": ${jsonStr(c.brands)},
                "quantity": ${jsonStr(c.quantity)},
                "image_url": ${jsonStr(c.imageUrl)},
                "labels_tags": $labelsTagsJson
              }
            }
        """.trimIndent()
    }
}
