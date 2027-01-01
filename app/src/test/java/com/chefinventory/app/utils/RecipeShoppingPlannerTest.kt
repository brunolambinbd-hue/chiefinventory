package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

class RecipeShoppingPlannerTest {

    private val recipe = Recipe(id = 42L, title = "Lasagnes faciles")

    @Test
    fun `buildPlan returns zero candidates when all recipe ingredients are in stock including canonical multilingual match`() {
        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    canonicalId = "en:lasagne",
                    multilingualNames = "lasagnes, lasaña, lasagna"
                )
            )
        )
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "Feuilles de lasagnes", quantityRequired = 250.0, unit = "g"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Sel")
        )
        val pantry = listOf(
            Ingredient(id = 1L, name = "Lasaña integral", quantity = 1.0, stockPolicy = StockPolicy.ON_DEMAND),
            Ingredient(id = 2L, name = "Sel fin", quantity = 1.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 0.5)
        )

        val plan = RecipeShoppingPlanner.buildPlan(recipe, recipeIngredients, pantry, resolver)

        assertThat(plan.totalRequired).isEqualTo(2)
        assertThat(plan.totalInStock).isEqualTo(2)
        assertThat(plan.candidates).isEmpty()
    }

    @Test
    fun `buildPlan marks missing ingredients already covered by permanent restock list as deselected by default`() {
        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    cleanName = "lait",
                    canonicalId = "en:milk",
                    multilingualNames = "lait, melk, milk"
                )
            )
        )
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "Lait", quantityRequired = 50.0, unit = "cl"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Ricotta", quantityRequired = 250.0, unit = "g", supplementalInfo = "fraîche"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Basilic", quantityRequired = 1.0, unit = "botte"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Poivre")
        )
        val pantry = listOf(
            // Lait est PERMANENT et en rupture (déjà sur la liste de courses)
            Ingredient(id = 1L, name = "Lait demi-écrémé", quantity = 0.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 6.0),
            // Ricotta est ON_DEMAND à 0 -> PAS sur la liste de courses permanente
            Ingredient(id = 2L, name = "Ricotta", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND),
            // Poivre est PERMANENT à quantité null -> déjà sur la liste de courses
            Ingredient(id = 3L, name = "Poivre noir", quantity = null, stockPolicy = StockPolicy.PERMANENT, minThreshold = 1.0),
            // Beurre est PERMANENT et bien en stock (pas en rupture)
            Ingredient(id = 4L, name = "Beurre", quantity = 2.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 1.0)
        )

        val plan = RecipeShoppingPlanner.buildPlan(recipe, recipeIngredients, pantry, resolver)

        assertThat(plan.totalRequired).isEqualTo(4)
        assertThat(plan.totalInStock).isEqualTo(0)
        assertThat(plan.candidates).hasSize(4)

        val laitCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Lait" }
        assertThat(laitCandidate.alreadyInStockShoppingList).isTrue()
        assertThat(laitCandidate.preselected).isFalse()
        assertThat(laitCandidate.displayLabel).isEqualTo("50 cl de Lait")

        val ricottaCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Ricotta" }
        assertThat(ricottaCandidate.alreadyInStockShoppingList).isFalse()
        assertThat(ricottaCandidate.preselected).isTrue()
        assertThat(ricottaCandidate.displayLabel).isEqualTo("250 g de Ricotta (fraîche)")

        val basilicCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Basilic" }
        assertThat(basilicCandidate.alreadyInStockShoppingList).isFalse()
        assertThat(basilicCandidate.preselected).isTrue()

        val poivreCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Poivre" }
        assertThat(poivreCandidate.alreadyInStockShoppingList).isTrue()
        assertThat(poivreCandidate.preselected).isFalse()
    }

    @Test
    fun `buildItemsToInsert deduplicates against active existing items ignores blank names and re-adds bought items`() {
        val existing = listOf(
            RecipeShoppingItem(id = 1L, recipeId = 42L, recipeTitle = "Lasagnes faciles", ingredientName = "Ricotta", isBought = false),
            RecipeShoppingItem(id = 2L, recipeId = 42L, recipeTitle = "Lasagnes faciles", ingredientName = "Basilic", isBought = true)
        )
        val selected = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "  ricotta  ", quantityRequired = 250.0, unit = "g"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Basilic", quantityRequired = 1.0, unit = " botte ", supplementalInfo = " frais "),
            RecipeIngredient(recipeId = 42L, ingredientName = "Basilic", quantityRequired = 2.0, unit = "botte"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Parmesan", quantityRequired = 100.0, unit = "   ", supplementalInfo = "   "),
            RecipeIngredient(recipeId = 42L, ingredientName = "   ")
        )

        val toInsert = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = selected,
            existingForRecipe = existing,
            nowMillis = 12345L
        )

        assertThat(toInsert).hasSize(2)
        assertThat(toInsert[0]).isEqualTo(
            RecipeShoppingItem(
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "Basilic",
                quantity = 1.0,
                unit = "botte",
                supplementalInfo = "frais",
                isBought = false,
                createdAt = 12345L
            )
        )
        assertThat(toInsert[1]).isEqualTo(
            RecipeShoppingItem(
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "Parmesan",
                quantity = 100.0,
                unit = null,
                supplementalInfo = null,
                isBought = false,
                createdAt = 12345L
            )
        )
    }

    @Test
    fun `matchesIngredientName covers blank and text fallback branches`() {
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("", "Lait")).isFalse()
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("Lait", "   ")).isFalse()
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("Crème liquide", "Crème")).isTrue()
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("Beurre", "Tomates")).isFalse()

        // Default canonicalResolver = null and default nowMillis
        val defaultPlan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(RecipeIngredient(recipeId = 42L, ingredientName = "Tomates")),
            pantryIngredients = emptyList()
        )
        assertThat(defaultPlan.candidates).hasSize(1)
        val defaultItems = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(RecipeIngredient(recipeId = 42L, ingredientName = "Tomates")),
            existingForRecipe = emptyList()
        )
        assertThat(defaultItems).hasSize(1)
    }

    @Test
    fun testBuildPlanAndInsert_BeautifiesLegacyMozzarellaAndDeduplicatesCleanly() {
        val legacyMozza = RecipeIngredient(
            recipeId = 42L,
            ingredientName = "boule de mozzarella",
            quantityRequired = null,
            unit = null,
            supplementalInfo = "Une"
        )

        val plan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(legacyMozza),
            pantryIngredients = emptyList()
        )
        assertThat(plan.candidates).hasSize(1)
        assertThat(plan.candidates[0].displayLabel).isEqualTo("1 boule de mozzarella")
        assertThat(plan.candidates[0].recipeIngredient.quantityRequired).isEqualTo(1.0)
        assertThat(plan.candidates[0].recipeIngredient.unit).isEqualTo("boule")
        assertThat(plan.candidates[0].recipeIngredient.ingredientName).isEqualTo("mozzarella")
        assertThat(plan.candidates[0].recipeIngredient.supplementalInfo).isNull()

        val inserted = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(legacyMozza),
            existingForRecipe = emptyList(),
            nowMillis = 555L
        )
        assertThat(inserted).containsExactly(
            RecipeShoppingItem(
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "mozzarella",
                quantity = 1.0,
                unit = "boule",
                supplementalInfo = null,
                isBought = false,
                createdAt = 555L
            )
        )

        // Déduplication contre une ligne legacy déjà persistée
        val deduped = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(legacyMozza),
            existingForRecipe = listOf(
                RecipeShoppingItem(
                    id = 9L,
                    recipeId = 42L,
                    recipeTitle = "Lasagnes faciles",
                    ingredientName = "boule de mozzarella",
                    supplementalInfo = "Une",
                    isBought = false
                )
            )
        )
        assertThat(deduped).isEmpty()
    }

    /**
     * Vérifie le matching strict `ON_DEMAND` (avec et sans fiche correspondante, priorité `ON_DEMAND` > `GARDEN`,
     * garde-fous anti-faux-positifs `"coulis de tomates"` != `"Tomates"`, et match canonique strict).
     */
    @Test
    fun testFindMatchingOnDemandIngredient_StrictMatchPriorityCanonicalAndAntiFalsePositives() {
        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    canonicalId = "en:lasagne",
                    multilingualNames = "lasagnes, lasaña, lasagna"
                ),
                OpenFoodFactsTaxonomy(
                    cleanName = "tomates",
                    canonicalId = "en:tomato",
                    multilingualNames = "tomates, tomate, tomato"
                ),
                OpenFoodFactsTaxonomy(
                    cleanName = "coulis de tomates",
                    canonicalId = "en:tomato-passata",
                    multilingualNames = "coulis de tomates, passata"
                )
            )
        )

        val onDemandMozza = Ingredient(
            id = 101L,
            name = "Mozzarella",
            quantity = 0.0,
            unit = "boule",
            supplementalInfo = "Galbani • 125 g",
            imageUri = "content://photos/mozza.jpg",
            stockPolicy = StockPolicy.ON_DEMAND,
            isOrganic = true
        )
        val gardenMozza = Ingredient(
            id = 102L,
            name = "Mozzarella",
            quantity = 0.0,
            stockPolicy = StockPolicy.GARDEN
        )
        val onDemandTomates = Ingredient(
            id = 103L,
            name = "Tomates",
            quantity = 0.0,
            unit = "kg",
            supplementalInfo = "Ferme locale",
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val onDemandLasagneEs = Ingredient(
            id = 104L,
            name = "Lasaña integral",
            quantity = 0.0,
            unit = "g",
            supplementalInfo = "Barbagallo • 250 g",
            imageUri = "content://photos/lasagne.jpg",
            stockPolicy = StockPolicy.ON_DEMAND,
            isOrganic = true
        )
        val onDemandInStock = Ingredient(
            id = 105L,
            name = "Basilic",
            quantity = 1.0,
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val permanentOutOfStock = Ingredient(
            id = 106L,
            name = "Lait",
            quantity = 0.0,
            stockPolicy = StockPolicy.PERMANENT,
            minThreshold = 2.0
        )
        val gardenCourgette = Ingredient(
            id = 107L,
            name = "Courgette",
            quantity = null,
            stockPolicy = StockPolicy.GARDEN
        )
        val onDemandPoireaux = Ingredient(
            id = 108L,
            name = "Poireaux",
            quantity = 0.0,
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val onDemandCress = Ingredient(
            id = 109L,
            name = "Cress",
            quantity = 0.0,
            stockPolicy = StockPolicy.ON_DEMAND
        )

        val pantry = listOf(
            gardenMozza,
            onDemandMozza,
            onDemandTomates,
            onDemandLasagneEs,
            onDemandInStock,
            permanentOutOfStock,
            gardenCourgette,
            onDemandPoireaux,
            onDemandCress
        )

        // 1. Cas sans aucun ON_DEMAND correspondant (liste vide ou ingrédient inconnu, avec et sans resolver)
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("Ricotta", emptyList())).isNull()
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("   ", pantry)).isNull()
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("Ricotta", pantry)).isNull()
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("Ricotta", pantry, resolver)).isNull()
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("Basilic", pantry, resolver)).isNull()
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("Lait", pantry, resolver)).isNull()

        // 2. Priorité ON_DEMAND > GARDEN à nom identique + tolérance lettres doublées ("Mozarella" <-> "mozzarella")
        val matchedMozza = RecipeShoppingPlanner.findMatchingOnDemandIngredient("mozzarella", pantry, resolver)
        assertThat(matchedMozza).isEqualTo(onDemandMozza)
        val onDemandSingleZ = onDemandMozza.copy(id = 199L, name = "Mozarella")
        assertThat(
            RecipeShoppingPlanner.findMatchingOnDemandIngredient("mozzarella", listOf(onDemandSingleZ), null)
        ).isEqualTo(onDemandSingleZ)

        // 3. Repli GARDEN à stock nul + singularisation pluriel s / x et préservation "ss"
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("courgettes", pantry)).isEqualTo(gardenCourgette)
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("poireau", pantry)).isEqualTo(onDemandPoireaux)
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("cress", pantry)).isEqualTo(onDemandCress)

        // 4. Garde-fou anti-faux-positif : "coulis de tomates" NE DOIT PAS matcher "Tomates"
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("coulis de tomates", pantry, resolver)).isNull()
        assertThat(RecipeShoppingPlanner.findMatchingOnDemandIngredient("huile d'olive", pantry, resolver)).isNull()

        // 5. Match canonique strict sur même canonicalId ("plaques de lasagnes sèches" <-> "Lasaña integral")
        val matchedLasagnes = RecipeShoppingPlanner.findMatchingOnDemandIngredient(
            "plaques de lasagnes sèches",
            pantry,
            resolver
        )
        assertThat(matchedLasagnes).isEqualTo(onDemandLasagneEs)

        // 6. buildPlan + buildItemsToInsert propage linkedIngredientId uniquement quand un ON_DEMAND correspond
        val plan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(
                RecipeIngredient(recipeId = 42L, ingredientName = "Une boule de mozzarella"),
                RecipeIngredient(recipeId = 42L, ingredientName = "Environ 600 g de coulis de tomates"),
                RecipeIngredient(recipeId = 42L, ingredientName = "Lait", quantityRequired = 50.0, unit = "cl")
            ),
            pantryIngredients = pantry,
            canonicalResolver = resolver
        )
        val mozzaCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "mozzarella" }
        val coulisCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "coulis de tomates" }
        val laitCandidate = plan.candidates.first { it.recipeIngredient.ingredientName.equals("lait", ignoreCase = true) }

        assertThat(mozzaCandidate.matchedOnDemandIngredient).isEqualTo(onDemandMozza)
        assertThat(coulisCandidate.matchedOnDemandIngredient).isNull()
        assertThat(laitCandidate.alreadyInStockShoppingList).isTrue()
        assertThat(laitCandidate.matchedOnDemandIngredient).isNull()

        val linkedMap = mapOf(RecipeShoppingPlanner.normalizeKey("mozzarella") to onDemandMozza.id)
        val toInsert = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(mozzaCandidate.recipeIngredient, coulisCandidate.recipeIngredient),
            existingForRecipe = emptyList(),
            nowMillis = 777L,
            linkedIngredientIdsByKey = linkedMap
        )
        assertThat(toInsert.first { it.ingredientName == "mozzarella" }.linkedIngredientId).isEqualTo(onDemandMozza.id)
        assertThat(toInsert.first { it.ingredientName == "coulis de tomates" }.linkedIngredientId).isNull()
    }

    /**
     * Vérifie les règles de résolution quantité/unité et de fusion de `supplementalInfo`
     * entre les exigences de la recette et la fiche `ON_DEMAND` liée.
     */
    @Test
    fun testResolveEffectiveQuantityAndUnitAndMergeSupplemental_CoversAllBranches() {
        val onDemandMass = Ingredient(
            id = 1L,
            name = "Lasagnes",
            unit = "g",
            packSize = 1.0,
            supplementalInfo = "Barbagallo • 250 g",
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val onDemandCountable = Ingredient(
            id = 2L,
            name = "Mozzarella",
            unit = "boule",
            packSize = 2.0,
            supplementalInfo = "Galbani • 125 g",
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val onDemandNoUnitNoInfo = Ingredient(
            id = 3L,
            name = "Basilic",
            unit = "   ",
            supplementalInfo = "   ",
            stockPolicy = StockPolicy.ON_DEMAND
        )

        // 1. Sans fiche liée -> valeurs de la recette conservées
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(600.0, " g ", null))
            .isEqualTo(600.0 to "g")
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(null, "  ", null))
            .isEqualTo(null to null)

        // 2. Fiche liée sans unité -> valeurs de la recette conservées
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(1.0, null, onDemandNoUnitNoInfo))
            .isEqualTo(1.0 to null)

        // 3. Recette avec unité -> la recette prime toujours
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(600.0, "g", onDemandCountable))
            .isEqualTo(600.0 to "g")

        // 4. Recette avec quantité sans unité : unité de masse/volume refusée, unité comptable acceptée
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(12.0, null, onDemandMass))
            .isEqualTo(12.0 to null)
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(2.0, null, onDemandCountable))
            .isEqualTo(2.0 to "boule")

        // 5. Recette sans quantité ni unité (ou quantité <= 0) -> repli sur (effectivePackSize, unit)
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(null, null, onDemandCountable))
            .isEqualTo(2.0 to "boule")
        assertThat(RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(0.0, null, onDemandMass))
            .isEqualTo(1.0 to "g")

        // 6. Fusion supplementalInfo sans doublon
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked(null, null)).isNull()
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked("  ", onDemandCountable))
            .isEqualTo("Galbani • 125 g")
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked("Environ", null))
            .isEqualTo("Environ")
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked("Environ", onDemandNoUnitNoInfo))
            .isEqualTo("Environ")
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked("Environ", onDemandMass))
            .isEqualTo("Environ • Barbagallo • 250 g")
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked("Galbani", onDemandCountable))
            .isEqualTo("Galbani • 125 g")
        assertThat(RecipeShoppingPlanner.mergeSupplementalWithLinked("Galbani • 125 g bio", onDemandCountable))
            .isEqualTo("Galbani • 125 g bio")

        // 7. normalizeStrictKey sur chaîne vide
        assertThat(RecipeShoppingPlanner.normalizeStrictKey("   ")).isEmpty()

        // 8. isOutOfStockPermanent : quantity == 0.0 avec minThreshold négatif -> couvre effectiveQuantity == 0.0 (L320)
        assertThat(
            RecipeShoppingPlanner.isOutOfStockPermanent(
                Ingredient(name = "Sel", quantity = 0.0, minThreshold = -1.0, stockPolicy = StockPolicy.PERMANENT)
            )
        ).isTrue()
    }

    /**
     * Sous-catégories d'ingrédients (Option 2 — Étape 4) : vérifie que [RecipeShoppingPlanner.buildPlan]
     * et [RecipeShoppingPlanner.buildItemsToInsert] ignorent systématiquement les sous-titres
     * (`Pour la pâte`, `La pommade (le pistou) :`, `Génoise :`) afin de ne jamais les ajouter au panier.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBuildPlanAndBuildItemsToInsert_IgnoreIngredientSubHeaders() {
        val recipe = Recipe(id = 91L, title = "Soupe au pistou")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 91L, ingredientName = "Pour la pâte"),
            RecipeIngredient(recipeId = 91L, ingredientName = "La pommade (le pistou) :"),
            RecipeIngredient(recipeId = 91L, ingredientName = "basilic", quantityRequired = 3.0, unit = "pieds"),
            RecipeIngredient(recipeId = 91L, ingredientName = "Génoise :"),
            RecipeIngredient(recipeId = 91L, ingredientName = "huile d'olive")
        )

        val plan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = recipeIngredients,
            pantryIngredients = emptyList()
        )
        assertThat(plan.totalRequired).isEqualTo(2)
        assertThat(plan.totalInStock).isEqualTo(0)
        assertThat(plan.candidates.map { it.recipeIngredient.ingredientName })
            .containsExactly("basilic", "huile d'olive")

        val toInsert = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = recipeIngredients,
            existingForRecipe = emptyList(),
            nowMillis = 1234L
        )
        assertThat(toInsert.map { it.ingredientName })
            .containsExactly("basilic", "huile d'olive")
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBuildSingleItemToInsert_CoversVariantPermanentGuardDedupAndFreeAdd() {
        val recipe = Recipe(id = 77L, title = "Brioche")
        val onDemandWholeMilk = Ingredient(
            id = 501L,
            name = "Lait entier",
            quantity = 0.0,
            unit = "L",
            supplementalInfo = "Bio • 1 L",
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val permanentSemiMilk = Ingredient(
            id = 502L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            unit = "L",
            stockPolicy = StockPolicy.PERMANENT
        )

        // 1. Variante ON_DEMAND choisie -> extrait 25 cl de la ligne, lie linkedIngredientId et utilise "Lait entier"
        val ready = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "25 cl de lait",
            fallbackWord = "lait",
            chosenIngredient = onDemandWholeMilk,
            existingForRecipe = emptyList(),
            nowMillis = 999L
        )
        assertThat(ready).isInstanceOf(RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert::class.java)
        val insertedItem = (ready as RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert).item
        assertThat(insertedItem.recipeId).isEqualTo(77L)
        assertThat(insertedItem.recipeTitle).isEqualTo("Brioche")
        assertThat(insertedItem.ingredientName).isEqualTo("Lait entier")
        assertThat(insertedItem.quantity).isEqualTo(25.0)
        assertThat(insertedItem.unit).isEqualTo("cl")
        assertThat(insertedItem.linkedIngredientId).isEqualTo(501L)

        // 2. Garde anti-doublon PERMANENT à 0 -> déjà dans Réassort Stock
        val alreadyPermanent = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "25 cl de lait",
            fallbackWord = "lait",
            chosenIngredient = permanentSemiMilk,
            existingForRecipe = emptyList()
        )
        assertThat(alreadyPermanent)
            .isEqualTo(RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInPermanentRestock(permanentSemiMilk))

        // 3. Déduplication par linkedIngredientId ou par nom déjà présent pour cette recette
        val dupByLinkedId = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "25 cl de lait",
            fallbackWord = "lait",
            chosenIngredient = onDemandWholeMilk,
            existingForRecipe = listOf(insertedItem)
        )
        assertThat(dupByLinkedId)
            .isEqualTo(RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInRecipeShoppingList)

        // 4. Ajout libre sans fiche liée (Missing ou option "sans fiche liée")
        val freeAdd = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "1 pincée de safran",
            fallbackWord = "safran",
            chosenIngredient = null,
            existingForRecipe = emptyList(),
            nowMillis = 1000L
        )
        val freeItem = (freeAdd as RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert).item
        assertThat(freeItem.ingredientName).isEqualTo("Safran")
        assertThat(freeItem.quantity).isEqualTo(1.0)
        assertThat(freeItem.unit).isEqualTo("pincée")
        assertThat(freeItem.linkedIngredientId).isNull()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBuildPlanAndBuildItemsToInsert_PopulatesMultipleBuyableVariantsAndAppliesUserChoice() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "lait", canonicalId = "en:milk", parentsStr = "en:dairy"),
            OpenFoodFactsTaxonomy(cleanName = "lait entier", canonicalId = "en:whole-milk", parentsStr = "en:milk"),
            OpenFoodFactsTaxonomy(cleanName = "lait demi-écrémé", canonicalId = "en:semi-skimmed-milk", parentsStr = "en:milk")
        )
        val resolver = CanonicalIngredientResolver(taxonomy)
        val recipe = Recipe(id = 88L, title = "Brioche")
        val wholeMilk = Ingredient(
            id = 601L,
            name = "Lait entier",
            quantity = 0.0,
            unit = "L",
            supplementalInfo = "Bio • 1 L",
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val semiMilk = Ingredient(
            id = 602L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            unit = "L",
            supplementalInfo = "UHT • 1 L",
            stockPolicy = StockPolicy.ON_DEMAND
        )

        val plan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(
                RecipeIngredient(recipeId = 88L, ingredientName = "lait", quantityRequired = 25.0, unit = "cl")
            ),
            pantryIngredients = listOf(wholeMilk, semiMilk),
            canonicalResolver = resolver
        )

        assertThat(plan.candidates).hasSize(1)
        val milkCandidate = plan.candidates.first()
        assertThat(milkCandidate.matchingVariantIngredients.map { it.id })
            .containsExactly(601L, 602L)

        // Choix explicite de "Lait entier" -> ingredientName = "Lait entier", linkedIngredientId = 601L, qty = 25 cl
        val key = RecipeShoppingPlanner.normalizeKey(milkCandidate.recipeIngredient.ingredientName)
        val inserted = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(milkCandidate.recipeIngredient),
            existingForRecipe = emptyList(),
            chosenVariantsByKey = mapOf(key to wholeMilk)
        )
        assertThat(inserted).hasSize(1)
        assertThat(inserted[0].ingredientName).isEqualTo("Lait entier")
        assertThat(inserted[0].quantity).isEqualTo(25.0)
        assertThat(inserted[0].unit).isEqualTo("cl")
        assertThat(inserted[0].linkedIngredientId).isEqualTo(601L)

        // Choix explicite "sans fiche liée" (null) -> ingredientName = "lait", linkedIngredientId = null
        val insertedUnlinked = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(milkCandidate.recipeIngredient),
            existingForRecipe = emptyList(),
            chosenVariantsByKey = mapOf(key to null)
        )
        assertThat(insertedUnlinked).hasSize(1)
        assertThat(insertedUnlinked[0].ingredientName).isEqualTo("lait")
        assertThat(insertedUnlinked[0].linkedIngredientId).isNull()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testToBuyOnDemandAtZero_IsTreatedAsAlreadyInStockShoppingList() {
        val recipe = Recipe(id = 91L, title = "Crêpes")
        val flaggedMilk = Ingredient(
            id = 701L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            unit = "L",
            stockPolicy = StockPolicy.ON_DEMAND,
            toBuy = true
        )
        val unflaggedMilk = flaggedMilk.copy(id = 702L, toBuy = false)

        assertThat(RecipeShoppingPlanner.isAlreadyInStockShoppingList(flaggedMilk)).isTrue()
        assertThat(RecipeShoppingPlanner.isAlreadyInStockShoppingList(unflaggedMilk)).isFalse()
        assertThat(RecipeShoppingPlanner.isAlreadyInStockShoppingList(flaggedMilk.copy(quantity = 1.0))).isFalse()

        // 1. Dans buildPlan : signalé comme déjà en liste de courses stock (non pré-sélectionné)
        val plan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(
                RecipeIngredient(recipeId = 91L, ingredientName = "Lait demi-écrémé", quantityRequired = 50.0, unit = "cl")
            ),
            pantryIngredients = listOf(flaggedMilk)
        )
        assertThat(plan.candidates).hasSize(1)
        assertThat(plan.candidates.first().alreadyInStockShoppingList).isTrue()
        assertThat(plan.candidates.first().preselected).isFalse()

        // 2. Dans buildSingleItemToInsert : renvoie AlreadyInPermanentRestock sans doublon
        val singleResult = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "50 cl de lait demi-écrémé",
            fallbackWord = "lait demi-écrémé",
            chosenIngredient = flaggedMilk,
            existingForRecipe = emptyList()
        )
        assertThat(singleResult)
            .isEqualTo(RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInPermanentRestock(flaggedMilk))
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testResolveNonCountableMassOrVolumeUnitsAndNormalizeNonBlank() {
        // 1. Chargement XML par défaut
        val defaultUnits = RecipeShoppingPlanner.resolveNonCountableMassOrVolumeUnits()
        assertThat(defaultUnits).containsAtLeast("g", "kg", "ml", "cl", "l", "oz", "lbs")

        // 2. Cache par référence OcrVocabulary + filtrage des entrées blanches
        val vocabA = OcrVocabulary(nonCountableMassOrVolumeUnits = listOf("  G ", "   ", "mL"))
        val vocabB = OcrVocabulary(nonCountableMassOrVolumeUnits = listOf("kg"))
        val setA1 = RecipeShoppingPlanner.resolveNonCountableMassOrVolumeUnits(vocabA)
        val setA2 = RecipeShoppingPlanner.resolveNonCountableMassOrVolumeUnits(vocabA)
        val setB = RecipeShoppingPlanner.resolveNonCountableMassOrVolumeUnits(vocabB)
        assertThat(setA1).containsExactly("g", "ml")
        assertThat(setA2).isSameInstanceAs(setA1)
        assertThat(setB).containsExactly("kg")

        // 3. normalizeNonBlank
        assertThat(RecipeShoppingPlanner.normalizeNonBlank(null)).isNull()
        assertThat(RecipeShoppingPlanner.normalizeNonBlank("   ")).isNull()
        assertThat(RecipeShoppingPlanner.normalizeNonBlank("  Bio  ")).isEqualTo("Bio")
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testRemainingBranches_BlankVariantLinkedDedupAndSingleItemFallbacks() {
        val recipe = Recipe(id = 95L, title = "Quiche")
        val blankNamedVariant = Ingredient(
            id = 801L,
            name = "   ",
            quantity = 0.0,
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val validVariant = Ingredient(
            id = 802L,
            name = "Lait entier",
            quantity = 0.0,
            stockPolicy = StockPolicy.ON_DEMAND
        )
        val permanentOutOfStock = Ingredient(
            id = 803L,
            name = "Beurre",
            quantity = 0.0,
            stockPolicy = StockPolicy.PERMANENT
        )

        // 1. buildItemsToInsert : variante avec nom blanc (repli sur cleanName, L174)
        //    + doublon détecté par linkedIngredientId (L185-186)
        val existingLinked = RecipeShoppingItem(
            recipeId = 95L,
            recipeTitle = "Quiche",
            ingredientName = "Lait bio spécial",
            linkedIngredientId = 801L
        )
        val insertedBlankName = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(RecipeIngredient(recipeId = 95L, ingredientName = "lait")),
            existingForRecipe = emptyList(),
            chosenVariantsByKey = mapOf("lait" to blankNamedVariant)
        )
        assertThat(insertedBlankName).hasSize(1)
        assertThat(insertedBlankName[0].ingredientName).isEqualTo("lait")
        assertThat(insertedBlankName[0].linkedIngredientId).isEqualTo(801L)

        val skippedByLinkedDup = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(RecipeIngredient(recipeId = 95L, ingredientName = "lait")),
            existingForRecipe = listOf(existingLinked),
            chosenVariantsByKey = mapOf("lait" to blankNamedVariant)
        )
        assertThat(skippedByLinkedDup).isEmpty()

        // 2. SingleShoppingAddResult.AlreadyInPermanentRestock.ingredient getter (L418)
        val permResult = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "50 g de beurre",
            fallbackWord = "beurre",
            chosenIngredient = permanentOutOfStock,
            existingForRecipe = emptyList()
        ) as RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInPermanentRestock
        assertThat(permResult.ingredient).isEqualTo(permanentOutOfStock)

        // 3. buildSingleItemToInsert : fallbackWord blanc -> repli sur parsed.ingredientName (L460)
        val fallbackToParsed = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "200 g de farine",
            fallbackWord = "   ",
            chosenIngredient = null,
            existingForRecipe = emptyList(),
            nowMillis = 5000L
        ) as RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert
        assertThat(fallbackToParsed.item.ingredientName).isEqualTo("farine")

        // 4. buildSingleItemToInsert : baseName vide -> AlreadyInRecipeShoppingList (L462-463)
        val emptyBase = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "   ",
            fallbackWord = "   ",
            chosenIngredient = null,
            existingForRecipe = emptyList()
        )
        assertThat(emptyBase).isEqualTo(RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInRecipeShoppingList)

        // 5. buildSingleItemToInsert : déduplication par nom (chosenIngredient == null, L468-469)
        //    et non-doublon avec fiche liée différente + nom différent (L468-469)
        val existingByName = RecipeShoppingItem(
            recipeId = 95L,
            recipeTitle = "Quiche",
            ingredientName = "Safran",
            linkedIngredientId = null
        )
        val dupByName = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "1 pincée de safran",
            fallbackWord = "safran",
            chosenIngredient = null,
            existingForRecipe = listOf(existingByName)
        )
        assertThat(dupByName).isEqualTo(RecipeShoppingPlanner.SingleShoppingAddResult.AlreadyInRecipeShoppingList)

        val notDupDifferentLinked = RecipeShoppingPlanner.buildSingleItemToInsert(
            recipe = recipe,
            rawLine = "25 cl de lait",
            fallbackWord = "lait",
            chosenIngredient = validVariant,
            existingForRecipe = listOf(existingLinked),
            nowMillis = 5001L
        )
        assertThat(notDupDifferentLinked).isInstanceOf(RecipeShoppingPlanner.SingleShoppingAddResult.ReadyToInsert::class.java)
    }
}
