package com.chefinventory.app.ui.actvity.robot

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage

/**
 * Robot Pattern helper basé sur **UI Automator** pour [com.chefinventory.app.ui.actvity.CrashActivity].
 *
 * `CrashActivity` s'exécute volontairement dans un processus isolé (`android:process=":crash"`),
 * ce qui empêche `ActivityScenario`/Espresso (mono-processus) de la piloter directement.
 */
class CrashActivityRobot(context: Context) {

    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val pkg: String = context.packageName

    fun waitUntilCrashScreenVisible(timeoutMs: Long = TIMEOUT_MS): CrashActivityRobot {
        val visible = device.wait(Until.hasObject(By.res(pkg, "tv_error_details")), timeoutMs)
        assertWithMessage("CrashActivity doit être affichée dans le processus :crash")
            .that(visible)
            .isTrue()
        assertThat(device.findObject(By.res(pkg, "tv_crash_title"))).isNotNull()
        assertThat(device.findObject(By.res(pkg, "tv_crash_subtitle"))).isNotNull()
        assertThat(device.findObject(By.res(pkg, "btn_copy"))).isNotNull()
        assertThat(device.findObject(By.res(pkg, "btn_restart"))).isNotNull()
        return this
    }

    fun verifyDetailsContain(substring: String): CrashActivityRobot {
        val details = device.findObject(By.res(pkg, "tv_error_details"))
        assertThat(details).isNotNull()
        assertThat(details.text).contains(substring)
        return this
    }

    fun tapCopy(): CrashActivityRobot {
        val btn = device.findObject(By.res(pkg, "btn_copy"))
        assertThat(btn).isNotNull()
        btn.click()
        dismissSystemClipboardOverlay()
        return this
    }

    private fun dismissSystemClipboardOverlay() {
        // Sur Android 13+, SystemUI affiche un bandeau flottant (ClipboardOverlay) en bas d'écran
        // qui recouvre btn_restart et peut intercepter le clic (ex. ouverture de Nearby Share).
        val dismissBtn = device.wait(
            Until.findObject(By.res("com.android.systemui:id/dismiss_button")),
            CLIPBOARD_OVERLAY_APPEAR_MS
        )
        if (dismissBtn != null) {
            dismissBtn.click()
            device.wait(
                Until.gone(By.res("com.android.systemui:id/dismiss_button")),
                CLIPBOARD_OVERLAY_GONE_MS
            )
        } else {
            device.wait(
                Until.gone(By.res("com.android.systemui:id/clipboard_ui")),
                CLIPBOARD_OVERLAY_GONE_MS
            )
        }
        device.waitForIdle()
    }

    fun tapRestartAndWaitForMain(timeoutMs: Long = TIMEOUT_MS): CrashActivityRobot {
        val btn = device.findObject(By.res(pkg, "btn_restart"))
        assertThat(btn).isNotNull()
        btn.click()
        val mainVisible = device.wait(Until.hasObject(By.res(pkg, "card_ingredients")), timeoutMs)
        assertWithMessage("Le bouton Redémarrer doit relancer MainActivity")
            .that(mainVisible)
            .isTrue()
        return this
    }

    fun pressHome() {
        device.pressHome()
        device.waitForIdle()
    }

    private companion object {
        const val TIMEOUT_MS: Long = 10_000L
        const val CLIPBOARD_OVERLAY_APPEAR_MS: Long = 1_500L
        const val CLIPBOARD_OVERLAY_GONE_MS: Long = 5_000L
    }
}
