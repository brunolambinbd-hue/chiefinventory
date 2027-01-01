package com.chefinventory.app.data

import android.content.Context
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires exécutant l'ensemble des 20 migrations Room et le Callback d'initialisation de [AppDatabase].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppDatabaseMigrationsTest {

    private lateinit var context: Context
    private lateinit var helper: SupportSQLiteOpenHelper

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name("test_migrations.db")
            .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    // Create base tables needed for early migrations (18 -> 38)
                    db.execSQL("CREATE TABLE IF NOT EXISTS locations (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, type TEXT NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS recipes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS ingredients (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL)")
                    db.execSQL("CREATE TABLE IF NOT EXISTS recipe_ingredients (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, recipeId INTEGER NOT NULL, ingredientName TEXT NOT NULL, quantityRequired REAL, unit TEXT)")
                }

                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
            })
            .build()
        helper = FrameworkSQLiteOpenHelperFactory().create(config)
    }

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase("test_migrations.db")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAllMigrationsAndDbCallbackExecution() {
        val db = helper.writableDatabase

        // Execute all 20 migrations in sequence
        for (migration in AppDatabase.ALL_MIGRATIONS) {
            migration.migrate(db)
        }

        // Execute DB_CALLBACK.onCreate
        AppDatabase.DB_CALLBACK.onCreate(db)

        // Verify locations created by DB_CALLBACK
        val cursor = db.query("SELECT COUNT(*) FROM locations")
        if (cursor.moveToFirst()) {
            val count = cursor.getInt(0)
            assertWithMessage("Le Callback d'initialisation DB_CALLBACK doit insérer 8 emplacements de base")
                .that(count)
                .isEqualTo(8)
        }
        cursor.close()

        // Verify MIGRATION_36_37 added categoryCode column to openfoodfacts_taxonomy
        val cursorTax = db.query("PRAGMA table_info(openfoodfacts_taxonomy)")
        val taxColumns = mutableListOf<String>()
        while (cursorTax.moveToNext()) {
            val colNameIdx = cursorTax.getColumnIndex("name")
            if (colNameIdx >= 0) {
                taxColumns.add(cursorTax.getString(colNameIdx))
            }
        }
        cursorTax.close()
        assertThat(taxColumns).contains("categoryCode")

        // Verify MIGRATION_37_38 added nutriScore column to recipes
        val cursorRecipe = db.query("PRAGMA table_info(recipes)")
        val recipeColumns = mutableListOf<String>()
        while (cursorRecipe.moveToNext()) {
            val colNameIdx = cursorRecipe.getColumnIndex("name")
            if (colNameIdx >= 0) {
                recipeColumns.add(cursorRecipe.getString(colNameIdx))
            }
        }
        cursorRecipe.close()
        assertThat(recipeColumns).contains("nutriScore")

        // Verify MIGRATION_38_39 added isOrganic column and MIGRATION_42_43 added toBuy column to ingredients
        val cursorIngr = db.query("PRAGMA table_info(ingredients)")
        val ingrColumns = mutableListOf<String>()
        while (cursorIngr.moveToNext()) {
            val colNameIdx = cursorIngr.getColumnIndex("name")
            if (colNameIdx >= 0) {
                ingrColumns.add(cursorIngr.getString(colNameIdx))
            }
        }
        cursorIngr.close()
        assertThat(ingrColumns).contains("isOrganic")
        assertThat(ingrColumns).contains("toBuy")

        val cursorOff = db.query("PRAGMA table_info(openfoodfacts_products)")
        val offColumns = mutableListOf<String>()
        while (cursorOff.moveToNext()) {
            val colNameIdx = cursorOff.getColumnIndex("name")
            if (colNameIdx >= 0) {
                offColumns.add(cursorOff.getString(colNameIdx))
            }
        }
        cursorOff.close()
        assertThat(offColumns).contains("isOrganic")

        // Verify MIGRATION_39_40 added canonicalId and multilingualNames columns to openfoodfacts_taxonomy
        val cursorTaxo = db.query("PRAGMA table_info(openfoodfacts_taxonomy)")
        val taxoColumns = mutableListOf<String>()
        while (cursorTaxo.moveToNext()) {
            val colNameIdx = cursorTaxo.getColumnIndex("name")
            if (colNameIdx >= 0) {
                taxoColumns.add(cursorTaxo.getString(colNameIdx))
            }
        }
        cursorTaxo.close()
        assertThat(taxoColumns).contains("canonicalId")
        assertThat(taxoColumns).contains("multilingualNames")

        // Verify MIGRATION_40_41 + MIGRATION_41_42 created recipe_shopping_items with linkedIngredientId
        val cursorRecipeShopping = db.query("PRAGMA table_info(recipe_shopping_items)")
        val recipeShoppingColumns = mutableListOf<String>()
        while (cursorRecipeShopping.moveToNext()) {
            val colNameIdx = cursorRecipeShopping.getColumnIndex("name")
            if (colNameIdx >= 0) {
                recipeShoppingColumns.add(cursorRecipeShopping.getString(colNameIdx))
            }
        }
        cursorRecipeShopping.close()
        assertThat(recipeShoppingColumns).containsAtLeast(
            "id", "recipeId", "recipeTitle", "ingredientName",
            "quantity", "unit", "supplementalInfo", "isBought", "createdAt", "linkedIngredientId"
        )

        assertThat(AppDatabase.DATABASE_VERSION).isEqualTo(43)
        assertThat(AppDatabase.DATABASE_NAME).isEqualTo("chiefinventory_database")
    }

    /**
     * Vérifie que [AppDatabase.MIGRATION_42_43] ajoute la colonne `toBuy` sur `ingredients`
     * avec la valeur par défaut `0` (`false`) tout en préservant les fiches existantes.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMigration42To43_PreservesExistingRowsWithDefaultToBuyFalse() {
        val db = helper.writableDatabase
        for (migration in AppDatabase.ALL_MIGRATIONS) {
            if (migration.endVersion <= 42) {
                migration.migrate(db)
            }
        }

        db.execSQL("INSERT INTO ingredients (id, name, stockPolicy) VALUES (50, 'Lait demi-écrémé', 'ON_DEMAND')")

        AppDatabase.MIGRATION_42_43.migrate(db)

        val cursor = db.query("SELECT name, stockPolicy, toBuy FROM ingredients WHERE id = 50")
        assertThat(cursor.moveToFirst()).isTrue()
        assertThat(cursor.getString(0)).isEqualTo("Lait demi-écrémé")
        assertThat(cursor.getString(1)).isEqualTo("ON_DEMAND")
        assertThat(cursor.getInt(2)).isEqualTo(0)
        cursor.close()

        // Vérifie que la mise à jour vers toBuy = 1 est bien persistée
        db.execSQL("UPDATE ingredients SET toBuy = 1 WHERE id = 50")
        val updatedCursor = db.query("SELECT toBuy FROM ingredients WHERE id = 50")
        assertThat(updatedCursor.moveToFirst()).isTrue()
        assertThat(updatedCursor.getInt(0)).isEqualTo(1)
        updatedCursor.close()
    }

    /**
     * Vérifie que [AppDatabase.MIGRATION_41_42] conserve les lignes existantes de `recipe_shopping_items`
     * (avec `linkedIngredientId == null`), crée l'index dédié et applique `ON DELETE SET NULL` lors de
     * la suppression d'un ingrédient lié.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMigration41To42_PreservesExistingRowsAndAddsLinkedIngredientFkAndIndex() {
        val db = helper.writableDatabase
        for (migration in AppDatabase.ALL_MIGRATIONS) {
            if (migration.endVersion <= 41) {
                migration.migrate(db)
            }
        }

        // Insertion d'une recette, d'un ingrédient ON_DEMAND et d'une ligne v41 existante
        db.execSQL("INSERT INTO recipes (id, title) VALUES (10, 'Lasagnes faciles')")
        db.execSQL("INSERT INTO ingredients (id, name, stockPolicy) VALUES (20, 'Mozzarella', 'ON_DEMAND')")
        db.execSQL(
            """
            INSERT INTO recipe_shopping_items
                (id, recipeId, recipeTitle, ingredientName, quantity, unit, supplementalInfo, isBought, createdAt)
            VALUES (1, 10, 'Lasagnes faciles', 'coulis de tomates', 600.0, 'g', 'Environ', 0, 1000)
            """.trimIndent()
        )

        // Exécution de la migration 41 -> 42
        AppDatabase.MIGRATION_41_42.migrate(db)

        // 1. La ligne legacy v41 est conservée avec linkedIngredientId = NULL
        val legacyCursor = db.query("SELECT ingredientName, quantity, unit, supplementalInfo, linkedIngredientId FROM recipe_shopping_items WHERE id = 1")
        assertThat(legacyCursor.moveToFirst()).isTrue()
        assertThat(legacyCursor.getString(0)).isEqualTo("coulis de tomates")
        assertThat(legacyCursor.getDouble(1)).isEqualTo(600.0)
        assertThat(legacyCursor.getString(2)).isEqualTo("g")
        assertThat(legacyCursor.getString(3)).isEqualTo("Environ")
        assertThat(legacyCursor.isNull(4)).isTrue()
        legacyCursor.close()

        // 2. L'index sur linkedIngredientId est bien créé
        val indexCursor = db.query("PRAGMA index_list(recipe_shopping_items)")
        val indexNames = mutableListOf<String>()
        while (indexCursor.moveToNext()) {
            val nameIdx = indexCursor.getColumnIndex("name")
            if (nameIdx >= 0) {
                indexNames.add(indexCursor.getString(nameIdx))
            }
        }
        indexCursor.close()
        assertThat(indexNames).contains("index_recipe_shopping_items_linkedIngredientId")
        assertThat(indexNames).contains("index_recipe_shopping_items_recipeId")

        // 3. Une nouvelle ligne liée à l'ingrédient ON_DEMAND passe à NULL si l'ingrédient est supprimé
        db.execSQL("PRAGMA foreign_keys = ON")
        db.execSQL(
            """
            INSERT INTO recipe_shopping_items
                (id, recipeId, recipeTitle, ingredientName, quantity, unit, supplementalInfo, isBought, createdAt, linkedIngredientId)
            VALUES (2, 10, 'Lasagnes faciles', 'mozzarella', 1.0, 'boule', NULL, 0, 1001, 20)
            """.trimIndent()
        )
        db.execSQL("DELETE FROM ingredients WHERE id = 20")

        val linkedCursor = db.query("SELECT ingredientName, linkedIngredientId FROM recipe_shopping_items WHERE id = 2")
        assertThat(linkedCursor.moveToFirst()).isTrue()
        assertThat(linkedCursor.getString(0)).isEqualTo("mozzarella")
        assertThat(linkedCursor.isNull(1)).isTrue()
        linkedCursor.close()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAllMigrationsFormContinuousChainUpToCurrentDatabaseVersion() {
        val migrations = AppDatabase.ALL_MIGRATIONS
        assertWithMessage("ALL_MIGRATIONS ne doit pas être vide")
            .that(migrations)
            .isNotEmpty()

        for (i in migrations.indices) {
            val current = migrations[i]
            assertWithMessage("La migration #${i} doit incrémenter d'une version (${current.startVersion} -> ${current.endVersion})")
                .that(current.endVersion)
                .isEqualTo(current.startVersion + 1)

            if (i > 0) {
                val previous = migrations[i - 1]
                assertWithMessage(
                    "Rupture de chaîne entre MIGRATION_${previous.startVersion}_${previous.endVersion} et MIGRATION_${current.startVersion}_${current.endVersion}"
                )
                    .that(current.startVersion)
                    .isEqualTo(previous.endVersion)
            }
        }

        val lastMigration = migrations.last()
        assertWithMessage(
            "La dernière migration doit atteindre AppDatabase.DATABASE_VERSION (${AppDatabase.DATABASE_VERSION}) pour éviter toute perte de données ou crash à la mise à jour"
        )
            .that(lastMigration.endVersion)
            .isEqualTo(AppDatabase.DATABASE_VERSION)
    }

    /**
     * Vérifie que [AppDatabase.checkpointWal] gère sans erreur une instance nulle, une instance
     * non encore ouverte, une base SQLite ouverte, et ferme bien le curseur même si `moveToFirst()` échoue.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCheckpointWal_HandlesNullClosedOpenAndFailingCursor() {
        try {
            // 1. INSTANCE == null -> retour immédiat sans erreur
            AppDatabase.closeInstance()
            AppDatabase.checkpointWal()

            // 2. INSTANCE != null mais base non encore ouverte (ouverture lazy Room) -> retour immédiat
            val db = AppDatabase.getDatabase(context)
            assertThat(db.isOpen).isFalse()
            AppDatabase.checkpointWal()

            // 3. Base ouverte -> exécute PRAGMA wal_checkpoint(TRUNCATE)
            val writableDb = db.openHelper.writableDatabase
            assertThat(writableDb.isOpen).isTrue()
            assertThat(db.isOpen).isTrue()
            AppDatabase.checkpointWal()
        } finally {
            AppDatabase.closeInstance()
        }

        // 4. Exception pendant cursor.moveToFirst() -> .use ferme bien le curseur et propage l'erreur
        val mockDb = org.mockito.kotlin.mock<AppDatabase>()
        val mockOpenHelper = org.mockito.kotlin.mock<SupportSQLiteOpenHelper>()
        val mockSqliteDb = org.mockito.kotlin.mock<androidx.sqlite.db.SupportSQLiteDatabase>()
        val mockCursor = org.mockito.kotlin.mock<android.database.Cursor>()
        org.mockito.kotlin.whenever(mockDb.isOpen).thenReturn(true)
        org.mockito.kotlin.whenever(mockDb.openHelper).thenReturn(mockOpenHelper)
        org.mockito.kotlin.whenever(mockOpenHelper.writableDatabase).thenReturn(mockSqliteDb)
        org.mockito.kotlin.whenever(mockSqliteDb.query("PRAGMA wal_checkpoint(TRUNCATE)")).thenReturn(mockCursor)
        org.mockito.kotlin.whenever(mockCursor.moveToFirst()).thenThrow(IllegalStateException("Cursor failure"))

        var caught: Throwable? = null
        try {
            AppDatabase.checkpointWal(mockDb)
        } catch (e: IllegalStateException) {
            caught = e
        }
        assertThat(caught).isInstanceOf(IllegalStateException::class.java)
        org.mockito.kotlin.verify(mockCursor).close()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSetInstanceForTesting_ReplacesClosesAndResetsSingleton() {
        val db1 = org.mockito.kotlin.mock<AppDatabase>()
        val db2 = org.mockito.kotlin.mock<AppDatabase>()
        try {
            AppDatabase.closeInstance()

            AppDatabase.setInstanceForTesting(db1)
            assertThat(AppDatabase.getDatabase(context)).isSameInstanceAs(db1)

            // Ré-injection de la même instance -> ne ferme pas db1
            AppDatabase.setInstanceForTesting(db1)
            org.mockito.kotlin.verify(db1, org.mockito.kotlin.never()).close()

            // Remplacement par db2 -> ferme db1 et retourne db2
            AppDatabase.setInstanceForTesting(db2)
            org.mockito.kotlin.verify(db1).close()
            assertThat(AppDatabase.getDatabase(context)).isSameInstanceAs(db2)

            // Réinitialisation à null -> ferme db2
            AppDatabase.setInstanceForTesting(null)
            org.mockito.kotlin.verify(db2).close()
        } finally {
            AppDatabase.closeInstance()
        }
    }
}
