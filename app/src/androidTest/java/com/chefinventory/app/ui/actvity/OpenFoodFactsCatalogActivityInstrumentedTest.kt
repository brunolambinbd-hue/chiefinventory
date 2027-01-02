package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.OpenFoodFactsCatalogActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [OpenFoodFactsCatalogActivity]
 * utilisant [InMemoryDatabaseRule] et [OpenFoodFactsCatalogActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class OpenFoodFactsCatalogActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Before
    fun seedTaxonomyCatalog() {
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            dbRule.context,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )
        runBlocking {
            val items = mutableListOf(
                OpenFoodFactsTaxonomy(
                    cleanName = "beurre doux",
                    category = "Produits Laitiers & Crémerie",
                    categoryCode = 2,
                    synonyms = "beurre",
                    canonicalId = "en:butter"
                ),
                OpenFoodFactsTaxonomy(
                    cleanName = "tomates cerises",
                    category = "Fruits & Légumes",
                    categoryCode = 1,
                    synonyms = "tomate cerise",
                    canonicalId = "en:cherry-tomato"
                )
            )
            for (i in 1..100) {
                items.add(
                    OpenFoodFactsTaxonomy(
                        cleanName = "zzz_item_${i.toString().padStart(3, '0')}",
                        category = "Épicerie & Divers",
                        categoryCode = 10,
                        synonyms = "syn_$i",
                        canonicalId = "en:seed-$i"
                    )
                )
            }
            dbRule.database.openFoodFactsDao().insertAllTaxonomy(items)
        }
    }

    @Test
    fun categoryChipAndSearch_filterRealRoomCatalogAndSurviveRecreate() {
        val robot = OpenFoodFactsCatalogActivityRobot()

        ActivityScenario.launch<OpenFoodFactsCatalogActivity>(
            OpenFoodFactsCatalogActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyItemDisplayed("Beurre doux")
                .verifyItemDisplayed("Tomates cerises")
                .tapCategoryChip(R.id.chip_cat_legumes)
                .verifyItemDisplayed("Tomates cerises")
                .verifyItemNotDisplayed("Beurre doux")
                .tapCategoryChip(R.id.chip_cat_all)
                .search("beurre")
                .verifyItemDisplayed("Beurre doux")
                .verifyItemNotDisplayed("Tomates cerises")

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyItemDisplayed("Beurre doux")
        }
    }

    @Test
    fun tapAddToPantry_insertsIngredientIntoRoomDatabase() {
        val robot = OpenFoodFactsCatalogActivityRobot()

        ActivityScenario.launch<OpenFoodFactsCatalogActivity>(
            OpenFoodFactsCatalogActivity.createIntent(dbRule.context)
        ).use {
            robot
                .verifyScreenVisible()
                .verifyItemDisplayed("Beurre doux")
                .tapAddToPantryOnItemAt(0)

            EspressoWaitUtils.waitUntil(
                failureMessage = "L'ingrédient importé doit être inséré dans Room"
            ) {
                runBlocking {
                    dbRule.database.ingredientDao().getByName("Beurre doux") != null
                }
            }

            val inserted = runBlocking {
                dbRule.database.ingredientDao().getByName("Beurre doux")
            }
            assertThat(inserted?.category).isEqualTo("Produits Laitiers & Crémerie")
        }
    }
}
