package com.chefinventory.app.utils

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.data.AppDatabase
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Test E2E de référence 18 : 'Fondue à la bière'.
 * Fiche 2D avec ingrédients dans la colonne de gauche et titre/consignes dans la colonne de droite.
 * Validation déterministe de tous les champs de sortie (Titre, Temps, Servings, Ingrédients, Instructions).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Ocr2DSpatialRecipe18FondueALaBiereTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        OcrVocabularyLoader.clearCache()
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(com.chefinventory.app.R.style.Theme_ChefInventory)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vocabulary = OcrVocabularyLoader.loadFromProjectResources(context, database)
    }

    @After
    fun tearDown() {
        database.close()
        OcrVocabularyLoader.clearCache()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRecipe18_FondueALaBiere_ExtractsAllFieldsExhaustively() {
        val lines2D = listOf(
            OcrTextLine("2go1923eu)", top = 1140, left = 17, bottom = 1208, right = 36),
            OcrTextLine("RECETTES", top = 296, left = 46, bottom = 336, right = 229),
            OcrTextLine("FONDUE EE *", top = 1403, left = 42, bottom = 1420, right = 154),
            OcrTextLine("Pour 4 personnes", top = 1456, left = 43, bottom = 1478, right = 194),
            OcrTextLine("Préparation: 15 mn", top = 1478, left = 43, bottom = 1506, right = 208),
            OcrTextLine("Cuisson: 10 mn", top = 1510, left = 44, bottom = 1530, right = 176),
            OcrTextLine("•75 cl de bière blonde", top = 1561, left = 47, bottom = 1583, right = 206),
            OcrTextLine("1 gousse d'ail", top = 1586, left = 72, bottom = 1611, right = 156),
            OcrTextLine("•900 g d'emmental", top = 1613, left = 48, bottom = 1637, right = 187),
            OcrTextLine("• 200 g de pain", top = 1642, left = 49, bottom = 1662, right = 156),
            OcrTextLine("de campagne", top = 1670, left = 65, bottom = 1689, right = 157),
            OcrTextLine("• 2 c. à soupe", top = 1695, left = 49, bottom = 1714, right = 148),
            OcrTextLine("de fécule de mais", top = 1719, left = 65, bottom = 1738, right = 189),
            OcrTextLine(".1 noix muscade", top = 1741, left = 50, bottom = 1765, right = 170),
            OcrTextLine("•poivre du moulin", top = 1767, left = 50, bottom = 1794, right = 182),
            OcrTextLine("FONDUE", top = 1246, left = 293, bottom = 1286, right = 431),
            OcrTextLine("À LA BIẾRE", top = 1299, left = 284, bottom = 1342, right = 442),
            OcrTextLine("PRÉPARATION", top = 1399, left = 261, bottom = 1421, right = 409),
            OcrTextLine("• Coupez le fromage en petits dés. Coupez le pain en", top = 1425, left = 263, bottom = 1450, right = 691),
            OcrTextLine("tranches, puis coupez-les en petits cubes réguliers.", top = 1453, left = 279, bottom = 1479, right = 691),
            OcrTextLine("• Frottez bien l'intérieur d'un poêlon avec la gousse", top = 1479, left = 264, bottom = 1504, right = 692),
            OcrTextLine("d'ail coupée en deux.", top = 1511, left = 280, bottom = 1532, right = 452),
            OcrTextLine("• Délayez la fécule de mais dans un peu d'eau.", top = 1535, left = 265, bottom = 1558, right = 692),
            OcrTextLine("Versez la bière dans un poêlon et faites-la chauffer", top = 1561, left = 281, bottom = 1585, right = 694),
            OcrTextLine("sur feu doux, Versez la fécule de mais et fouettez.", top = 1589, left = 282, bottom = 1612, right = 693),
            OcrTextLine("Ajoutez les dés de fromage et faites-es fondre en", top = 1617, left = 282, bottom = 1641, right = 694),
            OcrTextLine("remuant sans arrêt avec une cuillère en bois.", top = 1645, left = 284, bottom = 1666, right = 695),
            OcrTextLine("Maintenez une petite ébullition pendant 3 mn puis", top = 1672, left = 284, bottom = 1696, right = 696),
            OcrTextLine("retirez du feu. Posez le poêlon chaud très précau-", top = 1698, left = 285, bottom = 1724, right = 698),
            OcrTextLine("tionneusement sur un réchaud au centre de la", top = 1726, left = 284, bottom = 1750, right = 697),
            OcrTextLine("table. Poivrez et rậpez un peu de muscade.", top = 1755, left = 285, bottom = 1778, right = 639),
            OcrTextLine("• Piquez les morceaux de pain sur des brochettes et", top = 1781, left = 272, bottom = 1807, right = 699),
            OcrTextLine("trempez-les dans le fromage fondu.", top = 1810, left = 287, bottom = 1836, right = 571),
            OcrTextLine("• Servez en accompagnement des petites saucisses,", top = 1838, left = 272, bottom = 1862, right = 697),
            OcrTextLine("des fines tranches de jambon cru, de la viande des", top = 1864, left = 288, bottom = 1889, right = 699),
            OcrTextLine("Grisons et des fines rondelles de saucisson à l'ail.", top = 1890, left = 289, bottom = 1917, right = 697)
        )

        val cleanedLines = lines2D.map { it.text }
        val titleResult = Ocr3CategorizerTitleExtractor.extractTitle(cleanedLines, vocabulary, lines2D, vocabulary.offTaxonomyList)
        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(
            titleResult.cleanedLines, lines2D, vocabulary
        )

        // 0. Type de Lecteur
        assertWithMessage("Le lecteur sélectionné doit être le Lecteur Type 2 (2 Colonnes d'Ingrédients en Premier)")
            .that(readerType)
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.TWO_COLUMNS_INGREDIENT_FIRST)

        val result = RecipeOcrParser.parse(lines2D, vocabulary, offTaxonomyList = vocabulary.offTaxonomyList)

        // 1. Titre Exact (accent grave sur 'bière')
        assertWithMessage("Le titre de la recette 18 doit valoir 'Fondue à la bière'")
            .that(result.title)
            .isEqualTo("Fondue à la bière")

        // 2. Méta-données de Temps et Portions
        assertWithMessage("Le temps de préparation doit valoir '15'")
            .that(result.prepTime)
            .isEqualTo("15")

        assertWithMessage("Le temps de cuisson doit valoir '10'")
            .that(result.cookTime)
            .isEqualTo("10")

        assertWithMessage("Le nombre de personnes doit valoir '4'")
            .that(result.servings)
            .isEqualTo("4")

        assertWithMessage("La source ne doit pas contenir le bruit de marge '2go1923eu)' et doit valoir null")
            .that(result.source)
            .isNull()

        // 3. Ingrédients (liste exacte sans bruit ni bannière 'FONDUE EE *')
        val actualIngredients = result.ingredients?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        assertWithMessage("La liste des ingrédients doit correspondre exactement et dans l'ordre aux éléments attendus")
            .that(actualIngredients)
            .containsExactlyElementsIn(
                listOf(
                    "75 cl de bière blonde",
                    "1 gousse d'ail",
                    "900 g d'emmental",
                    "200 g de pain de campagne",
                    "2 c. à soupe de fécule de maïs",
                    "1 noix de muscade",
                    "Poivre du moulin"
                )
            )
            .inOrder()

        // 4. Instructions (aucune fuite des ingrédients de la colonne gauche)
        val actualInstructions = result.instructions?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        assertWithMessage("Les instructions doivent être extraites")
            .that(actualInstructions)
            .isNotEmpty()

        assertWithMessage("La première consigne doit concerner la découpe du fromage")
            .that(actualInstructions.first())
            .contains("Coupez le fromage")

        assertWithMessage("Les instructions ne doivent contenir aucun ingrédient ni bannière de la colonne gauche")
            .that(actualInstructions.none { inst ->
                inst.contains("bière blonde", ignoreCase = true) ||
                    inst.contains("900 g", ignoreCase = true) ||
                    inst.contains("FONDUE EE", ignoreCase = true)
            })
            .isTrue()
    }
}
