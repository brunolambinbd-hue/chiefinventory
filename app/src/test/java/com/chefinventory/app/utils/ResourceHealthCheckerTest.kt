package com.chefinventory.app.utils

import android.content.Context
import android.content.res.Resources
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Tests unitaires pour le vérificateur d'intégrité des ressources [ResourceHealthChecker].
 */
class ResourceHealthCheckerTest {

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
    }

    @Test
    fun `check should report healthy when all resources are valid`() {
        val mockContext = mock<Context>()
        val mockRes = mock<Resources>()
        whenever(mockContext.resources).thenReturn(mockRes)

        val sampleArray = arrayOf("val1", "val2", "val3", "val4", "val5", "val6", "val7", "val8", "val9", "val10")
        whenever(mockRes.getStringArray(R.array.step_start_verbs)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.step_secondary_verbs)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.culinary_measurement_units)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.common_ingredients_no_qty)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.ingredient_connectors)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.ocr_spelling_repairs)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.ocr_diacritic_repairs)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.duration_units)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.title_keywords)).thenReturn(sampleArray)
        whenever(mockRes.getStringArray(R.array.sentence_ending_punctuation)).thenReturn(sampleArray)

        whenever(mockRes.getString(R.string.ocr1_canonical_ingredients_header)).thenReturn("ingrédients")
        whenever(mockRes.getString(R.string.ocr1_canonical_instructions_header)).thenReturn("instructions")

        val report = ResourceHealthChecker.check(mockContext)
        assertWithMessage("Le rapport de santé doit être valide (isHealthy == true)")
            .that(report.isHealthy)
            .isTrue()

        assertWithMessage("La liste des anomalies de ressources doit être vide")
            .that(report.issues)
            .isEmpty()
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Resource health check OK")
    }

    @Test
    fun `check should report issues when resources are missing or empty`() {
        val mockContext = mock<Context>()
        val mockRes = mock<Resources>()
        whenever(mockContext.resources).thenReturn(mockRes)

        whenever(mockRes.getStringArray(R.array.step_start_verbs)).doThrow(Resources.NotFoundException())
        whenever(mockRes.getString(R.string.ocr1_canonical_ingredients_header)).thenReturn("")

        val report = ResourceHealthChecker.check(mockContext)
        assertWithMessage("Le rapport de santé doit être invalide (isHealthy == false) en cas de ressources manquantes")
            .that(report.isHealthy)
            .isFalse()

        assertWithMessage("La liste des anomalies de ressources doit être renseignée")
            .that(report.issues)
            .isNotEmpty()
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.RECOVERY, "Resource R.array.step_start_verbs inaccessible")
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, "Resource R.string.ocr1_canonical_ingredients_header is blank")
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.UNEXPECTED, "Resource health check detected")
    }

    @Test
    fun testResourceDataClasses_And_CheckStringException_Coverage() {
        // 1. ResourceIssue data class with isCritical = false and copy
        val issue1 = ResourceIssue("OCR", "test_res", "desc", isCritical = false)
        assertWithMessage("isCritical false").that(issue1.isCritical).isFalse()
        assertWithMessage("domain").that(issue1.domain).isEqualTo("OCR")
        assertWithMessage("resourceName").that(issue1.resourceName).isEqualTo("test_res")
        assertWithMessage("description").that(issue1.description).isEqualTo("desc")

        val issue2 = issue1.copy(isCritical = true)
        assertWithMessage("copy isCritical true").that(issue2.isCritical).isTrue()
        assertWithMessage("equals").that(issue1).isNotEqualTo(issue2)
        assertWithMessage("hashCode").that(issue1.hashCode()).isNotEqualTo(issue2.hashCode())
        assertWithMessage("toString").that(issue1.toString()).contains("test_res")

        // 2. DiagnosticReport data class
        val report = DiagnosticReport(isHealthy = true, issues = listOf(issue1), checkedCount = 10)
        assertWithMessage("isHealthy").that(report.isHealthy).isTrue()
        assertWithMessage("checkedCount").that(report.checkedCount).isEqualTo(10)
        val copyReport = report.copy(isHealthy = false)
        assertWithMessage("copyReport").that(copyReport.isHealthy).isFalse()
        assertWithMessage("report equals").that(report).isNotEqualTo(copyReport)
        assertWithMessage("report hashCode").that(report.hashCode()).isNotEqualTo(copyReport.hashCode())
        assertWithMessage("report toString").that(report.toString()).contains("DiagnosticReport")

        // 3. checkString exception handling (NotFoundException on res.getString)
        val mockContext = mock<Context>()
        val mockRes = mock<Resources>()
        whenever(mockContext.resources).thenReturn(mockRes)

        whenever(mockRes.getStringArray(R.array.step_start_verbs)).thenReturn(arrayOf("val1"))
        whenever(mockRes.getString(R.string.ocr1_canonical_ingredients_header)).doThrow(Resources.NotFoundException())

        val diag = ResourceHealthChecker.check(mockContext)
        assertWithMessage("checkString exception adds issue").that(diag.issues.any { it.description.contains("introuvable") }).isTrue()
    }

    @Test
    fun testCheckArrayResource_DirectCallsAndNullCommonIngrs() {
        val mockRes = mock<Resources>()
        val issues = mutableListOf<ResourceIssue>()

        // 1. Array smaller than minExpected (and default parameter minExpected = 1 call)
        whenever(mockRes.getStringArray(101)).thenReturn(arrayOf("one"))
        ResourceHealthChecker.checkArrayResource(mockRes, "Domain", "test_array", 101, minExpected = 5, issues = issues)
        assertWithMessage("Array small adds issue").that(issues).hasSize(1)

        ResourceHealthChecker.checkArrayResource(mockRes, "Domain", "test_array_default", 101, issues = issues)
        assertWithMessage("Array default minExpected adds issue").that(issues).hasSize(1)

        // 2. String resource empty
        whenever(mockRes.getString(201)).thenReturn("")
        ResourceHealthChecker.checkStringResource(mockRes, "Domain", "test_str", 201, issues = issues)
        assertWithMessage("String empty adds issue").that(issues).hasSize(2)

        // 3. common_ingredients_no_qty throws Exception (commonIngrs == null)
        val mockContext = mock<Context>()
        whenever(mockContext.resources).thenReturn(mockRes)
        whenever(mockRes.getStringArray(R.array.common_ingredients_no_qty)).doThrow(Resources.NotFoundException())

        val diag = ResourceHealthChecker.check(mockContext)
        assertWithMessage("Diagnostic report with common_ingredients_no_qty exception").that(diag).isNotNull()

        // 4. safeGetString avec ressources localisées non vides, blanches et exceptions (avec et sans args)
        val localizedRes = mock<Resources>()
        val localizedContext = mock<Context>()
        whenever(localizedContext.resources).thenReturn(localizedRes)
        whenever(localizedRes.getString(R.string.diag_domain_ocr_verbs)).thenReturn("OCR Verbs EN")
        whenever(localizedRes.getString(R.string.diag_domain_ocr_units)).thenReturn("   ")
        whenever(localizedRes.getString(R.string.diag_domain_ocr_ingredients)).doThrow(Resources.NotFoundException())
        ResourceHealthChecker.check(localizedContext)

        val localizedIssues = mutableListOf<ResourceIssue>()
        whenever(localizedRes.getStringArray(301)).thenReturn(arrayOf("only_one"))
        whenever(localizedRes.getString(R.string.diag_issue_array_incomplete, 1, 5))
            .thenReturn("Localized too small")
        ResourceHealthChecker.checkArrayResource(localizedRes, "Dom", "arr_loc", 301, minExpected = 5, issues = localizedIssues)
        assertWithMessage("Message localisé avec args doit être utilisé")
            .that(localizedIssues.last().description)
            .isEqualTo("Localized too small")

        whenever(localizedRes.getString(R.string.diag_issue_array_incomplete, 1, 5))
            .thenReturn("   ")
        ResourceHealthChecker.checkArrayResource(localizedRes, "Dom", "arr_blank", 301, minExpected = 5, issues = localizedIssues)
        assertWithMessage("Chaîne blanche doit retomber sur le fallback")
            .that(localizedIssues.last().description)
            .contains("1/5")

        whenever(localizedRes.getString(R.string.diag_issue_array_incomplete, 1, 5))
            .doThrow(Resources.NotFoundException())
        ResourceHealthChecker.checkArrayResource(localizedRes, "Dom", "arr_err", 301, minExpected = 5, issues = localizedIssues)
        assertWithMessage("Exception getString(args) doit retomber sur le fallback")
            .that(localizedIssues.last().description)
            .contains("1/5")

        whenever(localizedRes.getString(302)).thenReturn("")
        whenever(localizedRes.getString(R.string.diag_issue_string_blank, "str_loc"))
            .thenReturn("Localized blank string")
        ResourceHealthChecker.checkStringResource(localizedRes, "Dom", "str_loc", 302, issues = localizedIssues)
        assertWithMessage("Message localisé sans fallback doit être utilisé")
            .that(localizedIssues.last().description)
            .isEqualTo("Localized blank string")
    }
}
