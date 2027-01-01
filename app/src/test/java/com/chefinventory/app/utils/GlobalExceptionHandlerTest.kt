package com.chefinventory.app.utils

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Unit tests for [GlobalExceptionHandler] verifying non-chaining behavior, safe test-environment
 * handling (never killing the Gradle Test Executor JVM), and clean uninstallation.
 */
class GlobalExceptionHandlerTest {

    private var savedDefaultHandler: Thread.UncaughtExceptionHandler? = null

    /**
     * Saves the JVM default uncaught exception handler before each test.
     */
    @Before
    fun setUp() {
        savedDefaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
    }

    /**
     * Restores the JVM default uncaught exception handler after each test.
     */
    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(savedDefaultHandler)
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
    }

    /**
     * Verifies basic instantiation does not crash.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testInstantiation_ShouldNotCrash() {
        val mockContext = mock<Context>()
        val handler = GlobalExceptionHandler(mockContext)
        assertThat(handler).isNotNull()
    }

    /**
     * Verifies repeated installations unwrap previous [GlobalExceptionHandler] instances instead
     * of building a memory-leaking chain of [Context] references.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRepeatedInstallation_UnwrapsPreviousHandlerWithoutChaining() {
        val originalHandler = Thread.UncaughtExceptionHandler { _, _ -> }
        val firstHandler = GlobalExceptionHandler(mock<Context>(), previousHandler = originalHandler)
        val secondHandler = GlobalExceptionHandler(mock<Context>(), previousHandler = firstHandler)

        assertThat(firstHandler.defaultHandler).isSameInstanceAs(originalHandler)
        assertThat(secondHandler.defaultHandler).isSameInstanceAs(originalHandler)
    }

    /**
     * Verifies [GlobalExceptionHandler.uncaughtException] never invokes process termination
     * when running inside a JVM/Robolectric unit test environment.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testUncaughtException_InUnitTestEnvironment_DoesNotTerminateJvm() {
        val terminated = AtomicBoolean(false)
        val delegated = AtomicBoolean(false)
        val delegate = Thread.UncaughtExceptionHandler { _, _ -> delegated.set(true) }
        val handler = GlobalExceptionHandler(
            applicationContext = mock<Context>(),
            previousHandler = delegate,
            isUnitTestEnvironment = true,
        ) {
            terminated.set(true)
        }

        handler.uncaughtException(Thread.currentThread(), IllegalStateException("Test error"))

        assertThat(terminated.get()).isFalse()
        assertThat(delegated.get()).isTrue()
    }

    /**
     * Verifies [GlobalExceptionHandler.uninstallIfCurrent] restores the previous handler only
     * when this instance is currently installed.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testUninstallIfCurrent_RestoresOriginalHandler() {
        val originalHandler = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(originalHandler)

        val handler = GlobalExceptionHandler(mock<Context>())
        Thread.setDefaultUncaughtExceptionHandler(handler)
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameInstanceAs(handler)

        handler.uninstallIfCurrent()
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameInstanceAs(originalHandler)
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun testBuildCrashReport_IncludesBreadcrumbsWhenPresentAndOmitsSectionWhenEmpty() {
        val handler = GlobalExceptionHandler(mock<Context>())

        // 1. Aucun breadcrumb -> pas de section JOURNAL DE VOL
        val reportWithoutBreadcrumbs = handler.buildCrashReport(IllegalStateException("Boom"))
        assertThat(reportWithoutBreadcrumbs).doesNotContain("--- JOURNAL DE VOL (TDO) ---")
        assertThat(reportWithoutBreadcrumbs).contains("--- DÉTAILS TECHNIQUES ---")
        assertThat(reportWithoutBreadcrumbs).contains("IllegalStateException: Boom")

        // 2. Avec breadcrumbs enregistrés via LogManager -> section JOURNAL DE VOL incluse dans l'ordre
        LogManager.i("TEST", "Ouverture écran accueil")
        LogManager.w("TEST", "Fallback saisie manuelle")
        val reportWithBreadcrumbs = handler.buildCrashReport(OutOfMemoryError("Heap full"))
        assertThat(reportWithBreadcrumbs).contains("MÉMOIRE SATURÉE")
        assertThat(reportWithBreadcrumbs).contains("--- JOURNAL DE VOL (TDO) ---")
        assertThat(reportWithBreadcrumbs).contains("[EXPECTED] Ouverture écran accueil")
        assertThat(reportWithBreadcrumbs).contains("[BRANCH_ALT] Fallback saisie manuelle")
        assertThat(reportWithBreadcrumbs.indexOf("--- JOURNAL DE VOL (TDO) ---"))
            .isLessThan(reportWithBreadcrumbs.indexOf("--- DÉTAILS TECHNIQUES ---"))
    }

    @Test
    @CoveredRequirement("6.1.2.9")
    fun testBuildCrashReport_DiagnosesStartupResourceFailureAndNotFoundException() {
        val handler = GlobalExceptionHandler(mock<Context>())

        val notFoundReport = handler.buildCrashReport(
            android.content.res.Resources.NotFoundException("String resource ID #0x0")
        )
        assertThat(notFoundReport).contains("RESSOURCES CORROMPUES OU MANQUANTES")

        val startupFailureReport = handler.buildCrashReport(
            IllegalStateException("Startup resource check failed unexpectedly", RuntimeException("AssetManager broken"))
        )
        assertThat(startupFailureReport).contains("RESSOURCES CORROMPUES OU MANQUANTES")
        assertThat(startupFailureReport).contains("AssetManager broken")
    }
}
