package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [CrashActivity] :
 * construction de l'[Intent] de crash et résolution des détails de repli.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun createIntent_setsNewTaskClearTaskAndCrashExtra() {
        val intent = CrashActivity.createIntent(context, "Stack trace payload")

        assertThat(intent.component?.className).isEqualTo(CrashActivity::class.java.name)
        assertThat(intent.getStringExtra(CrashActivity.EXTRA_CRASH_INFO))
            .isEqualTo("Stack trace payload")
        val expectedFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        assertThat(intent.flags and expectedFlags).isEqualTo(expectedFlags)
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun resolveCrashDetails_returnsRawWhenNonBlankAndFallbackWhenNullOrBlank() {
        assertThat(CrashActivity.resolveCrashDetails("IllegalStateException: Boom", "Fallback"))
            .isEqualTo("IllegalStateException: Boom")
        assertThat(CrashActivity.resolveCrashDetails(null, "Fallback"))
            .isEqualTo("Fallback")
        assertThat(CrashActivity.resolveCrashDetails("   ", "Fallback"))
            .isEqualTo("Fallback")
    }
}
