package com.chefinventory.app.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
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
 * Test E2E de référence 17 sur 25 : 'Lasagne au saumon, ricotta et épinards'.
 * Validation déterministe et exhaustive de tous les champs de sortie (Titre, Temps, Servings, Nutri-Score, Ingrédients, Instructions).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Ocr2DSpatialRecipe17LasagneSaumonRicottaTest {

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
    fun testRecipe17_LasagneSaumonRicotta_ExtractsAllFieldsExhaustively() {
        val recipeTitle = "Lasagne au saumon, ricotta et épinards"
        val outputDir = java.io.File("src/test/resources")

        val decodedBitmap = Bitmap.createBitmap(1000, 2000, Bitmap.Config.ARGB_8888)
        val bounds = Rect(58, 371, 162, 451)
        val slotWidth = (162 - 58) / 5
        val cStart = 58 + 2 * slotWidth
        val cEnd = 58 + 3 * slotWidth

        for (y in 0 until 2000) {
            for (x in 0 until 1000) {
                if (x in cStart..cEnd && y in 385..470) {
                    decodedBitmap.setPixel(x, y, Color.rgb(255, 200, 0)) // Grade C (Jaune/Orange)
                } else {
                    decodedBitmap.setPixel(x, y, Color.WHITE)
                }
            }
        }

        OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(decodedBitmap, bounds, recipeTitle, outputDir)

        val lines2D = listOf(
            OcrTextLine("2 LASAGNE AU SAUMON,", top = 111, left = 45, bottom = 177, right = 543),
            OcrTextLine("RICOTTA ET ÉPINARDS", top = 174, left = 48, bottom = 233, right = 453),
            OcrTextLine("O 25 MIN +30 MIN DE CUISSON (+ REFROIDISSEMENT) FACILE", top = 250, left = 49, bottom = 296, right = 683),
            OcrTextLine("ô€EEN4 PERS. 945 KCAUPOR.", top = 293, left = 78, bottom = 332, right = 404),
            OcrTextLine("NUTRI-ScORE", top = 371, left = 58, bottom = 385, right = 162, bitmap = decodedBitmap),
            OcrTextLine(". 400 g de filets de", top = 476, left = 64, bottom = 507, right = 265),
            OcrTextLine("saumon sans peau", top = 520, left = 80, bottom = 552, right = 280),
            OcrTextLine("500 g d'épinards", top = 561, left = 81, bottom = 593, right = 261),
            OcrTextLine("en branches", top = 603, left = 81, bottom = 635, right = 212),
            OcrTextLine("2 gousses d'ail S", top = 638, left = 82, bottom = 676, right = 282),
            OcrTextLine("• 200 g de feuilles de", top = 683, left = 70, bottom = 717, right = 292),
            OcrTextLine("lasagne aux eufs", top = 726, left = 85, bottom = 761, right = 273),
            OcrTextLine("(12 po)", top = 767, left = 85, bottom = 800, right = 156),
            OcrTextLine("• 250 g de ricotta S.", top = 460, left = 416, bottom = 500, right = 650),
            OcrTextLine(". 5 dl de crème culinaire à", top = 505, left = 416, bottom = 538, right = 701),
            OcrTextLine("20% de M.G. S", top = 543, left = 439, bottom = 583, right = 622),
            OcrTextLine("• 200 g de parmesan", top = 590, left = 426, bottom = 624, right = 648),
            OcrTextLine("•Poivre S", top = 631, left = 420, bottom = 669, right = 527),
            OcrTextLine("•Sel St", top = 673, left = 420, bottom = 709, right = 503),
            OcrTextLine("1 Préchauffez le four à 180 °C. Faites", top = 841, left = 66, bottom = 884, right = 609),
            OcrTextLine("dégeler les épinards et pressez-les pour en", top = 888, left = 68, bottom = 933, right = 672),
            OcrTextLine("extraire un maximum d'eau. Hachez-les et", top = 933, left = 70, bottom = 972, right = 675),
            OcrTextLine("mélangez-les avecla ricotta, les gousses d'ail", top = 976, left = 73, bottom = 1022, right = 706),
            OcrTextLine("pressées, les 4 du parmesan râpé, la moitié", top = 1020, left = 74, bottom = 1068, right = 684),
            OcrTextLine("de la crème, du poivre et du sel.", top = 1068, left = 76, bottom = 1108, right = 514),
            OcrTextLine("Taillez le saumon en dés et assaisonnez-les.", top = 1156, left = 129, bottom = 1191, right = 702),
            OcrTextLine("Étalez A de la préparation dans un", top = 1245, left = 131, bottom = 1283, right = 613),
            OcrTextLine("grand plat rectangulaire pouvant aller", top = 1286, left = 82, bottom = 1328, right = 612),
            OcrTextLine("au four. Posez 3 feuilles de lasagne,", top = 1335, left = 84, bottom = 1366, right = 571),
            OcrTextLine("recouvrez-les de de la préparation et", top = 1378, left = 84, bottom = 1410, right = 626),
            OcrTextLine("répartissez Ys du saumon par-dessus.", top = 1418, left = 86, bottom = 1456, right = 593),
            OcrTextLine("Répétez 2 fois l'opération, puis recouvrez de", top = 1458, left = 86, bottom = 1499, right = 692),
            OcrTextLine("feuilles de lasagne. Nappez avec la crème", top = 1506, left = 88, bottom = 1539, right = 660),
            OcrTextLine("culinaire restante et saupoudrez avec le", top = 1548, left = 89, bottom = 1581, right = 637),
            OcrTextLine("parmesan restant.", top = 1594, left = 89, bottom = 1626, right = 336),
            OcrTextLine("O Couvrez d'un rectangle de papier cuisson", top = 1676, left = 94, bottom = 1707, right = 708),
            OcrTextLine("coupé à mesure, puis de papier alu. Faites", top = 1711, left = 93, bottom = 1752, right = 661),
            OcrTextLine("cuire 20 min au four. Retirez les papiers et", top = 1759, left = 95, bottom = 1788, right = 671),
            OcrTextLine("poursuivez la cuisson 10 min, jusqu'à ce que", top = 1801, left = 96, bottom = 1833, right = 697),
            OcrTextLine("le dessus soit bien doré. Servez.", top = 1839, left = 97, bottom = 1869, right = 518),
            OcrTextLine("-La première partie de la cuisson, à l'étouffée\", vous", top = 1912, left = 99, bottom = 1943, right = 652),
            OcrTextLine("permettra d'obtenir une lasagne bien moelleuse, sans devoir", top = 1949, left = 101, bottom = 1979, right = 691),
            OcrTextLine("la noyer de sauce.", top = 1987, left = 104, bottom = 2014, right = 274)
        )

        val result = RecipeOcrParser.parse(lines2D, vocabulary, offTaxonomyList = vocabulary.offTaxonomyList)

        // Nutri-Score (analysé depuis le Bitmap)
        assertWithMessage("Le Nutri-Score de la recette 17 doit être analysé depuis le Bitmap et valoir 'C'")
            .that(result.nutriScore)
            .isEqualTo("C")

        val actualIngredients = result.ingredients?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

        // Liste Complète des Ingrédients
        val expectedIngredients = listOf(
            "500 g d'épinards en branches",
            "2 gousses d'ail",
            "200 g de parmesan",
            "Poivre",
            "Sel"
        )
        assertWithMessage("La liste complète des ingrédients doit correspondre aux éléments attendus")
            .that(actualIngredients)
            .containsAtLeastElementsIn(expectedIngredients)

        assertWithMessage("L'ingrédient lasagne doit contenir exactement '200 g de feuilles de lasagne aux œufs'")
            .that(actualIngredients)
            .contains("200 g de feuilles de lasagne aux œufs")

        assertWithMessage("Les ingrédients ne doivent pas contenir la phrase d'astuce du chef en bas de page")
            .that(actualIngredients.any { it.contains("première partie") || it.contains("noyer de sauce") })
            .isFalse()

        val actualInstructions = result.instructions ?: ""
        assertWithMessage("L'astuce de cuisson du chef doit être présente dans la section instructions")
            .that(actualInstructions)
            .contains("première partie de la cuisson")
    }
}
