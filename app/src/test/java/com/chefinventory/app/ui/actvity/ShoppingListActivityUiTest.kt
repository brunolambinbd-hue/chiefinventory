package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.app.ActionBar
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.google.android.material.appbar.MaterialToolbar
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenuItem

/**
 * Tests unitaires vérifiant la flèche de retour dans la toolbar et la localisation FR/EN
 * de [ShoppingListActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ShoppingListActivityUiTest {

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
    }

    @Test
    fun testShoppingListActivity_ShowsBackArrowAndFinishesOnHomeClick() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create()
        val activity = controller.get()

        try {
            val actionBar = activity.supportActionBar
            assertWithMessage("ShoppingListActivity doit configurer supportActionBar")
                .that(actionBar)
                .isNotNull()

            val hasHomeAsUp = (actionBar!!.displayOptions and ActionBar.DISPLAY_HOME_AS_UP) != 0
            assertWithMessage("La flèche de retour (DISPLAY_HOME_AS_UP) doit être activée dans la toolbar")
                .that(hasHomeAsUp)
                .isTrue()

            val handled = activity.onOptionsItemSelected(RoboMenuItem(android.R.id.home))
            assertWithMessage("Le clic sur la flèche retour doit être consommé et fermer l'écran")
                .that(handled)
                .isTrue()
            assertWithMessage("ShoppingListActivity doit se fermer au clic sur la flèche retour")
                .that(activity.isFinishing)
                .isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun testShoppingListLayout_EnglishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_shopping_list, null, false)

        val toolbar = root.findViewById<MaterialToolbar>(R.id.toolbar)
        val tvEmpty = root.findViewById<TextView>(R.id.tvEmptyState)

        assertWithMessage("Le titre de la toolbar ne doit pas rester hardcodé en français en locale EN")
            .that(toolbar.title.toString())
            .contains("Shopping List")
        assertWithMessage("Le message d'état vide ne doit pas rester hardcodé en français en locale EN")
            .that(tvEmpty.text.toString())
            .contains("pantry")
    }

    @Test
    fun testShoppingListActivity_MenuClearCheckedVisibilityAndAction() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create()
        val activity = controller.get()

        try {
            val menu = org.robolectric.fakes.RoboMenu(activity)
            val created = activity.onCreateOptionsMenu(menu)
            assertWithMessage("Le menu shopping_list_menu doit être inflaté")
                .that(created)
                .isTrue()

            activity.onPrepareOptionsMenu(menu)
            val clearItem = menu.findItem(R.id.action_clear_checked)
            assertWithMessage("L'action Effacer les barrés doit exister dans le menu")
                .that(clearItem)
                .isNotNull()
            assertWithMessage("L'action Effacer les barrés doit être masquée quand aucun article n'est barré")
                .that(clearItem.isVisible)
                .isFalse()

            val clearHandled = activity.onOptionsItemSelected(RoboMenuItem(R.id.action_clear_checked))
            assertWithMessage("Le clic sur Effacer les barrés doit être consommé")
                .that(clearHandled)
                .isTrue()

            val unknownHandled = activity.onOptionsItemSelected(RoboMenuItem(99999))
            assertWithMessage("Un item de menu inconnu ne doit pas être consommé")
                .that(unknownHandled)
                .isFalse()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun testOpenRecipeDetail_LaunchesEditRecipeActivityWithRecipeId() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create()
        val activity = controller.get()

        try {
            activity.openRecipeDetail(42L)
            val startedIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
            assertWithMessage("Le clic sur une recette doit ouvrir EditRecipeActivity")
                .that(startedIntent?.component?.className)
                .isEqualTo(EditRecipeActivity::class.java.name)
            assertWithMessage("L'identifiant de recette doit être transmis dans EXTRA_RECIPE_ID")
                .that(startedIntent?.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L))
                .isEqualTo(42L)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun testOpenIngredientDetailAndRecipeIngredientIntent_LaunchesEditIngredientActivity() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create()
        val activity = controller.get()

        try {
            // 1. Ingrédient du stock permanent -> ouvre directement par EXTRA_INGREDIENT_ID
            activity.openIngredientDetail(15L)
            val stockIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
            assertWithMessage("Le clic sur un ingrédient stock doit ouvrir EditIngredientActivity")
                .that(stockIntent?.component?.className)
                .isEqualTo(EditIngredientActivity::class.java.name)
            assertWithMessage("EXTRA_INGREDIENT_ID doit être transmis")
                .that(stockIntent?.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(15L)

            // 2. Ingrédient recette déjà présent en stock -> ouvre sa fiche existante
            val recipeItem = com.chefinventory.app.model.RecipeShoppingItem(
                id = 1L,
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "bœuf haché",
                quantity = 500.0,
                unit = "g"
            )
            val existingIntent = activity.buildRecipeIngredientIntent(recipeItem, existingIngredientId = 88L)
            assertThatIntentTargetsEditIngredient(existingIntent)
            assertWithMessage("Si existant, EXTRA_INGREDIENT_ID doit être défini")
                .that(existingIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(88L)

            // 3. Ingrédient recette absent du stock -> ouvre en création pré-remplie
            val createIntent = activity.buildRecipeIngredientIntent(recipeItem, existingIngredientId = null)
            assertThatIntentTargetsEditIngredient(createIntent)
            assertWithMessage("EXTRA_NAME doit être pré-rempli")
                .that(createIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME))
                .isEqualTo("bœuf haché")
            assertWithMessage("EXTRA_QTY doit être pré-rempli")
                .that(createIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, -1.0))
                .isEqualTo(500.0)
            assertWithMessage("EXTRA_UNIT doit être pré-rempli")
                .that(createIntent.getStringExtra(EditIngredientActivity.EXTRA_UNIT))
                .isEqualTo("g")

            // 4. Ingrédient recette sans quantité ni unité
            val minimalItem = recipeItem.copy(quantity = null, unit = "  ")
            val minimalIntent = activity.buildRecipeIngredientIntent(minimalItem, existingIngredientId = null)
            assertWithMessage("EXTRA_QTY ne doit pas être défini si quantité absente")
                .that(minimalIntent.hasExtra(EditIngredientActivity.EXTRA_QTY))
                .isFalse()
            assertWithMessage("EXTRA_UNIT ne doit pas être défini si unité vide")
                .that(minimalIntent.hasExtra(EditIngredientActivity.EXTRA_UNIT))
                .isFalse()
        } finally {
            controller.destroy()
        }
    }

    private fun assertThatIntentTargetsEditIngredient(intent: android.content.Intent) {
        assertWithMessage("L'Intent doit cibler EditIngredientActivity")
            .that(intent.component?.className)
            .isEqualTo(EditIngredientActivity::class.java.name)
    }

    /**
     * Vérifie que la carte [R.layout.item_shopping_list] utilise des espacements compacts
     * (padding vertical réduit, marges verticales réduites, vignette compacte) pour afficher
     * davantage d'ingrédients sans scroller.
     */
    @Test
    fun testShoppingItemCardLayout_UsesCompactVerticalSpacing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.setTheme(R.style.Theme_ChefInventory)
        val density = context.resources.displayMetrics.density
        val parent = android.widget.FrameLayout(context)
        val card = LayoutInflater.from(context).inflate(R.layout.item_shopping_list, parent, false)
        val container = card.findViewById<android.view.View>(R.id.containerShoppingItem)
        val photo = card.findViewById<android.view.View>(R.id.ivItemPhoto)
        val cardLp = card.layoutParams as android.view.ViewGroup.MarginLayoutParams

        assertWithMessage("Le padding vertical interne de la carte doit être compact (<= 6dp)")
            .that(container.paddingTop / density)
            .isAtMost(6f)
        assertWithMessage("La marge verticale externe de la carte doit être compacte (<= 3dp)")
            .that(cardLp.topMargin / density)
            .isAtMost(3f)
        assertWithMessage("La vignette photo doit être compacte (<= 40dp)")
            .that(photo.layoutParams.height / density)
            .isAtMost(40f)
    }

    /**
     * Vérifie que les articles grisés/cochés (stock permanent et recettes) sont séparés et placés
     * dans les sections basses du [androidx.recyclerview.widget.ConcatAdapter], après tous les
     * articles encore à acheter.
     */
    @Test
    fun testPartitionAndConcatAdapterOrder_MovesBoughtItemsToBottomOfList() {
        val stockUnbought = com.chefinventory.app.model.Ingredient(
            id = 1L,
            name = "Lait",
            quantity = 0.0,
            minThreshold = 2.0
        )
        val stockChecked = com.chefinventory.app.model.Ingredient(
            id = 2L,
            name = "Beurre",
            quantity = 0.0,
            minThreshold = 1.0
        )
        val stockAlreadyRebought = com.chefinventory.app.model.Ingredient(
            id = 3L,
            name = "Eau",
            quantity = 6.0,
            minThreshold = 2.0
        )
        val (unboughtStock, boughtStock) = ShoppingListActivity.partitionStockItems(
            items = listOf(stockChecked, stockUnbought, stockAlreadyRebought),
            checkedIds = setOf(2L)
        )
        assertWithMessage("Seuls les ingrédients de stock non cochés restent en haut")
            .that(unboughtStock)
            .containsExactly(stockUnbought)
            .inOrder()
        assertWithMessage("Les ingrédients de stock cochés ou reconstitués descendent en bas")
            .that(boughtStock)
            .containsExactly(stockChecked, stockAlreadyRebought)
            .inOrder()

        val recipeUnbought = com.chefinventory.app.model.RecipeShoppingItem(
            id = 10L,
            recipeId = 42L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "coulis de tomates",
            isBought = false
        )
        val recipeBought = com.chefinventory.app.model.RecipeShoppingItem(
            id = 11L,
            recipeId = 42L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "mozzarella",
            isBought = true
        )
        val (unboughtRecipes, boughtRecipes) = ShoppingListActivity.partitionRecipeItems(
            listOf(recipeBought, recipeUnbought)
        )
        assertWithMessage("Seuls les ingrédients de recette non cochés restent en haut")
            .that(unboughtRecipes)
            .containsExactly(recipeUnbought)
            .inOrder()
        assertWithMessage("Les ingrédients de recette cochés descendent en bas")
            .that(boughtRecipes)
            .containsExactly(recipeBought)
            .inOrder()

        // Vérifie la structure du ConcatAdapter de ShoppingListActivity :
        // [0] unboughtStock, [1] unboughtRecipe, [2] boughtStock, [3] boughtRecipe
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java).create()
        val activity = controller.get()
        try {
            val rv = activity.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rvShoppingList)
            val concat = rv.adapter as androidx.recyclerview.widget.ConcatAdapter
            assertWithMessage("Le ConcatAdapter doit regrouper 4 sections (à acheter stock/recettes puis grisés stock/recettes)")
                .that(concat.adapters.size)
                .isEqualTo(4)
            assertWithMessage("Section 0 : stock à acheter")
                .that(concat.adapters[0])
                .isInstanceOf(com.chefinventory.app.ui.adapter.ShoppingListAdapter::class.java)
            assertWithMessage("Section 1 : recettes à acheter")
                .that(concat.adapters[1])
                .isInstanceOf(com.chefinventory.app.ui.adapter.RecipeShoppingItemAdapter::class.java)
            assertWithMessage("Section 2 : stock grisé/coché en bas")
                .that(concat.adapters[2])
                .isInstanceOf(com.chefinventory.app.ui.adapter.ShoppingListAdapter::class.java)
            assertWithMessage("Section 3 : recettes grisées/cochées en bas")
                .that(concat.adapters[3])
                .isInstanceOf(com.chefinventory.app.ui.adapter.RecipeShoppingItemAdapter::class.java)
        } finally {
            controller.destroy()
        }
    }

    /**
     * Vérifie que cliquer sur un article recette lié (`linkedIngredientId != null`) ouvre directement
     * sa fiche dans [EditIngredientActivity], et que cliquer sur la photo d'une fiche `ON_DEMAND`
     * lance [FullScreenImageActivity] (tout en ignorant les URI vides/nulles).
     */
    @Test
    fun testOpenLinkedRecipeIngredientAndPhoto_LaunchesExpectedActivities() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java).create()
        val activity = controller.get()
        try {
            // 1. Article recette lié -> ouvre directement EditIngredientActivity par linkedIngredientId
            val linkedItem = com.chefinventory.app.model.RecipeShoppingItem(
                id = 5L,
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "mozzarella",
                quantity = 1.0,
                unit = "boule",
                linkedIngredientId = 301L
            )
            activity.openRecipeIngredientDetail(linkedItem)
            val editIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
            assertWithMessage("Un article lié doit ouvrir directement EditIngredientActivity")
                .that(editIntent?.component?.className)
                .isEqualTo(EditIngredientActivity::class.java.name)
            assertWithMessage("EXTRA_INGREDIENT_ID doit correspondre à linkedIngredientId")
                .that(editIntent?.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(301L)

            // 2. Photo d'une fiche ON_DEMAND -> ouvre FullScreenImageActivity
            val onDemandWithPhoto = com.chefinventory.app.model.Ingredient(
                id = 301L,
                name = "Mozzarella",
                imageUri = "content://photos/mozza.jpg",
                stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND
            )
            activity.openIngredientPhoto(onDemandWithPhoto)
            val photoIntent = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
            assertWithMessage("Le clic sur la photo doit ouvrir FullScreenImageActivity")
                .that(photoIntent?.component?.className)
                .isEqualTo(FullScreenImageActivity::class.java.name)
            assertWithMessage("EXTRA_IMAGE_URI doit être transmis")
                .that(photoIntent?.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI))
                .isEqualTo("content://photos/mozza.jpg")
            assertWithMessage("EXTRA_TITLE doit correspondre au nom de l'ingrédient")
                .that(photoIntent?.getStringExtra(FullScreenImageActivity.EXTRA_TITLE))
                .isEqualTo("Mozzarella")

            // 3. Sans photo (null ou vide) -> aucune activité lancée
            activity.openIngredientPhoto(onDemandWithPhoto.copy(imageUri = null))
            activity.openIngredientPhoto(onDemandWithPhoto.copy(imageUri = "   "))
            assertWithMessage("Aucune activité ne doit être lancée si imageUri est vide ou null")
                .that(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
                .isNull()
        } finally {
            controller.destroy()
        }
    }
}
