package com.chefinventory.app.ui.actvity

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.R
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityRecipeAuditBinding
import com.chefinventory.app.utils.RecipeAuditEngine
import com.chefinventory.app.utils.RecipeAuditReport
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Libellés localisés utilisés pour formater le rapport texte copiable de [RecipeAuditActivity].
 */
internal data class AuditReportLabels(
    val banner: String,
    val healthLine: String,
    val missingIngredientsHeader: String,
    val missingInstructionsHeader: String,
    val missingCategoriesHeader: String,
    val noneLine: String
)

/**
 * Écran affichant le rapport d'audit qualité des recettes du carnet
 * (ingrédients, instructions, catégories manquants) avec liens cliquables et copie presse-papiers.
 */
class RecipeAuditActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "RecipeAudit"

        internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        internal var mainDispatcher: CoroutineDispatcher = Dispatchers.Main

        internal fun resetTestHooks() {
            ioDispatcher = Dispatchers.IO
            mainDispatcher = Dispatchers.Main
        }

        /**
         * Construit un [Intent] explicite pour ouvrir [RecipeAuditActivity].
         */
        fun createIntent(context: Context): Intent =
            Intent(context, RecipeAuditActivity::class.java)

        /**
         * Construit l'[Intent] de navigation vers [EditRecipeActivity] pour [recipeId].
         */
        internal fun createEditRecipeIntent(context: Context, recipeId: Long): Intent =
            Intent(context, EditRecipeActivity::class.java).apply {
                putExtra(EditRecipeActivity.EXTRA_RECIPE_ID, recipeId)
            }

        /**
         * Calcule le pourcentage entier de recettes conformes (`100` si [totalRecipes] vaut `0`).
         */
        internal fun computeHealthPercentage(validRecipesCount: Int, totalRecipes: Int): Int =
            if (totalRecipes > 0) (validRecipesCount * 100) / totalRecipes else 100

        /**
         * Formate un [RecipeAuditReport] en texte brut prêt à être copié dans le presse-papiers.
         */
        internal fun formatAuditReportText(
            report: RecipeAuditReport,
            labels: AuditReportLabels
        ): String {
            val sb = StringBuilder()
            sb.appendLine(labels.banner)
            sb.appendLine("${labels.healthLine}\n")
            appendSection(sb, labels.missingIngredientsHeader, report.missingIngredientsList, labels.noneLine)
            sb.appendLine()
            appendSection(sb, labels.missingInstructionsHeader, report.missingInstructionsList, labels.noneLine)
            sb.appendLine()
            appendSection(sb, labels.missingCategoriesHeader, report.missingCategoryList, labels.noneLine)
            return sb.toString()
        }

        private fun appendSection(
            sb: StringBuilder,
            header: String,
            items: List<RecipeWithIngredients>,
            noneLine: String
        ) {
            sb.appendLine(header)
            if (items.isEmpty()) {
                sb.appendLine(noneLine)
            } else {
                items.forEach { sb.appendLine("• ${it.recipe.title}") }
            }
        }

        /**
         * Construit un [SpannableStringBuilder] contenant une ligne cliquable soulignée par recette.
         */
        internal fun buildClickableSpannable(
            items: List<RecipeWithIngredients>,
            onRecipeClick: (Long) -> Unit
        ): SpannableStringBuilder {
            val ssb = SpannableStringBuilder()
            for ((index, item) in items.withIndex()) {
                val recipe = item.recipe
                val lineText = "• ${recipe.title}"
                val start = ssb.length
                ssb.append(lineText)
                val end = ssb.length

                val clickableSpan = object : ClickableSpan() {
                    override fun onClick(widget: View) {
                        onRecipeClick(recipe.id)
                    }

                    override fun updateDrawState(ds: TextPaint) {
                        super.updateDrawState(ds)
                        ds.isUnderlineText = true
                    }
                }

                ssb.setSpan(clickableSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (index < items.size - 1) {
                    ssb.append("\n")
                }
            }
            return ssb
        }
    }

    private lateinit var binding: ActivityRecipeAuditBinding
    internal var lastReportText: String = ""
    internal var clipboardProvider: () -> ClipboardManager = {
        getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityRecipeAuditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        LogManager.i(TAG, TraceMessages.RecipeAudit.SCREEN_OPENED)

        configureToolbar(binding.toolbar)

        binding.btnCopyAuditReport.setOnClickListener {
            copyReportToClipboard()
        }

        runRecipeAudit()
    }

    private fun runRecipeAudit() {
        lifecycleScope.launch(mainDispatcher) {
            val report = withContext(ioDispatcher) {
                val db = AppDatabase.getDatabase(applicationContext)
                val locations = db.locationDao().getAllSync()
                val locationsMap = locations.associate { it.id to it.name }
                val recipesWithIngr = db.recipeDao().getAllRecipesWithIngredients()
                RecipeAuditEngine.auditRecipes(recipesWithIngr, locationsMap)
            }
            applyAuditReport(report)
        }
    }

    internal fun applyAuditReport(report: RecipeAuditReport) {
        val pct = computeHealthPercentage(report.validRecipesCount, report.totalRecipes)
        LogManager.i(
            TAG,
            TraceMessages.RecipeAudit.auditCompleted(report.validRecipesCount, report.totalRecipes, pct)
        )

        binding.tvValidRecipesCount.text = getString(
            R.string.recipe_audit_health_status,
            report.validRecipesCount,
            report.totalRecipes,
            pct
        )

        bindClickableRecipeList(
            report.missingIngredientsList,
            getString(R.string.recipe_audit_no_missing_ingredients),
            binding.tvMissingIngredientsList
        )
        bindClickableRecipeList(
            report.missingInstructionsList,
            getString(R.string.recipe_audit_no_missing_instructions),
            binding.tvMissingInstructionsList
        )
        bindClickableRecipeList(
            report.missingCategoryList,
            getString(R.string.recipe_audit_no_missing_categories),
            binding.tvMissingCategoryList
        )

        val labels = AuditReportLabels(
            banner = getString(R.string.recipe_audit_report_banner),
            healthLine = getString(
                R.string.recipe_audit_report_health_format,
                report.validRecipesCount,
                report.totalRecipes,
                pct
            ),
            missingIngredientsHeader = getString(
                R.string.recipe_audit_report_missing_ingredients_header,
                report.missingIngredientsList.size
            ),
            missingInstructionsHeader = getString(
                R.string.recipe_audit_report_missing_instructions_header,
                report.missingInstructionsList.size
            ),
            missingCategoriesHeader = getString(
                R.string.recipe_audit_report_missing_categories_header,
                report.missingCategoryList.size
            ),
            noneLine = getString(R.string.recipe_audit_report_none)
        )
        lastReportText = formatAuditReportText(report, labels)
    }

    internal fun copyReportToClipboard() {
        if (lastReportText.isBlank()) {
            LogManager.w(TAG, TraceMessages.RecipeAudit.COPY_SKIPPED_EMPTY)
            return
        }
        try {
            val clipboard = clipboardProvider()
            val clip = ClipData.newPlainText(getString(R.string.recipe_audit_clip_label), lastReportText)
            clipboard.setPrimaryClip(clip)
            LogManager.i(TAG, TraceMessages.RecipeAudit.REPORT_COPIED)
            Toast.makeText(this, getString(R.string.recipe_audit_toast_copied), Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.RecipeAudit.COPY_FAILED,
                throwable = e,
                fallbackMessage = TraceMessages.RecipeAudit.COPY_FALLBACK
            )
            Toast.makeText(this, getString(R.string.recipe_audit_toast_copy_failed), Toast.LENGTH_SHORT).show()
        }
    }

    private fun bindClickableRecipeList(
        items: List<RecipeWithIngredients>,
        emptyMessage: String,
        textView: TextView
    ) {
        if (items.isEmpty()) {
            textView.text = emptyMessage
            textView.movementMethod = null
            return
        }

        textView.text = buildClickableSpannable(items) { recipeId ->
            LogManager.i(TAG, TraceMessages.RecipeAudit.openingRecipe(recipeId))
            startActivity(createEditRecipeIntent(this, recipeId))
        }
        textView.movementMethod = LinkMovementMethod.getInstance()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
