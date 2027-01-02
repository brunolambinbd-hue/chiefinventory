package com.chefinventory.app.ui.actvity

import android.content.Context
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.ActionBar
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.RecipeShoppingItemDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.adapter.RecipeShoppingItemAdapter
import com.chefinventory.app.ui.adapter.ShoppingListAdapter
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.appbar.MaterialToolbar
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenu
import org.robolectric.fakes.RoboMenuItem

/**
 * Tests UI locaux (Robolectric) de [ShoppingListActivity] :
 * observers LiveData, `onResume()`, état vide vs peuplé, callbacks adapters (coche, clic, photo, recette),
 * menu `action_clear_checked`, localisation FR/EN, flèche retour et breadcrumbs TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ShoppingListActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var context: Context
    private lateinit var allIngredientsLive: MutableLiveData<List<Ingredient>>
    private lateinit var outOfStockLive: MutableLiveData<List<Ingredient>>
    private lateinit var recipeShoppingLive: MutableLiveData<List<RecipeShoppingItem>>
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockRecipeShoppingDao: RecipeShoppingItemDao

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.setTheme(R.style.Theme_ChefInventory)

        allIngredientsLive = MutableLiveData(emptyList())
        outOfStockLive = MutableLiveData(emptyList())
        recipeShoppingLive = MutableLiveData(emptyList())

        mockIngredientDao = mock()
        mockRecipeShoppingDao = mock()
        val mockDb = mock<AppDatabase>()

        whenever(mockIngredientDao.getAll()).thenReturn(allIngredientsLive)
        whenever(mockIngredientDao.getOutOfStockIngredients()).thenReturn(outOfStockLive)
        whenever(mockRecipeShoppingDao.getAll()).thenReturn(recipeShoppingLive)
        runBlocking {
            whenever(mockIngredientDao.getAllSync()).thenReturn(emptyList())
            whenever(mockRecipeShoppingDao.getAllSync()).thenReturn(emptyList())
        }
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockDb.recipeShoppingItemDao()).thenReturn(mockRecipeShoppingDao)
        whenever(mockDb.locationDao()).thenReturn(mock())

        AppDatabase.setInstanceForTesting(mockDb)
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        app.resetRepositories()
        AppDatabase.closeInstance()
    }

    @Test
    fun testShoppingListActivity_ShowsBackArrowAndFinishesOnHomeClick() {
        val controller = Robolectric.buildActivity(
            ShoppingListActivity::class.java,
            ShoppingListActivity.createIntent(context)
        ).create().start().resume()
        val activity = controller.get()

        try {
            val actionBar = activity.supportActionBar
            assertThat(actionBar).isNotNull()
            val hasHomeAsUp = (actionBar!!.displayOptions and ActionBar.DISPLAY_HOME_AS_UP) != 0
            assertThat(hasHomeAsUp).isTrue()

            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ShoppingList.SCREEN_OPENED
            )

            assertThat(activity.onOptionsItemSelected(RoboMenuItem(android.R.id.home))).isTrue()
            assertThat(activity.isFinishing).isTrue()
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

        assertThat(toolbar.title.toString()).contains("Shopping List")
        assertThat(tvEmpty.text.toString()).contains("pantry")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun observersAndAdapterCallbacks_driveEmptyStateMenusClicksAndToggles() {
        val controller = Robolectric.buildActivity(
            ShoppingListActivity::class.java,
            ShoppingListActivity.createIntent(context)
        ).create().start().resume()
        val activity = controller.get()

        try {
            val rv = activity.findViewById<RecyclerView>(R.id.rvShoppingList)
            val tvEmpty = activity.findViewById<TextView>(R.id.tvEmptyState)
            val concat = rv.adapter as ConcatAdapter

            // Structure ConcatAdapter : 4 sections
            assertThat(concat.adapters).hasSize(4)
            assertThat(concat.adapters[0]).isInstanceOf(ShoppingListAdapter::class.java)
            assertThat(concat.adapters[1]).isInstanceOf(RecipeShoppingItemAdapter::class.java)
            assertThat(concat.adapters[2]).isInstanceOf(ShoppingListAdapter::class.java)
            assertThat(concat.adapters[3]).isInstanceOf(RecipeShoppingItemAdapter::class.java)

            // État vide initial
            assertThat(tvEmpty.visibility).isEqualTo(View.VISIBLE)
            assertThat(rv.visibility).isEqualTo(View.GONE)

            // Menu sans l'item clear_checked (findItem == null) puis menu complet masqué
            assertThat(activity.onPrepareOptionsMenu(RoboMenu(activity))).isTrue()
            val menu = RoboMenu(activity)
            assertThat(activity.onCreateOptionsMenu(menu)).isTrue()
            activity.onPrepareOptionsMenu(menu)
            assertThat(menu.findItem(R.id.action_clear_checked).isVisible).isFalse()

            // Injection d'un article stock + 1 article recette lié (avec photo) + 1 article recette acheté
            val stockItem = Ingredient(
                id = 15L,
                name = "Lait",
                quantity = 0.0,
                unit = "L",
                minThreshold = 2.0,
                imageUri = "content://photos/lait.jpg",
                stockPolicy = StockPolicy.PERMANENT
            )
            val linkedMozza = Ingredient(
                id = 301L,
                name = "Mozzarella",
                imageUri = "content://photos/mozza.jpg",
                stockPolicy = StockPolicy.ON_DEMAND
            )
            val recipeUnbought = RecipeShoppingItem(
                id = 20L,
                recipeId = 42L,
                recipeTitle = "Lasagnes",
                ingredientName = "Mozzarella",
                quantity = 1.0,
                unit = "boule",
                isBought = false,
                linkedIngredientId = 301L
            )
            val recipeBought = RecipeShoppingItem(
                id = 21L,
                recipeId = 42L,
                recipeTitle = "Lasagnes",
                ingredientName = "Basilic",
                isBought = true
            )

            // D'abord uniquement un article recette (stock vide + recettes non vides -> état non vide)
            recipeShoppingLive.value = listOf(recipeUnbought)
            awaitAdapterCount(rv, 1)
            assertThat(tvEmpty.visibility).isEqualTo(View.GONE)
            assertThat(rv.visibility).isEqualTo(View.VISIBLE)

            allIngredientsLive.value = listOf(stockItem, linkedMozza)
            outOfStockLive.value = listOf(stockItem)
            recipeShoppingLive.value = listOf(recipeUnbought, recipeBought)
            awaitAdapterCount(rv, 3)

            assertThat(tvEmpty.visibility).isEqualTo(View.GONE)
            assertThat(rv.visibility).isEqualTo(View.VISIBLE)

            // hasCheckedItems passe à true (grâce à recipeBought) -> menu clear checked visible
            activity.onPrepareOptionsMenu(menu)
            assertThat(menu.findItem(R.id.action_clear_checked).isVisible).isTrue()

            // Mesure/layout du RecyclerView pour déclencher les vrais clics sur les ViewHolders
            rv.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            rv.layout(0, 0, 1080, 1920)

            // Position 0 = stockItem (ShoppingListAdapter)
            val stockVh = rv.findViewHolderForAdapterPosition(0)!!.itemView
            BreadcrumbManager.clear()
            stockVh.findViewById<TextView>(R.id.tvItemName).performClick()
            val stockEditIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(stockEditIntent?.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
            assertThat(stockEditIntent?.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(15L)
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ShoppingList.openingIngredient(15L)
            )

            stockVh.findViewById<ImageView>(R.id.ivItemPhoto).performClick()
            val stockPhotoIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(stockPhotoIntent?.component?.className).isEqualTo(FullScreenImageActivity::class.java.name)

            BreadcrumbManager.clear()
            stockVh.findViewById<CheckBox>(R.id.cbBought).isChecked = true
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ShoppingList.stockItemToggled(15L, true)
            )

            // Position 1 = recipeUnbought (RecipeShoppingItemAdapter)
            val recipeVh = rv.findViewHolderForAdapterPosition(1)!!.itemView
            BreadcrumbManager.clear()
            recipeVh.findViewById<TextView>(R.id.tvCategoryAndLocation).performClick()
            val recipeIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(recipeIntent?.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
            assertThat(recipeIntent?.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(42L)
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ShoppingList.openingRecipe(42L)
            )

            recipeVh.findViewById<TextView>(R.id.tvItemName).performClick()
            val linkedEditIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(linkedEditIntent?.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(301L)

            recipeVh.findViewById<ImageView>(R.id.ivItemPhoto).performClick()
            val linkedPhotoIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(linkedPhotoIntent?.component?.className).isEqualTo(FullScreenImageActivity::class.java.name)

            BreadcrumbManager.clear()
            recipeVh.findViewById<CheckBox>(R.id.cbBought).isChecked = true
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ShoppingList.recipeItemToggled(20L, true)
            )

            // Laisse les coroutines markItemBought / markRecipeItemBought se terminer avant clearCheckedItems
            Thread.sleep(100)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Clic menu Effacer les barrés + item inconnu
            outOfStockLive.value = emptyList()
            recipeShoppingLive.value = emptyList()
            BreadcrumbManager.clear()
            assertThat(activity.onOptionsItemSelected(RoboMenuItem(R.id.action_clear_checked))).isTrue()
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ShoppingList.CLEARING_CHECKED_ITEMS
            )
            assertThat(activity.onOptionsItemSelected(RoboMenuItem(99999))).isFalse()

            awaitAdapterCount(rv, 0)
            assertThat(tvEmpty.visibility).isEqualTo(View.VISIBLE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun openRecipeIngredientDetail_unlinkedResolvesViaViewModelAndBuildIntentCoversEdgeCases() {
        runBlocking {
            whenever(mockIngredientDao.getAllSync()).thenReturn(
                listOf(Ingredient(id = 88L, name = "Beurre"))
            )
        }
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create().start().resume()
        val activity = controller.get()

        try {
            // 1. Article recette non lié mais existant en base -> ouvre EXTRA_INGREDIENT_ID = 88L
            val existingRecipeItem = RecipeShoppingItem(
                id = 1L,
                recipeId = 42L,
                recipeTitle = "Crêpes",
                ingredientName = "beurre",
                quantity = 50.0,
                unit = "g",
                linkedIngredientId = null
            )
            activity.openRecipeIngredientDetail(existingRecipeItem)
            val resolvedIntent = awaitNextStartedActivity(activity)
            assertThat(resolvedIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
            assertThat(resolvedIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(88L)

            // 2. buildRecipeIngredientIntent : création complète, qty == 0, qty == null, unit blank/null
            val createIntent = activity.buildRecipeIngredientIntent(existingRecipeItem, existingIngredientId = null)
            assertThat(createIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME)).isEqualTo("beurre")
            assertThat(createIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, -1.0)).isEqualTo(50.0)
            assertThat(createIntent.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("g")

            val zeroQtyIntent = activity.buildRecipeIngredientIntent(
                existingRecipeItem.copy(quantity = 0.0, unit = "  "),
                existingIngredientId = null
            )
            assertThat(zeroQtyIntent.hasExtra(EditIngredientActivity.EXTRA_QTY)).isFalse()
            assertThat(zeroQtyIntent.hasExtra(EditIngredientActivity.EXTRA_UNIT)).isFalse()

            val nullQtyIntent = activity.buildRecipeIngredientIntent(
                existingRecipeItem.copy(quantity = null, unit = null),
                existingIngredientId = null
            )
            assertThat(nullQtyIntent.hasExtra(EditIngredientActivity.EXTRA_QTY)).isFalse()
            assertThat(nullQtyIntent.hasExtra(EditIngredientActivity.EXTRA_UNIT)).isFalse()

            // 3. openIngredientPhoto avec URI null ou blanche -> trace [BRANCH_ALT] sans lancer d'activité
            val noPhoto = Ingredient(id = 301L, name = "Mozzarella", imageUri = null)
            BreadcrumbManager.clear()
            activity.openIngredientPhoto(noPhoto)
            activity.openIngredientPhoto(noPhoto.copy(imageUri = "   "))
            assertThat(Shadows.shadowOf(activity).nextStartedActivity).isNull()
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.BRANCH_ALT,
                TraceMessages.ShoppingList.PHOTO_SKIPPED_EMPTY_URI
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun testShoppingItemCardLayout_UsesCompactVerticalSpacing() {
        val density = context.resources.displayMetrics.density
        val parent = FrameLayout(context)
        val card = LayoutInflater.from(context).inflate(R.layout.item_shopping_list, parent, false)
        val container = card.findViewById<View>(R.id.containerShoppingItem)
        val photo = card.findViewById<View>(R.id.ivItemPhoto)
        val cardLp = card.layoutParams as ViewGroup.MarginLayoutParams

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

    private fun awaitAdapterCount(rv: RecyclerView, expected: Int) {
        val deadline = System.currentTimeMillis() + 2_000L
        while (rv.adapter?.itemCount != expected && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertThat(rv.adapter?.itemCount).isEqualTo(expected)
    }

    private fun awaitNextStartedActivity(activity: ShoppingListActivity): android.content.Intent {
        val shadow = Shadows.shadowOf(activity)
        val deadline = System.currentTimeMillis() + 2_000L
        var intent = shadow.nextStartedActivity
        while (intent == null && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
            intent = shadow.nextStartedActivity
        }
        assertThat(intent).isNotNull()
        return intent!!
    }
}
