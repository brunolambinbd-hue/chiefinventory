package com.chefinventory.app.ui.actvity

import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.SetupInventoryActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [SetupInventoryActivity]
 * utilisant [InMemoryDatabaseRule] et [SetupInventoryActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class SetupInventoryActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Test
    fun initAndUpdateModes_showXmlImportOnlyAndSurviveRecreate() {
        val robot = SetupInventoryActivityRobot()

        ActivityScenario.launch<SetupInventoryActivity>(
            SetupInventoryActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyXmlImportOnlyScreenVisible()
                .verifyToolbarTitle(R.string.setup_inventory_title_init)

            scenario.recreate()
            robot
                .verifyXmlImportOnlyScreenVisible()
                .verifyToolbarTitle(R.string.setup_inventory_title_init)
        }

        ActivityScenario.launch<SetupInventoryActivity>(
            SetupInventoryActivity.createIntent(dbRule.context, SetupInventoryActivity.MODE_UPDATE)
        ).use {
            robot
                .verifyXmlImportOnlyScreenVisible()
                .verifyToolbarTitle(R.string.setup_inventory_title_update)
        }
    }

    @Test
    fun handleSelectedXmlUri_importsIngredientsIntoRealRoomDatabase() {
        val robot = SetupInventoryActivityRobot()
        val tempXml = File(dbRule.context.cacheDir, "test_segment_frigo.xml").apply {
            writeText(
                """
                <resources>
                    <string-array name="catalog_frigo">
                        <item>Yaourt grec|4|pot|Crémerie</item>
                    </string-array>
                </resources>
                """.trimIndent(),
                Charsets.UTF_8
            )
        }

        try {
            ActivityScenario.launch<SetupInventoryActivity>(
                SetupInventoryActivity.createIntent(dbRule.context)
            ).use { scenario ->
                robot.verifyXmlImportOnlyScreenVisible()

                scenario.onActivity { activity ->
                    activity.handleSelectedXmlUri(Uri.fromFile(tempXml))
                }

                robot
                    .verifyDialogTitle(R.string.setup_inventory_import_xml_success_title)
                    .dismissOkDialog()

                EspressoWaitUtils.waitUntil(
                    failureMessage = "L'ingrédient importé depuis le XML doit être persisté dans Room"
                ) {
                    runBlocking {
                        dbRule.database.ingredientDao().getByName("Yaourt grec") != null
                    }
                }

                val saved = runBlocking {
                    dbRule.database.ingredientDao().getByName("Yaourt grec")
                }
                assertThat(saved?.category).isEqualTo("Crémerie")
                assertThat(saved?.quantity).isEqualTo(4.0)
            }
        } finally {
            tempXml.delete()
        }
    }
}
