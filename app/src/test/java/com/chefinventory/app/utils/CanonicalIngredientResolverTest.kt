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

        // Phase 4 : traduction automatique des noms étrangers vers le canonique français
        assertThat(resolver.resolveForeignNameToFrench("Lasaña integral")?.frenchCanonicalName).isEqualTo("lasagnes")
        assertThat(resolver.resolveForeignNameToFrench("Jacqmotte Koffie Moka 500GR")?.frenchCanonicalName).isEqualTo("café")
        assertThat(resolver.resolveForeignNameToFrench("Boter")?.frenchCanonicalName).isEqualTo("beurre")
        assertThat(resolver.resolveForeignNameToFrench("Olijfolie")?.frenchCanonicalName).isEqualTo("huile d'olive")

        // Aucun faux positif sur les noms déjà français ou commerciaux
        assertThat(resolver.resolveForeignNameToFrench("Spa reine")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Nutella")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Farine 6cereales")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Lunch bowl Légumes & épeautre 250g")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Muesli raisin,datte,figue")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Lasagnes")).isNull()
    }

    @Test
    fun `couverture complete de toutes les branches de CanonicalIngredientResolver`() {
        val edgeTaxonomy = listOf(
            // Entrée vide / blanche ignorée
            OpenFoodFactsTaxonomy(cleanName = "   "),
            // Entrée ponctuation seule ignorée
            OpenFoodFactsTaxonomy(cleanName = "!!!"),
            // Entrée sans canonicalId explicite -> repli "fr:<norm>" + filtrage multilingualNames bruyants
            OpenFoodFactsTaxonomy(
                cleanName = "café",
                synonyms = "a, xx:ignored, ${"x".repeat(65)}, café moulu",
                multilingualNames = "ab, nl:ignored, ${"y".repeat(65)}, koffie, koffies, coffee, bio",
                parentsStr = "en:beverage",
                canonicalId = null
            ),
            // Chaîne parent à 2 niveaux : uht-semi-skimmed-milk -> semi-skimmed-milk -> milk
            OpenFoodFactsTaxonomy(
                cleanName = "lait",
                multilingualNames = "milk, melk",
                parentsStr = "en:dairy",
                canonicalId = "en:milk"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lait demi-écrémé",
                multilingualNames = "halfvolle melk",
                parentsStr = "en:milk",
                canonicalId = "en:semi-skimmed-milk"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lait demi-écrémé uht",
                multilingualNames = "uht halfvolle melk",
                parentsStr = "en:semi-skimmed-milk",
                canonicalId = "en:uht-semi-skimmed-milk"
            ),
            // Même canonicalId fusionnant parents multiples
            OpenFoodFactsTaxonomy(
                cleanName = "lait demi ecreme bio",
                parentsStr = "en:dairy",
                canonicalId = "en:semi-skimmed-milk"
            ),
            // Catégorie générique non substituable
            OpenFoodFactsTaxonomy(
                cleanName = "pâtes",
                multilingualNames = "pasta",
                canonicalId = "en:pasta"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "lasagnes",
                multilingualNames = "lasaña, lasagnas",
                parentsStr = "en:pasta",
                canonicalId = "en:lasagne"
            )
        )
        val resolver = CanonicalIngredientResolver(edgeTaxonomy)

        // Branches null / vides / ponctuation / inconnu sur resolve, resolveForeignNameToFrench et areEquivalent
        assertThat(resolver.resolve(null)).isNull()
        assertThat(resolver.resolve("   ")).isNull()
        assertThat(resolver.resolve("!!!")).isNull()
        assertThat(resolver.resolve("produit totalement inconnu")).isNull()
        assertThat(resolver.resolve("bio")).isNull()

        assertThat(resolver.resolveForeignNameToFrench(null)).isNull()
        assertThat(resolver.resolveForeignNameToFrench("   ")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("!!!")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("produit inconnu")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("café")).isNull()

        assertThat(resolver.areEquivalent(null, "lait")).isFalse()
        assertThat(resolver.areEquivalent("lait", null)).isFalse()
        assertThat(resolver.areEquivalent("inconnu", "lait")).isFalse()
        assertThat(resolver.areEquivalent("lait", "inconnu")).isFalse()

        // Fallback canonicalId "fr:cafe" + traduction étrangère exacte, plurielle et embarquée
        assertThat(resolver.resolve("café")?.canonicalId).isEqualTo("fr:cafe")
        assertThat(resolver.resolveForeignNameToFrench("koffie")?.frenchCanonicalName).isEqualTo("café")
        assertThat(resolver.resolveForeignNameToFrench("Jacqmotte Koffie Moka")?.frenchCanonicalName).isEqualTo("café")
        assertThat(resolver.resolveForeignNameToFrench("lasañas bio")?.frenchCanonicalName).isEqualTo("lasagnes")
        assertThat(resolver.resolveForeignNameToFrench("halfvolle melk")?.frenchCanonicalName).isEqualTo("lait demi-écrémé")

        // Héritage parent à 2 niveaux (en:uht-semi-skimmed-milk -> en:semi-skimmed-milk -> en:milk)
        assertThat(resolver.areEquivalent("uht halfvolle melk", "lait")).isTrue()

        // Catégorie trop générique bloquée comme cible de substitution parent
        assertThat(resolver.areEquivalent("lasagnes", "pâtes")).isFalse()

        // Repli étape 3 : mots de bruit séparant un nom composé (exact, pluriel et sous-n-gramme après filtrage)
        assertThat(resolver.resolve("lait bio demi ecreme")?.canonicalId).isEqualTo("en:semi-skimmed-milk")
        assertThat(resolver.resolve("laits bio demi ecremes")?.canonicalId).isEqualTo("en:semi-skimmed-milk")
        assertThat(resolver.resolve("lait bio demi ecreme artisanal")?.canonicalId).isEqualTo("en:semi-skimmed-milk")
        assertThat(resolver.resolve("produit bio inconnu")).isNull()
    }

    /**
     * Vérifie le repli orthographique sur lettres doublées (`"Mozarella"` ↔ `"mozzarella"`,
     * `"canelle"` ↔ `"cannelle"`, `"courgete"` ↔ `"courgette"`, `"Mozarella bio"`, pluriel `"Mozarellas"`)
     * sans créer de faux positif sur des mots distincts.
     */
    @Test
    fun testFoldDoubleLettersFallback_MatchesCommonSpellingVariantsWithoutFalsePositives() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "mozzarella", canonicalId = "en:mozzarella"),
            OpenFoodFactsTaxonomy(cleanName = "cannelle", canonicalId = "en:cinnamon"),
            OpenFoodFactsTaxonomy(cleanName = "courgette", canonicalId = "en:courgette"),
            OpenFoodFactsTaxonomy(cleanName = "brocoli", canonicalId = "en:broccoli")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        assertThat(TextNormalizer.foldDoubleLetters("   ")).isEmpty()
        assertThat(TextNormalizer.foldDoubleLetters("Mozarella")).isEqualTo("mozarela")
        assertThat(TextNormalizer.foldDoubleLetters("mozzarella")).isEqualTo("mozarela")

        // Correspondance directe, plurielle et avec mot de bruit ("bio")
        assertThat(resolver.resolve("Mozarella")?.canonicalId).isEqualTo("en:mozzarella")
        assertThat(resolver.resolve("Mozarellas")?.canonicalId).isEqualTo("en:mozzarella")
        assertThat(resolver.resolve("Mozarella bio")?.canonicalId).isEqualTo("en:mozzarella")
        assertThat(resolver.resolve("canelle")?.canonicalId).isEqualTo("en:cinnamon")
        assertThat(resolver.resolve("courgete")?.canonicalId).isEqualTo("en:courgette")
        assertThat(resolver.areEquivalent("Mozarella", "mozzarella")).isTrue()

        // Pas de faux positif sur un mot inconnu (avec ou sans 's' terminal)
        assertThat(resolver.resolve("inconnu")).isNull()
        assertThat(resolver.resolve("inconnus")).isNull()
        assertThat(resolver.areEquivalent("Mozarella", "courgette")).isFalse()
    }

    /**
     * Vérifie qu'un plat préparé ou produit transformé (`"Soupe d'oignons maison"`, `"Confiture de fraises"`,
     * `"Tarte aux pommes"`) ne se réduit jamais au taxon de son complément (`oignon`, `fraise`, `pomme`),
     * tout en continuant à résoudre les produits dérivés légitimes ancrés en tête (`"Huile d'olive vierge extra"`).
     */
    @Test
    fun testPreparedHeadAnchor_PreventsSoupJamOrPieFromResolvingToRawIngredientComplement() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "oignon", canonicalId = "en:onion"),
            OpenFoodFactsTaxonomy(cleanName = "fraise", canonicalId = "en:strawberry"),
            OpenFoodFactsTaxonomy(cleanName = "pomme", canonicalId = "en:apple"),
            OpenFoodFactsTaxonomy(cleanName = "olive", canonicalId = "en:olive"),
            OpenFoodFactsTaxonomy(cleanName = "huile d'olive", canonicalId = "en:olive-oil"),
            OpenFoodFactsTaxonomy(cleanName = "courgette", canonicalId = "en:courgette")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        // Plats préparés / dérivés absents de la taxonomie -> ne doivent PAS retomber sur le complément brut
        assertThat(resolver.resolve("Soupe d'oignons maison")).isNull()
        assertThat(resolver.resolve("Confiture de fraises bio")).isNull()
        assertThat(resolver.resolve("Tarte aux pommes maison")).isNull()
        assertThat(resolver.areEquivalent("Soupe d'oignons maison", "oignon")).isFalse()

        // Produit dérivé présent en taxonomie ancré en tête -> toujours résolu correctement
        assertThat(resolver.resolve("Huile d'olive vierge extra")?.canonicalId).isEqualTo("en:olive-oil")
        assertThat(resolver.areEquivalent("Huile d'olive vierge extra", "huile d'olive")).isTrue()
        assertThat(resolver.areEquivalent("Huile d'olive vierge extra", "olives")).isFalse()

        // Ingrédient brut préparé en morceaux (pas un mot-tête de plat préparé) -> toujours résolu
        assertThat(resolver.resolve("Courgettes en dés")?.canonicalId).isEqualTo("en:courgette")

        // Stemming des mots-têtes préparés (singulier / pluriel / mot court)
        assertThat(CanonicalIngredientResolver.preparedHeadStem("soupes")).isEqualTo("soupe")
        assertThat(CanonicalIngredientResolver.preparedHeadStem("gateaux")).isEqualTo("gateau")
        assertThat(CanonicalIngredientResolver.preparedHeadStem("jus")).isEqualTo("jus")
    }

    /**
     * Vérifie que [CanonicalIngredientResolver.buildPantryCanonicalIndex] offre exactement les mêmes
     * décisions d'équivalence que [CanonicalIngredientResolver.areEquivalent] en O(1) :
     * correspondance exacte, ancêtre sûr, rejet des parents trop génériques et absence.
     */
    @Test
    fun testPantryCanonicalIndex_ExactAncestorBroadParentAndAbsent() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "lait", canonicalId = "en:milk", parentsStr = "en:dairy"),
            OpenFoodFactsTaxonomy(cleanName = "lait demi-écrémé", canonicalId = "en:semi-skimmed-milk", parentsStr = "en:milk"),
            OpenFoodFactsTaxonomy(cleanName = "produits laitiers", canonicalId = "en:dairy"),
            OpenFoodFactsTaxonomy(cleanName = "beurre", canonicalId = "en:butter", parentsStr = "en:dairy")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)
        val semiSkimmed = resolver.resolve("lait demi-écrémé")!!
        val milk = resolver.resolve("lait")!!
        val dairy = resolver.resolve("produits laitiers")!!
        val butter = resolver.resolve("beurre")!!

        // Inclut volontairement un doublon pour tester le dédoublonnage dans exactIds
        val index = resolver.buildPantryCanonicalIndex(listOf(semiSkimmed, semiSkimmed))

        assertThat(index.satisfies(semiSkimmed)).isTrue()
        assertThat(index.satisfies(milk)).isTrue()
        assertThat(index.satisfies(dairy)).isFalse()
        assertThat(index.satisfies(butter)).isFalse()
        assertThat(resolver.areMatchesEquivalent(semiSkimmed, milk)).isTrue()
        assertThat(resolver.areMatchesEquivalent(semiSkimmed, dairy)).isFalse()
    }

    /**
     * Couvre les branches restantes de [CanonicalIngredientResolver] :
     * - mots ignorés (`IGNORED_SINGLE_TOKENS`) et entrées raccourcies `< 3` après `normalize()` (`"ab."`)
     *   dans `multilingualNames` (L70) et `synonyms` (L90),
     * - résolution via `strippedBest` lorsque `rawBest == null` (L151),
     * - [CanonicalIngredientResolver.findLongestNgramMatch] avec paramètre par défaut, liste vide et token ignoré,
     * - graphe d'ancêtres avec arête raccourci (`en:d3` direct et via `en:d1`) déclenchant `visited.add == false` (L353).
     */
    @Test
    fun testRemainingBranches_IgnoredTokensStrippedBestFindLongestNgramAndDiamondAncestors() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(
                cleanName = "lait demi-écrémé",
                canonicalId = "en:semi-skimmed",
                synonyms = "bio, ab., eau",
                multilingualNames = "bio, ab., halbentrahmte milch",
                parentsStr = "en:d1, en:d3"
            ),
            OpenFoodFactsTaxonomy(cleanName = "branche1", canonicalId = "en:d1", parentsStr = "en:d3"),
            OpenFoodFactsTaxonomy(cleanName = "racine commune", canonicalId = "en:d3")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        // 1. L151 : rawBest == null (car "lait" seul absent de l'index) mais strippedBest != null ("lait demi ecreme")
        val strippedOnly = resolver.resolve("lait bio demi ecreme")
        assertThat(strippedOnly?.canonicalId).isEqualTo("en:semi-skimmed")
        assertThat(resolver.resolve("ab")).isNull()

        // 2. findLongestNgramMatch (1 argument par défaut, liste vide, token ignoré seul)
        assertThat(resolver.findLongestNgramMatch(emptyList())).isNull()
        assertThat(resolver.findLongestNgramMatch(listOf("bio"))).isNull()
        assertThat(resolver.findLongestNgramMatch(listOf("lait", "demi", "ecreme"))?.second?.canonicalId)
            .isEqualTo("en:semi-skimmed")

        // 3. L353 : arête raccourci -> en:d3 ajouté à profondeur 0 puis revisité via en:d1 à profondeur 1 (visited.add == false)
        assertThat(resolver.areEquivalent("lait demi-écrémé", "racine commune")).isTrue()
    }

    /**
     * Étape 6 : vérifie sur la taxonomie OFF réelle fusionnée avec `custom_taxonomy_overrides.json`
     * la résolution canonique et les équivalences/distinctions culinaires de tous les ingrédients
     * identifiés lors des tests terrain Wikibooks (sucres, farines, jambons, laits, levures,
     * épices, composés, ingrédients râpés et séchés).
     */
    @Test
    fun testCustomTaxonomyOverrides_ResolvesAllWikibooksIngredientsAndDistinctions() {
        val assetsDir = listOf(
            java.io.File("src/main/assets"),
            java.io.File("app/src/main/assets")
        ).first { it.isDirectory }
        val baseJson = java.io.File(assetsDir, "off_french_taxonomy.json").readText(Charsets.UTF_8)
        val overridesJson = java.io.File(
            assetsDir,
            OpenFoodFactsTaxonomyLoader.OVERRIDES_ASSET_FILE_NAME
        ).readText(Charsets.UTF_8)

        val merged = OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(
            OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(baseJson),
            OpenFoodFactsTaxonomyLoader.parseOverridesJson(overridesJson)
        )
        val resolver = CanonicalIngredientResolver(merged)

        // 1. Sucres : équivalences synonymes + distinction stricte sucre vs sucre gélifiant / sucre roux
        assertThat(resolver.resolve("Sucre roux")?.canonicalId).isEqualTo("en:brown-sugar")
        assertThat(resolver.areEquivalent("Sucre roux", "Vergeoise")).isTrue()
        assertThat(resolver.areEquivalent("Sucre roux", "Cassonade")).isTrue()
        assertThat(resolver.resolve("Sucre complet")?.canonicalId).isEqualTo("en:whole-cane-sugar")
        assertThat(resolver.resolve("Sucre cristallisé")?.canonicalId).isEqualTo("en:granulated-sugar")
        assertThat(resolver.resolve("Sucre gélifiant")?.canonicalId).isEqualTo("fr:sucre-gelifiant")
        assertThat(resolver.areEquivalent("Sucre", "Sucre gélifiant")).isFalse()
        assertThat(resolver.areEquivalent("Sucre", "Sucre roux")).isFalse()

        // 2. Farines, fécules, levures et aides pâtissières
        assertThat(resolver.areEquivalent("Farine de froment", "Farine de blé")).isTrue()
        assertThat(resolver.areEquivalent("Farine de blé noir", "Farine de sarrasin")).isTrue()
        assertThat(resolver.areEquivalent("Fécule de maïs", "Amidon de maïs")).isTrue()
        assertThat(resolver.resolve("Levure boulangère")?.canonicalId).isEqualTo("en:baker-s-yeast")
        assertThat(resolver.resolve("Levure sèche de boulanger")?.canonicalId).isEqualTo("en:dry-baker-s-yeast")
        assertThat(resolver.resolve("Levure de vin")?.canonicalId).isEqualTo("fr:levure-de-vin")
        assertThat(resolver.resolve("Bicarbonate de soude")?.canonicalId).isEqualTo("en:sodium-bicarbonate")

        // 3. Viandes, fromages et produits laitiers/végétaux
        assertThat(resolver.resolve("Jambon fumé")?.canonicalId).isEqualTo("en:smoked-cured-ham")
        assertThat(resolver.resolve("Jambon blanc")?.canonicalId).isEqualTo("en:cooked-ham")
        assertThat(resolver.areEquivalent("Jambon blanc", "Jambon cuit")).isTrue()
        assertThat(resolver.areEquivalent("Prosciutto cotto", "Jambon blanc")).isTrue()
        assertThat(resolver.areEquivalent("Jambon blanc", "Jambon fumé")).isFalse()
        assertThat(resolver.areEquivalent("Jambon fumé", "Jambon blanc")).isFalse()
        assertThat(resolver.resolve("Mozzarella di buffala")?.canonicalId).isEqualTo("fr:mozzarella-di-bufala")
        assertThat(resolver.areEquivalent("Mozzarella di buffala", "Mozzarella")).isTrue()
        assertThat(resolver.areEquivalent("Fromage mozzarella", "Mozzarella")).isTrue()
        assertThat(resolver.areEquivalent("Lait de coco", "Lait de noix de coco")).isTrue()
        assertThat(resolver.resolve("Poitrine de lard")?.canonicalId).isEqualTo("fr:poitrine-de-lard")
        assertThat(resolver.resolve("Lard cru")?.canonicalId).isEqualTo("fr:lard-cru")
        assertThat(resolver.areEquivalent("Hachis de porc", "Viande de porc hachée")).isTrue()

        // 4. Épices, bouillons, alcools et composés Wikibooks
        assertThat(resolver.areEquivalent("Bouillon de légumes", "Bouillon végétal")).isTrue()
        assertThat(resolver.areEquivalent("Noix muscade", "Noix de muscade")).isTrue()
        assertThat(resolver.areEquivalent("Concassé de tomates", "Tomate concassée")).isTrue()
        assertThat(resolver.areEquivalent("Baie de genévrier", "Baies de genièvre")).isTrue()
        assertThat(resolver.resolve("Fleurs de courgettes")?.canonicalId).isEqualTo("fr:fleurs-de-courgettes")
        assertThat(resolver.resolve("Pain rassis")?.canonicalId).isEqualTo("fr:pain-rassis")
        assertThat(resolver.resolve("Liqueur d'anis")?.canonicalId).isEqualTo("fr:liqueur-d-anis")
        assertThat(resolver.resolve("Alcool de fraise")?.canonicalId).isEqualTo("fr:alcool-de-fraise")
        assertThat(resolver.resolve("Gelée au madère")?.canonicalId).isEqualTo("fr:gelee-au-madere")

        // 5. Ingrédients râpés et séchés vendus tels quels
        assertThat(resolver.resolve("Menthe verte séchée")?.canonicalId).isEqualTo("fr:menthe-verte-sechee")
        assertThat(resolver.resolve("Haricots secs")?.canonicalId).isEqualTo("fr:haricots-secs")
        assertThat(resolver.resolve("Haricots blancs secs")?.canonicalId).isEqualTo("fr:haricots-blancs-secs")
        assertThat(resolver.areEquivalent("Haricots blancs secs", "Haricots secs")).isTrue()
        assertThat(resolver.areEquivalent("Haricots", "Haricots secs")).isFalse()
        assertThat(resolver.resolve("Fromage râpé")?.canonicalId).isEqualTo("fr:fromage-rape")
        assertThat(resolver.resolve("Gruyère râpé")?.canonicalId).isEqualTo("fr:gruyere-rape")
        assertThat(resolver.resolve("Emmental râpé")?.canonicalId).isEqualTo("en:grated-emmental-cheese")
        assertThat(resolver.resolve("Parmesan râpé")?.canonicalId).isEqualTo("fr:parmesan-rape")
        assertThat(resolver.resolve("Noix de coco râpée")?.canonicalId).isEqualTo("fr:noix-de-coco-rapee")
        assertThat(resolver.resolve("Tomates séchées")?.canonicalId).isEqualTo("fr:tomates-sechees")
        assertThat(resolver.resolve("Champignons séchés")?.canonicalId).isEqualTo("fr:champignons-seches")

        // 6. Poudres d'oléagineux : distinctes des fruits à coque entiers
        assertThat(resolver.resolve("Poudre d'amandes")?.canonicalId).isEqualTo("en:powdered-almonds")
        assertThat(resolver.areEquivalent("Poudre d'amandes", "Amandes en poudre")).isTrue()
        assertThat(resolver.areEquivalent("Amandes", "Poudre d'amandes")).isFalse()
        assertThat(resolver.resolve("Poudre de noisettes")?.canonicalId).isEqualTo("fr:poudre-de-noisettes")
        assertThat(resolver.areEquivalent("Poudre de noisettes", "Noisettes en poudre")).isTrue()
        assertThat(resolver.areEquivalent("Noisettes", "Poudre de noisettes")).isFalse()
    }

    @Test
    fun testExternalizedXmlRules_ProtectPluralsAndRespectInjectedVocabulary() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "oignon", canonicalId = "en:onion"),
            OpenFoodFactsTaxonomy(cleanName = "fraise", canonicalId = "en:strawberry"),
            OpenFoodFactsTaxonomy(cleanName = "framboise", canonicalId = "en:raspberry"),
            OpenFoodFactsTaxonomy(cleanName = "terrine", canonicalId = "en:terrine")
        )

        // 1. Vocabulaire XML par défaut : radicaux singuliers dans canonical_resolver_rules.xml
        // protègent aussi les pluriels ("Soupes", "Gâteaux") et les invariables en -s ("Coulis")
        val xmlResolver = CanonicalIngredientResolver(taxonomy)
        assertThat(xmlResolver.resolve("Soupes d'oignons maison")).isNull()
        assertThat(xmlResolver.resolve("Gâteaux aux fraises")).isNull()
        assertThat(xmlResolver.resolve("Coulis de framboises maison")).isNull()

        // 2. Vocabulaire injecté personnalisé : preuve qu'aucune règle n'est hardcodée en Kotlin
        val customVocab = OcrVocabulary(
            canonicalPreparedHeadWords = listOf("rillettes")
        )
        val customResolver = CanonicalIngredientResolver(taxonomy, customVocab)
        assertThat(customResolver.resolve("Rillettes d'oignons")).isNull()
    }

    @Test
    fun testResolveFoldedFallback_CoversDirectSingularStrippedAndMissBranches() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "mozzarella", canonicalId = "en:mozzarella"),
            OpenFoodFactsTaxonomy(cleanName = "cannelle", canonicalId = "en:cinnamon")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        // 1. Correspondance directe après réduction des lettres doublées
        assertThat(
            resolver.resolveFoldedFallback("mozarella", "mozarella", listOf("mozarella"))?.canonicalId
        ).isEqualTo("en:mozzarella")

        // 2. Correspondance via forme singularisée différente de norm
        assertThat(
            resolver.resolveFoldedFallback("mozarellas", "mozarella", listOf("mozarellas"))?.canonicalId
        ).isEqualTo("en:mozzarella")

        // 3. Forme singularisée différente de norm sans match
        assertThat(
            resolver.resolveFoldedFallback("inconnus", "inconnu", listOf("inconnus"))
        ).isNull()

        // 4. Correspondance via tokens filtrés (strippedPhrase != norm)
        assertThat(
            resolver.resolveFoldedFallback("canelle bio", "canelle bio", listOf("canelle"))?.canonicalId
        ).isEqualTo("en:cinnamon")

        // 5. Tokens filtrés vides ou identiques à norm sans match -> null
        assertThat(resolver.resolveFoldedFallback("bio", "bio", emptyList())).isNull()
        assertThat(resolver.resolveFoldedFallback("inconnu", "inconnu", listOf("inconnu"))).isNull()
    }

    @Test
    fun testStartsWithPreparedHead_CoversEmptySingularPluralInvariantAndNonPrepared() {
        val resolver = CanonicalIngredientResolver(emptyList())

        assertThat(resolver.startsWithPreparedHead(emptyList())).isFalse()
        assertThat(resolver.startsWithPreparedHead(listOf("soupe", "oignons"))).isTrue()
        assertThat(resolver.startsWithPreparedHead(listOf("soupes", "oignons"))).isTrue()
        assertThat(resolver.startsWithPreparedHead(listOf("gateaux", "fraises"))).isTrue()
        assertThat(resolver.startsWithPreparedHead(listOf("coulis", "framboise"))).isTrue()
        assertThat(resolver.startsWithPreparedHead(listOf("tomates", "cerises"))).isFalse()
    }

    @Test
    fun testCollectAncestors_CoversDepthLimitBroadParentStopAndCycleGuard() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "niveau0", canonicalId = "en:level-0", parentsStr = "en:level-1"),
            OpenFoodFactsTaxonomy(cleanName = "niveau1", canonicalId = "en:level-1", parentsStr = "en:level-2"),
            OpenFoodFactsTaxonomy(cleanName = "niveau2", canonicalId = "en:level-2", parentsStr = "en:level-3"),
            OpenFoodFactsTaxonomy(cleanName = "sous-laitier", canonicalId = "en:sub-dairy", parentsStr = "en:dairy"),
            OpenFoodFactsTaxonomy(cleanName = "laitier", canonicalId = "en:dairy", parentsStr = "en:food"),
            OpenFoodFactsTaxonomy(cleanName = "cycle-a", canonicalId = "en:cycle-a", parentsStr = "en:cycle-b"),
            OpenFoodFactsTaxonomy(cleanName = "cycle-b", canonicalId = "en:cycle-b", parentsStr = "en:cycle-a")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        // 1. Taxon inconnu -> ensemble vide
        assertThat(resolver.collectAncestors("en:unknown")).isEmpty()

        // 2. Profondeur maximale (MAX_ANCESTOR_DEPTH = 2) : level-1 et level-2 inclus, level-3 exclu
        assertThat(resolver.collectAncestors("en:level-0"))
            .containsExactly("en:level-1", "en:level-2")

        // 3. Arrêt d'expansion sur un parent générique (en:dairy) : en:food n'est pas remonté
        assertThat(resolver.collectAncestors("en:sub-dairy"))
            .containsExactly("en:dairy")

        // 4. Garde anti-cycle : termine proprement sans boucle infinie
        assertThat(resolver.collectAncestors("en:cycle-a"))
            .containsExactly("en:cycle-b", "en:cycle-a")
    }

    @Test
    fun testSingularizePhrase_CoversShortWordsPluralsXAndDoubleS() {
        // Mots courts (<= 4) intacts
        assertThat(CanonicalIngredientResolver.singularizePhrase("jus noix pois os"))
            .isEqualTo("jus noix pois os")

        // Pluriels en -x et -s (> 4 lettres) singularisés
        assertThat(CanonicalIngredientResolver.singularizePhrase("gateaux poireaux tomates fraiches"))
            .isEqualTo("gateau poireau tomate fraiche")

        // Terminaisons en -ss préservées (> 4 lettres)
        assertThat(CanonicalIngredientResolver.singularizePhrase("watercress glass"))
            .isEqualTo("watercress glass")

        // Phrase mixte
        assertThat(CanonicalIngredientResolver.singularizePhrase("noix de cajoux et tomates glass"))
            .isEqualTo("noix de cajou et tomate glass")
    }

    @Test
    fun testResolveForeignNameToFrench_PrioritizesFrenchAndRejectsAccentedFalseFriends() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "emmental", canonicalId = "en:emmental", multilingualNames = "Emmentaler, emmenthal"),
            OpenFoodFactsTaxonomy(cleanName = "navet", canonicalId = "en:turnip", multilingualNames = "meiraap, turnip, Rübe, naba, rape"),
            OpenFoodFactsTaxonomy(cleanName = "beurre", canonicalId = "en:butter", multilingualNames = "boter, butter"),
            OpenFoodFactsTaxonomy(cleanName = "sel", canonicalId = "en:salt", multilingualNames = "zout, salt, Sal, sale"),
            OpenFoodFactsTaxonomy(cleanName = "olive", canonicalId = "en:olive", multilingualNames = "olijf"),
            OpenFoodFactsTaxonomy(cleanName = "huile d'olive", canonicalId = "en:olive-oil", multilingualNames = "olive oil, olijfolie"),
            OpenFoodFactsTaxonomy(cleanName = "lasagnes", canonicalId = "en:lasagne", multilingualNames = "lasaña, lasagne"),
            OpenFoodFactsTaxonomy(cleanName = "café", canonicalId = "en:coffee", multilingualNames = "koffie, coffee")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        // 1. Produits français avec faux amis italiens ("râpé" vs "rape" = navet, "salé" vs "sale" = sel) -> JAMAIS traduits
        assertThat(resolver.resolveForeignNameToFrench("Emmental Râpé")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Emmental rape")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Bonneterre Râpé")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Beurre salé")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Beurre sale")).isNull()
        assertThat(resolver.resolveForeignNameToFrench("Cacahuètes salées")).isNull()

        // 2. Composé étranger strictement plus long que le token français partiel ("olive oil" > "olive") -> traduit
        assertThat(resolver.resolveForeignNameToFrench("Organic olive oil extra")?.frenchCanonicalName)
            .isEqualTo("huile d'olive")

        // 3. Vrais titres étrangers (avec ou sans accents étrangers) -> toujours traduits en français
        assertThat(resolver.resolveForeignNameToFrench("Lasaña integral")?.frenchCanonicalName).isEqualTo("lasagnes")
        assertThat(resolver.resolveForeignNameToFrench("Jacqmotte Koffie Moka 500GR")?.frenchCanonicalName).isEqualTo("café")
        assertThat(resolver.resolveForeignNameToFrench("Rape fresche")?.frenchCanonicalName).isEqualTo("navet")
    }

    @Test
    fun testInternalFrenchLengthAccentTokenizationAndForeignAccentGuard_Intensive() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(
                cleanName = "tomate",
                synonyms = "tomates cerises",
                multilingualNames = "pomodori",
                canonicalId = "en:tomato"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "navet",
                multilingualNames = "rape, rapes",
                canonicalId = "en:turnip"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "pâte feuilletée",
                multilingualNames = "blätterteig, blätterteigs",
                canonicalId = "en:puff-pastry"
            ),
            OpenFoodFactsTaxonomy(
                cleanName = "épinard",
                multilingualNames = "spätzles",
                canonicalId = "en:spatzle"
            )
        )
        // Vocabulaire contenant volontairement des entrées blanches pour couvrir les filtres isNotEmpty() (L30, L35, L38, L467)
        val customVocab = OcrVocabulary(
            canonicalPreparedHeadWords = listOf("   ", "soupe"),
            canonicalStrippedNoiseTokens = listOf("   ", "bio"),
            canonicalIgnoredSingleExtraTokens = listOf("   ", "rouge"),
            canonicalBroadNonSubstitutableParents = listOf("   ", "en:food")
        )
        val resolver = CanonicalIngredientResolver(taxonomy, customVocab)

        // 1. findLongestFrenchCanonicalLength : vide, match 2 mots, match singulier, aucun match
        assertThat(resolver.findLongestFrenchCanonicalLength(emptyList())).isEqualTo(0)
        assertThat(resolver.findLongestFrenchCanonicalLength(listOf("pate", "feuilletee", "bio"))).isEqualTo(2)
        assertThat(resolver.findLongestFrenchCanonicalLength(listOf("tomates"))).isEqualTo(1)
        assertThat(resolver.findLongestFrenchCanonicalLength(listOf("inconnu"))).isEqualTo(0)

        // 2. tokenizePreservingAccents : chaîne vide/ponctuation -> emptyList (L285), accents conservés
        assertThat(resolver.tokenizePreservingAccents("   ---   ")).isEmpty()
        assertThat(resolver.tokenizePreservingAccents("Emmental Râpé!")).containsExactly("emmental", "râpé").inOrder()

        // 3. isAccentCompatibleSingleForeignToken : clé inconnue (L292-293), sans accent, exact, singulier, pluriel (L299), faux-ami
        assertThat(resolver.isAccentCompatibleSingleForeignToken("inconnu", "inexistant")).isTrue()
        assertThat(resolver.isAccentCompatibleSingleForeignToken("rape", "rape")).isTrue()
        assertThat(resolver.isAccentCompatibleSingleForeignToken("blätterteig", "blatterteig")).isTrue()
        assertThat(resolver.isAccentCompatibleSingleForeignToken("blätterteigs", "blatterteig")).isTrue()
        assertThat(resolver.isAccentCompatibleSingleForeignToken("spätzle", "spatzles")).isTrue()
        assertThat(resolver.isAccentCompatibleSingleForeignToken("râpé", "rape")).isFalse()

        // 4. Garde rawToken == null quand une lettre non décomposable ASCII (ex. 'ß') fusionne un token accentué
        //    (`tokenizePreservingAccents` -> 1 token) alors que `TextNormalizer.normalize` scinde en 2 tokens (L253)
        assertThat(resolver.tokenizePreservingAccents("bioßpomodori")).hasSize(1)
        assertThat(TextNormalizer.normalize("bioßpomodori").split(" ")).hasSize(2)
        assertThat(resolver.resolveForeignNameToFrench("bioßpomodori")?.canonicalId).isEqualTo("en:tomato")
    }
}
