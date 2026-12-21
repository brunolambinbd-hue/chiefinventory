package com.chefinventory.app.utils

import android.content.Context
import android.content.Intent
import android.os.Build
import com.chefinventory.app.ui.actvity.CrashActivity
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

        val stackTrace = e.stackTraceToString()
        val userFriendlyMessage = analyzeException(e)

        val fullReport = "$userFriendlyMessage\n\n--- DÉTAILS TECHNIQUES ---\n$stackTrace"

        writeErrorToLog(fullReport)

        try {
            val intent = Intent(applicationContext, CrashActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(CrashActivity.EXTRA_CRASH_INFO, fullReport)
            }
            applicationContext.startActivity(intent)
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
        internal fun detectUnitTestEnvironment(): Boolean {
            val fingerprint = runCatching { Build.FINGERPRINT }.getOrNull()
            if (ROBOLECTRIC_FINGERPRINT.equals(fingerprint, ignoreCase = true)) {
                return true
            }
            val vmName = System.getProperty("java.vm.name").orEmpty()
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
                "🏠 PROBLÈME DE BASE DE DONNÉES :\nLa structure des données a changé. Si le crash persiste, essayez de 'Vider les données' de l'application dans les paramètres Android."
            
            e is android.content.ActivityNotFoundException -> 
                "🧭 ACTIVITÉ INTROUVABLE :\nL'application a essayé d'ouvrir un écran qui n'est pas déclaré dans le Manifest. Vérifiez le fichier AndroidManifest.xml."
            
            e is OutOfMemoryError -> 
                "💾 MÉMOIRE SATURÉE :\nL'application n'a plus assez de mémoire vive. Cela arrive souvent lors du traitement d'images très lourdes."
            
            stackTrace.contains("NullPointerException") -> 
                "🎯 ERREUR DE RÉFÉRENCE VIDE :\nL'application a tenté d'utiliser un objet qui n'existe pas encore ou qui a été supprimé."
            
            stackTrace.contains("IllegalArgumentException") && stackTrace.contains("addSource") ->
                "🔄 CONFLIT DE DONNÉES (LiveData) :\nUn problème est survenu lors de la mise à jour des informations à l'écran (souvent lié aux filtres de recherche)."

            else -> "❌ ERREUR INCONNUE :\nL'application a rencontré un problème inattendu."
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
