package com.chefinventory.app.ui.dialog

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import com.chefinventory.app.R
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.actvity.EditIngredientActivity
import com.chefinventory.app.utils.IngredientStockMatch
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires Robolectric de [RecipeIngredientMatchPickerDialog] (Volet 2.1 + D3b) :
 * routage direct (`EXTRA_INGREDIENT_ID` vs `EXTRA_PREFILLED_NAME`), formatage des badges
 * `GARDEN` / `PERMANENT` / `ON_DEMAND` et sélecteur multi-fiches avec option de création.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeIngredientMatchPickerDialogTest {

    private fun buildHostActivity(): AppCompatActivity {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java).setup()
        controller.get().setTheme(R.style.Theme_ChefInventory)
        return controller.get()
    }

    @Test
    fun testHandleIngredientClick_MissingLaunchesCreateWithSuggestedName() {
        val activity = buildHostActivity()
        val launched = mutableListOf<Intent>()

        val dialog = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "safran",
            match = IngredientStockMatch.Missing("Safran"),
            launchIntent = { launched.add(it) }
        )

        assertThat(dialog).isNull()
        assertThat(launched).hasSize(1)
        assertThat(launched[0].component?.className).isEqualTo(EditIngredientActivity::class.java.name)
        assertThat(launched[0].getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isEqualTo("Safran")
        assertThat(launched[0].hasExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID)).isFalse()
    }

    @Test
    fun testHandleIngredientClick_SingleInStockOrOutOfStockLaunchesDirectEdit() {
        val activity = buildHostActivity()
        val launched = mutableListOf<Intent>()
        val gardenBasil = Ingredient(id = 11L, name = "Basilic", quantity = 1.0, unit = "pot", stockPolicy = StockPolicy.GARDEN)
        val depletedButter = Ingredient(id = 12L, name = "Beurre", quantity = 0.0, unit = "g", stockPolicy = StockPolicy.PERMANENT)

        val d1 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "basilic",
            match = IngredientStockMatch.InStock(gardenBasil, listOf(gardenBasil)),
            launchIntent = { launched.add(it) }
        )
        val d2 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "beurre",
            match = IngredientStockMatch.OutOfStockExisting(depletedButter, listOf(depletedButter)),
            launchIntent = { launched.add(it) }
        )

        assertThat(d1).isNull()
        assertThat(d2).isNull()
        assertThat(launched).hasSize(2)
        assertThat(launched[0].getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(11L)
        assertThat(launched[1].getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(12L)
    }

    @Test
    fun testHandleIngredientClick_MultiMatchesShowsPickerDialogAndRoutesSelectionOrCreate() {
        val activity = buildHostActivity()
        val launched = mutableListOf<Intent>()
        val gardenBasil = Ingredient(id = 21L, name = "Basilic", quantity = 1.0, unit = "pot", stockPolicy = StockPolicy.GARDEN)
        val permBasil = Ingredient(id = 22L, name = "Basilic séché", quantity = 2.0, unit = "flacon", stockPolicy = StockPolicy.PERMANENT)
        val onDemandBasil = Ingredient(id = 23L, name = "Basilic frais", quantity = 0.0, unit = "botte", stockPolicy = StockPolicy.ON_DEMAND)
        val match = IngredientStockMatch.InStock(gardenBasil, listOf(gardenBasil, permBasil, onDemandBasil))

        // 1. Sélection d'une fiche existante dans le dialogue
        val dialog1 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "basilic",
            match = match,
            suggestedNameForNew = "Basilic",
            launchIntent = { launched.add(it) }
        )
        assertThat(dialog1).isNotNull()
        assertThat(dialog1!!.isShowing).isTrue()

        val listView1 = dialog1.listView
        assertThat(listView1.count).isEqualTo(4) // 3 fiches + option "Créer"
        assertThat(listView1.adapter.getItem(0).toString()).contains("Basilic")
        assertThat(listView1.adapter.getItem(0).toString()).contains("1 pot")
        assertThat(listView1.adapter.getItem(1).toString()).contains("Basilic séché")
        assertThat(listView1.adapter.getItem(1).toString()).contains("2 flacon")
        assertThat(listView1.adapter.getItem(2).toString()).contains("0")
        assertThat(listView1.adapter.getItem(3).toString()).contains("Basilic")

        listView1.performItemClick(listView1.getChildAt(1), 1, listView1.adapter.getItemId(1))
        assertThat(launched).hasSize(1)
        assertThat(launched[0].getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(22L)

        // 2. Sélection de la dernière entrée "Créer « Basilic »"
        val dialog2 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "basilic",
            match = match,
            suggestedNameForNew = "Basilic",
            launchIntent = { launched.add(it) }
        )!!
        val listView2 = dialog2.listView
        listView2.performItemClick(listView2.getChildAt(3), 3, listView2.adapter.getItemId(3))
        assertThat(launched).hasSize(2)
        assertThat(launched[1].getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isEqualTo("Basilic")
        assertThat(launched[1].hasExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID)).isFalse()
    }

    @Test
    fun testFormatMatchChoiceLabel_FormatsDecimalQuantityAndAllPolicies() {
        val activity = buildHostActivity()
        val garden = Ingredient(id = 1L, name = "Menthe", quantity = 1.5, unit = "botte", stockPolicy = StockPolicy.GARDEN)
        val permanent = Ingredient(id = 2L, name = "Lait", quantity = 2.0, unit = "L", stockPolicy = StockPolicy.PERMANENT)
        val onDemand = Ingredient(id = 3L, name = "Burrata", quantity = null, unit = "pcs", stockPolicy = StockPolicy.ON_DEMAND)

        val gardenLabel = RecipeIngredientMatchPickerDialog.formatMatchChoiceLabel(activity, garden)
        val permLabel = RecipeIngredientMatchPickerDialog.formatMatchChoiceLabel(activity, permanent)
        val onDemandLabel = RecipeIngredientMatchPickerDialog.formatMatchChoiceLabel(activity, onDemand)

        assertThat(gardenLabel).contains("🌿")
        assertThat(gardenLabel).contains("1.5 botte")
        assertThat(permLabel).contains("📦")
        assertThat(permLabel).contains("2 L")
        assertThat(onDemandLabel).contains("🛒")
        assertThat(onDemandLabel).contains("0")
    }

    @Test
    fun testHandleIngredientClick_ToBuyMultiVariantsShowsBuyDialogAndManageCardsButton() {
        val activity = buildHostActivity()
        val addedToShopping = mutableListOf<Ingredient?>()
        val launched = mutableListOf<Intent>()

        val wholeMilk = Ingredient(
            id = 31L,
            name = "Lait entier",
            quantity = 0.0,
            unit = "L",
            supplementalInfo = "Bio • 1 L",
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val semiMilk = Ingredient(
            id = 32L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            unit = "L",
            stockPolicy = StockPolicy.PERMANENT
        )
        val match = IngredientStockMatch.OutOfStockExisting(semiMilk, listOf(semiMilk, wholeMilk))

        // 1. Choix de la variante ON_DEMAND "Lait entier" -> ajout direct à la liste d'achats
        val dialog1 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "lait",
            match = match,
            suggestedNameForNew = "Lait",
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        assertThat(dialog1.isShowing).isTrue()
        val listView1 = dialog1.listView
        assertThat(listView1.count).isEqualTo(3) // 2 variantes + "sans fiche liée"
        assertThat(listView1.adapter.getItem(0).toString()).contains("Lait demi-écrémé")
        assertThat(listView1.adapter.getItem(1).toString()).contains("Lait entier")
        assertThat(listView1.adapter.getItem(1).toString()).contains("Bio • 1 L")

        listView1.performItemClick(listView1.getChildAt(1), 1, listView1.adapter.getItemId(1))
        assertThat(addedToShopping).containsExactly(wholeMilk)
        assertThat(launched).isEmpty()

        // 2. Choix "sans fiche liée" -> onAddToShoppingList(null)
        val dialog2 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "lait",
            match = match,
            suggestedNameForNew = "Lait",
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        dialog2.listView.performItemClick(dialog2.listView.getChildAt(2), 2, dialog2.listView.adapter.getItemId(2))
        assertThat(addedToShopping).containsExactly(wholeMilk, null).inOrder()

        // 3. Bouton neutre "Gérer les fiches" -> ouvre le sélecteur d'édition D3b
        val dialog3 = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "lait",
            match = match,
            suggestedNameForNew = "Lait",
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        dialog3.getButton(android.content.DialogInterface.BUTTON_NEUTRAL).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val editPickerDialog = org.robolectric.shadows.ShadowAlertDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertThat(editPickerDialog.isShowing).isTrue()
        editPickerDialog.listView.performItemClick(editPickerDialog.listView.getChildAt(1), 1, editPickerDialog.listView.adapter.getItemId(1))
        assertThat(launched).hasSize(1)
        assertThat(launched[0].getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(31L)
    }

    @Test
    fun testHandleIngredientClick_ToBuySingleAndMissingOfferBuyOrCardActions() {
        val activity = buildHostActivity()
        val addedToShopping = mutableListOf<Ingredient?>()
        val launched = mutableListOf<Intent>()
        val butter = Ingredient(id = 41L, name = "Beurre doux", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND)

        // 1. OutOfStockExisting unique : choix 0 = acheter, choix 1 = ouvrir la fiche
        val singleBuyDialog = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "beurre",
            match = IngredientStockMatch.OutOfStockExisting(butter, listOf(butter)),
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        singleBuyDialog.listView.performItemClick(singleBuyDialog.listView.getChildAt(0), 0, singleBuyDialog.listView.adapter.getItemId(0))
        assertThat(addedToShopping).containsExactly(butter)

        val singleOpenDialog = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "beurre",
            match = IngredientStockMatch.OutOfStockExisting(butter, listOf(butter)),
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        singleOpenDialog.listView.performItemClick(singleOpenDialog.listView.getChildAt(1), 1, singleOpenDialog.listView.adapter.getItemId(1))
        assertThat(launched.last().getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(41L)

        // 2. Missing : choix 0 = ajouter aux courses, choix 1 = créer la fiche
        val missingBuyDialog = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "safran",
            match = IngredientStockMatch.Missing("Safran"),
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        missingBuyDialog.listView.performItemClick(missingBuyDialog.listView.getChildAt(0), 0, missingBuyDialog.listView.adapter.getItemId(0))
        assertThat(addedToShopping).containsExactly(butter, null).inOrder()

        val missingCreateDialog = RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "safran",
            match = IngredientStockMatch.Missing("Safran"),
            onAddToShoppingList = { addedToShopping.add(it) },
            launchIntent = { launched.add(it) }
        )!!
        missingCreateDialog.listView.performItemClick(missingCreateDialog.listView.getChildAt(1), 1, missingCreateDialog.listView.adapter.getItemId(1))
        assertThat(launched.last().getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isEqualTo("Safran")
    }

    @Test
    fun testFormatMatchChoiceLabel_NullOrBlankUnitAndDefaultLaunchIntent() {
        val activity = buildHostActivity()

        // 1. formatMatchChoiceLabel avec unit == null et unit blank avec qty > 0.0 (L64-65)
        val eggsNullUnit = Ingredient(id = 51L, name = "Œufs", quantity = 3.0, unit = null, stockPolicy = StockPolicy.PERMANENT)
        val applesBlankUnit = Ingredient(id = 52L, name = "Pommes", quantity = 2.0, unit = "   ", stockPolicy = StockPolicy.ON_DEMAND)

        val eggsLabel = RecipeIngredientMatchPickerDialog.formatMatchChoiceLabel(activity, eggsNullUnit)
        val applesLabel = RecipeIngredientMatchPickerDialog.formatMatchChoiceLabel(activity, applesBlankUnit)
        assertThat(eggsLabel).contains("Œufs")
        assertThat(eggsLabel).contains("3")
        assertThat(applesLabel).contains("Pommes")
        assertThat(applesLabel).contains("2")

        // 2. launchIntent par défaut avec Activity (pas de FLAG_ACTIVITY_NEW_TASK) (L119-124)
        RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = activity,
            targetWord = "safran",
            match = IngredientStockMatch.Missing("Safran")
        )
        val activityStarted = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertThat(activityStarted).isNotNull()
        assertThat(activityStarted.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isEqualTo(0)
        assertThat(activityStarted.getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isEqualTo("Safran")

        // 3. launchIntent par défaut avec ApplicationContext (ajoute FLAG_ACTIVITY_NEW_TASK) (L120-121)
        val appContext = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        RecipeIngredientMatchPickerDialog.handleIngredientClick(
            context = appContext,
            targetWord = "safran",
            match = IngredientStockMatch.Missing("Safran")
        )
        val appStarted = org.robolectric.Shadows.shadowOf(appContext).nextStartedActivity
        assertThat(appStarted).isNotNull()
        assertThat(appStarted.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
