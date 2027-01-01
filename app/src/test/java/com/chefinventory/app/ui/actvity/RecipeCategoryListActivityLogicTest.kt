package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.LocationType
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [RecipeCategoryListActivity] :
 * builders d'Intent de navigation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeCategoryListActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun createIntents_targetExpectedActivitiesAndLocationType() {
        val selfIntent = RecipeCategoryListActivity.createIntent(context)
        assertThat(selfIntent.component?.className).isEqualTo(RecipeCategoryListActivity::class.java.name)

        val manageIntent = RecipeCategoryListActivity.createManageCategoriesIntent(context)
        assertThat(manageIntent.component?.className).isEqualTo(LocationManagementActivity::class.java.name)
        assertThat(manageIntent.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
            .isEqualTo(LocationType.RECIPE.ordinal)
    }
}
