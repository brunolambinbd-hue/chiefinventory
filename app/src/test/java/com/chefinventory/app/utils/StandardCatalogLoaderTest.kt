package com.chefinventory.app.utils

import android.content.res.Resources
import com.chefinventory.app.R
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock

/**
 * Suite de tests unitaires de Type B vérifiant le parsing et le chargement du catalogue d'ingrédients types par [StandardCatalogLoader].
 */
class StandardCatalogLoaderTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseRawCatalogLine_DefaultLocationOverloadAndFormats() {
        // 1. Default parameter overload (defaultLocation = "Placard")
        val item1 = StandardCatalogLoader.parseRawCatalogLine("Riz|1|kg|Épicerie")
        assertThat(item1).isNotNull()
        assertThat(item1?.name).isEqualTo("Riz")
        assertThat(item1?.defaultQuantity).isEqualTo(1.0)
        assertThat(item1?.defaultUnit).isEqualTo("kg")
        assertThat(item1?.category).isEqualTo("Épicerie")
        assertThat(item1?.defaultLocationName).isEqualTo("Placard")
        assertThat(item1?.stockPolicy).isEqualTo(StockPolicy.PERMANENT)
        assertThat(item1?.minThreshold).isEqualTo(0.5)
        assertThat(item1?.packSize).isEqualTo(1.0)

