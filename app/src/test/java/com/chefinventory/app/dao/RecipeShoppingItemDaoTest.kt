package com.chefinventory.app.dao

import android.content.Context
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeShoppingItem
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeShoppingItemDaoTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var db: AppDatabase
    private lateinit var recipeDao: RecipeDao
    private lateinit var shoppingDao: RecipeShoppingItemDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        recipeDao = db.recipeDao()
        shoppingDao = db.recipeShoppingItemDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `insert updateBought deleteBought and cascade delete on recipe removal work end to end`() = runTest {
        val recipeId = recipeDao.insertRecipe(Recipe(title = "Lasagnes faciles"))
        val ricotta = RecipeShoppingItem(
            recipeId = recipeId,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Ricotta",
            quantity = 250.0,
            unit = "g",
            supplementalInfo = "fraîche"
        )
        val basil = RecipeShoppingItem(
            recipeId = recipeId,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Basilic",
            quantity = 1.0,
            unit = "botte"
        )

        shoppingDao.insertAll(listOf(ricotta, basil))

        val loaded = shoppingDao.getByRecipeId(recipeId)
        assertThat(loaded).hasSize(2)
        assertThat(loaded.map { it.ingredientName }).containsExactly("Basilic", "Ricotta").inOrder()

        // Mark Basilic as bought -> Ricotta (non acheté) passe avant Basilic (acheté/grisé)
        shoppingDao.updateBought(loaded.first().id, true)
        val afterBought = shoppingDao.getAllSync()
        assertThat(afterBought.map { it.ingredientName }).containsExactly("Ricotta", "Basilic").inOrder()
        assertThat(afterBought.first { it.ingredientName == "Basilic" }.isBought).isTrue()
        assertThat(afterBought.first { it.ingredientName == "Ricotta" }.isBought).isFalse()

        // Delete bought items -> only Ricotta remains
        shoppingDao.deleteBought()
        val remaining = shoppingDao.getAllSync()
        assertThat(remaining).hasSize(1)
        assertThat(remaining.first().ingredientName).isEqualTo("Ricotta")

        // Delete parent recipe -> CASCADE removes remaining shopping items
        val savedRecipe = recipeDao.getRecipeById(recipeId)!!
        recipeDao.deleteRecipe(savedRecipe)
        assertThat(shoppingDao.getAllSync()).isEmpty()
    }

    @Test
    fun `deleteByRecipeId only deletes items of targeted recipe`() = runTest {
        val r1 = recipeDao.insertRecipe(Recipe(title = "Lasagnes"))
        val r2 = recipeDao.insertRecipe(Recipe(title = "Quiche"))

        shoppingDao.insertAll(
            listOf(
                RecipeShoppingItem(recipeId = r1, recipeTitle = "Lasagnes", ingredientName = "Ricotta"),
                RecipeShoppingItem(recipeId = r2, recipeTitle = "Quiche", ingredientName = "Lardons")
            )
        )

        shoppingDao.deleteByRecipeId(r1)
        val remaining = shoppingDao.getAllSync()
        assertThat(remaining).hasSize(1)
        assertThat(remaining.first().recipeId).isEqualTo(r2)
    }

    /**
     * Vérifie la persistance de `linkedIngredientId` (cas avec et sans ingrédient `ON_DEMAND`)
     * et le comportement `ON DELETE SET NULL` lors de la suppression de la fiche `ON_DEMAND`.
     */
    @Test
    fun testLinkedIngredientId_PersistsAndSetsNullWhenOnDemandIngredientDeleted() = runTest {
        val ingredientDao = db.ingredientDao()
        val recipeId = recipeDao.insertRecipe(Recipe(title = "Lasagnes faciles"))
        val onDemandMozzaId = ingredientDao.insert(
            com.chefinventory.app.model.Ingredient(
                name = "Mozzarella",
                quantity = 0.0,
                unit = "boule",
                supplementalInfo = "Galbani • 125 g",
                imageUri = "content://photos/mozzarella.jpg",
                stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
                isOrganic = true
            )
        )

        val itemWithoutLink = RecipeShoppingItem(
            recipeId = recipeId,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "coulis de tomates",
            quantity = 600.0,
            unit = "g",
            supplementalInfo = "Environ",
            linkedIngredientId = null
        )
        val itemWithLink = RecipeShoppingItem(
            recipeId = recipeId,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "mozzarella",
            quantity = 1.0,
            unit = "boule",
            linkedIngredientId = onDemandMozzaId
        )

        shoppingDao.insertAll(listOf(itemWithoutLink, itemWithLink))

        val loaded = shoppingDao.getByRecipeId(recipeId)
        assertThat(loaded).hasSize(2)
        val loadedCoulis = loaded.first { it.ingredientName == "coulis de tomates" }
        val loadedMozza = loaded.first { it.ingredientName == "mozzarella" }
        assertThat(loadedCoulis.linkedIngredientId).isNull()
        assertThat(loadedMozza.linkedIngredientId).isEqualTo(onDemandMozzaId)

        // Supprimer la fiche ON_DEMAND ne supprime pas l'article de courses mais remet linkedIngredientId à null
        val savedOnDemand = ingredientDao.getById(onDemandMozzaId)!!
        ingredientDao.delete(savedOnDemand)

        val afterDelete = shoppingDao.getByRecipeId(recipeId)
        assertThat(afterDelete).hasSize(2)
        assertThat(afterDelete.first { it.ingredientName == "mozzarella" }.linkedIngredientId).isNull()
        assertThat(afterDelete.first { it.ingredientName == "coulis de tomates" }.linkedIngredientId).isNull()
    }
}
