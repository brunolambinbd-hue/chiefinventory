package com.chefinventory.app.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires TDD pour [CanonicalIngredientResolver] :
 * résolution par identifiant canonique Open Food Facts multilingue (FR/NL/EN/DE/ES/IT),
 * héritage parent contrôlé et protection contre les faux positifs culinaires.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CanonicalIngredientResolverTest {

    private fun buildSampleResolver(): CanonicalIngredientResolver {
        val sampleTaxonomy = listOf(
            OpenFoodFactsTaxonomy(
                cleanName = "lasagnes",
                synonyms = "lasagne, lasaña, lasagne al forno",
                parentsStr = "en:pasta",
                canonicalId = "en:lasagne"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "spaghetti",
                synonyms = "spaghettis",
                parentsStr = "en:pasta",
                canonicalId = "en:spaghetti"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "courge spaghetti",
                synonyms = "spaghetti squash",
                parentsStr = "en:squash",
                canonicalId = "en:spaghetti-squash"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lait",
                synonyms = "melk, milk, milch, leche, latte",
                parentsStr = "en:dairy",
                canonicalId = "en:milk"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lait demi-écrémé",
                synonyms = "halfvolle melk, semi-skimmed milk",
                parentsStr = "en:milk",
                canonicalId = "en:semi-skimmed-milk"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lait entier",
                synonyms = "volle melk, whole milk",
                parentsStr = "en:milk",
                canonicalId = "en:whole-milk"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lait de coco",
                synonyms = "kokosmelk, coconut milk",
                parentsStr = "en:plant-milk",
                canonicalId = "en:coconut-milk"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "beurre",
                synonyms = "boter, roomboter, butter, mantequilla, burro",
                parentsStr = "en:dairy",
                canonicalId = "en:butter"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "huile d'olive",
                synonyms = "olijfolie, olive oil, aceite de oliva, olio d'oliva, olivenöl",
                parentsStr = "en:vegetable-oil",
                canonicalId = "en:olive-oil"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "huile de tournesol",
                synonyms = "zonnebloemolie, sunflower oil, aceite de girasol",
                parentsStr = "en:vegetable-oil",
                canonicalId = "en:sunflower-oil"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "tomate",
                synonyms = "tomates, tomaat, tomato, pomodoro",
                parentsStr = "en:fruit-vegetable",
                canonicalId = "en:tomato"
            )
        )
        return CanonicalIngredientResolver(sampleTaxonomy)
    }

    @Test
    fun `resout les produits multilingues et variantes vers leur identifiant canonique`() {
        val resolver = buildSampleResolver()

        val lasana = resolver.resolve("Lasaña integral")
        assertThat(lasana?.canonicalId).isEqualTo("en:lasagne")
        assertThat(lasana?.frenchCanonicalName).isEqualTo("lasagnes")

        val feuillesLasagnes = resolver.resolve("Feuilles de lasagnes bio")
        assertThat(feuillesLasagnes?.canonicalId).isEqualTo("en:lasagne")

        val melk = resolver.resolve("Volle melk")
        assertThat(melk?.canonicalId).isEqualTo("en:whole-milk")
        assertThat(melk?.parentIds).contains("en:milk")

        val oliveEs = resolver.resolve("Aceite de oliva virgen extra")
        assertThat(oliveEs?.canonicalId).isEqualTo("en:olive-oil")
        assertThat(oliveEs?.frenchCanonicalName).isEqualTo("huile d'olive")

        val butterNl = resolver.resolve("Roomboter")
        assertThat(butterNl?.canonicalId).isEqualTo("en:butter")
        assertThat(butterNl?.frenchCanonicalName).isEqualTo("beurre")

        val tomatoIt = resolver.resolve("Passata di pomodoro")
        assertThat(tomatoIt?.canonicalId).isEqualTo("en:tomato")
    }

    @Test
    fun `areEquivalent matche meme canonique et parent specifique mais bloque les faux positifs`() {
        val resolver = buildSampleResolver()

        // Même canonique multilingue
        assertThat(resolver.areEquivalent("Lasaña integral", "lasagnes")).isTrue()
        assertThat(resolver.areEquivalent("Lasaña integral", "Feuilles de lasagne")).isTrue()
        assertThat(resolver.areEquivalent("Roomboter", "Beurre")).isTrue()
        assertThat(resolver.areEquivalent("Aceite de oliva", "Huile d'olive")).isTrue()

        // Héritage parent légitime (lait entier / demi-écrémé satisfait "lait")
        assertThat(resolver.areEquivalent("Volle melk", "Lait")).isTrue()
        assertThat(resolver.areEquivalent("Lait demi-écrémé", "Lait")).isTrue()

        // Anti-faux-positifs stricts
        assertWithMessage("Lait de coco ne doit jamais satisfaire du lait de vache")
            .that(resolver.areEquivalent("Lait de coco", "Lait"))
            .isFalse()
        assertWithMessage("Huile de tournesol ne doit pas satisfaire huile d'olive")
            .that(resolver.areEquivalent("Huile de tournesol", "Huile d'olive"))
            .isFalse()
        assertWithMessage("Courge spaghetti ne doit pas satisfaire des spaghettis")
            .that(resolver.areEquivalent("Courge spaghetti", "Spaghetti"))
            .isFalse()
        assertWithMessage("Spaghetti ne doit pas satisfaire des lasagnes (même si tous deux ont parent en:pasta)")
            .that(resolver.areEquivalent("Spaghetti", "Lasagnes"))
            .isFalse()
    }

    @Test
    fun `fonctionne en conditions reelles sur le vrai asset off_french_taxonomy json`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val json = context.assets.open("off_french_taxonomy.json").bufferedReader().use { it.readText() }
        val allTaxonomies = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(json)
        val resolver = CanonicalIngredientResolver(allTaxonomies)

        assertThat(resolver.resolve("Lasaña integral")?.canonicalId).isEqualTo("en:lasagne")
        assertThat(resolver.areEquivalent("Lasaña integral", "Feuilles de lasagnes")).isTrue()
        assertThat(resolver.areEquivalent("Lait demi-écrémé", "Lait")).isTrue()
        assertThat(resolver.areEquivalent("Boter", "Beurre")).isTrue()
        assertThat(resolver.areEquivalent("Olijfolie", "Huile d'olive")).isTrue()
        assertThat(resolver.areEquivalent("Huile de tournesol", "Huile d'olive")).isFalse()
        assertThat(resolver.areEquivalent("Courge spaghetti", "Spaghetti")).isFalse()
    }
}