        // 2. Full 7-field format with custom location and ON_DEMAND policy
        val item2 = StandardCatalogLoader.parseRawCatalogLine(
            "Beurre|250|g|Crémerie|ON_DEMAND|100|1",
            "Frigo"
        )
        assertThat(item2).isNotNull()
        assertThat(item2?.name).isEqualTo("Beurre")
        assertThat(item2?.defaultQuantity).isEqualTo(250.0)
        assertThat(item2?.defaultUnit).isEqualTo("g")
        assertThat(item2?.category).isEqualTo("Crémerie")
        assertThat(item2?.defaultLocationName).isEqualTo("Frigo")
        assertThat(item2?.stockPolicy).isEqualTo(StockPolicy.ON_DEMAND)
        assertThat(item2?.minThreshold).isEqualTo(100.0)
        assertThat(item2?.packSize).isEqualTo(1.0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseRawCatalogLine_SinglePartAndBlankDefaults() {
        // 1. Name only line
        val item1 = StandardCatalogLoader.parseRawCatalogLine("Lait d'avoine")
        assertThat(item1).isNotNull()
        assertThat(item1?.name).isEqualTo("Lait d'avoine")
        assertThat(item1?.defaultQuantity).isEqualTo(1.0)
        assertThat(item1?.defaultUnit).isNull()
        assertThat(item1?.category).isEqualTo("Épicerie")

        // 2. Line with blank quantity and blank unit
        val item2 = StandardCatalogLoader.parseRawCatalogLine("Sel|invalid|   |   ")
        assertThat(item2).isNotNull()
        assertThat(item2?.name).isEqualTo("Sel")
        assertThat(item2?.defaultQuantity).isEqualTo(1.0)
        assertThat(item2?.defaultUnit).isNull()
        assertThat(item2?.category).isEqualTo("Épicerie")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseRawCatalogLine_BlankAndInvalidLines_ReturnNull() {
        assertThat(StandardCatalogLoader.parseRawCatalogLine("")).isNull()
        assertThat(StandardCatalogLoader.parseRawCatalogLine("   ")).isNull()
        assertThat(StandardCatalogLoader.parseRawCatalogLine("   | 100 | g")).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromResources_ExhaustiveArrayHandlingAndInvalidLines() {
        val mockRes = mock<Resources> {
            on { getStringArray(R.array.catalog_cremerie) } doReturn arrayOf("Lait|1|l|Crémerie", "   | 100 | g")
            on { getStringArray(R.array.catalog_epicerie) } doReturn arrayOf("Farine|1|kg|Épicerie")
            on { getStringArray(R.array.catalog_epices_condiments) } doReturn arrayOf("Sel|100|g|Épices")
            on { getStringArray(R.array.catalog_legumes_fruits) } doReturn arrayOf("Pommes|1|kg|Fruits")
            on { getStringArray(R.array.catalog_surgeles) } doReturn arrayOf("Glace|1|l|Surgelés")
            on { getStringArray(R.array.catalog_boissons_cave) } doThrow Resources.NotFoundException("Not found")
        }

        val items = StandardCatalogLoader.loadFromResources(mockRes)

        assertThat(items).hasSize(5)
        assertThat(items.map { it.name }).containsExactly("Lait", "Farine", "Sel", "Pommes", "Glace").inOrder()
        assertThat(items.first().defaultLocationName).isEqualTo("Frigo")
        assertThat(items.last().defaultLocationName).isEqualTo("Surgélateur")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseRawCatalogLine_GardenPolicyPreservedAndDefaultsMinThresholdToZero() {
        val fullGarden = StandardCatalogLoader.parseRawCatalogLine(
            "Haricots verts du jardin|4|sachets|Potager|GARDEN|0|1",
            "Surgélateur"
        )
        assertThat(fullGarden).isNotNull()
        assertThat(fullGarden?.stockPolicy).isEqualTo(StockPolicy.GARDEN)
        assertThat(fullGarden?.defaultQuantity).isEqualTo(4.0)
        assertThat(fullGarden?.defaultUnit).isEqualTo("sachets")
        assertThat(fullGarden?.defaultLocationName).isEqualTo("Surgélateur")
        assertThat(fullGarden?.minThreshold).isEqualTo(0.0)

        val shortGarden = StandardCatalogLoader.parseRawCatalogLine(
            "Courgettes du jardin|3|sachets|Potager|GARDEN",
            "Surgélateur"
        )
        assertThat(shortGarden).isNotNull()
        assertThat(shortGarden?.stockPolicy).isEqualTo(StockPolicy.GARDEN)
        assertThat(shortGarden?.minThreshold).isEqualTo(0.0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromInputStream_SingleSegmentCongelateurWithEscapedQuotesAndComments() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <!-- Segment Congélateur -->
                <string-array name="catalog_surgeles">
                    <item>Haricots verts du jardin|4|sachets|Potager|GARDEN|0|1</item>
                    <item>Soupe d\'oignons maison|2|boîtes|Plats préparés|GARDEN|0|1</item>
                    <item>   </item>
                </string-array>
            </resources>
        """.trimIndent()

        val items = StandardCatalogLoader.loadFromInputStream(xml.byteInputStream(Charsets.UTF_8))

        assertThat(items).hasSize(2)
        assertThat(items[0].name).isEqualTo("Haricots verts du jardin")
        assertThat(items[0].defaultQuantity).isEqualTo(4.0)
        assertThat(items[0].defaultUnit).isEqualTo("sachets")
        assertThat(items[0].defaultLocationName).isEqualTo("Surgélateur")
        assertThat(items[0].stockPolicy).isEqualTo(StockPolicy.GARDEN)

        assertThat(items[1].name).isEqualTo("Soupe d'oignons maison")
        assertThat(items[1].defaultLocationName).isEqualTo("Surgélateur")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromInputStream_MultipleSegmentsAndFriendlyAliases() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array name="catalog_congelateur">
                    <item>Petits pois|3|sachets|Potager|GARDEN|0|1</item>
                </string-array>
                <string-array name="catalog_cave">
                    <item>Eau minérale|12|l|Boissons|PERMANENT|4|6</item>
                </string-array>
                <string-array name="catalog_frigo">
                    <item>Beurre|250|g|Crémerie|PERMANENT|50|1</item>
                </string-array>
                <string-array name="catalog_placard">
                    <item>Farine|1|kg|Épicerie|PERMANENT|0|1</item>
                </string-array>
            </resources>
        """.trimIndent()

        val items = StandardCatalogLoader.loadFromInputStream(xml.byteInputStream(Charsets.UTF_8))

        assertThat(items).hasSize(4)
        assertThat(items.associate { it.name to it.defaultLocationName }).containsExactly(
            "Petits pois", "Surgélateur",
            "Eau minérale", "Cave",
            "Beurre", "Frigo",
            "Farine", "Placard"
        )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadFromInputStream_EmptyResourcesReturnsEmptyList() {
        val xml = """<?xml version="1.0" encoding="utf-8"?><resources></resources>"""

        val items = StandardCatalogLoader.loadFromInputStream(xml.byteInputStream(Charsets.UTF_8))

        assertThat(items).isEmpty()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testLoadFromInputStreamWithDiagnostics_ValidAndAllErrorCases() {
        // 1. Valid XML
        val validXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string-array name="catalog_cave">
                    <item>Eau plate|6|l|Boissons|PERMANENT|2|6</item>
                </string-array>
            </resources>
        """.trimIndent()
        val okResult = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(validXml.byteInputStream(Charsets.UTF_8))
        assertThat(okResult.errorMessage).isNull()
        assertThat(okResult.items).hasSize(1)

        // 2. Empty file
        val emptyResult = StandardCatalogLoader.loadFromInputStreamWithDiagnostics("   ".byteInputStream(Charsets.UTF_8))
        assertThat(emptyResult.items).isEmpty()
        assertThat(emptyResult.errorMessage).contains("vide")

        // 3. Syntax error (JSON) -> line number + snippet
        val jsonResult = StandardCatalogLoader.loadFromInputStreamWithDiagnostics("{\"a\":1}".byteInputStream(Charsets.UTF_8))
        assertThat(jsonResult.items).isEmpty()
        assertThat(jsonResult.errorMessage).contains("ligne 1")
        assertThat(jsonResult.errorMessage).contains("{\"a\":1}")

        // 4. Missing <string-array> -> line number + offending tag
        val noArrayResult = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(
            "<?xml version=\"1.0\"?>\n<catalog/>".byteInputStream(Charsets.UTF_8)
        )
        assertThat(noArrayResult.items).isEmpty()
        assertThat(noArrayResult.errorMessage).contains("<string-array>")
        assertThat(noArrayResult.errorMessage).contains("ligne 2")
        assertThat(noArrayResult.errorMessage).contains("<catalog/>")

        // 5. <string-array> with only invalid item -> line number + item content
        val invalidItemXml = "<resources>\n<string-array name=\"catalog_cave\">\n<item> | 10 | g</item>\n</string-array>\n</resources>"
        val badItemResult = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(invalidItemXml.byteInputStream(Charsets.UTF_8))
        assertThat(badItemResult.items).isEmpty()
        assertThat(badItemResult.errorMessage).contains("ligne 3")
        assertThat(badItemResult.errorMessage).contains("| 10 | g")
    }
}
