package com.chefinventory.app.dao

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.chefinventory.app.model.RecipeShoppingItem

@Dao
interface RecipeShoppingItemDao {
    @Query("SELECT * FROM recipe_shopping_items ORDER BY isBought ASC, recipeTitle, ingredientName, id")
    fun getAll(): LiveData<List<RecipeShoppingItem>>

    @Query("SELECT * FROM recipe_shopping_items ORDER BY isBought ASC, recipeTitle, ingredientName, id")
    suspend fun getAllSync(): List<RecipeShoppingItem>

    @Query("SELECT * FROM recipe_shopping_items WHERE recipeId = :recipeId ORDER BY ingredientName, id")
    suspend fun getByRecipeId(recipeId: Long): List<RecipeShoppingItem>

    @Query("SELECT COUNT(*) FROM recipe_shopping_items WHERE isBought = 0")
    fun getUnboughtCount(): LiveData<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<RecipeShoppingItem>)

    @Query("UPDATE recipe_shopping_items SET isBought = :isBought WHERE id = :id")
    suspend fun updateBought(id: Long, isBought: Boolean)

    @Query("DELETE FROM recipe_shopping_items WHERE isBought = 1")
    suspend fun deleteBought()

    @Query("DELETE FROM recipe_shopping_items WHERE recipeId = :recipeId")
    suspend fun deleteByRecipeId(recipeId: Long)
}
