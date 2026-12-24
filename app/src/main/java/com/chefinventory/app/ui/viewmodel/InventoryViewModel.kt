package com.chefinventory.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel

/**
 * ViewModel dédié à l'écran de scan d'inventaire.
 *
 * @param application Instance [Application] hôte.
 */
class InventoryViewModel(
    application: Application
) : AndroidViewModel(application)
