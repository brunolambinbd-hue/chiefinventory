package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityImportRecipePacksBinding
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Activity permettant d'importer les packs régionaux de recettes (Belgique, Italie, France)
 * dans la base Room locale avec retour utilisateur et traçabilité TDO.
 */
class ImportRecipePacksActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImportRecipePacksBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImportRecipePacksBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNightMode
            isAppearanceLightNavigationBars = !isNightMode
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            title = getString(R.string.import_packs_title)
        }
        LogManager.i(TAG, TraceMessages.ImportRecipePacks.SCREEN_OPENED)

        binding.btnImportBe.setOnClickListener {
            importPack(ASSET_PACK_BE, getString(R.string.pack_name_belgique))
        }

        binding.btnImportIt.setOnClickListener {
            importPack(ASSET_PACK_IT, getString(R.string.pack_name_italie))
        }

        binding.btnImportFr.setOnClickListener {
            importPack(ASSET_PACK_FR, getString(R.string.pack_name_france))
        }
    }

    internal fun importPack(assetPath: String, packName: String) {
        LogManager.i(TAG, TraceMessages.ImportRecipePacks.importStarted(assetPath))
        lifecycleScope.launch(ioDispatcher) {
            try {
                val result = packImporter(applicationContext, assetPath)
                LogManager.i(
                    TAG,
                    TraceMessages.ImportRecipePacks.importCompleted(
                        assetPath = assetPath,
                        inserted = result.insertedCount,
                        updated = result.updatedCount
                    )
                )
                val msg = formatImportResultMessage(this@ImportRecipePacksActivity, packName, result)
                withContext(mainDispatcher) {
                    Toast.makeText(this@ImportRecipePacksActivity, msg, Toast.LENGTH_LONG).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.ImportRecipePacks.importFailed(assetPath),
                    throwable = e,
                    fallbackMessage = TraceMessages.ImportRecipePacks.IMPORT_FALLBACK
                )
                withContext(mainDispatcher) {
                    Toast.makeText(
                        this@ImportRecipePacksActivity,
                        getString(R.string.import_pack_toast_error, packName),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "ImportRecipePacksActivity"

        const val ASSET_PACK_BE: String = "seeds/recipes_seed_be.json"
        const val ASSET_PACK_IT: String = "seeds/recipes_seed_it.json"
        const val ASSET_PACK_FR: String = "seeds/recipes_seed_fr.json"

        private val DEFAULT_PACK_IMPORTER: suspend (Context, String) -> StarterRecipeSeedLoader.ImportSeedResult =
            { appContext, assetPath ->
                val db = AppDatabase.getDatabase(appContext)
                StarterRecipeSeedLoader.importCountryPackToDatabase(appContext, db, assetPath)
            }

        internal var packImporter: suspend (Context, String) -> StarterRecipeSeedLoader.ImportSeedResult =
            DEFAULT_PACK_IMPORTER
        internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
        internal var mainDispatcher: CoroutineDispatcher = Dispatchers.Main

        internal fun resetTestHooks() {
            packImporter = DEFAULT_PACK_IMPORTER
            ioDispatcher = Dispatchers.IO
            mainDispatcher = Dispatchers.Main
        }

        fun createIntent(context: Context): Intent =
            Intent(context, ImportRecipePacksActivity::class.java)

        internal fun formatImportResultMessage(
            context: Context,
            packName: String,
            result: StarterRecipeSeedLoader.ImportSeedResult
        ): String = when {
            result.insertedCount > 0 -> context.getString(
                R.string.import_pack_toast_new,
                result.insertedCount,
                packName
            )
            result.updatedCount > 0 -> context.getString(
                R.string.import_pack_toast_updated,
                packName,
                result.updatedCount
            )
            else -> context.getString(
                R.string.import_pack_toast_already_up_to_date,
                packName
            )
        }
    }
}
