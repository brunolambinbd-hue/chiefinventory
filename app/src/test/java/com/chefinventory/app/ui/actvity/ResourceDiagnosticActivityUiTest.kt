package com.chefinventory.app.ui.actvity

import android.content.ClipboardManager
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.DiagnosticReport
import com.chefinventory.app.utils.ResourceIssue
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.appbar.MaterialToolbar
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI locaux (Robolectric) de [ResourceDiagnosticActivity] :
 * edge-to-edge (jour/nuit), localisation FR/EN, scénario sain vs anomalies (critiques & avertissements),
 * copie presse-papiers (succès/échec), navigation retour toolbar, `start()` et breadcrumbs TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ResourceDiagnosticActivityUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        ResourceDiagnosticActivity.resetTestHooks()
    }

    @Test
    fun diagnosticLayout_frenchAndFitsSystemWindows() {
        val root = LayoutInflater.from(context).inflate(R.layout.activity_diagnostic, null, false)
        assertThat(root.fitsSystemWindows).isTrue()
        assertThat(root.findViewById<Button>(R.id.btnCopyReport).text.toString())
            .isEqualTo("Copier le Rapport de Diagnostic")
    }

    @Test
    @Config(qualifiers = "en")
    fun diagnosticLayout_englishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_diagnostic, null, false)
        assertThat(root.findViewById<Button>(R.id.btnCopyReport).text.toString())
            .isEqualTo("Copy Diagnostic Report")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun healthyDiagnostic_appliesInsetsCopiesReportHandlesNavigationAndStartHelper() {
        val activity = Robolectric.buildActivity(
            ResourceDiagnosticActivity::class.java,
            ResourceDiagnosticActivity.createIntent(context)
        ).create().start().resume().get()

        // Thème clair + insets
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertThat(controller.isAppearanceLightStatusBars).isTrue()
        assertThat(controller.isAppearanceLightNavigationBars).isTrue()

        val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(4, 60, 4, 80))
            .build()
        ViewCompat.dispatchApplyWindowInsets(rootView, insets)
        assertThat(rootView.paddingTop).isEqualTo(60)
        assertThat(rootView.paddingBottom).isEqualTo(80)

        assertThat(activity.findViewById<TextView>(R.id.tvDiagnosticSummaryTitle).text.toString())
            .isEqualTo(activity.getString(R.string.diagnostic_status_ok_title))
        assertThat(activity.findViewById<RecyclerView>(R.id.rvDiagnosticIssues).adapter?.itemCount)
            .isEqualTo(0)

        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.ResourceDiagnostic.SCREEN_OPENED
        )
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.ResourceDiagnostic.diagnosticCompleted(true, 0, 12)
        )

        // Copie dans le presse-papiers -> succès + Toast + breadcrumb [EXPECTED]
        BreadcrumbManager.clear()
        activity.findViewById<Button>(R.id.btnCopyReport).performClick()
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertThat(clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            .contains("=== BILAN DE DIAGNOSTIC DES RESSOURCES OCR ===")
        assertThat(ShadowToast.getTextOfLatestToast())
            .isEqualTo(activity.getString(R.string.diagnostic_copied_toast))
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.ResourceDiagnostic.REPORT_COPIED
        )

        // Copie avec rapport null -> retour anticipé sans Toast ni erreur
        BreadcrumbManager.clear()
        activity.copyReportToClipboard(report = null)
        assertThat(BreadcrumbManager.getBreadcrumbs()).isEmpty()

        // Copie en échec -> [RECOVERY] + Toast d'erreur
        BreadcrumbManager.clear()
        activity.copyReportToClipboard { throw RuntimeException("Clipboard unavailable") }
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.RECOVERY,
            "${TraceMessages.ResourceDiagnostic.COPY_FAILED}: Clipboard unavailable"
        )
        assertThat(ShadowToast.getTextOfLatestToast())
            .isEqualTo(activity.getString(R.string.diagnostic_copy_failed_toast))

        // Companion.start(activity) lance ResourceDiagnosticActivity
        ResourceDiagnosticActivity.start(activity)
        assertThat(Shadows.shadowOf(activity).nextStartedActivity?.component?.className)
            .isEqualTo(ResourceDiagnosticActivity::class.java.name)

        // Clic sur le bouton navigation retour de la toolbar -> finish()
        val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbarDiagnostic)
        val navChildren = ArrayList<View>()
        toolbar.findViewsWithText(navChildren, toolbar.navigationContentDescription, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        // Simule le clic navigation directement via l'ImageButton enfant de la toolbar
        for (i in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(i)
            if (child is android.widget.ImageButton) {
                child.performClick()
                break
            }
        }
        assertThat(activity.isFinishing).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun unhealthyDiagnostic_rendersCriticalAndWarningIssuesAndEmitsBranchAlt() {
        val issues = listOf(
            ResourceIssue("OCR - Verbes", "step_start_verbs", "Tableau vide", isCritical = true),
            ResourceIssue("OCR - Titres", "title_keywords", "Peu d'éléments", isCritical = false)
        )
        ResourceDiagnosticActivity.healthChecker = {
            DiagnosticReport(isHealthy = false, issues = issues, checkedCount = 12)
        }

        val activity = Robolectric.buildActivity(ResourceDiagnosticActivity::class.java)
            .create().start().resume().get()

        assertThat(activity.findViewById<TextView>(R.id.tvDiagnosticSummaryTitle).text.toString())
            .isEqualTo(activity.getString(R.string.diagnostic_status_issues_title))
        assertThat(activity.findViewById<TextView>(R.id.tvDiagnosticSummaryDetail).text.toString())
            .isEqualTo(activity.getString(R.string.diagnostic_status_issues_detail, 2, 12))
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            TraceMessages.ResourceDiagnostic.diagnosticCompleted(false, 2, 12)
        )

        val rv = activity.findViewById<RecyclerView>(R.id.rvDiagnosticIssues)
        assertThat(rv.adapter?.itemCount).isEqualTo(2)

        // Force le layout/bind des 2 ViewHolders pour couvrir 🔴 et ⚠️ dans IssuesAdapter
        rv.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        rv.layout(0, 0, 1080, 1920)

        val vh0 = rv.findViewHolderForAdapterPosition(0)!!.itemView
        assertThat(vh0.findViewById<TextView>(R.id.tvIssueIcon).text.toString()).isEqualTo("🔴")
        assertThat(vh0.findViewById<TextView>(R.id.tvResourceName).text.toString()).isEqualTo("step_start_verbs")
        assertThat(vh0.findViewById<TextView>(R.id.tvResourceDomain).text.toString()).isEqualTo("OCR - Verbes")
        assertThat(vh0.findViewById<TextView>(R.id.tvIssueDescription).text.toString()).isEqualTo("Tableau vide")

        val vh1 = rv.findViewHolderForAdapterPosition(1)!!.itemView
        assertThat(vh1.findViewById<TextView>(R.id.tvIssueIcon).text.toString()).isEqualTo("⚠️")
        assertThat(vh1.findViewById<TextView>(R.id.tvResourceName).text.toString()).isEqualTo("title_keywords")
    }

    @Test
    @Config(qualifiers = "fr-night")
    fun nightMode_disablesLightSystemBarIcons() {
        val activity = Robolectric.buildActivity(ResourceDiagnosticActivity::class.java)
            .create().start().resume().get()

        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertThat(controller.isAppearanceLightStatusBars).isFalse()
        assertThat(controller.isAppearanceLightNavigationBars).isFalse()
    }
}
