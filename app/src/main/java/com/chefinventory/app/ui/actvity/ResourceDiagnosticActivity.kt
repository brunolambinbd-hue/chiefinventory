package com.chefinventory.app.ui.actvity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityDiagnosticBinding
import com.chefinventory.app.databinding.ItemResourceIssueBinding
import com.chefinventory.app.utils.DiagnosticReport
import com.chefinventory.app.utils.ResourceHealthChecker
import com.chefinventory.app.utils.ResourceIssue
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager

/**
 * Activité dédiée au diagnostic complet de santé et d'intégrité des ressources XML de l'application.
 */
class ResourceDiagnosticActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDiagnosticBinding
    private lateinit var adapter: IssuesAdapter
    private var latestReport: DiagnosticReport? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDiagnosticBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNightMode
            isAppearanceLightNavigationBars = !isNightMode
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.toolbarDiagnostic.setNavigationOnClickListener {
            finish()
        }

        binding.rvDiagnosticIssues.layoutManager = LinearLayoutManager(this)
        adapter = IssuesAdapter()
        binding.rvDiagnosticIssues.adapter = adapter

        binding.btnCopyReport.setOnClickListener {
            copyReportToClipboard()
        }

        LogManager.i(TAG, TraceMessages.ResourceDiagnostic.SCREEN_OPENED)
        runDiagnostic()
    }

    private fun runDiagnostic() {
        val report = healthChecker(this)
        latestReport = report
        val summaryMsg = TraceMessages.ResourceDiagnostic.diagnosticCompleted(
            isHealthy = report.isHealthy,
            issueCount = report.issues.size,
            checkedCount = report.checkedCount
        )
        if (report.isHealthy) {
            LogManager.i(TAG, summaryMsg)
        } else {
            LogManager.w(TAG, summaryMsg)
        }
        displayReport(report)
    }

    private fun displayReport(report: DiagnosticReport) {
        if (report.isHealthy) {
            binding.tvDiagnosticSummaryTitle.text = getString(R.string.diagnostic_status_ok_title)
            binding.tvDiagnosticSummaryDetail.text = getString(
                R.string.diagnostic_status_ok_detail,
                report.checkedCount
            )
            adapter.submitList(emptyList())
        } else {
            binding.tvDiagnosticSummaryTitle.text = getString(R.string.diagnostic_status_issues_title)
            binding.tvDiagnosticSummaryDetail.text = getString(
                R.string.diagnostic_status_issues_detail,
                report.issues.size,
                report.checkedCount
            )
            adapter.submitList(report.issues)
        }
    }

    internal fun copyReportToClipboard(
        report: DiagnosticReport? = latestReport,
        clipboardWriter: (ClipData) -> Unit = { clip ->
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(clip)
        }
    ) {
        if (report == null) return
        val formattedReport = formatDiagnosticReport(this, report)
        try {
            val clip = ClipData.newPlainText(getString(R.string.diagnostic_clip_label), formattedReport)
            clipboardWriter(clip)
            LogManager.i(TAG, TraceMessages.ResourceDiagnostic.REPORT_COPIED)
            Toast.makeText(this, getString(R.string.diagnostic_copied_toast), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.ResourceDiagnostic.COPY_FAILED,
                throwable = e,
                fallbackMessage = TraceMessages.ResourceDiagnostic.COPY_FALLBACK
            )
            Toast.makeText(this, getString(R.string.diagnostic_copy_failed_toast), Toast.LENGTH_SHORT).show()
        }
    }

    private class IssuesAdapter : RecyclerView.Adapter<IssuesAdapter.IssueViewHolder>() {
        private var issues = listOf<ResourceIssue>()

        fun submitList(newList: List<ResourceIssue>) {
            issues = newList
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): IssueViewHolder {
            val binding = ItemResourceIssueBinding.inflate(
                LayoutInflater.from(parent.context), parent, false
            )
            return IssueViewHolder(binding)
        }

        override fun onBindViewHolder(holder: IssueViewHolder, position: Int) {
            holder.bind(issues[position])
        }

        override fun getItemCount(): Int = issues.size

        class IssueViewHolder(private val binding: ItemResourceIssueBinding) :
            RecyclerView.ViewHolder(binding.root) {

            fun bind(issue: ResourceIssue) {
                binding.tvIssueIcon.text = if (issue.isCritical) "🔴" else "⚠️"
                binding.tvResourceName.text = issue.resourceName
                binding.tvResourceDomain.text = issue.domain
                binding.tvIssueDescription.text = issue.description
            }
        }
    }

    companion object {
        private const val TAG = "ResourceDiagnosticActivity"
        private const val REPORT_SEPARATOR = "----------------------------------------------"

        private val DEFAULT_HEALTH_CHECKER: (Context) -> DiagnosticReport = { context ->
            ResourceHealthChecker.check(context)
        }

        internal var healthChecker: (Context) -> DiagnosticReport = DEFAULT_HEALTH_CHECKER

        internal fun resetTestHooks() {
            healthChecker = DEFAULT_HEALTH_CHECKER
        }

        fun createIntent(context: Context): Intent =
            Intent(context, ResourceDiagnosticActivity::class.java)

        fun start(context: Context) {
            context.startActivity(createIntent(context))
        }

        internal fun formatDiagnosticReport(context: Context, report: DiagnosticReport): String {
            val sb = StringBuilder()
            sb.appendLine(context.getString(R.string.diagnostic_report_header))
            sb.appendLine(
                context.getString(
                    if (report.isHealthy) {
                        R.string.diagnostic_report_status_ok
                    } else {
                        R.string.diagnostic_report_status_issues
                    }
                )
            )
            sb.appendLine(
                context.getString(
                    R.string.diagnostic_report_checks_format,
                    report.checkedCount,
                    report.issues.size
                )
            )
            sb.appendLine(REPORT_SEPARATOR)

            if (report.issues.isEmpty()) {
                sb.appendLine(context.getString(R.string.diagnostic_report_all_valid))
            } else {
                report.issues.forEach { issue ->
                    sb.appendLine("[${issue.domain}] ${issue.resourceName} : ${issue.description}")
                }
            }
            return sb.toString()
        }
    }
}
