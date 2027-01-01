package com.chefinventory.app.ui.actvity

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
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
 * Tests UI locaux (Robolectric) de [CrashActivity] :
 * edge-to-edge (jour/nuit), localisation FR/EN, affichage de la trace ou du repli,
 * copie presse-papiers (succès/échec), redémarrage vers [MainActivity] et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class CrashActivityUiTest {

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
    }

    @Test
    fun crashLayout_respectsSystemBarsInsetsAndFrenchButtonLabel() {
        val root = LayoutInflater.from(context).inflate(R.layout.activity_crash, null, false)

        assertWithMessage("La racine de activity_crash doit activer fitsSystemWindows")
            .that(root.fitsSystemWindows)
            .isTrue()

        val btnCopy = root.findViewById<Button>(R.id.btn_copy)
        assertThat(btnCopy.text.toString()).isEqualTo("Copier l'erreur")
    }

    @Test
    @Config(qualifiers = "en")
    fun crashLayout_englishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_crash, null, false)

        val btnCopy = root.findViewById<Button>(R.id.btn_copy)
        assertThat(btnCopy.text.toString()).isEqualTo("Copy error")
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun onCreate_withTrace_displaysDetailsAppliesInsetsCopiesAndRestartsMainActivity() {
        val trace = "java.lang.RuntimeException: Test Crash"
        val launchIntent = CrashActivity.createIntent(context, trace)
        val activity = Robolectric.buildActivity(CrashActivity::class.java, launchIntent)
            .create()
            .start()
            .resume()
            .get()

        assertThat(activity.findViewById<TextView>(R.id.tv_error_details).text.toString())
            .isEqualTo(trace)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.Crash.screenOpened(trace.length)
        )

        // Thème clair -> icônes système sombres
        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertThat(insetsController.isAppearanceLightStatusBars).isTrue()
        assertThat(insetsController.isAppearanceLightNavigationBars).isTrue()

        // Vérification du listener d'insets système
        val root = activity.findViewById<View>(R.id.crash_activity_root)
        val fakeInsets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(10, 24, 12, 48))
            .build()
        ViewCompat.dispatchApplyWindowInsets(root, fakeInsets)
        assertThat(root.paddingLeft).isEqualTo(10)
        assertThat(root.paddingTop).isEqualTo(24)
        assertThat(root.paddingRight).isEqualTo(12)
        assertThat(root.paddingBottom).isEqualTo(48)

        // Clic Copier -> copie dans ClipboardManager + Toast + breadcrumb [EXPECTED]
        BreadcrumbManager.clear()
        activity.findViewById<Button>(R.id.btn_copy).performClick()
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertThat(clipboard.primaryClip?.getItemAt(0)?.text?.toString()).isEqualTo(trace)
        assertThat(ShadowToast.getTextOfLatestToast())
            .isEqualTo(context.getString(R.string.crash_copied_toast))
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, TraceMessages.Crash.REPORT_COPIED)

        // Clic Redémarrer -> lance MainActivity avec NEW_TASK | CLEAR_TASK et ferme CrashActivity
        BreadcrumbManager.clear()
        activity.findViewById<Button>(R.id.btn_restart).performClick()
        val nextIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertThat(nextIntent?.component?.className).isEqualTo(MainActivity::class.java.name)
        val expectedFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        assertThat((nextIntent?.flags ?: 0) and expectedFlags).isEqualTo(expectedFlags)
        assertThat(activity.isFinishing).isTrue()
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, TraceMessages.Crash.RESTART_REQUESTED)
    }

    @Test
    @Config(qualifiers = "fr-night")
    fun onCreate_inNightMode_disablesLightSystemBarIcons() {
        val activity = Robolectric.buildActivity(
            CrashActivity::class.java,
            CrashActivity.createIntent(context, "Night crash")
        ).create().start().resume().get()

        val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertThat(insetsController.isAppearanceLightStatusBars).isFalse()
        assertThat(insetsController.isAppearanceLightNavigationBars).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun onCreate_withoutCrashInfo_showsFallbackAndEmitsBranchAlt() {
        val activity = Robolectric.buildActivity(CrashActivity::class.java)
            .create()
            .start()
            .resume()
            .get()

        assertThat(activity.findViewById<TextView>(R.id.tv_error_details).text.toString())
            .isEqualTo(context.getString(R.string.crash_no_details))
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, TraceMessages.Crash.MISSING_CRASH_INFO)
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun copyCrashInfoToClipboard_whenWriterThrows_logsRecoveryAndShowsErrorToast() {
        val activity = Robolectric.buildActivity(
            CrashActivity::class.java,
            CrashActivity.createIntent(context, "Huge trace")
        ).create().start().resume().get()

        BreadcrumbManager.clear()
        activity.copyCrashInfoToClipboard("Huge trace") {
            throw RuntimeException("Binder transaction too large")
        }

        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.RECOVERY,
            "${TraceMessages.Crash.COPY_FAILED}: Binder transaction too large"
        )
        assertThat(ShadowToast.getTextOfLatestToast())
            .isEqualTo(context.getString(R.string.crash_copy_failed_toast))
    }
}
