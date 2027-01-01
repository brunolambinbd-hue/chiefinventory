package com.chefinventory.app.ui.actvity

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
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
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.utils.ResourceHealthChecker
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.ui.viewmodel.EditRecipeViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.BitmapUtils
import com.chefinventory.app.utils.ImageCaptureUtil
import com.chefinventory.app.utils.OcrIngredientSpannableFormatter
import com.chefinventory.app.utils.OcrTextLine
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.chefinventory.app.ui.dialog.RecipeIngredientMatchPickerDialog
import com.chefinventory.app.utils.RecipeIngredientStockResolver
import com.chefinventory.app.utils.RecipeOcrParser
import com.chefinventory.app.utils.RecipeOcrParserLogger
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.chefinventory.app.utils.TextRecognitionHelper
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditRecipeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditRecipeBinding
    private lateinit var imageCaptureUtil: ImageCaptureUtil
    private lateinit var textRecognitionHelper: TextRecognitionHelper
    
    private var currentRecipe: Recipe? = null
    private var newBitmap: Bitmap? = null
    private var lastImageUri: Uri? = null
    private var categories: List<Location> = emptyList()
    private var selectedLocationId: Long? = null
    private var isOcrScanning = false

    private val viewModel: EditRecipeViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            handleNewImage(uri)
        }
    }

    private val openIngredientLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val currentText = binding.etIngredients.text?.toString().orEmpty()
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

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = if (recipeId == -1L) getString(R.string.edit_recipe_title_new) else getString(R.string.edit_recipe_title_edit)

        textRecognitionHelper = TextRecognitionHelper(this)
        imageCaptureUtil = ImageCaptureUtil(this) { uri ->
            if (uri != null) handleNewImage(uri)
        }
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
                com.chefinventory.app.ui.dialog.AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = this,
                    recipe = recipe
                )
            }
        }
        binding.ivRecipe.setOnClickListener {
            val uriStr = StarterRecipeSeedLoader.sanitizeImageUri(lastImageUri?.toString())
                ?: StarterRecipeSeedLoader.sanitizeImageUri(currentRecipe?.imageUri)
            if (uriStr != null) {
                val recipeTitle = binding.etTitle.text.toString().ifBlank { currentRecipe?.title ?: "" }
                val recipeDescription = binding.etInstructions.text.toString().ifBlank { currentRecipe?.instructions ?: "" }
                val recipeCategory = binding.actvRecipeCategory.text?.toString()
                val recipeNutriScore = binding.etNutriscore.text?.toString()?.ifBlank { currentRecipe?.nutriScore }
                val servings = binding.etServings.text?.toString()?.trim().orEmpty()
                val kcal = binding.etKcal.text?.toString()?.trim().orEmpty()
                val supplementalParts = buildList {
                    if (servings.isNotEmpty()) add(servings)
                    if (kcal.isNotEmpty()) add("$kcal kcal")
                }.joinToString(" • ").ifEmpty { null }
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

    private fun mapPriceRatingToDisplay(codeOrName: String?): String {
        if (codeOrName.isNullOrBlank()) return ""
        val ratings = resources.getStringArray(R.array.recipe_price_ratings)
        return when (codeOrName.trim()) {
            "1", "Éco", "Eco", "Bon marché" -> ratings.getOrElse(0) { "" }
            "2", "Moyen", "Medium", "Coût moyen" -> ratings.getOrElse(1) { "" }
            "3", "Cher", "High", "Assez cher" -> ratings.getOrElse(2) { "" }
            else -> codeOrName
        }
    }

    private fun mapDisplayToPriceRating(displayText: String?): String? {
        if (displayText.isNullOrBlank()) return null
        val ratings = resources.getStringArray(R.array.recipe_price_ratings)
        val idx = ratings.indexOfFirst { it.equals(displayText.trim(), ignoreCase = true) }
        return when (idx) {
            0 -> "1"
            1 -> "2"
            2 -> "3"
            else -> displayText.trim()
        }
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

    private fun openWebUrlInBrowser(url: String) {
        try {
            val chromeIntent = Intent(Intent.ACTION_VIEW, url.toUri()).apply {
                setPackage("com.android.chrome")
            }
            startActivity(chromeIntent)
        } catch (_: Exception) {
            try {
                val browserIntent = Intent(Intent.ACTION_VIEW, url.toUri())
                startActivity(browserIntent)
            } catch (_: Exception) {
                Toast.makeText(this, getString(R.string.toast_cannot_open_web_browser), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun handleNewImage(uri: Uri) {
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

    private fun runOcr() {
        val bitmap = newBitmap ?: return
        isOcrScanning = true
        Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_scan_starting), Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            try {
                val ocrBitmap = withContext(Dispatchers.IO) {
                    BitmapUtils.scaleBitmapToMaxDimension(bitmap, 2048)
                }
                val visionText = textRecognitionHelper.recognizeVisionText(ocrBitmap) ?: return@launch
                val app = application as ChefInventoryApplication
                val offTaxonomyNames = withContext(Dispatchers.IO) {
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
                        visionTextLines2D.add(OcrTextLine(text = line.text, top = top, left = left, bottom = bottom, right = right, bitmap = ocrBitmap))
                    }
                }
                val result = RecipeOcrParser.parse(visionText, resources, ocrBitmap, offTaxonomyNames)
                
                // Réinitialisation explicite du titre et de la catégorie à chaque nouveau scan pour éviter toute fuite de l'ancienne recette
                binding.etTitle.setText(result.title ?: "")
                selectedLocationId = null
                binding.actvRecipeCategory.setText("", false)

                result.category?.takeIf { it.isNotBlank() }?.let { catName ->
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
                    Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_nutriscore_pending), Toast.LENGTH_LONG).show()
                } else {
                    binding.etNutriscore.setText(result.nutriScore ?: "")
                }
                binding.actvDifficulty.setText(result.difficulty ?: "", false)
                binding.actvPriceRating.setText(mapPriceRatingToDisplay(result.priceRating), false)
                binding.etNutritionInfo.setText(result.nutritionInfo ?: "")
                android.util.Log.d("OcrSpannableFormatter", "📌 [AFFICHAGE ÉCRAN EFFECTUÉ] Ingrédients injectés dans l'IHM")
                RecipeOcrParserLogger.logTddTestCodeGenerator(result, visionTextLines2D)
            } catch (e: Exception) {
                Log.e("EditRecipe", "OCR failed", e)
                val stackTrace = e.stackTraceToString()
                val fullReport = "📷 ERREUR DE NUMÉRISATION OCR :\nL'analyse de l'image a rencontré un problème (image invalide, mémoire saturée ou erreur de lecture).\n\n--- DÉTAILS TECHNIQUES ---\n$stackTrace"
                val crashIntent = Intent(this@EditRecipeActivity, CrashActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(CrashActivity.EXTRA_CRASH_INFO, fullReport)
                }
                startActivity(crashIntent)
            }
        }
    }

    private fun updateUI(recipe: Recipe) {
        binding.etTitle.setText(recipe.title)
        binding.etInstructions.setText(formatInstructionsForDisplay(recipe.instructions))
        binding.etPrepTime.setText(recipe.preparationTimeMinutes?.toString() ?: "")
        binding.etCookTime.setText(recipe.cookingTimeMinutes?.toString() ?: "")
        binding.etRestingTime.setText(recipe.restingTimeMinutes?.toString() ?: "")
        binding.etServings.setText(recipe.servings?.toString() ?: "")
        binding.etWine.setText(recipe.wineRecommendation ?: "")
        binding.etSource.setText(recipe.source ?: "")
        updateSourceWebLinkState(recipe.source)
        binding.etKcal.setText(recipe.kcalPerServing?.toString() ?: "")
        binding.etNutriscore.setText(recipe.nutriScore ?: "")
        binding.actvDifficulty.setText(recipe.difficulty ?: "", false)
        binding.actvPriceRating.setText(mapPriceRatingToDisplay(recipe.priceRating), false)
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
                            LogManager.e("EditRecipe", "Failed to load recipe image: ${result.throwable.message}")
                            binding.ivRecipe.isVisible = false
                            val isRemoteUrl = uri.scheme.equals("http", ignoreCase = true) ||
                                uri.scheme.equals("https", ignoreCase = true)
                            if (!isRemoteUrl) {
                                Toast.makeText(
                                    this@EditRecipeActivity,
                                    getString(R.string.toast_recipe_image_permission_denied),
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                }
                lifecycleScope.launch {
                    try {
                        newBitmap = withContext(Dispatchers.IO) {
                            BitmapUtils.getBitmapFromUri(this@EditRecipeActivity, uri)
                        }
                    } catch (e: Exception) {
                        LogManager.e("EditRecipe", "Failed to decode bitmap from URI: $uri", e)
                        Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_recipe_image_permission_denied), Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                LogManager.e("EditRecipe", "SecurityException or error accessing image URI: $cleanImageUri", e)
                Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_recipe_image_permission_denied), Toast.LENGTH_LONG).show()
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
        lifecycleScope.launch {
            val app = application as ChefInventoryApplication
            val (offTaxonomyNames, canonicalResolver, pantryIngredients) = withContext(Dispatchers.IO) {
                val names = preloadedTaxonomyNames ?: app.getOrLoadTaxonomyCleanNames()
                val resolver = app.getOrLoadCanonicalResolver()
                val pantry = try {
                    app.database.ingredientDao().getAllSync()
                } catch (_: Exception) {
                    emptyList()
                }
                Triple(names, resolver, pantry)
            }
            val vocabulary = withContext(Dispatchers.Default) {
                OcrVocabularyLoader.loadFromContext(this@EditRecipeActivity)
            }
            val stockResolver = withContext(Dispatchers.Default) {
                RecipeIngredientStockResolver(
                    pantryIngredients = pantryIngredients,
                    canonicalResolver = canonicalResolver,
                    vocabulary = vocabulary
                )
            }
            val formattedSpannable = withContext(Dispatchers.Default) {
                OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
                    context = this@EditRecipeActivity,
                    fullText = text,
                    vocabulary = vocabulary,
                    offTaxonomyList = offTaxonomyNames,
                    stockResolver = stockResolver,
                    onIngredientMatchClick = { word, match, rawLine ->
                        val recipeForShopping = currentRecipe
                        val onAddCallback: ((com.chefinventory.app.model.Ingredient?) -> Unit)? =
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
            if ((!requireNotScanning || !isOcrScanning) && binding.etIngredients.text?.toString() == text) {
                applyFormattedIngredientsToUi(formattedSpannable)
            }
        }
    }

    /**
     * Ajoute un ingrédient « À acheter » cliqué directement dans la fiche recette vers `recipe_shopping_items`,
     * avec garde anti-doublon `PERMANENT` (déjà en réassort stock) et déduplication par recette.
     */
    private fun addClickedIngredientToShoppingList(
        recipe: Recipe,
        rawLine: String,
        targetWord: String,
        chosenIngredient: com.chefinventory.app.model.Ingredient?
    ) {
        lifecycleScope.launch {
            val app = application as ChefInventoryApplication
            val result = withContext(Dispatchers.IO) {
                val dao = app.database.recipeShoppingItemDao()
                val existing = dao.getByRecipeId(recipe.id)
                val prepared = com.chefinventory.app.utils.RecipeShoppingPlanner.buildSingleItemToInsert(
                    recipe = recipe,
                    rawLine = rawLine,
                    fallbackWord = targetWord,
                    chosenIngredient = chosenIngredient,
                    existingForRecipe = existing
                )
                if (prepared is com.chefinventory.app.utils.RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert) {
                    dao.insertAll(listOf(prepared.item))
                }
                prepared
            }
            when (result) {
                is com.chefinventory.app.utils.RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert -> {
                    Toast.makeText(
                        this@EditRecipeActivity,
                        getString(R.string.toast_single_ingredient_added_to_shopping, result.item.ingredientName),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                is com.chefinventory.app.utils.RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInPermanentRestock -> {
                    Toast.makeText(
                        this@EditRecipeActivity,
                        getString(R.string.toast_single_ingredient_already_in_restock, result.ingredient.name),
                        Toast.LENGTH_LONG
                    ).show()
                }
                com.chefinventory.app.utils.RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInRecipeShoppingList -> {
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

    private fun saveRecipe() {
        val title = binding.etTitle.text.toString()
        if (title.isBlank()) {
            Toast.makeText(this, getString(R.string.toast_recipe_title_required), Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            binding.btnSave.isEnabled = false
            try {
                withContext(Dispatchers.IO) {
                    val fallbackImageUri = StarterRecipeSeedLoader.sanitizeImageUri(lastImageUri?.toString())
                        ?: StarterRecipeSeedLoader.sanitizeImageUri(currentRecipe?.imageUri)
                    val savedImageUriStr = if (newBitmap != null) {
                        try {
                            val fileName = "recipe_${System.currentTimeMillis()}.jpg"
                            val internalUri = BitmapUtils.saveBitmapToInternalStorage(this@EditRecipeActivity, newBitmap!!, fileName)
                            internalUri.toString()
                        } catch (e: Exception) {
                            LogManager.e("EditRecipe", "Failed to save image to internal storage", e)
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
                        priceRating = mapDisplayToPriceRating(binding.actvPriceRating.text.toString()),
                        wineRecommendation = binding.etWine.text.toString(),
                        source = binding.etSource.text.toString(),
                        nutritionInfo = binding.etNutritionInfo.text.toString().takeIf { it.isNotBlank() },
                        nutriScore = binding.etNutriscore.text.toString().takeIf { it.isNotBlank() },
                        locationId = selectedLocationId,
                        imageUri = savedImageUriStr,
                        updatedAt = System.currentTimeMillis()
                    )

                    val ingredients = parseIngredientsFromText(binding.etIngredients.text.toString(), recipe.id)

                    if (recipe.id == 0L) {
                        viewModel.insert(recipe, ingredients)
                    } else {
                        viewModel.update(recipe, ingredients)
                    }
                }
                Toast.makeText(this@EditRecipeActivity, getString(R.string.toast_recipe_saved), Toast.LENGTH_SHORT).show()
                finish()
            } catch (e: Exception) {
                LogManager.e("EditRecipe", "Error saving recipe", e)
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
                    viewModel.delete(it)
                    finish()
                }
            }
            .setNegativeButton(R.string.annuler, null)
            .show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        const val EXTRA_RECIPE_ID: String = "recipe_id"
        const val EXTRA_LOCATION_ID: String = "location_id"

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
            val qty = beautified.quantityRequired?.let { q ->
                if (q % 1.0 == 0.0) q.toInt().toString() else q.toString()
            } ?: ""
            val unitAndName = RecipeShoppingBeautifier.formatUnitAndIngredient(beautified.unit, beautified.ingredientName)
            val info = beautified.supplementalInfo?.takeIf { i -> i.isNotBlank() }?.let { i -> " ($i)" } ?: ""
            val rawLine = "$qty $unitAndName$info".replace(Regex("\\s+"), " ").trim()
            return RecipeShoppingBeautifier.beautifyWikiText(rawLine)
        }

        fun extractUrlFromSource(sourceText: String?): String? {
            if (sourceText.isNullOrBlank()) {
                return null
            }

            val trimmed = sourceText.trim()
            val regex = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
            val match = regex.find(trimmed)
            return match?.value
        }
    }
}
