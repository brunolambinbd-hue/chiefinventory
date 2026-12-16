package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [Ocr5BeautifierSourceNoiseHelper].
 */
class Ocr5BeautifierSourceNoiseHelperTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testObjectGeneratedMethodsCoverage() {
        assertWithMessage("Le composant Ocr5BeautifierSourceNoiseHelper doit générer une représentation textuelle valide")
            .that(Ocr5BeautifierSourceNoiseHelper.toString())
            .contains("Ocr5BeautifierSourceNoiseHelper")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCleanIsolatedAlphaNoiseFromSource_EdgeCases() {
        assertWithMessage("Le préfixe 'A ' devant 'Maxi GB' doit être purgé")
            .that(Ocr5BeautifierSourceNoiseHelper.cleanIsolatedAlphaNoiseFromSource("A Maxi GB"))
            .isEqualTo("Maxi GB")

        assertWithMessage("Le suffixe ' O' après 'Maxi GB' doit être purgé")
            .that(Ocr5BeautifierSourceNoiseHelper.cleanIsolatedAlphaNoiseFromSource("Maxi GB O"))
            .isEqualTo("Maxi GB")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsIsolatedAlphaNoise_AllBranches() {
        assertWithMessage("Une chaîne vide ou blanche doit être qualifiée de bruit d'alpha isolés")
            .that(Ocr5BeautifierSourceNoiseHelper.isIsolatedAlphaNoise(""))
            .isTrue()

        assertWithMessage("Une chaîne d'espaces doit être qualifiée de bruit d'alpha isolés")
            .that(Ocr5BeautifierSourceNoiseHelper.isIsolatedAlphaNoise("   "))
            .isTrue()

        assertWithMessage("Une lettre seule 'A.' doit être qualifiée de bruit d'alpha isolés")
            .that(Ocr5BeautifierSourceNoiseHelper.isIsolatedAlphaNoise("A."))
            .isTrue()

        assertWithMessage("Une paire de lettres isolées 'A. O' doit être qualifiée de bruit d'alpha isolés")
            .that(Ocr5BeautifierSourceNoiseHelper.isIsolatedAlphaNoise("A. O"))
            .isTrue()

        assertWithMessage("Une source valide 'Maxi GB' ne doit pas être qualifiée de bruit")
            .that(Ocr5BeautifierSourceNoiseHelper.isIsolatedAlphaNoise("Maxi GB"))
            .isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsGarbledSourceNoise_RejectsUnbalancedAndMicroFragmentArtifacts_PreservesValidSources() {
        assertWithMessage("Une chaîne vide doit être rejetée")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise(""))
            .isTrue()

        assertWithMessage("L'artefact de marge verticale '2 go 1923 eu)' doit être qualifié de bruit OCR")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("2 go 1923 eu)"))
            .isTrue()

        assertWithMessage("L'artefact compact '2go1923eu)' doit être qualifié de bruit OCR")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("2go1923eu)"))
            .isTrue()

        assertWithMessage("Un fragment sans parenthèse mais sans mot >= 3 lettres ('2 go 1923 eu') doit être rejeté")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("2 go 1923 eu"))
            .isTrue()

        assertWithMessage("Un numéro de téléphone pur sans lettres ('02/542.42.42') doit être préservé")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("02/542.42.42"))
            .isFalse()

        assertWithMessage("Un numéro de téléphone avec parenthèses équilibrées ('(02) 542.42.42') doit être préservé")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("(02) 542.42.42"))
            .isFalse()

        assertWithMessage("Un sigle de marque connu ('GB') doit être préservé via isKnownSourceBrand")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("GB", isKnownSourceBrand = true))
            .isFalse()

        assertWithMessage("Un nom d'établissement légitime ('Hôtel Hilton') doit être préservé")
            .that(Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise("Hôtel Hilton"))
            .isFalse()
    }
}
