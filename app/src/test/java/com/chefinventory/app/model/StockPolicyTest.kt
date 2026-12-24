package com.chefinventory.app.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests unitaires dédiés pour l'objet de constantes [StockPolicy].
 */
class StockPolicyTest {

    @Test
    fun `StockPolicy constants should match database expected values`() {
        assertThat(StockPolicy.PERMANENT).isEqualTo("PERMANENT")
        assertThat(StockPolicy.ON_DEMAND).isEqualTo("ON_DEMAND")
        assertThat(StockPolicy.GARDEN).isEqualTo("GARDEN")
    }

    @Test
    fun `requiresRestockPolicy should return true only for PERMANENT`() {
        assertThat(StockPolicy.requiresRestockPolicy(StockPolicy.PERMANENT)).isTrue()
        assertThat(StockPolicy.requiresRestockPolicy("permanent")).isTrue()
        assertThat(StockPolicy.requiresRestockPolicy(StockPolicy.ON_DEMAND)).isFalse()
        assertThat(StockPolicy.requiresRestockPolicy(StockPolicy.GARDEN)).isFalse()
        assertThat(StockPolicy.requiresRestockPolicy(null)).isFalse()
    }

    @Test
    fun `isValid should validate known StockPolicy values only`() {
        assertThat(StockPolicy.isValid("PERMANENT")).isTrue()
        assertThat(StockPolicy.isValid("  permanent  ")).isTrue()
        assertThat(StockPolicy.isValid("on_demand")).isTrue()
        assertThat(StockPolicy.isValid("GARDEN")).isTrue()
        assertThat(StockPolicy.isValid("UNKNOWN")).isFalse()
        assertThat(StockPolicy.isValid("")).isFalse()
        assertThat(StockPolicy.isValid("   ")).isFalse()
        assertThat(StockPolicy.isValid(null)).isFalse()
    }
}
