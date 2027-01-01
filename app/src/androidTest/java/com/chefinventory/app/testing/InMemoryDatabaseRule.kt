package com.chefinventory.app.testing

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.parabd.lib.traceability.utils.BreadcrumbManager
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * JUnit rule isolating every instrumented Activity test on a fresh in-memory Room [AppDatabase].
 *
 * - Replaces the [AppDatabase] singleton via [AppDatabase.setInstanceForTesting] and resets
 *   [ChefInventoryApplication] repositories/caches so Activities and ViewModels never touch
 *   the device's persisted database.
 * - Cleans up static caches and network stubs in [finished].
 *
 * @param seedDefaultLocations When `true`, attaches [AppDatabase.DB_CALLBACK] so default
 *   ingredient/recipe locations (`Frigo`, `Placard`, `Entrée`, etc.) are pre-populated.
 */
class InMemoryDatabaseRule(
    private val seedDefaultLocations: Boolean = true
) : TestWatcher() {

    lateinit var context: Context
        private set

    lateinit var application: ChefInventoryApplication
        private set

    lateinit var database: AppDatabase
        private set

    override fun starting(description: Description) {
        BreadcrumbManager.clear()
        context = ApplicationProvider.getApplicationContext()
        application = context as ChefInventoryApplication

        val builder = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
        if (seedDefaultLocations) {
            builder.addCallback(AppDatabase.DB_CALLBACK)
        }
        database = builder.build()

        AppDatabase.setInstanceForTesting(database)
        application.resetRepositories()
        // Trigger onCreate callback eagerly when default locations are requested
        if (seedDefaultLocations) {
            database.openHelper.writableDatabase
        }
    }

    override fun finished(description: Description) {
        BreadcrumbManager.clear()
        OpenFoodFactsApiClient.resetBaseUrlProvider()
        OcrVocabularyLoader.clearCache()
        if (::application.isInitialized) {
            application.resetRepositories()
        }
        AppDatabase.closeInstance()
    }
}
