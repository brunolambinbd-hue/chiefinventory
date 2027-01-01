package com.chefinventory.app.ui.actvity.robot

import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.BackupActivity] instrumented tests.
 */
class BackupActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): BackupActivityRobot {
        waitUntilDisplayed(R.id.btn_backup)
        checkDisplayed(R.id.btn_restore)
        checkDisplayed(R.id.btn_diagnostic)
        checkDisplayed(R.id.btn_test_crash)
        checkDisplayed(R.id.tv_version_info)
        return this
    }

    fun verifyVersionContains(substring: String): BackupActivityRobot {
        waitUntilTextContains(R.id.tv_version_info, substring)
        return this
    }

    fun tapDiagnostic(): BackupActivityRobot {
        tap(R.id.btn_diagnostic)
        return this
    }
}
