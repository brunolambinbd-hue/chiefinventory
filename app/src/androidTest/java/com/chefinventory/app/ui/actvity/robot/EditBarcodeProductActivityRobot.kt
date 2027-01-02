package com.chefinventory.app.ui.actvity.robot

import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.EditBarcodeProductActivity] instrumented tests.
 */
class EditBarcodeProductActivityRobot : ScreenRobot() {

    fun verifyFormVisible(): EditBarcodeProductActivityRobot {
        waitUntilDisplayed(R.id.et_barcode)
        checkDisplayed(R.id.et_product_name)
        checkDisplayed(R.id.et_brand)
        return this
    }

    fun fillProductForm(
        barcode: String,
        name: String,
        brand: String,
        quantity: String,
        nutriScore: String
    ): EditBarcodeProductActivityRobot {
        replaceInputText(R.id.et_barcode, barcode)
        replaceInputText(R.id.et_product_name, name)
        replaceInputText(R.id.et_brand, brand)
        replaceInputText(R.id.et_quantity, quantity)
        replaceInputText(R.id.et_nutriscore, nutriScore)
        return this
    }

    fun verifyProductName(expectedName: String): EditBarcodeProductActivityRobot {
        waitUntilText(R.id.et_product_name, expectedName)
        return this
    }

    fun tapSave(): EditBarcodeProductActivityRobot {
        scrollToAndTap(R.id.btn_save_product)
        return this
    }
}
