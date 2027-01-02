package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.DiagnosticReport
import com.chefinventory.app.utils.GlobalExceptionHandler
import com.chefinventory.app.utils.ResourceHealthChecker
import com.chefinventory.app.utils.ResourceIssue
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [ResourceDiagnosticActivity] :
 * builder d'Intent, formatage FR/EN du rapport de diagnostic, hooks de test,
 * et localisation EN de [GlobalExceptionHandler] / [ResourceHealthChecker].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ResourceDiagnosticActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        ResourceDiagnosticActivity.resetTestHooks()
    }

    @Test
    fun createIntentAndResetTestHooks_workAsExpected() {
        val intent = ResourceDiagnosticActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(ResourceDiagnosticActivity::class.java.name)

        ResourceDiagnosticActivity.healthChecker = {
            DiagnosticReport(isHealthy = false, issues = emptyList(), checkedCount = 1)
        }
        ResourceDiagnosticActivity.resetTestHooks()
        assertThat(ResourceDiagnosticActivity.healthChecker(context).isHealthy).isTrue()
    }

    @Test
    fun formatDiagnosticReport_frenchCoversHealthyAndUnhealthyReports() {
        val healthy = DiagnosticReport(isHealthy = true, issues = emptyList(), checkedCount = 12)
        val healthyText = ResourceDiagnosticActivity.formatDiagnosticReport(context, healthy)
        assertThat(healthyText).contains("=== BILAN DE DIAGNOSTIC DES RESSOURCES OCR ===")
        assertThat(healthyText).contains("Statut : 🟢 OK")
        assertThat(healthyText).contains("Contrôles : 12 exécutés, 0 anomalie(s)")
        assertThat(healthyText).contains("Toutes les ressources XML sont présentes et valides.")

        val unhealthy = DiagnosticReport(
            isHealthy = false,
            issues = listOf(ResourceIssue("OCR - Verbes", "step_start_verbs", "Tableau vide")),
            checkedCount = 12
        )
        val unhealthyText = ResourceDiagnosticActivity.formatDiagnosticReport(context, unhealthy)
        assertThat(unhealthyText).contains("Statut : 🔴 ANOMALIES DÉTECTÉES")
        assertThat(unhealthyText).contains("Contrôles : 12 exécutés, 1 anomalie(s)")
        assertThat(unhealthyText).contains("[OCR - Verbes] step_start_verbs : Tableau vide")
    }

    @Test
    @Config(qualifiers = "en")
    fun formatDiagnosticReport_andSystemDiagnostics_useEnglishLocalization() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()

        val healthyText = ResourceDiagnosticActivity.formatDiagnosticReport(
            enContext,
            DiagnosticReport(isHealthy = true, issues = emptyList(), checkedCount = 12)
        )
        assertThat(healthyText).contains("=== OCR RESOURCES DIAGNOSTIC REPORT ===")
        assertThat(healthyText).contains("Status: 🟢 OK")
        assertThat(healthyText).contains("All XML resources are present and valid.")

        val handler = GlobalExceptionHandler(enContext)
        val crashReport = handler.buildCrashReport(
            OutOfMemoryError("Heap exhausted"),
            breadcrumbs = listOf("[EXPECTED] Scanner opened (mode=RESULT)")
        )
        assertWithMessage("Le rapport de crash en anglais doit utiliser les ressources EN")
            .that(crashReport)
            .contains("OUT OF MEMORY")
        assertThat(crashReport).contains("--- FLIGHT LOG (TDO) ---")
        assertThat(crashReport).contains("--- TECHNICAL DETAILS ---")

        val issues = mutableListOf<ResourceIssue>()
        ResourceHealthChecker.checkArrayResource(
            res = enContext.resources,
            domain = enContext.getString(R.string.diag_domain_ocr_verbs),
            name = "missing_array",
            id = 0,
            issues = issues
        )
        assertThat(issues.single().description)
            .isEqualTo("Resource R.array.missing_array not found or inaccessible")
    }
}
