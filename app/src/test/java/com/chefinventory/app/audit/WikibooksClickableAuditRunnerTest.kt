package com.chefinventory.app.audit

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.ui.actvity.EditRecipeActivity
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.IngredientParser
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.parabd.lib.traceability.CoveredRequirement
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

/**
 * Exécuteur d'audit Kotlin déclenché à la demande (via `-PwikibooksAuditOutput=<chemin.json>` ou
 * le script `tools/audit_wikibooks_clickable.py`) pour inspecter l'intégralité des 347 recettes
 * Wikibooks avec le pipeline exact de l'application :
 * `StarterRecipeSeedLoader` → `RecipeShoppingBeautifier.parseToRecipeIngredients` →
 * `EditRecipeActivity.formatIngredientForDisplay` → `IngredientParser.findCoreIngredientSpansWithIndex`
 * → `CanonicalIngredientResolver.resolve`.
 *
 * Lors d'une exécution normale de `Run All Unit Tests` (sans propriété `wikibooksAuditOutput`),
 * ce test rend immédiatement la main sans écrire aucun fichier sur disque ni ralentir la suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WikibooksClickableAuditRunnerTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun exportWikibooksClickableIngredientsAudit() {
        val outputPath = System.getProperty("wikibooksAuditOutput")?.trim()
        if (outputPath.isNullOrEmpty()) {
            return
        }

        OcrVocabularyLoader.clearCache()
        RecipeShoppingBeautifier.clearCache()
        IngredientParser.clearCoreSpanIndexCache()

        val context = ApplicationProvider.getApplicationContext<Context>()
        val vocabulary = OcrVocabularyLoader.loadFromContext(context)
        val culinaryUnits = RecipeShoppingBeautifier.loadCulinaryUnits(context)

        // 1. Taxonomie fusionnée (off_french_taxonomy.json + custom_taxonomy_overrides.json),
        //    identique au seeding Room et à OpenFoodFactsRepository.getAllCleanNames().
        val baseJson = context.assets.open("off_french_taxonomy.json")
            .use { it.readBytes().toString(Charsets.UTF_8) }
        val baseItems = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(baseJson)
        val overrides = OpenFoodFactsTaxonomyLoader.loadOverridesFromAssets(context)
        val mergedTaxonomy = OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(baseItems, overrides)

        val offTaxonomyList = buildOffTaxonomyNamesLikeRepository(mergedTaxonomy)
        val coreSpanIndex = IngredientParser.getOrBuildCoreSpanIndex(vocabulary, offTaxonomyList)
        val resolver = CanonicalIngredientResolver(mergedTaxonomy)
        val categoryByCanonicalId = mergedTaxonomy
            .mapNotNull { item ->
                val id = item.canonicalId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                val cat = item.category?.trim()?.takeIf { it.isNotEmpty() }
                if (id != null && cat != null) id to cat else null
            }
            .toMap()

        // 2. Chargement des 347 recettes Wikibooks depuis starter_recipes_seed.json
        val seeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(
            context,
            "starter_recipes_seed.json"
        )

        val recipesArray = JSONArray()
        var totalLines = 0
        var totalSpans = 0

        seeds.forEachIndexed { recipeIndex, seed ->
            val linesArray = JSONArray()
            for (rawSeedLine in seed.ingredients) {
                val parsedIngredients = RecipeShoppingBeautifier.parseToRecipeIngredients(
                    rawLine = rawSeedLine,
                    recipeId = (recipeIndex + 1).toLong(),
                    context = context,
                    culinaryUnits = culinaryUnits
                )
                for (ingredient in parsedIngredients) {
                    val displayLine = EditRecipeActivity.formatIngredientForDisplay(ingredient)
                    val spanRanges = IngredientParser.findCoreIngredientSpansWithIndex(
                        displayLine,
                        coreSpanIndex
                    )
                    val spansArray = JSONArray()
                    for (range in spanRanges) {
                        val safeStart = range.first.coerceIn(0, displayLine.length)
                        val safeEnd = range.last.coerceIn(safeStart, displayLine.length)
                        val spanText = displayLine.substring(safeStart, safeEnd).trim()
                        val resolved = resolver.resolve(spanText)

                        val resolvedCategory = resolved?.canonicalId?.lowercase()?.let { categoryByCanonicalId[it] }
                        val spanObj = JSONObject()
                            .put("text", spanText)
                            .put("start", safeStart)
                            .put("end", safeEnd)
                            .put("inParentheses", isInsideParentheses(displayLine, safeStart, safeEnd))
                            .put("canonicalId", resolved?.canonicalId ?: JSONObject.NULL)
                            .put("canonicalCleanName", resolved?.frenchCanonicalName ?: JSONObject.NULL)
                            .put("canonicalCategory", resolvedCategory ?: JSONObject.NULL)
                        spansArray.put(spanObj)
                        totalSpans++
                    }

                    val lineObj = JSONObject()
                        .put("rawSeedLine", rawSeedLine)
                        .put("displayLine", displayLine)
                        .put("isSubHeader", IngredientParser.isIngredientSubHeader(displayLine, vocabulary))
                        .put("quantity", ingredient.quantityRequired ?: JSONObject.NULL)
                        .put("unit", ingredient.unit ?: JSONObject.NULL)
                        .put("ingredientName", ingredient.ingredientName)
                        .put("supplementalInfo", ingredient.supplementalInfo ?: JSONObject.NULL)
                        .put("spans", spansArray)
                    linesArray.put(lineObj)
                    totalLines++
                }
            }

            val recipeObj = JSONObject()
                .put("index", recipeIndex)
                .put("title", seed.title)
                .put("category", seed.category)
                .put("cuisineOrigin", seed.cuisineOrigin ?: JSONObject.NULL)
                .put("sourceUrl", seed.sourceUrl ?: JSONObject.NULL)
                .put("rawIngredientCount", seed.ingredients.size)
                .put("lines", linesArray)
            recipesArray.put(recipeObj)
        }

        val metadata = JSONObject()
            .put("generatedAt", Instant.now().toString())
            .put("seedFile", "starter_recipes_seed.json")
            .put("recipeCount", seeds.size)
            .put("totalLines", totalLines)
            .put("totalSpans", totalSpans)
            .put("taxonomyCount", mergedTaxonomy.size)
            .put("taxonomyCleanNamesCount", offTaxonomyList.size)
            .put("overlayVersion", overrides.version)
            .put("taxonomySeedVersion", OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION)
            .put("nonIngredientExclusions", JSONArray(vocabulary.nonIngredientSpanExclusions))

        val root = JSONObject()
            .put("metadata", metadata)
            .put("recipes", recipesArray)

        val outFile = File(outputPath)
        outFile.parentFile?.mkdirs()
        outFile.writeText(root.toString(2), Charsets.UTF_8)
    }

    /**
     * Reproduit exactement `OpenFoodFactsRepository.getAllCleanNames()` : agrège chaque `cleanName`
     * non vide et chaque synonyme valide (sans préfixe de langue contenant `:`).
     */
    private fun buildOffTaxonomyNamesLikeRepository(
        items: List<OpenFoodFactsTaxonomy>
    ): List<String> {
        val allNames = LinkedHashSet<String>(items.size * 2)
        for (item in items) {
            val clean = item.cleanName.trim()
            if (clean.isNotEmpty()) {
                allNames.add(clean)
            }
            val syns = item.synonyms?.trim()
            if (!syns.isNullOrEmpty()) {
                for (rawSyn in syns.split(",")) {
                    val syn = rawSyn.trim()
                    if (syn.isNotEmpty() && !syn.contains(":")) {
                        allNames.add(syn)
                    }
                }
            }
        }
        return allNames.toList()
    }

    /**
     * Détermine si l'intervalle `[start, end)` se situe entièrement à l'intérieur d'un bloc `(...)`.
     */
    private fun isInsideParentheses(line: String, start: Int, end: Int): Boolean {
        var depth = 0
        var openIdx = -1
        for (i in line.indices) {
            when (line[i]) {
                '(' -> {
                    if (depth == 0) openIdx = i
                    depth++
                }
                ')' -> {
                    if (depth > 0) {
                        depth--
                        if (depth == 0 && start > openIdx && end <= i) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }
}
