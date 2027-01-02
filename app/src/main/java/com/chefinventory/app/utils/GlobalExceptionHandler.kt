package com.chefinventory.app.utils

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import com.chefinventory.app.R
import com.chefinventory.app.ui.actvity.CrashActivity
import com.parabd.lib.traceability.utils.BreadcrumbManager
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Custom uncaught exception handler that logs the crash to a file and launches a CrashActivity.
 *
 * Unwraps any previously installed [GlobalExceptionHandler] (even across Robolectric classloaders)
 * to avoid retaining old [Context] chains, and skips hard JVM termination in unit-test environments
 * so the Gradle test worker process is never abruptly killed with exit code 10.
 */
class GlobalExceptionHandler internal constructor(
    private val applicationContext: Context,
    previousHandler: Thread.UncaughtExceptionHandler? = Thread.getDefaultUncaughtExceptionHandler(),
    private val isUnitTestEnvironment: Boolean = detectUnitTestEnvironment(),
    private val startCrashActivity: (String) -> Unit = { report ->
        applicationContext.startActivity(CrashActivity.createIntent(applicationContext, report))
    },
    private val terminateProcess: () -> Unit = {
        android.os.Process.killProcess(android.os.Process.myPid())
        kotlin.system.exitProcess(CRASH_EXIT_CODE)
    },
) : Thread.UncaughtExceptionHandler {

    /**
     * Creates a [GlobalExceptionHandler] capturing the current default uncaught exception handler.
     *
     * @param applicationContext Application context used to log crashes and start [CrashActivity].
     */
    constructor(applicationContext: Context) : this(
        applicationContext = applicationContext,
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
    )

    internal val defaultHandler: Thread.UncaughtExceptionHandler? = unwrapOriginalHandler(previousHandler)

    /**
     * Restores the original uncaught exception handler if this instance is currently installed.
     */
    fun uninstallIfCurrent() {
        if (Thread.getDefaultUncaughtExceptionHandler() === this) {
            Thread.setDefaultUncaughtExceptionHandler(defaultHandler)
        }
    }

    override fun uncaughtException(t: Thread, e: Throwable) {
        System.err.println("=== UNCAUGHT EXCEPTION IN THREAD ${t.name} ===")
        e.printStackTrace()

        if (isUnitTestEnvironment) {
            defaultHandler?.uncaughtException(t, e)
            return
        }

        val fullReport = buildCrashReport(e)

        writeErrorToLog(fullReport)

        try {
            startCrashActivity(fullReport)
        } catch (_: Exception) {
            defaultHandler?.uncaughtException(t, e)
            return
        }

        if (defaultHandler != null) {
            defaultHandler.uncaughtException(t, e)
        } else {
            terminateProcess()
        }
    }

    /**
     * Construit le rapport complet de crash incluant l'analyse lisible, le journal de vol
     * [BreadcrumbManager] (s'il est non vide) et la trace technique complète.
     */
    internal fun buildCrashReport(
        e: Throwable,
        breadcrumbs: List<String> = BreadcrumbManager.getBreadcrumbs()
    ): String {
        val stackTrace = e.stackTraceToString()
        val userFriendlyMessage = analyzeException(e)
        val flightLogHeader = safeString(R.string.crash_section_flight_log, "--- JOURNAL DE VOL (TDO) ---")
        val technicalHeader = safeString(R.string.crash_section_technical_details, "--- DÉTAILS TECHNIQUES ---")
        val flightLogSection = if (breadcrumbs.isNotEmpty()) {
            "\n\n$flightLogHeader\n${breadcrumbs.joinToString("\n")}"
        } else {
            ""
        }
        return "$userFriendlyMessage$flightLogSection\n\n$technicalHeader\n$stackTrace"
    }

    private fun safeString(@StringRes resId: Int, fallback: String): String =
        runCatching { applicationContext.getString(resId) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: fallback

    companion object {
        private const val CRASH_EXIT_CODE = 10
        private const val MAX_UNWRAP_DEPTH = 64
        private const val ROBOLECTRIC_FINGERPRINT = "robolectric"
        private const val DALVIK_VM_NAME = "Dalvik"
        private const val ART_VM_NAME = "ART"

        /**
         * Detects whether execution is running inside a JVM/Robolectric unit test environment
         * rather than on an Android Dalvik/ART runtime.
         *
         * @return `true` when running in a local JVM or Robolectric test process.
         */
        internal fun detectUnitTestEnvironment(
            fingerprint: String? = runCatching { Build.FINGERPRINT }.getOrNull(),
            vmName: String = System.getProperty("java.vm.name").orEmpty()
        ): Boolean {
            if (ROBOLECTRIC_FINGERPRINT.equals(fingerprint, ignoreCase = true)) {
                return true
            }
            return !vmName.contains(DALVIK_VM_NAME, ignoreCase = true) &&
                !vmName.contains(ART_VM_NAME, ignoreCase = true)
        }

        /**
         * Unwraps any nested [GlobalExceptionHandler] (including instances loaded by a different
         * Robolectric sandbox classloader) so repeated installations never leak [Context] chains.
         *
         * @param handler The currently registered default uncaught exception handler.
         * @return The underlying non-[GlobalExceptionHandler] handler, or `null` if none exists.
         */
        internal fun unwrapOriginalHandler(
            handler: Thread.UncaughtExceptionHandler?
        ): Thread.UncaughtExceptionHandler? {
            var current = handler
            val handlerClassName = GlobalExceptionHandler::class.java.name
            var depth = 0
            while (current != null && depth < MAX_UNWRAP_DEPTH) {
                current = when {
                    current is GlobalExceptionHandler -> current.defaultHandler
                    current.javaClass.name == handlerClassName -> {
                        runCatching {
                            val field = current.javaClass.getDeclaredField("defaultHandler")
                            field.isAccessible = true
                            field.get(current) as? Thread.UncaughtExceptionHandler
                        }.getOrNull()
                    }
                    else -> return current
                }
                depth++
            }
            return null
        }
    }

    private fun analyzeException(e: Throwable): String {
        val stackTrace = e.stackTraceToString()

        return when {
            stackTrace.contains("RoomOpenHelper") || stackTrace.contains("migration") ->
                safeString(
                    R.string.crash_diag_database,
                    "🏠 PROBLÈME DE BASE DE DONNÉES :\nLa structure des données a changé. Si le crash persiste, essayez de 'Vider les données' de l'application dans les paramètres Android."
                )

            e is android.content.ActivityNotFoundException ->
                safeString(
                    R.string.crash_diag_activity_not_found,
                    "🧭 ACTIVITÉ INTROUVABLE :\nL'application a essayé d'ouvrir un écran qui n'est pas déclaré dans le Manifest. Vérifiez le fichier AndroidManifest.xml."
                )

            e is OutOfMemoryError ->
                safeString(
                    R.string.crash_diag_out_of_memory,
                    "💾 MÉMOIRE SATURÉE :\nL'application n'a plus assez de mémoire vive. Cela arrive souvent lors du traitement d'images très lourdes."
                )

            stackTrace.contains("NullPointerException") ->
                safeString(
                    R.string.crash_diag_null_pointer,
                    "🎯 ERREUR DE RÉFÉRENCE VIDE :\nL'application a tenté d'utiliser un objet qui n'existe pas encore ou qui a été supprimé."
                )

            stackTrace.contains("NotFoundException") ||
                stackTrace.contains(TraceMessages.Main.STARTUP_RESOURCE_CHECK_FAILED_UNEXPECTEDLY) ->
                safeString(
                    R.string.crash_diag_resources,
                    "📦 RESSOURCES CORROMPUES OU MANQUANTES :\nDes ressources internes indispensables au démarrage sont inaccessibles. Essayez de réinstaller l'application."
                )

            stackTrace.contains("IllegalArgumentException") && stackTrace.contains("addSource") ->
                safeString(
                    R.string.crash_diag_livedata_conflict,
                    "🔄 CONFLIT DE DONNÉES (LiveData) :\nUn problème est survenu lors de la mise à jour des informations à l'écran (souvent lié aux filtres de recherche)."
                )

            else -> safeString(
                R.string.crash_diag_unknown,
                "❌ ERREUR INCONNUE :\nL'application a rencontré un problème inattendu."
            )
        }
    }

    private fun writeErrorToLog(report: String) {
        val logFile = File(applicationContext.filesDir, "crash_log.txt")
        try {
            FileWriter(logFile, true).use { writer ->
                val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
                writer.append("\n--- CRASH LE $timestamp ---\n")
                writer.append(report)
            }
        } catch (_: Exception) {}
    }
}
