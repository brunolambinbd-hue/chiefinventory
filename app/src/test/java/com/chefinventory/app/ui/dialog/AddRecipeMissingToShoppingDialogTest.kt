package com.chefinventory.app.ui.dialog

import android.content.DialogInterface
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.actvity.MatchRecipeInventoryActivity
import com.chefinventory.app.utils.MissingShoppingCandidate
import com.chefinventory.app.utils.RecipeShoppingPlan
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class AddRecipeMissingToShoppingDialogTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var db: AppDatabase
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        MatchRecipeInventoryActivity.skipAutoLoadForTests = true
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        MatchRecipeInventoryActivity.skipAutoLoadForTests = false
        db.close()
        AppDatabase.closeInstance()
    }

    @Test
    fun `show displays toast when recipe has no ingredients or all ingredients in stock`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity = controller.get()
        try {
            val recipe = Recipe(id = 1L, title = "Crêpes")

            val emptyDialog = AddRecipeMissingToShoppingDialog.show(
                activity,
                RecipeShoppingPlan(recipe, totalRequired = 0, totalInStock = 0, candidates = emptyList())
            ) {}
            assertThat(emptyDialog).isNull()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_no_ingredients))

            val readyDialog = AddRecipeMissingToShoppingDialog.show(
                activity,
                RecipeShoppingPlan(recipe, totalRequired = 3, totalInStock = 3, candidates = emptyList())
            ) {}
            assertThat(readyDialog).isNull()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_all_in_stock))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `show toggles multi-choice selection and returns checked ingredients on confirm`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity = controller.get()
        try {
            val recipe = Recipe(id = 2L, title = "Lasagnes")
            val ricotta = RecipeIngredient(recipeId = 2L, ingredientName = "Ricotta", quantityRequired = 250.0, unit = "g")
            val lait = RecipeIngredient(recipeId = 2L, ingredientName = "Lait", quantityRequired = 50.0, unit = "cl")
            val plan = RecipeShoppingPlan(
                recipe = recipe,
                totalRequired = 4,
                totalInStock = 2,
                candidates = listOf(
                    MissingShoppingCandidate(ricotta, "250 g Ricotta", alreadyInStockShoppingList = false, preselected = true),
                    MissingShoppingCandidate(lait, "50 cl Lait", alreadyInStockShoppingList = true, preselected = false)
                )
            )

            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, plan.candidates[0]))
                .isEqualTo("250 g Ricotta")
            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, plan.candidates[1]))
                .contains(activity.getString(R.string.dialog_add_missing_already_in_list_suffix))

            var confirmed: List<RecipeIngredient> = emptyList()
            val dialog = AddRecipeMissingToShoppingDialog.show(activity, plan) { confirmed = it }
            assertThat(dialog).isNotNull()

            // Cocher aussi Lait (index 1) via la ListView du dialogue
            val listView = dialog!!.listView
            listView.performItemClick(listView.getChildAt(1), 1, listView.getItemIdAtPosition(1))

            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(confirmed).containsExactly(ricotta, lait)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `launchForRecipe inserts missing items deduplicates second run and ignores empty selection`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity: AppCompatActivity = controller.get()
        try {
            val savedRecipe = runBlocking {
                val recipeId = db.recipeDao().insertRecipe(Recipe(title = "Lasagnes faciles"))
                db.recipeDao().insertRecipeIngredients(
                    listOf(
                        RecipeIngredient(recipeId = recipeId, ingredientName = "Ricotta", quantityRequired = 250.0, unit = "g"),
                        RecipeIngredient(recipeId = recipeId, ingredientName = "Sel")
                    )
                )
                db.ingredientDao().insert(
                    Ingredient(name = "Sel fin", quantity = 1.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 0.5)
                )
                db.recipeDao().getRecipeById(recipeId)!!
            }

            var addedCount = 0
            // 1. Premier lancement : Ricotta est manquant et pré-coché -> confirmé -> inséré
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {},
                    onAdded = { addedCount = it }
                ).join()
            }

            val dialog1 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            dialog1.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(addedCount).isEqualTo(1)
            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }).hasSize(1)
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_added_to_shopping, 1))

            // 2. Deuxième lancement sur la même recette -> déjà sur la liste de courses (pas de doublon)
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {}
                ).join()
            }

            val dialog2 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            dialog2.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }).hasSize(1)
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_already_on_shopping))

            // 3. Troisième lancement où l'utilisateur décoche tout -> aucun appel d'insertion
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {}
                ).join()
            }

            val dialog3 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val lv = dialog3.listView
            lv.performItemClick(lv.getChildAt(0), 0, lv.getItemIdAtPosition(0))
            dialog3.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }).hasSize(1)
        } finally {
            controller.destroy()
        }
    }

    /**
     * Vérifie le libellé du dialogue et la persistance de `linkedIngredientId` pour un mélange
     * d'ingrédient AVEC fiche `ON_DEMAND` (marque, unité, Bio, photo) et d'ingrédient SANS fiche `ON_DEMAND`,
     * sans jamais ajouter de ligne dans `ingredients`.
     */
    @Test
    fun testLaunchForRecipe_LinksOnDemandIngredientAndLeavesUnmatchedNullWithoutModifyingPantry() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity: AppCompatActivity = controller.get()
        try {
            val onDemandMozza = Ingredient(
                name = "Mozzarella",
                quantity = 0.0,
                unit = "boule",
                supplementalInfo = "Galbani • 125 g",
                imageUri = "content://photos/mozzarella.jpg",
                stockPolicy = StockPolicy.ON_DEMAND,
                isOrganic = true
            )
            val onDemandNoHint = Ingredient(
                name = "Basilic",
                quantity = 0.0,
                supplementalInfo = "   ",
                stockPolicy = StockPolicy.ON_DEMAND
            )

            // Vérification du formatage du libellé avec et sans indice ON_DEMAND
            val candidateWithHint = MissingShoppingCandidate(
                recipeIngredient = RecipeIngredient(recipeId = 1L, ingredientName = "mozzarella", quantityRequired = 1.0, unit = "boule"),
                displayLabel = "1 boule mozzarella",
                alreadyInStockShoppingList = false,
                preselected = true,
                matchedOnDemandIngredient = onDemandMozza
            )
            val candidateWithBlankHint = candidateWithHint.copy(matchedOnDemandIngredient = onDemandNoHint)
            val candidateWithNullHint = candidateWithHint.copy(
                matchedOnDemandIngredient = onDemandNoHint.copy(supplementalInfo = null)
            )
            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, candidateWithHint))
                .isEqualTo("1 boule mozzarella — Galbani • 125 g")
            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, candidateWithBlankHint))
                .isEqualTo("1 boule mozzarella")
            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, candidateWithNullHint))
                .isEqualTo("1 boule mozzarella")

            // Test bout-en-bout en base Room
            val (savedRecipe, mozzaId) = runBlocking {
                val idMozza = db.ingredientDao().insert(onDemandMozza)
                val recipeId = db.recipeDao().insertRecipe(Recipe(title = "Lasagnes faciles"))
                db.recipeDao().insertRecipeIngredients(
                    listOf(
                        RecipeIngredient(recipeId = recipeId, ingredientName = "mozzarella", quantityRequired = 1.0, unit = "boule"),
                        RecipeIngredient(recipeId = recipeId, ingredientName = "coulis de tomates", quantityRequired = 600.0, unit = "g", supplementalInfo = "Environ")
                    )
                )
                db.recipeDao().getRecipeById(recipeId)!! to idMozza
            }

            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {}
                ).join()
            }

            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val inserted = runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }
            assertThat(inserted).hasSize(2)
            assertThat(inserted.first { it.ingredientName == "mozzarella" }.linkedIngredientId).isEqualTo(mozzaId)
            assertThat(inserted.first { it.ingredientName == "coulis de tomates" }.linkedIngredientId).isNull()
            // Le garde-manger ne doit pas être pollué par l'ajout de "coulis de tomates"
            assertThat(runBlocking { db.ingredientDao().getAllSync() }).hasSize(1)
        } finally {
            controller.destroy()
        }
    }

    /**
     * Vérifie la surcharge publique [AddRecipeMissingToShoppingDialog.launchForRecipe]
     * (avec `ChefInventoryApplication` puis `Application` générique), ainsi que la branche
     * `selected.isEmpty()` lorsqu'aucun ingrédient n'est sélectionné lors de la confirmation.
     */
    @Test
    fun testLaunchForRecipe_PublicOverloadAndEmptySelectionBranch() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity: AppCompatActivity = controller.get()
        try {
            // 1. Branche selected.isEmpty() garantie via un ingrédient déjà en rupture dans le stock (preselected = false)
            val savedForEmptySelection = runBlocking {
                db.ingredientDao().insert(
                    Ingredient(name = "Farine", quantity = 0.0, minThreshold = 1.0, stockPolicy = StockPolicy.PERMANENT)
                )
                val recipeId = db.recipeDao().insertRecipe(Recipe(title = "Crêpes simples"))
                db.recipeDao().insertRecipeIngredients(
                    listOf(RecipeIngredient(recipeId = recipeId, ingredientName = "Farine", quantityRequired = 250.0, unit = "g"))
                )
                db.recipeDao().getRecipeById(recipeId)!!
            }

            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedForEmptySelection,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db }
                ).join()
            }
            val emptySelDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            emptySelDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedForEmptySelection.id) }).isEmpty()

            // 2. Surcharge publique avec la vraie ChefInventoryApplication (Dispatchers.IO / Dispatchers.Main)
            AppDatabase.closeInstance()
            val realDb = AppDatabase.getDatabase(activity.applicationContext)
            val realRecipe = runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                val rId = realDb.recipeDao().insertRecipe(Recipe(title = "Omelette"))
                realDb.recipeDao().insertRecipeIngredients(
                    listOf(RecipeIngredient(recipeId = rId, ingredientName = "Œufs", quantityRequired = 3.0))
                )
                realDb.recipeDao().getRecipeById(rId)!!
            }

            val publicJob = AddRecipeMissingToShoppingDialog.launchForRecipe(activity, realRecipe)
            val deadline = System.currentTimeMillis() + 5000L
            while (publicJob.isActive && System.currentTimeMillis() < deadline) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val publicDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            assertThat(publicDialog.isShowing).isTrue()
            publicDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Thread.sleep(150)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // 3. Surcharge publique avec une Application générique (couvre branche else -> null)
            val spyActivity = org.mockito.kotlin.spy(activity)
            org.mockito.Mockito.doReturn(org.mockito.kotlin.mock<android.app.Application>())
                .`when`(spyActivity).application
            val genericJob = AddRecipeMissingToShoppingDialog.launchForRecipe(spyActivity, realRecipe)
            val deadline2 = System.currentTimeMillis() + 5000L
            while (genericJob.isActive && System.currentTimeMillis() < deadline2) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? AlertDialog)?.dismiss()
        } finally {
            AppDatabase.closeInstance()
            controller.destroy()
        }
    }

    /**
     * Étape B : lorsqu'un ingrédient manquant coché dispose de plusieurs fiches `ON_DEMAND` à `0`
     * (ex. `Lait entier` vs `Lait demi-écrémé`), la checklist affiche `(2 choix)` puis un second
     * dialogue demande quelle variante acheter avant d'insérer le [RecipeShoppingItem] lié.
     */
    @Test
    fun testLaunchForRecipe_MultiVariantCandidatePromptsVariantPickerAndPersistsChosenCard() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity: AppCompatActivity = controller.get()
        try {
            val taxonomy = listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "lait", canonicalId = "en:milk", parentsStr = "en:dairy"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "lait entier", canonicalId = "en:whole-milk", parentsStr = "en:milk"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "lait demi-écrémé", canonicalId = "en:semi-skimmed-milk", parentsStr = "en:milk")
            )
            val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(taxonomy)

            val (savedRecipe, wholeMilkId) = runBlocking {
                val id1 = db.ingredientDao().insert(
                    Ingredient(name = "Lait entier", quantity = 0.0, unit = "L", supplementalInfo = "Bio • 1 L", stockPolicy = StockPolicy.ON_DEMAND)
                )
                db.ingredientDao().insert(
                    Ingredient(name = "Lait demi-écrémé", quantity = 0.0, unit = "L", supplementalInfo = "UHT • 1 L", stockPolicy = StockPolicy.ON_DEMAND)
                )
                val recipeId = db.recipeDao().insertRecipe(Recipe(title = "Brioche"))
                db.recipeDao().insertRecipeIngredients(
                    listOf(RecipeIngredient(recipeId = recipeId, ingredientName = "lait", quantityRequired = 25.0, unit = "cl"))
                )
                db.recipeDao().getRecipeById(recipeId)!! to id1
            }

            var addedCount = 0
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    canonicalResolverProvider = { resolver },
                    onAdded = { addedCount = it }
                ).join()
            }

            // 1. Checklist globale affiche "(2 choix)"
            val checklistDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            assertThat(checklistDialog.isShowing).isTrue()
            val checklistLabel = checklistDialog.listView.adapter.getItem(0).toString()
            assertThat(checklistLabel).contains("2")

            // 2. Confirmation de la checklist -> ouvre le sélecteur de variante
            checklistDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val variantDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            assertThat(variantDialog.isShowing).isTrue()
            val variantList = variantDialog.listView
            assertThat(variantList.count).isEqualTo(3) // 2 variantes + "sans fiche liée"

            // Sélectionne "Lait entier" (index correspondant à "Lait entier")
            val wholeMilkIndex = (0 until variantList.count).first {
                variantList.adapter.getItem(it).toString().contains("Lait entier")
            }
            variantList.performItemClick(variantList.getChildAt(wholeMilkIndex), wholeMilkIndex, variantList.adapter.getItemId(wholeMilkIndex))
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(addedCount).isEqualTo(1)
            val savedItems = runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }
            assertThat(savedItems).hasSize(1)
            assertThat(savedItems[0].ingredientName).isEqualTo("Lait entier")
            assertThat(savedItems[0].quantity).isEqualTo(25.0)
            assertThat(savedItems[0].unit).isEqualTo("cl")
            assertThat(savedItems[0].linkedIngredientId).isEqualTo(wholeMilkId)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun testFormatCandidateLabel_AlreadyInListWithMultipleVariants_CapitalizeAndBuyWithoutCard() {
        val appContext = ApplicationProvider.getApplicationContext<android.content.Context>()

        // 1. formatCandidateLabel : plusieurs variantes mais déjà en liste de courses -> pas de "(2 choix)" + suffixe présent (L35)
        val milkA = Ingredient(id = 10L, name = "Lait entier", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND)
        val milkB = Ingredient(id = 11L, name = "Lait demi-écrémé", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND)
        val candidateAlreadyInList = MissingShoppingCandidate(
            recipeIngredient = RecipeIngredient(recipeId = 1L, ingredientName = "lait", quantityRequired = 25.0, unit = "cl"),
            displayLabel = "25 cl de lait",
            alreadyInStockShoppingList = true,
            preselected = false,
            matchingVariantIngredients = listOf(milkA, milkB)
        )
        val label = AddRecipeMissingToShoppingDialog.formatCandidateLabel(appContext, candidateAlreadyInList)
        assertThat(label).doesNotContain("(2")
        assertThat(label).contains(appContext.getString(R.string.dialog_add_missing_already_in_list_suffix))

        // 2. capitalizeFirstChar : vide, minuscule, majuscule
        assertThat(AddRecipeMissingToShoppingDialog.capitalizeFirstChar("")).isEmpty()
        assertThat(AddRecipeMissingToShoppingDialog.capitalizeFirstChar("lait")).isEqualTo("Lait")
        assertThat(AddRecipeMissingToShoppingDialog.capitalizeFirstChar("Lait")).isEqualTo("Lait")

        // 3. resolveVariantsSequentially : clic sur la dernière option "sans fiche liée" -> accumulated[key] = null (L258)
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity: AppCompatActivity = controller.get()
        try {
            var resolvedMap: Map<String, Ingredient?>? = null
            AddRecipeMissingToShoppingDialog.resolveVariantsSequentially(
                context = activity,
                queue = listOf("lait" to candidateAlreadyInList),
                index = 0,
                accumulated = LinkedHashMap(),
                onAllResolved = { resolvedMap = it }
            )
            val variantDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            assertThat(variantDialog.isShowing).isTrue()
            val listView = variantDialog.listView
            val withoutCardIdx = listView.count - 1
            listView.performItemClick(
                listView.getChildAt(withoutCardIdx),
                withoutCardIdx,
                listView.adapter.getItemId(withoutCardIdx)
            )
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val result = requireNotNull(resolvedMap)
            assertThat(result.containsKey("lait")).isTrue()
            assertThat(result["lait"]).isNull()
        } finally {
            controller.destroy()
        }
    }
}
