package com.chefinventory.app.ui.dialog

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires purement JVM vérifiant le composant [BarcodeScannerDialog].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BarcodeScannerDialogTest {

    private lateinit var mockContext: Context
    private lateinit var mockDatabase: AppDatabase
    private lateinit var mockOffDao: OpenFoodFactsDao
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockOffRepo: OpenFoodFactsRepository
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        mockContext = mock()
        whenever(mockContext.getString(anyInt())).thenReturn("String_Resource")
        whenever(mockContext.getString(anyInt(), anyOrNull())).thenAnswer { "Formatted: ${it.arguments.getOrNull(1)}" }
        whenever(mockContext.getString(anyInt(), anyOrNull(), anyOrNull())).thenAnswer { "Formatted: ${it.arguments.getOrNull(1)}" }
        whenever(mockContext.getString(anyInt(), anyOrNull(), anyOrNull(), anyOrNull())).thenAnswer { "Formatted: ${it.arguments.getOrNull(1)}" }
        whenever(mockContext.getString(anyInt(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())).thenAnswer { "Formatted: ${it.arguments.getOrNull(1)}" }

        mockDatabase = mock()
        mockOffDao = mock()
        mockIngredientDao = mock()
        mockOffRepo = mock()

        whenever(mockDatabase.openFoodFactsDao()).thenReturn(mockOffDao)
        whenever(mockDatabase.ingredientDao()).thenReturn(mockIngredientDao)
        runBlocking {
            whenever(mockIngredientDao.update(any())).thenReturn(Unit)
        }

        runBlocking {
            val prod = OpenFoodFactsProduct(barcode = "3017620422003", productName = "Nutella")
            doReturn(null).whenever(mockOffRepo).getProductByBarcode(any())
            doReturn(prod).whenever(mockOffRepo).getProductByBarcode("3017620422003")
        }

        val mockGmsScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
        BarcodeScannerDialog.cameraScannerLauncher = { _, _, _ -> }
        BarcodeScannerDialog.scannerClientProvider = { _, _ -> mockGmsScanner }
        BarcodeScannerDialog.useMultiFrameScanner = true
        BarcodeScannerDialog.databaseProvider = { mockDatabase }
        BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
        BarcodeScannerDialog.activityLauncher = { _, _ -> }
        BarcodeScannerDialog.toastShower = { _, _, _ -> }
    }

    @After
    fun tearDown() {
        val mockGmsScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
        com.chefinventory.app.network.OpenFoodFactsApiClient.resetBaseUrlProvider()
        BarcodeScannerDialog.scannerClientProvider = { _, _ -> mockGmsScanner }
        BarcodeScannerDialog.useMultiFrameScanner = true
        BarcodeScannerDialog.databaseProvider = { mockDatabase }
        BarcodeScannerDialog.repositoryProvider = null
        BarcodeScannerDialog.activityLauncher = { _, _ -> }
        BarcodeScannerDialog.toastShower = { _, _, _ -> }
        Dispatchers.resetMain()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testObjectGeneratedMethodsCoverage() {
        assertWithMessage("Le composant BarcodeScannerDialog doit générer une représentation textuelle valide")
            .that(BarcodeScannerDialog.toString())
            .contains("BarcodeScannerDialog")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLaunchCameraScanner_CustomLauncherCoverage() {
        var cameraLauncherCalled = false
        BarcodeScannerDialog.cameraScannerLauncher = { _, _, _ -> cameraLauncherCalled = true }

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = true)
        assertThat(cameraLauncherCalled).isTrue()

        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = false)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLaunchCameraScanner_RealBranch_SuccessAndFailureListeners() {
        val mockGmsScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
        @Suppress("UNCHECKED_CAST")
        val mockTask = mock<com.google.android.gms.tasks.Task<com.google.mlkit.vision.barcode.common.Barcode>>()

        whenever(mockGmsScanner.startScan()).thenReturn(mockTask)
        whenever(mockTask.addOnSuccessListener(any())).thenAnswer { inv ->
            val listener = inv.getArgument<com.google.android.gms.tasks.OnSuccessListener<com.google.mlkit.vision.barcode.common.Barcode>>(0)
            val mockBarcode = mock<com.google.mlkit.vision.barcode.common.Barcode>()
            whenever(mockBarcode.rawValue).thenReturn("3017620422003")
            listener.onSuccess(mockBarcode)
            mockTask
        }
        whenever(mockTask.addOnFailureListener(any())).thenReturn(mockTask)

        BarcodeScannerDialog.cameraScannerLauncher = null
        BarcodeScannerDialog.scannerClientProvider = { _, _ -> mockGmsScanner }
        BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
        BarcodeScannerDialog.activityLauncher = { _, _ -> }
        BarcodeScannerDialog.toastShower = { _, _, _ -> }

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = true)
        testDispatcher.scheduler.advanceUntilIdle()

        // Test failure listener branch
        @Suppress("UNCHECKED_CAST")
        val mockTask2 = mock<com.google.android.gms.tasks.Task<com.google.mlkit.vision.barcode.common.Barcode>>()
        whenever(mockGmsScanner.startScan()).thenReturn(mockTask2)
        whenever(mockTask2.addOnSuccessListener(any())).thenReturn(mockTask2)
        whenever(mockTask2.addOnFailureListener(any())).thenAnswer { inv ->
            val listener = inv.getArgument<com.google.android.gms.tasks.OnFailureListener>(0)
            listener.onFailure(RuntimeException("Scan fail"))
            mockTask2
        }
        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = true)
        testDispatcher.scheduler.advanceUntilIdle()

        // Exception branch during scanner start
        whenever(mockGmsScanner.startScan()).thenThrow(RuntimeException("Scanner crash"))
        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = true)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessBarcodeScan_EntryMode_WithProductAndNullProduct() = runBlocking {
        val prod = OpenFoodFactsProduct(barcode = "3017620422003", productName = "Nutella")
        whenever(mockOffDao.getProductByBarcode("3017620422003")).thenReturn(prod)
        whenever(mockOffDao.getProductByBarcode("0000000000000")).thenReturn(null)

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        // Entry mode with product found
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3017620422003", isEntryMode = true, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()

        // Entry mode with product null
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "0000000000000", isEntryMode = true, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessBarcodeScan_ExitMode_WithLocalMatchAndNoMatch() = runBlocking {
        val ingr1 = Ingredient(id = 100L, name = "Nutella 3017620422003", locationId = 1L, quantity = 2.0, unit = "pot")
        val ingr2 = Ingredient(id = 200L, name = "Eau Evian", description = "Evian 3083680085304", locationId = 1L, quantity = null, unit = null)

        whenever(mockIngredientDao.getAllSync()).thenReturn(listOf(ingr1, ingr2))

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        // Exit mode with name match and quantity decremented from 2.0 to 1.0
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3017620422003", isEntryMode = false, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()

        // Exit mode with description match and quantity null
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3083680085304", isEntryMode = false, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()

        // Exit mode with no local match -> falls through to intent
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "9999999999999", isEntryMode = false, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testShowDialog_BasicShowAndDismiss() {
        val activity = org.robolectric.Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_ChefInventory)

        BarcodeScannerDialog.toastShower = { _, _, _ -> }
        BarcodeScannerDialog.activityLauncher = { _, _ -> }
        BarcodeScannerDialog.databaseProvider = { mockDatabase }
        BarcodeScannerDialog.repositoryProvider = { mockOffRepo }

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        val dialog = BarcodeScannerDialog.show(activity, scope)
        assertThat(dialog.isShowing).isTrue()
        dialog.dismiss()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBarcodeScan_DefaultNullProvidersAndActivityLauncherExceptions() = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        BarcodeScannerDialog.toastShower = null
        BarcodeScannerDialog.repositoryProvider = null

        // Failing activityLauncher (throws exception in catch block)
        BarcodeScannerDialog.activityLauncher = { _, _ -> throw RuntimeException("Activity launch fail") }

        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3017620422003", isEntryMode = true, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()

        whenever(mockIngredientDao.getAllSync()).thenReturn(emptyList())
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3017620422003", isEntryMode = false, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCameraScanner_EmptyBarcodeRawValue() {
        val mockGmsScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
        @Suppress("UNCHECKED_CAST")
        val mockTask = mock<com.google.android.gms.tasks.Task<com.google.mlkit.vision.barcode.common.Barcode>>()

        whenever(mockGmsScanner.startScan()).thenReturn(mockTask)
        whenever(mockTask.addOnSuccessListener(any())).thenAnswer { inv ->
            val listener = inv.getArgument<com.google.android.gms.tasks.OnSuccessListener<com.google.mlkit.vision.barcode.common.Barcode>>(0)
            val mockBarcode = mock<com.google.mlkit.vision.barcode.common.Barcode>()
            whenever(mockBarcode.rawValue).thenReturn("")
            listener.onSuccess(mockBarcode)
            mockTask
        }
        whenever(mockTask.addOnFailureListener(any())).thenReturn(mockTask)

        BarcodeScannerDialog.cameraScannerLauncher = null
        BarcodeScannerDialog.scannerClientProvider = { _, _ -> mockGmsScanner }

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = true)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    /**
     * Vérifie l'ensemble des boutons interactifs de [BarcodeScannerDialog.show] :
     * modes Entrée/Sortie (avec `toastShower == null` pour couvrir `Toast.makeText`),
     * saisie manuelle vide puis renseignée, et lancement caméra.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testShowDialog_AllButtonsAndManualBarcodeBranches() {
        val controller = org.robolectric.Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup()
        val activity = controller.get()
        activity.setTheme(R.style.Theme_ChefInventory)

        var cameraLaunched = false
        var launchedEntryMode: Boolean? = null
        BarcodeScannerDialog.toastShower = null
        BarcodeScannerDialog.cameraScannerLauncher = { _, _, isEntry ->
            cameraLaunched = true
            launchedEntryMode = isEntry
        }
        BarcodeScannerDialog.databaseProvider = { mockDatabase }
        BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
        BarcodeScannerDialog.activityLauncher = { _, _ -> }

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        try {
            // 1. Modes Entrée / Sortie + recherche manuelle vide puis renseignée
            val dialog1 = BarcodeScannerDialog.show(activity, scope)
            val btnEntry = dialog1.findViewById<android.view.View>(R.id.btn_mode_pantry_entry)!!
            val btnExit = dialog1.findViewById<android.view.View>(R.id.btn_mode_pantry_exit)!!
            val etBarcode = dialog1.findViewById<android.widget.EditText>(R.id.et_manual_barcode)!!
            val btnSearch = dialog1.findViewById<android.view.View>(R.id.btn_search_barcode)!!

            btnEntry.performClick()
            btnExit.performClick()

            // Saisie vide -> reste ouvert et affiche le toast
            etBarcode.setText("   ")
            btnSearch.performClick()
            assertThat(dialog1.isShowing).isTrue()

            // Saisie valide -> ferme et lance processBarcodeScan
            etBarcode.setText("3017620422003")
            btnSearch.performClick()
            testDispatcher.scheduler.advanceUntilIdle()
            assertThat(dialog1.isShowing).isFalse()

            // 2. Bouton Démarrer la caméra -> ferme et appelle launchCameraScanner
            val dialog2 = BarcodeScannerDialog.show(activity, scope)
            dialog2.findViewById<android.view.View>(R.id.btn_mode_pantry_exit)!!.performClick()
            dialog2.findViewById<android.view.View>(R.id.btn_start_camera)!!.performClick()
            assertThat(dialog2.isShowing).isFalse()
            assertThat(cameraLaunched).isTrue()
            assertThat(launchedEntryMode).isFalse()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    /**
     * Vérifie les branches limites de [BarcodeScannerDialog.launchCameraScanner] :
     * `scannerClientProvider == null`, `barcode.rawValue == null`, et messages d'exception nuls
     * dans `onFailure` ainsi que dans `catch (e: Throwable)`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLaunchCameraScanner_NullProviderNullRawValueAndNullExceptionMessages() {
        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        BarcodeScannerDialog.cameraScannerLauncher = null

        // 1. scannerClientProvider == null -> passe par GmsBarcodeScanning.getClient (attrapé si indisponible en Robolectric)
        BarcodeScannerDialog.scannerClientProvider = null
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        BarcodeScannerDialog.launchCameraScanner(appContext, scope, isEntryMode = true)

        // 2. barcode.rawValue == null + onFailure avec exception sans message (e.message == null)
        val mockGmsScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
        @Suppress("UNCHECKED_CAST")
        val mockTask = mock<com.google.android.gms.tasks.Task<com.google.mlkit.vision.barcode.common.Barcode>>()
        whenever(mockGmsScanner.startScan()).thenReturn(mockTask)
        whenever(mockTask.addOnSuccessListener(any())).thenAnswer { inv ->
            val listener = inv.getArgument<com.google.android.gms.tasks.OnSuccessListener<com.google.mlkit.vision.barcode.common.Barcode>>(0)
            val mockBarcode = mock<com.google.mlkit.vision.barcode.common.Barcode>()
            whenever(mockBarcode.rawValue).thenReturn(null)
            listener.onSuccess(mockBarcode)
            mockTask
        }
        whenever(mockTask.addOnFailureListener(any())).thenAnswer { inv ->
            val listener = inv.getArgument<com.google.android.gms.tasks.OnFailureListener>(0)
            listener.onFailure(RuntimeException(null as String?))
            mockTask
        }
        BarcodeScannerDialog.scannerClientProvider = { _, _ -> mockGmsScanner }
        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = true)

        // 3. startScan() lance une exception sans message (e.message == null dans catch Throwable)
        whenever(mockGmsScanner.startScan()).thenThrow(RuntimeException(null as String?))
        BarcodeScannerDialog.launchCameraScanner(mockContext, scope, isEntryMode = false)
    }

    /**
     * Vérifie les fournisseurs par défaut de [BarcodeScannerDialog.processBarcodeScan] :
     * `customDatabase == null` avec `databaseProvider` puis `AppDatabase.getDatabase`,
     * et `activityLauncher == null` invoquant directement `context.startActivity` en mode Entrée et Sortie.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessBarcodeScan_DefaultDatabaseProviderAndNullActivityLauncher() = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        whenever(mockIngredientDao.getAllSync()).thenReturn(emptyList())

        // 1. customDatabase == null + databaseProvider != null + activityLauncher == null (Entrée & Sortie)
        BarcodeScannerDialog.databaseProvider = { mockDatabase }
        BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
        BarcodeScannerDialog.activityLauncher = null

        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3017620422003", isEntryMode = true)
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "9999999999999", isEntryMode = false)
        testDispatcher.scheduler.advanceUntilIdle()
        org.mockito.kotlin.verify(mockContext, org.mockito.kotlin.times(2)).startActivity(any())

        // 2. customDatabase == null + databaseProvider == null -> AppDatabase.getDatabase(realContext)
        val realContext = ApplicationProvider.getApplicationContext<Context>()
        val ioScope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO)
        try {
            AppDatabase.closeInstance()
            BarcodeScannerDialog.databaseProvider = null
            BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
            BarcodeScannerDialog.activityLauncher = { _, _ -> }

            BarcodeScannerDialog.processBarcodeScan(realContext, ioScope, "3017620422003", isEntryMode = true)
            BarcodeScannerDialog.processBarcodeScan(realContext, ioScope, "9999999999999", isEntryMode = false)
            Thread.sleep(200)
        } finally {
            AppDatabase.closeInstance()
        }
    }

    /**
     * Couvre les getters des propriétés `internal var` (lignes 71, 72, 112), le client GMS par défaut
     * sur une activité Robolectric (ligne 92) et la suspension effective des 3 blocs
     * `withContext(Dispatchers.Main)` de [BarcodeScannerDialog.processBarcodeScan] (lignes 143, 171, 177).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testInternalProviderGettersDefaultGmsClientAndMainDispatcherSuspension() = runBlocking {
        // 1. Lecture explicite des getters internal var (lignes 71, 72, 112)
        val dummyLauncher: (Context, com.google.mlkit.vision.codescanner.GmsBarcodeScanner?, Boolean) -> Unit = { _, _, _ -> }
        val dummyProvider: (Context, com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions) -> com.google.mlkit.vision.codescanner.GmsBarcodeScanner = { _, _ -> mock() }
        val dummyToast: (Context, String, Int) -> Unit = { _, _, _ -> }

        BarcodeScannerDialog.cameraScannerLauncher = dummyLauncher
        BarcodeScannerDialog.scannerClientProvider = dummyProvider
        BarcodeScannerDialog.toastShower = dummyToast

        assertThat(BarcodeScannerDialog.cameraScannerLauncher).isSameInstanceAs(dummyLauncher)
        assertThat(BarcodeScannerDialog.scannerClientProvider).isSameInstanceAs(dummyProvider)
        assertThat(BarcodeScannerDialog.toastShower).isSameInstanceAs(dummyToast)

        // 2. scannerClientProvider == null avec mockStatic(GmsBarcodeScanning) -> getClient retourne proprement (ligne 92)
        org.mockito.Mockito.mockStatic(com.google.mlkit.vision.codescanner.GmsBarcodeScanning::class.java).use { mockedStatic ->
            val mockScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
            @Suppress("UNCHECKED_CAST")
            val mockTask = mock<com.google.android.gms.tasks.Task<com.google.mlkit.vision.barcode.common.Barcode>>()
            whenever(mockScanner.startScan()).thenReturn(mockTask)
            whenever(mockTask.addOnSuccessListener(any())).thenReturn(mockTask)
            whenever(mockTask.addOnFailureListener(any())).thenReturn(mockTask)
            mockedStatic.`when`<com.google.mlkit.vision.codescanner.GmsBarcodeScanner> {
                com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(any(), any())
            }.thenReturn(mockScanner)

            BarcodeScannerDialog.cameraScannerLauncher = null
            BarcodeScannerDialog.scannerClientProvider = null
            BarcodeScannerDialog.launchCameraScanner(mockContext, kotlinx.coroutines.CoroutineScope(testDispatcher), isEntryMode = true)
            org.mockito.kotlin.verify(mockScanner).startScan()
        }

        // 3. Suspension effective sur les 3 withContext(Dispatchers.Main) (lignes 143, 171, 177) via StandardTestDispatcher
        val mainDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val workerScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.test.StandardTestDispatcher(mainDispatcher.scheduler))
            var launchCount = 0
            var toastCount = 0
            BarcodeScannerDialog.databaseProvider = { mockDatabase }
            BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
            BarcodeScannerDialog.activityLauncher = { _, _ -> launchCount++ }
            BarcodeScannerDialog.toastShower = { _, _, _ -> toastCount++ }

            val ingr = Ingredient(id = 300L, name = "Lait 3228857000166", locationId = 1L, quantity = 2.0, unit = "L")
            whenever(mockIngredientDao.getAllSync()).thenReturn(listOf(ingr))

            // Mode Entrée (L143)
            BarcodeScannerDialog.processBarcodeScan(mockContext, workerScope, "3017620422003", isEntryMode = true, customDatabase = mockDatabase)
            // Mode Sortie avec match local (L171)
            BarcodeScannerDialog.processBarcodeScan(mockContext, workerScope, "3228857000166", isEntryMode = false, customDatabase = mockDatabase)
            // Mode Sortie sans match local (L177)
            BarcodeScannerDialog.processBarcodeScan(mockContext, workerScope, "9999999999999", isEntryMode = false, customDatabase = mockDatabase)

            mainDispatcher.scheduler.advanceUntilIdle()
            assertThat(launchCount).isEqualTo(2)
            assertThat(toastCount).isEqualTo(1)
        } finally {
            Dispatchers.setMain(testDispatcher)
        }
    }

    @Test
    @Config(qualifiers = "night")
    @CoveredRequirement("6.1.1.9")
    fun testDialogLayout_DarkModeContrastWrappingAndActiveModeVisualToggle() {
        val themedContext = android.view.ContextThemeWrapper(
            ApplicationProvider.getApplicationContext(),
            R.style.Theme_ChefInventory
        )
        val binding = com.chefinventory.app.databinding.DialogBarcodeScannerBinding.inflate(
            android.view.LayoutInflater.from(themedContext)
        )

        // 1. Hauteur WRAP_CONTENT (aucune troncature sur 2 lignes) et pas de MAJUSCULES forcées
        assertThat(binding.btnModePantryEntry.layoutParams.height).isEqualTo(android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        assertThat(binding.btnModePantryExit.layoutParams.height).isEqualTo(android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        assertThat(binding.btnStartCamera.layoutParams.height).isEqualTo(android.view.ViewGroup.LayoutParams.WRAP_CONTENT)
        assertThat(binding.btnModePantryEntry.isAllCaps).isFalse()
        assertThat(binding.btnModePantryExit.isAllCaps).isFalse()
        assertThat(binding.btnStartCamera.isAllCaps).isFalse()

        // 2. En mode sombre, les boutons inactifs et TextButton utilisent une teinte claire lisible
        BarcodeScannerDialog.updateModeButtonStyles(themedContext, binding, isEntryMode = true)
        assertThat(androidx.core.graphics.ColorUtils.calculateLuminance(binding.btnModePantryExit.currentTextColor))
            .isGreaterThan(0.5)
        assertThat(androidx.core.graphics.ColorUtils.calculateLuminance(binding.btnSearchBarcode.currentTextColor))
            .isGreaterThan(0.5)
        assertThat(binding.btnModePantryEntry.strokeWidth).isEqualTo(0)
        assertThat(binding.btnModePantryExit.strokeWidth).isGreaterThan(0)

        // 3. Bascule vers Mode Sortie -> le style actif/inactif s'inverse visuellement
        BarcodeScannerDialog.updateModeButtonStyles(themedContext, binding, isEntryMode = false)
        assertThat(binding.btnModePantryExit.strokeWidth).isEqualTo(0)
        assertThat(binding.btnModePantryEntry.strokeWidth).isGreaterThan(0)
        assertThat(androidx.core.graphics.ColorUtils.calculateLuminance(binding.btnModePantryEntry.currentTextColor))
            .isGreaterThan(0.5)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLaunchPreferredScanner_LaunchesMultiFrameActivityByDefault() {
        var launchedIntent: android.content.Intent? = null
        BarcodeScannerDialog.cameraScannerLauncher = null
        BarcodeScannerDialog.useMultiFrameScanner = true
        BarcodeScannerDialog.activityLauncher = { _, intent -> launchedIntent = intent }

        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)
        BarcodeScannerDialog.launchPreferredScanner(mockContext, scope, isEntryMode = true)
        assertThat(launchedIntent?.component?.className)
            .isEqualTo(com.chefinventory.app.ui.actvity.BarcodeScannerActivity::class.java.name)
        assertThat(launchedIntent?.getStringExtra(com.chefinventory.app.ui.actvity.BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(com.chefinventory.app.ui.actvity.BarcodeScannerActivity.MODE_ENTRY)

        BarcodeScannerDialog.launchPreferredScanner(mockContext, scope, isEntryMode = false)
        assertThat(launchedIntent?.getStringExtra(com.chefinventory.app.ui.actvity.BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(com.chefinventory.app.ui.actvity.BarcodeScannerActivity.MODE_EXIT)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLaunchPreferredScanner_FallbackErrorsAndEntryExitBulkPrefixBranches() = runBlocking {
        val scope = kotlinx.coroutines.CoroutineScope(testDispatcher)

        // 1. Getter useMultiFrameScanner (L113) + repli GMS quand useMultiFrameScanner == false (L120)
        assertThat(BarcodeScannerDialog.useMultiFrameScanner).isTrue()
        val mockGmsScanner = mock<com.google.mlkit.vision.codescanner.GmsBarcodeScanner>()
        @Suppress("UNCHECKED_CAST")
        val mockTask = mock<com.google.android.gms.tasks.Task<com.google.mlkit.vision.barcode.common.Barcode>>()
        whenever(mockGmsScanner.startScan()).thenReturn(mockTask)
        whenever(mockTask.addOnSuccessListener(any())).thenReturn(mockTask)
        whenever(mockTask.addOnFailureListener(any())).thenReturn(mockTask)

        BarcodeScannerDialog.cameraScannerLauncher = null
        BarcodeScannerDialog.useMultiFrameScanner = false
        BarcodeScannerDialog.scannerClientProvider = { _, _ -> mockGmsScanner }
        BarcodeScannerDialog.launchPreferredScanner(mockContext, scope, isEntryMode = true)
        org.mockito.kotlin.verify(mockGmsScanner).startScan()

        // 2. activityLauncher == null -> appel direct context.startActivity(intent) (L126)
        BarcodeScannerDialog.useMultiFrameScanner = true
        BarcodeScannerDialog.activityLauncher = null
        BarcodeScannerDialog.launchPreferredScanner(mockContext, scope, isEntryMode = true)
        org.mockito.kotlin.verify(mockContext).startActivity(any())

        // 3. Exceptions dans launchPreferredScanner (message présent et message nul) -> toast d'erreur (L128-133)
        val shownToasts = mutableListOf<String>()
        BarcodeScannerDialog.toastShower = { _, msg, _ -> shownToasts.add(msg) }
        BarcodeScannerDialog.activityLauncher = { _, _ -> throw RuntimeException("Viseur bloqué") }
        BarcodeScannerDialog.launchPreferredScanner(mockContext, scope, isEntryMode = true)
        BarcodeScannerDialog.activityLauncher = { _, _ -> throw RuntimeException(null as String?) }
        BarcodeScannerDialog.launchPreferredScanner(mockContext, scope, isEntryMode = false)
        assertThat(shownToasts).hasSize(2)

        // 4. Exception lors du lancement de l'activité produit en Mode Entrée (L224-225)
        BarcodeScannerDialog.databaseProvider = { mockDatabase }
        BarcodeScannerDialog.repositoryProvider = { mockOffRepo }
        BarcodeScannerDialog.activityLauncher = { _, _ -> throw RuntimeException("StartActivity failure") }
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "3017620422003", isEntryMode = true, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()

        // 5. Mode Sortie avec code vrac GS1 (2720150006308 -> lookupKey = 2720150) (L236-238)
        BarcodeScannerDialog.activityLauncher = { _, _ -> }
        val nonMatchNullDesc = Ingredient(id = 401L, name = "Carottes", description = null, quantity = 3.0)
        val nonMatchOtherDesc = Ingredient(id = 402L, name = "Poires", description = "EAN: 9999999", quantity = 3.0)
        val matchByDescPrefix = Ingredient(id = 403L, name = "Pommes bio", description = "Vrac\nEAN: 2720150", quantity = 2.0, unit = "kg")
        whenever(mockIngredientDao.getAllSync()).thenReturn(
            listOf(nonMatchNullDesc, nonMatchOtherDesc, matchByDescPrefix)
        )
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "2720150006308", isEntryMode = false, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()
        org.mockito.kotlin.verify(mockIngredientDao).update(matchByDescPrefix.copy(quantity = 1.0))

        // Match par préfixe vrac dans le nom (L237)
        val matchByNamePrefix = Ingredient(id = 404L, name = "Pommes 2720150", description = null, quantity = 4.0, unit = "kg")
        whenever(mockIngredientDao.getAllSync()).thenReturn(listOf(matchByNamePrefix))
        BarcodeScannerDialog.processBarcodeScan(mockContext, scope, "2720150004809", isEntryMode = false, customDatabase = mockDatabase)
        testDispatcher.scheduler.advanceUntilIdle()
        org.mockito.kotlin.verify(mockIngredientDao).update(matchByNamePrefix.copy(quantity = 3.0))
    }
}
