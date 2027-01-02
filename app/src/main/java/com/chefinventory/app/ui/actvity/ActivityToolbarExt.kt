package com.chefinventory.app.ui.actvity

import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar

/**
 * Configure [toolbar] comme barre d'action de l'activité avec navigation Up active
 * et, si [title] est fourni, un titre dynamique (conserve le titre XML lorsque [title] vaut `null`).
 */
internal fun AppCompatActivity.configureToolbar(
    toolbar: Toolbar,
    title: CharSequence? = null
) {
    setSupportActionBar(toolbar)
    val actionBar = supportActionBar ?: return
    actionBar.setDisplayHomeAsUpEnabled(true)
    if (title != null) {
        actionBar.title = title
    }
}
