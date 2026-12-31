package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class BarcodeConsensusTrackerTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun isValidGs1Checksum_acceptsRealValidEan13UpcAEan8AndUpcE() {
        // EAN-13 réels (Weleda, rasoirs, vrac 630g, Skyr, avec espaces/tirets)
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("3596200056116")).isTrue()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("3 596200 056116")).isTrue()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("5407007650477")).isTrue()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("2720150006308")).isTrue()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("5430002484518")).isTrue()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("3017620422003")).isTrue()

        // EAN-8 valide
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("54008304")).isTrue()

        // UPC-A (12 chiffres) valide
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("042100005264")).isTrue()

        // UPC-E (8 chiffres) valide correspondant à 042100005264
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("04252614")).isTrue()
        assertThat(BarcodeConsensusTracker.expandUpcEToUpcA("04252614")).isEqualTo("042100005264")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun isValidGs1Checksum_rejectsCorruptedDigitsAndInvalidLengths() {
        // Clé corrompue sur EAN-13, EAN-8, UPC-A, UPC-E
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("3596200056117")).isFalse()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("54008305")).isFalse()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("042100005265")).isFalse()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("04252615")).isFalse()

        // Longueurs invalides
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("")).isFalse()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("123456")).isFalse()
        assertThat(BarcodeConsensusTracker.isValidGs1Checksum("123456789012345")).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun onFrame_requiresThreeConcordantReadsBeforeConfirming() {
        val tracker = BarcodeConsensusTracker(requiredConsecutiveReads = 3)

        val u1 = tracker.onFrame(listOf("3596200056116"), nowMs = 100L)
        assertThat(u1.candidateBarcode).isEqualTo("3596200056116")
        assertThat(u1.currentHits).isEqualTo(1)
        assertThat(u1.isConfirmed).isFalse()
        assertThat(u1.progressPercent).isEqualTo(33)

        val u2 = tracker.onFrame(listOf("3596200056116"), nowMs = 200L)
        assertThat(u2.currentHits).isEqualTo(2)
        assertThat(u2.isConfirmed).isFalse()
        assertThat(u2.progressPercent).isEqualTo(66)

        val u3 = tracker.onFrame(listOf("3596200056116"), nowMs = 300L)
        assertThat(u3.currentHits).isEqualTo(3)
        assertThat(u3.isConfirmed).isTrue()
        assertThat(u3.progressPercent).isEqualTo(100)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun onFrame_resetsProgressImmediatelyWhenDifferentValidBarcodeAppears() {
        val tracker = BarcodeConsensusTracker(requiredConsecutiveReads = 3)

        tracker.onFrame(listOf("3596200056116"), nowMs = 100L)
        tracker.onFrame(listOf("3596200056116"), nowMs = 200L)

        // Une lecture différente interrompt la série et repart à 1/3 sur le nouveau code
        val switched = tracker.onFrame(listOf("5407007650477"), nowMs = 300L)
        assertThat(switched.candidateBarcode).isEqualTo("5407007650477")
        assertThat(switched.currentHits).isEqualTo(1)
        assertThat(switched.isConfirmed).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun onFrame_toleratesBriefBlurredFramesThenResetsAfterThresholdOrTimeout() {
        val tracker = BarcodeConsensusTracker(
            requiredConsecutiveReads = 3,
            maxGapMs = 1500L,
            maxBlankFramesToKeepProgress = 2
        )

        tracker.onFrame(listOf("3596200056116"), nowMs = 100L)
        // 1 frame floue tolérée -> progression conservée à 1/3
        val blank1 = tracker.onFrame(emptyList(), nowMs = 200L)
        assertThat(blank1.candidateBarcode).isEqualTo("3596200056116")
        assertThat(blank1.currentHits).isEqualTo(1)

        // 2e frame floue tolérée
        val blank2 = tracker.onFrame(emptyList(), nowMs = 300L)
        assertThat(blank2.currentHits).isEqualTo(1)

        // 3e frame floue (> maxBlankFramesToKeepProgress) -> réinitialisation
        val blank3 = tracker.onFrame(emptyList(), nowMs = 400L)
        assertThat(blank3.candidateBarcode).isNull()
        assertThat(blank3.currentHits).isEqualTo(0)

        // Réinitialisation après dépassement de maxGapMs
        tracker.onFrame(listOf("3596200056116"), nowMs = 1000L)
        val afterTimeout = tracker.onFrame(listOf("3596200056116"), nowMs = 3000L)
        assertThat(afterTimeout.currentHits).isEqualTo(1)
        assertThat(afterTimeout.isConfirmed).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun onFrame_rejectsInvalidChecksumAndPrefersLongerEan13OverPartialEan8() {
        val tracker = BarcodeConsensusTracker(requiredConsecutiveReads = 3)

        val invalid = tracker.onFrame(listOf("3596200056119"), nowMs = 100L)
        assertThat(invalid.candidateBarcode).isNull()
        assertThat(invalid.currentHits).isEqualTo(0)
        assertThat(invalid.rejectedInvalidChecksum).isTrue()

        // Si un EAN-8 parasite et un EAN-13 valide apparaissent ensemble, l'EAN-13 est prioritaire
        val mixed = tracker.onFrame(listOf("54008304", "3596200056116"), nowMs = 200L)
        assertThat(mixed.candidateBarcode).isEqualTo("3596200056116")
        assertThat(mixed.currentHits).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun isInsideReticle_checksBoundsAndFallsBackWhenUnmeasured() {
        // Avant mesure du layout -> autorisé par sécurité
        assertThat(BarcodeConsensusTracker.isInsideReticle(100, 100, 0, 0, 0, 0)).isTrue()

        // Dans le cadre [100..500] x [200..400]
        assertThat(BarcodeConsensusTracker.isInsideReticle(300, 300, 100, 200, 500, 400)).isTrue()
        assertThat(BarcodeConsensusTracker.isInsideReticle(100, 200, 100, 200, 500, 400)).isTrue()

        // Hors du cadre (produit voisin sur l'étagère)
        assertThat(BarcodeConsensusTracker.isInsideReticle(50, 300, 100, 200, 500, 400)).isFalse()
        assertThat(BarcodeConsensusTracker.isInsideReticle(300, 450, 100, 200, 500, 400)).isFalse()
    }
}
