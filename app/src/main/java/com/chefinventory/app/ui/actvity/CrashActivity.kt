package com.chefinventory.app.ui.actvity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityCrashBinding
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager

class CrashActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCrashBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCrashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNightMode
            isAppearanceLightNavigationBars = !isNightMode
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.crashActivityRoot) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        val rawCrashInfo = intent.getStringExtra(EXTRA_CRASH_INFO)
        val crashDetails = resolveCrashDetails(rawCrashInfo, getString(R.string.crash_no_details))
        if (rawCrashInfo.orEmpty().isBlank()) {
            LogManager.w(TAG, TraceMessages.Crash.MISSING_CRASH_INFO)
        } else {
            LogManager.i(TAG, TraceMessages.Crash.screenOpened(crashDetails.length))
        }
        binding.tvErrorDetails.text = crashDetails

        binding.btnCopy.setOnClickListener {
            copyCrashInfoToClipboard(crashDetails)
        }

        binding.btnRestart.setOnClickListener {
            LogManager.i(TAG, TraceMessages.Crash.RESTART_REQUESTED)
            val restartIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            startActivity(restartIntent)
            finish()
        }
    }

    internal fun copyCrashInfoToClipboard(
        details: String,
        clipboardWriter: (ClipData) -> Unit = { clip ->
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(clip)
        }
    ) {
        try {
            val clip = ClipData.newPlainText(getString(R.string.crash_info), details)
            clipboardWriter(clip)
            LogManager.i(TAG, TraceMessages.Crash.REPORT_COPIED)
            Toast.makeText(this, getString(R.string.crash_copied_toast), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.Crash.COPY_FAILED,
                throwable = e,
                fallbackMessage = TraceMessages.Crash.COPY_FALLBACK
            )
            Toast.makeText(this, getString(R.string.crash_copy_failed_toast), Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "CrashActivity"
        const val EXTRA_CRASH_INFO: String = "EXTRA_CRASH_INFO"

        fun createIntent(context: Context, crashInfo: String): Intent =
            Intent(context, CrashActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(EXTRA_CRASH_INFO, crashInfo)
            }

        internal fun resolveCrashDetails(rawInfo: String?, fallback: String): String =
            rawInfo?.takeIf { it.isNotBlank() } ?: fallback
    }
}
