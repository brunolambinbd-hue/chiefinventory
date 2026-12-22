package com.chefinventory.app.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Ingrédient manquant ajouté à la liste de courses pour préparer une recette précise.
 * Stocké séparément de `ingredients` afin de ne pas polluer le garde-manger permanent.
 *
 * @property linkedIngredientId Identifiant optionnel d'une fiche de référence existante dans `ingredients`
 *   (typiquement `ON_DEMAND`) permettant d'enrichir l'affichage en direct (marque, unité, Bio, photo)
 *   sans dupliquer ses métadonnées. Remis à `null` si la fiche est supprimée (`ON DELETE SET NULL`).
 */
@Entity(
    tableName = "recipe_shopping_items",
    foreignKeys = [
        ForeignKey(
            entity = Recipe::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Ingredient::class,
            parentColumns = ["id"],
            childColumns = ["linkedIngredientId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["recipeId"]),
        Index(value = ["linkedIngredientId"])
    ]
)
data class RecipeShoppingItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recipeId: Long,
    val recipeTitle: String,
    val ingredientName: String,
    val quantity: Double? = null,
    val unit: String? = null,
    val supplementalInfo: String? = null,
    val isBought: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val linkedIngredientId: Long? = null
)
