package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.MenuItem
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityEditRecipeBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipePriceRating
import com.chefinventory.app.ui.dialog.AddRecipeMissingToShoppingDialog
import com.chefinventory.app.ui.dialog.RecipeIngredientMatchPickerDialog
import com.chefinventory.app.ui.viewmodel.EditRecipeViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.BitmapUtils
import com.chefinventory.app.utils.ImageCaptureUtil
import com.chefinventory.app.utils.OcrIngredientSpannableFormatter
import com.chefinventory.app.utils.OcrTextLine
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.chefinventory.app.utils.RecipeIngredientStockResolver
import com.chefinventory.app.utils.RecipeOcrParser
import com.chefinventory.app.utils.RecipeOcrParserLogger
import com.chefinventory.app.utils.RecipeOcrResult
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import com.chefinventory.app.utils.RecipeShoppingPlanner
import com.chefinventory.app.utils.ResourceHealthChecker
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.chefinventory.app.utils.TextNormalizer
import com.chefinventory.app.utils.TextRecognitionHelper
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Écran de création, consultation et modification d'une recette, incluant la numérisation OCR,
 * l'enrichissement hypertexte des ingrédients avec le statut de stock, et l'ajout aux courses.
 */
class EditRecipeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditRecipeBinding
    private lateinit var imageCaptureUtil: ImageCaptureUtil
    internal lateinit var textRecognitionHelper: TextRecognitionHelper

    internal var currentRecipe: Recipe? = null
    internal var newBitmap: Bitmap? = null
    internal var lastImageUri: Uri? = null
    private var categories: List<Location> = emptyList()
    private var selectedLocationId: Long? = null
    internal var isOcrScanning: Boolean = false

    private val viewModel: EditRecipeViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        handlePickedImageUri(uri)
    }

    internal fun handlePickedImageUri(uri: Uri?) {
        if (uri != null) {
            handleNewImage(uri)
        }
    }

    private val openIngredientLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        onReturnFromIngredientEditor()
    }

    internal fun onReturnFromIngredientEditor() {
        val currentText = binding.etIngredients.text.toString()
        if (currentText.isNotBlank()) {
            refreshIngredientHyperlinks(
                text = currentText,
                requireNotScanning = false
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditRecipeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val recipeId = intent.getLongExtra(EXTRA_RECIPE_ID, -1L)
        selectedLocationId = intent.getLongExtra(EXTRA_LOCATION_ID, -1L).takeIf { it != -1L }
        LogManager.i(TAG, TraceMessages.EditRecipe.screenOpened(recipeId))

        configureToolbar(
            binding.toolbar,
            title = if (recipeId == -1L) {
                getString(R.string.edit_recipe_title_new)
            } else {
                getString(R.string.edit_recipe_title_edit)
            }
        )

        textRecognitionHelper = TextRecognitionHelper(this)
        imageCaptureUtil = ImageCaptureUtil(this) { uri -> handlePickedImageUri(uri) }
        setupCategoryDropdown()
        setupDifficultyDropdown()
        setupPriceRatingDropdown()
        setupSourceWebLink()
        ResourceHealthChecker.check(this)

        if (recipeId != -1L) {
            binding.btnDelete.isVisible = true
            binding.btnAddMissingToShopping.isVisible = true
            viewModel.loadRecipe(recipeId)
            viewModel.recipe.observe(this) { recipe ->
                if (recipe != null) {
                    currentRecipe = recipe
                    selectedLocationId = recipe.locationId
                    updateUI(recipe)
                }
            }
        }

        binding.btnTakePicture.setOnClickListener { imageCaptureUtil.startCamera() }
        binding.btnPickFile.setOnClickListener { imageGallery() }
        binding.btnSave.setOnClickListener { saveRecipe() }
        binding.btnDelete.setOnClickListener { showDeleteConfirmation() }
        binding.btnAddMissingToShopping.setOnClickListener {
            currentRecipe?.let { recipe ->
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = this,
                    recipe = recipe
                )
            }
        }
        binding.ivRecipe.setOnClickListener {
            val uriStr = StarterRecipeSeedLoader.sanitizeImageUri(lastImageUri?.toString())
                ?: StarterRecipeSeedLoader.sanitizeImageUri(currentRecipe?.imageUri)
            if (uriStr != null) {
                LogManager.i(TAG, TraceMessages.EditRecipe.OPENING_FULLSCREEN_PHOTO)
                val recipeTitle = binding.etTitle.text.toString().ifBlank { currentRecipe?.title.orEmpty() }
                val recipeDescription = binding.etInstructions.text.toString().ifBlank { currentRecipe?.instructions.orEmpty() }
                val recipeCategory = binding.actvRecipeCategory.text.toString()
                val recipeNutriScore = binding.etNutriscore.text.toString().ifBlank { currentRecipe?.nutriScore }
                val supplementalParts = buildSupplementalInfo(
                    servings = binding.etServings.text.toString(),
                    kcal = binding.etKcal.text.toString()
                )
                val intent = FullScreenImageActivity.createProductIntent(
                    context = this,
                    imageUri = uriStr,
                    title = recipeTitle,
                    category = recipeCategory,
                    nutriScore = recipeNutriScore,
                    supplementalInfo = supplementalParts,
                    description = recipeDescription
                )
                startActivity(intent)
            }
        }
    }

    private fun imageGallery() {
        pickImage.launch("image/*")
    }

    @Suppress("UsePropertyAccessSyntax")
    private fun setupCategoryDropdown() {
        viewModel.recipeCategories.observe(this) { list ->
            categories = list
            val adapterDropdown = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, list.map { it.name })
            binding.actvRecipeCategory.setAdapter(adapterDropdown)

            selectedLocationId?.let { id ->
                list.find { it.id == id }?.let {
                    binding.actvRecipeCategory.setText(it.name, false)
                }
            }
        }

        binding.actvRecipeCategory.setOnItemClickListener { _, _, position, _ ->
            selectedLocationId = categories[position].id
        }
    }

    @Suppress("UsePropertyAccessSyntax")
    private fun setupDifficultyDropdown() {
        val difficulties = resources.getStringArray(R.array.recipe_difficulties)
        val adapterDropdown = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, difficulties)
        binding.actvDifficulty.setAdapter(adapterDropdown)
    }

    @Suppress("UsePropertyAccessSyntax")
    private fun setupPriceRatingDropdown() {
        val priceRatings = resources.getStringArray(R.array.recipe_price_ratings)
        val adapterDropdown = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, priceRatings)
        binding.actvPriceRating.setAdapter(adapterDropdown)
    }

    private fun setupSourceWebLink() {
        binding.etSource.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateSourceWebLinkState(s?.toString())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun updateSourceWebLinkState(sourceText: String?) {
        val url = extractUrlFromSource(sourceText)
        if (url != null) {
            binding.tilSource.isEndIconVisible = true
            binding.tilSource.setEndIconOnClickListener {
                openWebUrlInBrowser(url)
            }
        } else {
            binding.tilSource.isEndIconVisible = false
            binding.tilSource.setEndIconOnClickListener(null)
        }
    }

    internal fun openWebUrlInBrowser(
        url: String,
        launchIntent: (Intent) -> Unit = ::startActivity
    ) {
        try {
            val chromeIntent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                setPackage("com.android.chrome")
            }
            launchIntent(chromeIntent)
        } catch (_: Exception) {
            try {
                val browserIntent = Intent(Intent.ACTION_VIEW, url.toUri())
                launchIntent(browserIntent)
            } catch (_: Exception) {
                LogManager.w(TAG, TraceMessages.EditRecipe.WEB_BROWSER_UNAVAILABLE)
                Toast.makeText(this, getString(R.string.toast_cannot_open_web_browser), Toast.LENGTH_SHORT).show()
            }
        }
    }

    internal fun handleNewImage(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
            // Permission non-persistable, continue normalement
        }
        lastImageUri = uri
        binding.ivRecipe.isVisible = true
        binding.ivRecipe.load(uri)
        newBitmap = BitmapUtils.getBitmapFromUri(this, uri)
        runOcr()
    }

    internal fun runOcr() {
        val bitmap = newBitmap ?: return
        isOcrScanning = true
        LogManager.i(TAG, TraceMessages.EditRecipe.OCR_STARTED)
        Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_scan_starting), Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(mainDispatcher) {
            try {
                val ocrBitmap = withContext(ioDispatcher) {
                    BitmapUtils.scaleBitmapToMaxDimension(bitmap, 2048)
                }
                val visionText = textRecognitionHelper.recognizeVisionText(ocrBitmap) ?: return@launch
                val app = application as ChefInventoryApplication
                val offTaxonomyNames = withContext(ioDispatcher) {
                    app.getOrLoadTaxonomyCleanNames()
                }
                val visionTextLines2D = mutableListOf<OcrTextLine>()
                visionText.textBlocks.forEach { block ->
                    block.lines.forEach { line ->
                        val box = line.boundingBox
                        val top = box?.top ?: 0
                        val left = box?.left ?: 0
                        val bottom = box?.bottom ?: 0
                        val right = box?.right ?: 0
                        visionTextLines2D.add(
                            OcrTextLine(
                                text = line.text,
                                top = top,
                                left = left,
                                bottom = bottom,
                                right = right,
                                bitmap = ocrBitmap
                            )
                        )
                    }
                }
                val result = RecipeOcrParser.parse(visionText, resources, ocrBitmap, offTaxonomyNames)
                applyOcrResult(result, offTaxonomyNames)
                LogManager.i(TAG, TraceMessages.EditRecipe.OCR_COMPLETED)
                RecipeOcrParserLogger.logTddTestCodeGenerator(result, visionTextLines2D)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.EditRecipe.OCR_FAILED,
                    throwable = e,
                    fallbackMessage = TraceMessages.EditRecipe.OCR_FALLBACK
                )
                Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_scan_failed), Toast.LENGTH_LONG).show()
            } finally {
                isOcrScanning = false
            }
        }
    }

    internal fun applyOcrResult(result: RecipeOcrResult, offTaxonomyNames: List<String>) {
        // Réinitialisation explicite du titre et de la catégorie à chaque nouveau scan pour éviter toute fuite de l'ancienne recette
        binding.etTitle.setText(result.title ?: "")
        selectedLocationId = null
        binding.actvRecipeCategory.setText("", false)

        val catName = result.category.orEmpty().trim()
        if (catName.isNotEmpty()) {
            val matchedCategory = categories.find { cat -> cat.name.equals(catName, ignoreCase = true) }
            if (matchedCategory != null) {
                selectedLocationId = matchedCategory.id
                binding.actvRecipeCategory.setText(matchedCategory.name, false)
            } else {
                binding.actvRecipeCategory.setText(catName, false)
            }
        }
        val ocrIngredientsText = result.ingredients ?: ""
        binding.etIngredients.setText(ocrIngredientsText)
        if (ocrIngredientsText.isNotBlank()) {
            refreshIngredientHyperlinks(
                text = ocrIngredientsText,
                preloadedTaxonomyNames = offTaxonomyNames,
                requireNotScanning = false
            )
        } else {
            binding.tvIngredientStockLegend.isVisible = false
        }
        binding.etInstructions.setText(result.instructions ?: "")
        binding.etWine.setText(result.wine ?: "")
        binding.etSource.setText(result.source ?: "")
        updateSourceWebLinkState(result.source)
        binding.etServings.setText(result.servings ?: "")

        binding.etPrepTime.setText(result.prepTime ?: "")
        binding.etCookTime.setText(result.cookTime ?: "")
        binding.etRestingTime.setText(result.restingTime ?: "")
        binding.etKcal.setText(result.kcalPerServing ?: "")
        if (result.nutriScore == "PENDING") {
            binding.etNutriscore.setText("")
            Toast.makeText(this, getString(R.string.toast_nutriscore_pending), Toast.LENGTH_LONG).show()
        } else {
            binding.etNutriscore.setText(result.nutriScore ?: "")
        }
        binding.actvDifficulty.setText(result.difficulty ?: "", false)
        binding.actvPriceRating.setText(
            mapPriceRatingToDisplay(result.priceRating, resources.getStringArray(R.array.recipe_price_ratings)),
            false
        )
        binding.etNutritionInfo.setText(result.nutritionInfo ?: "")
    }

    private fun Int?.toFieldText(): String = if (this != null) toString() else ""

    internal fun updateUI(recipe: Recipe) {
        val priceRatings = resources.getStringArray(R.array.recipe_price_ratings)
        binding.etTitle.setText(recipe.title)
        binding.etInstructions.setText(formatInstructionsForDisplay(recipe.instructions))
        binding.etPrepTime.setText(recipe.preparationTimeMinutes.toFieldText())
        binding.etCookTime.setText(recipe.cookingTimeMinutes.toFieldText())
        binding.etRestingTime.setText(recipe.restingTimeMinutes.toFieldText())
        binding.etServings.setText(recipe.servings.toFieldText())
        binding.etWine.setText(recipe.wineRecommendation ?: "")
        binding.etSource.setText(recipe.source ?: "")
        updateSourceWebLinkState(recipe.source)
        binding.etKcal.setText(recipe.kcalPerServing.toFieldText())
        binding.etNutriscore.setText(recipe.nutriScore ?: "")
        binding.actvDifficulty.setText(recipe.difficulty ?: "", false)
        binding.actvPriceRating.setText(mapPriceRatingToDisplay(recipe.priceRating, priceRatings), false)
        binding.etNutritionInfo.setText(recipe.nutritionInfo ?: "")

        val cleanImageUri = StarterRecipeSeedLoader.sanitizeImageUri(recipe.imageUri)
        if (cleanImageUri != null) {
            try {
                val uri = cleanImageUri.toUri()
                lastImageUri = uri
                binding.ivRecipe.isVisible = true
                binding.ivRecipe.load(uri) {
                    listener(
                        onError = { _, result ->
                            LogManager.e(
                                tag = TAG,
                                prefix = TraceMessages.EditRecipe.IMAGE_LOAD_FAILED,
                                throwable = result.throwable,
                                fallbackMessage = TraceMessages.EditRecipe.IMAGE_LOAD_FAILED
                            )
                            binding.ivRecipe.isVisible = false
                            if (!isRemoteHttpUri(uri.scheme)) {
                                Toast.makeText(
                                    this@EditRecipeActivity,
                                    getString(R.string.toast_recipe_image_permission_denied),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                }
                lifecycleScope.launch(mainDispatcher) {
                    try {
                        newBitmap = withContext(ioDispatcher) {
                            BitmapUtils.getBitmapFromUri(this@EditRecipeActivity, uri)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        LogManager.e(
                            tag = TAG,
                            prefix = TraceMessages.EditRecipe.IMAGE_DECODE_FAILED,
                            throwable = e,
                            fallbackMessage = TraceMessages.EditRecipe.IMAGE_DECODE_FALLBACK
                        )
                        Toast.makeText(
                            this@EditRecipeActivity,
                            getString(R.string.toast_recipe_image_permission_denied),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.EditRecipe.IMAGE_URI_ACCESS_FAILED,
                    throwable = e,
                    fallbackMessage = TraceMessages.EditRecipe.IMAGE_URI_ACCESS_FALLBACK
                )
                Toast.makeText(
                    this@EditRecipeActivity,
                    getString(R.string.toast_recipe_image_permission_denied),
                    Toast.LENGTH_LONG
                ).show()
            }
        } else {
            lastImageUri = null
            binding.ivRecipe.isVisible = false
        }

        viewModel.getIngredientsForRecipe(recipe.id).observe(this) { ingredients ->
            if (!isOcrScanning) {
                val text = ingredients.joinToString("\n") { formatIngredientForDisplay(it) }
                // Affichage immédiat du texte brut (0 ms d'attente) avant l'enrichissement hypertexte
                binding.etIngredients.setText(text)
                if (text.isBlank()) {
                    binding.tvIngredientStockLegend.isVisible = false
                    return@observe
                }
                refreshIngredientHyperlinks(
                    text = text,
                    requireNotScanning = true
                )
            }
        }
    }

    /**
     * Enrichit [text] avec les liens cliquables colorés selon l'état réel du garde-manger (Option A)
     * et branche le routage intelligent [RecipeIngredientMatchPickerDialog] (`D3b`) via [openIngredientLauncher]
     * pour rafraîchir automatiquement les couleurs au retour d'[EditIngredientActivity].
     *
     * @param text Texte brut des ingrédients actuellement affiché dans `etIngredients`.
     * @param preloadedTaxonomyNames Liste de noms taxonomiques déjà chargée (évite un aller-retour redondant).
     * @param requireNotScanning Si `true`, annule l'application si un scan OCR a démarré entre-temps.
     */
    internal fun refreshIngredientHyperlinks(
        text: String,
        preloadedTaxonomyNames: List<String>? = null,
        requireNotScanning: Boolean = false
    ) {
        lifecycleScope.launch(mainDispatcher) {
            val app = application as ChefInventoryApplication
            val (offTaxonomyNames, canonicalResolver, pantryIngredients) = withContext(ioDispatcher) {
                val names = preloadedTaxonomyNames ?: app.getOrLoadTaxonomyCleanNames()
                val resolver = app.getOrLoadCanonicalResolver()
                val pantry = try {
                    app.database.ingredientDao().getAllSync()
                } catch (_: Exception) {
                    emptyList()
                }
                Triple(names, resolver, pantry)
            }
            val formattedSpannable = withContext(defaultDispatcher) {
                val vocabulary = OcrVocabularyLoader.loadFromContext(this@EditRecipeActivity)
                val stockResolver = RecipeIngredientStockResolver(
                    pantryIngredients = pantryIngredients,
                    canonicalResolver = canonicalResolver,
                    vocabulary = vocabulary
                )
                OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
                    context = this@EditRecipeActivity,
                    fullText = text,
                    vocabulary = vocabulary,
                    offTaxonomyList = offTaxonomyNames,
                    stockResolver = stockResolver,
                    onIngredientMatchClick = { word, match, rawLine ->
                        val recipeForShopping = currentRecipe
                        val onAddCallback: ((Ingredient?) -> Unit)? =
                            if (recipeForShopping != null) {
                                { chosen ->
                                    addClickedIngredientToShoppingList(
                                        recipe = recipeForShopping,
                                        rawLine = rawLine,
                                        targetWord = word,
                                        chosenIngredient = chosen
                                    )
                                }
                            } else {
                                null
                            }
                        RecipeIngredientMatchPickerDialog.handleIngredientClick(
                            context = this@EditRecipeActivity,
                            targetWord = word,
                            match = match,
                            suggestedNameForNew = stockResolver.buildSuggestedName(word, null),
                            onAddToShoppingList = onAddCallback,
                            launchIntent = { intent -> openIngredientLauncher.launch(intent) }
                        )
                    }
                )
            }
            if ((!requireNotScanning || !isOcrScanning) && binding.etIngredients.text.toString() == text) {
                applyFormattedIngredientsToUi(formattedSpannable)
            }
        }
    }

    /**
     * Ajoute un ingrédient « À acheter » cliqué directement dans la fiche recette vers `recipe_shopping_items`,
     * avec garde anti-doublon `PERMANENT` (déjà en réassort stock) et déduplication par recette.
     */
    internal fun addClickedIngredientToShoppingList(
        recipe: Recipe,
        rawLine: String,
        targetWord: String,
        chosenIngredient: Ingredient?
    ) {
        lifecycleScope.launch {
            val app = application as ChefInventoryApplication
            val result = withContext(Dispatchers.IO) {
                val dao = app.database.recipeShoppingItemDao()
                val existing = dao.getByRecipeId(recipe.id)
                val prepared = RecipeShoppingPlanner.buildSingleItemToInsert(
                    recipe = recipe,
                    rawLine = rawLine,
                    fallbackWord = targetWord,
                    chosenIngredient = chosenIngredient,
                    existingForRecipe = existing
                )
                if (prepared is RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert) {
                    dao.insertAll(listOf(prepared.item))
                }
                prepared
            }
            when (result) {
                is RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert -> {
                    LogManager.i(TAG, TraceMessages.EditRecipe.singleIngredientShoppingResult("ADDED"))
                    Toast.makeText(
                        this@EditRecipeActivity,
                        getString(R.string.toast_single_ingredient_added_to_shopping, result.item.ingredientName),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInPermanentRestock -> {
                    LogManager.i(TAG, TraceMessages.EditRecipe.singleIngredientShoppingResult("ALREADY_RESTOCK"))
                    Toast.makeText(
                        this@EditRecipeActivity,
                        getString(R.string.toast_single_ingredient_already_in_restock, result.ingredient.name),
                        Toast.LENGTH_LONG
                    ).show()
                }
                RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInRecipeShoppingList -> {
                    LogManager.i(TAG, TraceMessages.EditRecipe.singleIngredientShoppingResult("ALREADY_LISTED"))
                    Toast.makeText(
                        this@EditRecipeActivity,
                        R.string.toast_recipe_already_on_shopping,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    /**
     * Applique le [CharSequence] formaté dans `etIngredients` tout en préservant
     * la sélection du curseur et en affichant la légende colorée Option A.
     */
    internal fun applyFormattedIngredientsToUi(formattedSpannable: CharSequence) {
        val selStart = binding.etIngredients.selectionStart
        val selEnd = binding.etIngredients.selectionEnd
        binding.etIngredients.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        binding.etIngredients.setText(formattedSpannable)
        if (selStart in 0..formattedSpannable.length && selEnd in 0..formattedSpannable.length) {
            binding.etIngredients.setSelection(selStart, selEnd)
        }
        binding.tvIngredientStockLegend.text = OcrIngredientSpannableFormatter.buildStockLegend(this)
        binding.tvIngredientStockLegend.isVisible = formattedSpannable.isNotBlank()
    }

    internal fun saveRecipe(
        onSaveToDb: (Recipe, List<RecipeIngredient>, Boolean) -> Unit = { recipe, ingredients, isNew ->
            if (isNew) {
                viewModel.insert(recipe, ingredients)
            } else {
                viewModel.update(recipe, ingredients)
            }
        }
    ) {
        val title = binding.etTitle.text.toString()
        if (title.isBlank()) {
            LogManager.w(TAG, TraceMessages.EditRecipe.SAVE_TITLE_BLANK)
            Toast.makeText(this, getString(R.string.toast_recipe_title_required), Toast.LENGTH_SHORT).show()
            return
        }

        val priceRatings = resources.getStringArray(R.array.recipe_price_ratings)
        lifecycleScope.launch(mainDispatcher) {
            binding.btnSave.isEnabled = false
            try {
                val (isNew, ingredientCount) = withContext(ioDispatcher) {
                    val fallbackImageUri = StarterRecipeSeedLoader.sanitizeImageUri(lastImageUri?.toString())
                        ?: StarterRecipeSeedLoader.sanitizeImageUri(currentRecipe?.imageUri)
                    val bitmapToSave = newBitmap
                    val savedImageUriStr = if (bitmapToSave != null) {
                        try {
                            val fileName = "recipe_${System.currentTimeMillis()}.jpg"
                            val internalUri = BitmapUtils.saveBitmapToInternalStorage(
                                this@EditRecipeActivity,
                                bitmapToSave,
                                fileName
                            )
                            internalUri.toString()
                        } catch (e: Exception) {
                            LogManager.e(
                                tag = TAG,
                                prefix = TraceMessages.EditRecipe.IMAGE_SAVE_FAILED,
                                throwable = e,
                                fallbackMessage = TraceMessages.EditRecipe.IMAGE_SAVE_FALLBACK
                            )
                            fallbackImageUri
                        }
                    } else {
                        fallbackImageUri
                    }

                    val recipe = (currentRecipe ?: Recipe(title = "")).copy(
                        title = title,
                        instructions = binding.etInstructions.text.toString(),
                        preparationTimeMinutes = binding.etPrepTime.text.toString().toIntOrNull(),
                        cookingTimeMinutes = binding.etCookTime.text.toString().toIntOrNull(),
                        restingTimeMinutes = binding.etRestingTime.text.toString().toIntOrNull(),
                        servings = binding.etServings.text.toString().toIntOrNull(),
                        kcalPerServing = binding.etKcal.text.toString().toIntOrNull(),
                        difficulty = binding.actvDifficulty.text.toString().takeIf { it.isNotBlank() },
                        priceRating = mapDisplayToPriceRating(binding.actvPriceRating.text.toString(), priceRatings),
                        wineRecommendation = binding.etWine.text.toString(),
                        source = binding.etSource.text.toString(),
                        nutritionInfo = binding.etNutritionInfo.text.toString().takeIf { it.isNotBlank() },
                        nutriScore = binding.etNutriscore.text.toString().takeIf { it.isNotBlank() },
                        locationId = selectedLocationId,
                        imageUri = savedImageUriStr,
                        updatedAt = System.currentTimeMillis()
                    )

                    val ingredients = parseIngredientsFromText(binding.etIngredients.text.toString(), recipe.id)
                    val creating = recipe.id == 0L
                    onSaveToDb(recipe, ingredients, creating)
                    creating to ingredients.size
                }
                LogManager.i(TAG, TraceMessages.EditRecipe.recipeSaved(isNew, ingredientCount))
                Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_recipe_saved), Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.EditRecipe.SAVE_FAILED,
                    throwable = e,
                    fallbackMessage = TraceMessages.EditRecipe.SAVE_FALLBACK
                )
                Toast.makeText(
                    this@EditRecipeActivity,
                    getString(R.string.toast_recipe_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
                binding.btnSave.isEnabled = true
            }
        }
    }

    internal fun parseIngredientsFromText(text: String, recipeId: Long): List<RecipeIngredient> {
        val culinaryUnits = RecipeShoppingBeautifier.loadCulinaryUnits(this)
        return text.lines()
            .filter { it.isNotBlank() }
            .flatMap { line ->
                RecipeShoppingBeautifier.parseToRecipeIngredients(line, recipeId, this, culinaryUnits)
            }
    }

    private fun showDeleteConfirmation() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_delete_recipe_title)
            .setMessage(R.string.dialog_delete_recipe_message)
            .setPositiveButton(R.string.supprimer) { _, _ ->
                currentRecipe?.let {
                    LogManager.i(TAG, TraceMessages.EditRecipe.recipeDeleted(it.id))
                    viewModel.delete(it)
                    finish()
                }
            }
            .setNegativeButton(R.string.annuler, null)
            .show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "EditRecipe"
        private val SOURCE_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

        internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        internal var defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
        internal var mainDispatcher: CoroutineDispatcher = Dispatchers.Main

        internal fun resetTestHooks() {
            ioDispatcher = Dispatchers.IO
            defaultDispatcher = Dispatchers.Default
            mainDispatcher = Dispatchers.Main
        }

        const val EXTRA_RECIPE_ID: String = "recipe_id"
        const val EXTRA_LOCATION_ID: String = "location_id"

        /**
         * Construit un [Intent] explicite vers [EditRecipeActivity] (création ou édition).
         */
        fun createIntent(
            context: Context,
            recipeId: Long? = null,
            locationId: Long? = null
        ): Intent = Intent(context, EditRecipeActivity::class.java).apply {
            if (recipeId != null) {
                putExtra(EXTRA_RECIPE_ID, recipeId)
            }
            if (locationId != null) {
                putExtra(EXTRA_LOCATION_ID, locationId)
            }
        }

        /**
         * Convertit un code ou alias legacy de coût via [RecipePriceRating] en libellé localisé.
         */
        internal fun mapPriceRatingToDisplay(codeOrName: String?, ratings: Array<String>): String {
            if (codeOrName.isNullOrBlank()) return ""
            val displayIndex = RecipePriceRating.toDisplayIndex(codeOrName) ?: return codeOrName
            return if (displayIndex < ratings.size) ratings[displayIndex] else ""
        }

        /**
         * Convertit un libellé de coût sélectionné en code canonique ([RecipePriceRating]) ou valeur brute.
         */
        internal fun mapDisplayToPriceRating(displayText: String?, ratings: Array<String>): String? {
            if (displayText.isNullOrBlank()) return null
            val clean = displayText.trim()
            val idx = ratings.indexOfFirst { it.equals(clean, ignoreCase = true) }
            return RecipePriceRating.fromDisplayIndex(idx) ?: clean
        }

        /**
         * Formate la ligne secondaire (`portions • kcal`) pour l'affichage photo plein écran.
         */
        internal fun buildSupplementalInfo(servings: String?, kcal: String?): String? {
            val cleanServings = servings?.trim().orEmpty()
            val cleanKcal = kcal?.trim().orEmpty()
            return buildList {
                if (cleanServings.isNotEmpty()) add(cleanServings)
                if (cleanKcal.isNotEmpty()) add("$cleanKcal kcal")
            }.joinToString(" • ").ifEmpty { null }
        }

        /**
         * Indique si le schéma d'URI correspond à une ressource HTTP(S) distante.
         */
        internal fun isRemoteHttpUri(scheme: String?): Boolean =
            scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)

        /**
         * Harmonise un texte d'instructions issu de la base Room (y compris legacy) ligne par ligne
         * via [RecipeShoppingBeautifier.beautifyWikiText] (`cuiller(s)` → `cuillère(s)`, `oeuf(s)` → `œuf(s)`,
         * suppression des `...`/`…` terminaux).
         */
        internal fun formatInstructionsForDisplay(rawInstructions: String?): String {
            if (rawInstructions.isNullOrEmpty()) return ""
            return rawInstructions.lines()
                .joinToString("\n") { line -> RecipeShoppingBeautifier.beautifyWikiText(line) }
        }

        /**
         * Formate un [RecipeIngredient] issu de Room pour affichage dans l'éditeur en appliquant
         * [RecipeShoppingBeautifier.beautifyWikiText] afin d'harmoniser aussi les données legacy.
         */
        internal fun formatIngredientForDisplay(ingredient: RecipeIngredient): String {
            val beautified = RecipeShoppingBeautifier.beautifyRecipeIngredient(ingredient)
            val qtyVal = beautified.quantityRequired
            val qty = if (qtyVal == null) {
                ""
            } else if (qtyVal % 1.0 == 0.0) {
                qtyVal.toInt().toString()
            } else {
                qtyVal.toString()
            }
            val unitAndName = RecipeShoppingBeautifier.formatUnitAndIngredient(beautified.unit, beautified.ingredientName)
            val cleanInfo = beautified.supplementalInfo.orEmpty().trim()
            val info = if (cleanInfo.isNotEmpty()) " ($cleanInfo)" else ""
            val rawLine = "$qty $unitAndName$info".replace(TextNormalizer.MULTI_SPACES, " ").trim()
            return RecipeShoppingBeautifier.beautifyWikiText(rawLine)
        }

        fun extractUrlFromSource(sourceText: String?): String? {
            if (sourceText.isNullOrBlank()) {
                return null
            }
            return SOURCE_URL_REGEX.find(sourceText.trim())?.value
        }
    }
}
