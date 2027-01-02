package com.chefinventory.app.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.Resources
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.io.File
import java.nio.file.Files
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

    @Test
    fun testUncaughtException_NonUnitTestPathsWriteLogLaunchCrashActivityAndHandleFallbacks() {
        val tempDir = Files.createTempDirectory("geh_test").toFile()
        try {
            val mockContext = mock<Context>()
            whenever(mockContext.filesDir).thenReturn(tempDir)
            whenever(mockContext.getString(R.string.crash_section_technical_details))
                .thenReturn("--- TECH ---")
            whenever(mockContext.getString(R.string.crash_section_flight_log))
                .thenReturn("   ") // blank -> fallback
            whenever(mockContext.getString(R.string.crash_diag_unknown))
                .thenThrow(Resources.NotFoundException("missing"))

            // 1. Succès avec defaultHandler != null : écrit crash_log.txt, lance CrashActivity, délègue sans kill
            val launchedReports = mutableListOf<String>()
            val delegated = AtomicBoolean(false)
            val terminated = AtomicBoolean(false)
            val handlerWithDelegate = GlobalExceptionHandler(
                applicationContext = mockContext,
                previousHandler = Thread.UncaughtExceptionHandler { _, _ -> delegated.set(true) },
                isUnitTestEnvironment = false,
                startCrashActivity = { launchedReports.add(it) },
                terminateProcess = { terminated.set(true) }
            )
            handlerWithDelegate.uncaughtException(Thread.currentThread(), RuntimeException("Crash 1"))

            assertThat(launchedReports).hasSize(1)
            assertThat(launchedReports.single()).contains("--- TECH ---")
            assertThat(delegated.get()).isTrue()
            assertThat(terminated.get()).isFalse()
            val logFile = File(tempDir, "crash_log.txt")
            assertThat(logFile.exists()).isTrue()
            assertThat(logFile.readText()).contains("Crash 1")

            // 2. Succès avec defaultHandler == null : appelle terminateProcess()
            val terminatedNoDelegate = AtomicBoolean(false)
            val handlerNoDelegate = GlobalExceptionHandler(
                applicationContext = mockContext,
                previousHandler = null,
                isUnitTestEnvironment = false,
                startCrashActivity = { launchedReports.add(it) },
                terminateProcess = { terminatedNoDelegate.set(true) }
            )
            handlerNoDelegate.uncaughtException(Thread.currentThread(), RuntimeException("Crash 2"))
            assertThat(terminatedNoDelegate.get()).isTrue()

            // 3. Échec startCrashActivity avec defaultHandler != null et == null
            val fallbackDelegated = AtomicBoolean(false)
            val terminatedOnFail = AtomicBoolean(false)
            val failingWithDelegate = GlobalExceptionHandler(
                applicationContext = mockContext,
                previousHandler = Thread.UncaughtExceptionHandler { _, _ -> fallbackDelegated.set(true) },
                isUnitTestEnvironment = false,
                startCrashActivity = { throw ActivityNotFoundException("CrashActivity missing") },
                terminateProcess = { terminatedOnFail.set(true) }
            )
            failingWithDelegate.uncaughtException(Thread.currentThread(), RuntimeException("Crash 3"))
            assertThat(fallbackDelegated.get()).isTrue()
            assertThat(terminatedOnFail.get()).isFalse()

            val failingNoDelegate = GlobalExceptionHandler(
                applicationContext = mockContext,
                previousHandler = null,
                isUnitTestEnvironment = false,
                startCrashActivity = { throw ActivityNotFoundException("CrashActivity missing") },
                terminateProcess = { terminatedOnFail.set(true) }
            )
            failingNoDelegate.uncaughtException(Thread.currentThread(), RuntimeException("Crash 4"))
            assertThat(terminatedOnFail.get()).isFalse()

            // 4. writeErrorToLog en erreur IO (filesDir est un fichier régulier -> FileWriter échoue silencieusement)
            val blockerFile = File(tempDir, "not_a_directory").apply { writeText("file") }
            val brokenFsContext = mock<Context>()
            whenever(brokenFsContext.filesDir).thenReturn(blockerFile)
            val ioErrorHandler = GlobalExceptionHandler(
                applicationContext = brokenFsContext,
                previousHandler = null,
                isUnitTestEnvironment = false,
                startCrashActivity = { },
                terminateProcess = { }
            )
            ioErrorHandler.uncaughtException(Thread.currentThread(), RuntimeException("IO fail"))

            // 5. isUnitTestEnvironment = true avec defaultHandler == null
            val unitNoDelegate = GlobalExceptionHandler(
                applicationContext = mockContext,
                previousHandler = null,
                isUnitTestEnvironment = true,
                terminateProcess = { terminatedOnFail.set(true) }
            )
            unitNoDelegate.uncaughtException(Thread.currentThread(), RuntimeException("Unit no delegate"))
            assertThat(terminatedOnFail.get()).isFalse()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testAnalyzeException_CoversAllDiagnosticCategoriesAndLocalizedStrings() {
        val mockContext = mock<Context>()
        whenever(mockContext.getString(any())).thenReturn(null)
        val handler = GlobalExceptionHandler(mockContext)

        // RoomOpenHelper & migration
        assertThat(handler.buildCrashReport(IllegalStateException("RoomOpenHelper schema error")))
            .contains("PROBLÈME DE BASE DE DONNÉES")
        assertThat(handler.buildCrashReport(IllegalStateException("Room migration failed")))
            .contains("PROBLÈME DE BASE DE DONNÉES")

        // ActivityNotFoundException
        assertThat(handler.buildCrashReport(ActivityNotFoundException("No Activity")))
            .contains("ACTIVITÉ INTROUVABLE")

        // NullPointerException
        assertThat(handler.buildCrashReport(NullPointerException("null ref")))
            .contains("ERREUR DE RÉFÉRENCE VIDE")

        // IllegalArgumentException avec et sans addSource
        assertThat(handler.buildCrashReport(IllegalArgumentException("addSource already added")))
            .contains("CONFLIT DE DONNÉES (LiveData)")
        assertThat(handler.buildCrashReport(IllegalArgumentException("bad parameter")))
            .contains("ERREUR INCONNUE")
    }

    @Test
    fun testUninstallDetectEnvironmentAndUnwrap_CoverEdgeCases() {
        // uninstallIfCurrent lorsque ce n'est PAS le handler courant -> ne modifie rien
        val otherHandler = Thread.UncaughtExceptionHandler { _, _ -> }
        Thread.setDefaultUncaughtExceptionHandler(otherHandler)
        val notInstalled = GlobalExceptionHandler(mock<Context>(), previousHandler = null)
        notInstalled.uninstallIfCurrent()
        assertThat(Thread.getDefaultUncaughtExceptionHandler()).isSameInstanceAs(otherHandler)

        // detectUnitTestEnvironment : 4 combinaisons
        assertThat(GlobalExceptionHandler.detectUnitTestEnvironment("robolectric", "Dalvik")).isTrue()
        assertThat(GlobalExceptionHandler.detectUnitTestEnvironment("google/pixel", "Dalvik")).isFalse()
        assertThat(GlobalExceptionHandler.detectUnitTestEnvironment("google/pixel", "ART")).isFalse()
        assertThat(GlobalExceptionHandler.detectUnitTestEnvironment(null, "OpenJDK 64-Bit")).isTrue()

        // unwrapOriginalHandler : null, handler normal, chaîne normale
        assertThat(GlobalExceptionHandler.unwrapOriginalHandler(null)).isNull()
        assertThat(GlobalExceptionHandler.unwrapOriginalHandler(otherHandler)).isSameInstanceAs(otherHandler)

        // Chaîne artificielle dépassant MAX_UNWRAP_DEPTH (64) -> retourne null (garde anti-boucle)
        val base = GlobalExceptionHandler(mock<Context>(), previousHandler = null)
        val field = GlobalExceptionHandler::class.java.getDeclaredField("defaultHandler")
        field.isAccessible = true
        field.set(base, base) // cycle volontaire -> atteint MAX_UNWRAP_DEPTH
        assertThat(GlobalExceptionHandler.unwrapOriginalHandler(base)).isNull()
    }
}
