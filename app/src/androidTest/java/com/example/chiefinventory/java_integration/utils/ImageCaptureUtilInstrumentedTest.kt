package com.chefinventory.app.java_integration.utils

import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.EditIngredientActivity
import com.chefinventory.app.utils.ImageCaptureUtil
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI smoke test verifying [ImageCaptureUtil] lifecycle initialization
 * in [EditIngredientActivity].
 */
@RunWith(AndroidJUnit4::class)
class ImageCaptureUtilInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Test
    fun clickingTakePictureButton_inEditIngredientActivity_doesNotCrash() {
        ActivityScenario.launch(EditIngredientActivity::class.java).use {
            onView(withId(R.id.btn_take_picture)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withId(R.id.btn_take_picture)).perform(click())
        }
    }
}
