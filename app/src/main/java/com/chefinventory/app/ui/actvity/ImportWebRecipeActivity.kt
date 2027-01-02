package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import coil.load
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityImportWebRecipeBinding
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import com.chefinventory.app.utils.TraceMessages
import com.chefinventory.app.utils.WebRecipeImporter
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Écran d'importation de recettes Web (URL saisie manuellement ou reçue via `ACTION_SEND`),
 * avec aperçu avant enregistrement dans la base Room locale.
 */
class ImportWebRecipeActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "ImportWebRecipe"
        private val URL_REGEX = Regex("https?://[\\w\\d.\\-_~:/?#\\[\\]@!$&'()*+,;=%]+")

        /** Hook injectable pour les tests unitaires et instrumentés sans appel réseau réel. */
        @Volatile
        internal var recipeFetcherOverride: (suspend (String) -> WebRecipeImporter.WebRecipeResult)? = null

        internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        internal var mainDispatcher: CoroutineDispatcher = Dispatchers.Main

        internal fun resetTestHooks() {
            recipeFetcherOverride = null
            ioDispatcher = Dispatchers.IO
            mainDispatcher = Dispatchers.Main
        }

        /**
         * Construit un [Intent] explicite pour ouvrir [ImportWebRecipeActivity].
         */
        fun createIntent(context: Context): Intent =
            Intent(context, ImportWebRecipeActivity::class.java)

        /**
         * Extrait la première URL HTTP(S) présente dans un texte partagé, ou renvoie le texte nettoyé.
         */
        fun extractUrlFromSharedText(text: String): String {
            val match = URL_REGEX.find(text)
            return if (match != null) match.value.trim() else text.trim()
        }

        /**
         * Extrait une URL non vide depuis un [Intent] de partage `ACTION_SEND` (`text/plain`), ou `null`.
         */
        internal fun extractSharedUrlFromIntent(intent: Intent?): String? {
            if (intent == null || intent.action != Intent.ACTION_SEND || intent.type != "text/plain") {
                return null
            }
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            val extractedUrl = extractUrlFromSharedText(sharedText)
            return extractedUrl.ifBlank { null }
        }

        /**
         * Concatène les métadonnées non vides (catégorie, préparation, cuisson, portions) avec ` | `.
         */
        internal fun formatPreviewMetadata(
            categoryLabel: String?,
            prepLabel: String?,
            cookLabel: String?,
            servingsLabel: String?
        ): String = listOfNotNull(categoryLabel, prepLabel, cookLabel, servingsLabel)
            .filter { it.isNotBlank() }
            .joinToString(" | ")

        /**
         * Formate la liste d'ingrédients extraits en liste à puces ou retourne [emptyText].
         */
        internal fun formatPreviewIngredients(ingredients: List<String>, emptyText: String): String =
            if (ingredients.isNotEmpty()) {
                ingredients.joinToString("\n") { "• $it" }
            } else {
                emptyText
            }

        /**
         * Formate les instructions extraites en étapes numérotées ou retourne [emptyText].
         */
        internal fun formatPreviewInstructions(instructions: List<String>, emptyText: String): String =
            if (instructions.isNotEmpty()) {
                instructions.mapIndexed { index, inst -> "${index + 1}. $inst" }.joinToString("\n\n")
            } else {
                emptyText
            }

        /**
         * Construit l'entité Room [Recipe] à partir d'un [WebRecipeImporter.WebRecipeResult] et des emplacements [locations].
         */
        internal fun buildRecipeEntity(
            result: WebRecipeImporter.WebRecipeResult,
            locations: List<Location>,
            fallbackTitle: String
        ): Recipe {
            val matchedCat = result.category?.let { catName ->
                locations.find { it.name.equals(catName, ignoreCase = true) }
            }
            return Recipe(
                title = result.title?.takeIf { it.isNotBlank() } ?: fallbackTitle,
                instructions = result.instructions.joinToString("\n\n"),
                preparationTimeMinutes = result.prepTimeMinutes?.toIntOrNull(),
                cookingTimeMinutes = result.cookTimeMinutes?.toIntOrNull(),
                servings = result.servings?.toIntOrNull(),
                imageUri = result.imageUrl,
                source = result.sourceUrl,
                locationId = matchedCat?.id
            )
        }
    }

    private lateinit var binding: ActivityImportWebRecipeBinding
    private var lastResult: WebRecipeImporter.WebRecipeResult? = null

    /**
     * Initializes Edge-to-Edge insets, toolbar Up navigation, URL import controls, and share intent handling.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImportWebRecipeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        LogManager.i(TAG, TraceMessages.ImportWebRecipe.SCREEN_OPENED)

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

        configureToolbar(binding.toolbar)

        binding.btnImportUrl.setOnClickListener {
            val url = binding.etRecipeUrl.text.toString().trim()
            if (url.isBlank()) {
                LogManager.w(TAG, TraceMessages.ImportWebRecipe.EMPTY_URL_REJECTED)
                Toast.makeText(this, getString(R.string.import_web_recipe_toast_invalid_url), Toast.LENGTH_SHORT).show()
            } else {
                fetchWebRecipe(url)
            }
        }

        binding.btnSaveRecipe.setOnClickListener {
            saveRecipeToDatabase()
        }

        handleShareIntent()
    }

    private fun handleShareIntent() {
        val extractedUrl = extractSharedUrlFromIntent(intent) ?: return
        LogManager.i(TAG, TraceMessages.ImportWebRecipe.SHARE_INTENT_RECEIVED)
        binding.etRecipeUrl.setText(extractedUrl)
        fetchWebRecipe(extractedUrl)
    }

    private fun fetchWebRecipe(url: String) {
        binding.progressBar.visibility = View.VISIBLE
        binding.scrollPreview.visibility = View.GONE
        LogManager.i(TAG, TraceMessages.ImportWebRecipe.FETCH_STARTED)

        lifecycleScope.launch(mainDispatcher) {
            try {
                val result = withContext(ioDispatcher) {
                    val fetcher = recipeFetcherOverride
                    if (fetcher != null) {
                        fetcher(url)
                    } else {
                        WebRecipeImporter.importFromUrl(url)
                    }
                }
                binding.progressBar.visibility = View.GONE
                if (result.title.orEmpty().isBlank()) {
                    LogManager.w(TAG, TraceMessages.ImportWebRecipe.FETCH_NO_TITLE)
                    Toast.makeText(
                        this@ImportWebRecipeActivity,
                        getString(R.string.import_web_recipe_toast_extract_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    LogManager.i(
                        TAG,
                        TraceMessages.ImportWebRecipe.fetchSucceeded(
                            result.ingredients.size,
                            result.instructions.size
                        )
                    )
                    lastResult = result
                    displayPreview(result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.ImportWebRecipe.FETCH_FAILED,
                    throwable = e,
                    fallbackMessage = TraceMessages.ImportWebRecipe.FETCH_FALLBACK
                )
                binding.progressBar.visibility = View.GONE
                Toast.makeText(
                    this@ImportWebRecipeActivity,
                    getString(R.string.import_web_recipe_toast_extract_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun displayPreview(result: WebRecipeImporter.WebRecipeResult) {
        binding.scrollPreview.visibility = View.VISIBLE
        binding.tvPreviewTitle.text = result.title

        binding.tvPreviewMetadata.text = formatPreviewMetadata(
            categoryLabel = result.category?.let { getString(R.string.import_web_recipe_meta_category, it) },
            prepLabel = result.prepTimeMinutes?.let { getString(R.string.import_web_recipe_meta_prep, it) },
            cookLabel = result.cookTimeMinutes?.let { getString(R.string.import_web_recipe_meta_cook, it) },
            servingsLabel = result.servings?.let { getString(R.string.import_web_recipe_meta_servings, it) }
        )

        val imageUrl = result.imageUrl.orEmpty().trim()
        if (imageUrl.isNotEmpty()) {
            binding.ivRecipeImage.visibility = View.VISIBLE
            binding.ivRecipeImage.load(imageUrl)
        } else {
            binding.ivRecipeImage.visibility = View.GONE
        }

        binding.tvPreviewIngredients.text = formatPreviewIngredients(
            result.ingredients,
            getString(R.string.import_web_recipe_no_ingredients)
        )
        binding.tvPreviewInstructions.text = formatPreviewInstructions(
            result.instructions,
            getString(R.string.import_web_recipe_no_instructions)
        )
    }

    internal fun saveRecipeToDatabase() {
        val result = lastResult ?: return
        val app = application as ChefInventoryApplication

        lifecycleScope.launch(mainDispatcher) {
            try {
                val savedTitle = withContext(ioDispatcher) {
                    val db = AppDatabase.getDatabase(this@ImportWebRecipeActivity)
                    val locations = db.locationDao().getAllSync()
                    val recipe = buildRecipeEntity(
                        result = result,
                        locations = locations,
                        fallbackTitle = getString(R.string.import_web_recipe_default_title)
                    )

                    val recipeId = app.recipeRepository.insertRecipe(recipe)
                    val culinaryUnits = RecipeShoppingBeautifier.loadCulinaryUnits(this@ImportWebRecipeActivity)
                    val recipeIngredients = result.ingredients.flatMap { rawIng ->
                        RecipeShoppingBeautifier.parseToRecipeIngredients(
                            rawLine = rawIng,
                            recipeId = recipeId,
                            context = this@ImportWebRecipeActivity,
                            culinaryUnits = culinaryUnits
                        )
                    }
                    app.recipeRepository.insertRecipeIngredients(recipeIngredients)

                    LogManager.i(TAG, TraceMessages.ImportWebRecipe.recipeSaved(recipeId, recipeIngredients.size))
                    recipe.title
                }
                Toast.makeText(
                    this@ImportWebRecipeActivity,
                    getString(R.string.import_web_recipe_toast_saved, savedTitle),
                    Toast.LENGTH_LONG
                ).show()
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.ImportWebRecipe.SAVE_FAILED,
                    throwable = e,
                    fallbackMessage = TraceMessages.ImportWebRecipe.SAVE_FALLBACK
                )
                Toast.makeText(
                    this@ImportWebRecipeActivity,
                    getString(R.string.import_web_recipe_toast_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    /**
     * Handles toolbar Up navigation.
     *
     * @param item Selected menu item.
     * @return `true` if handled, otherwise delegates to superclass.
     */
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
