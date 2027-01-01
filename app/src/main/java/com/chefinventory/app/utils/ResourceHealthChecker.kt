package com.chefinventory.app.utils

import android.content.Context
import android.content.res.Resources
import androidx.annotation.StringRes
import com.chefinventory.app.R
import com.parabd.lib.traceability.utils.LogManager

/**
 * Modèle de données représentant une anomalie ou un problème d'intégrité détecté sur une ressource de l'application.
 *
 * Ce modèle permet de consigner la source d'une erreur de ressource XML (dictionnaires OCR, verbes, unités, en-têtes)
 * afin d'établir un diagnostic au démarrage ou pendant les tests de santé de l'application.
 *
 * @property domain Le domaine fonctionnel concerné par l'anomalie (ex: "OCR - Verbes", "OCR - Ingrédients").
 * @property resourceName Le nom identificateur de la ressource XML vérifiée (ex: "step_start_verbs", "common_ingredients_no_qty").
 * @property description La description explicative et détaillée du problème relevé.
 * @property isCritical Définit si l'anomalie est bloquante pour l'utilisation de l'OCR ou de l'application (défaut: `true`).
 */
data class ResourceIssue(
    val domain: String,
    val resourceName: String,
    val description: String,
    val isCritical: Boolean = true,
)

/**
 * Modèle de données résumant le bilan de santé global des ressources XML au démarrage de l'application.
 *
 * Contient le statut de santé général, la liste exhaustive des anomalies constatées ainsi que le nombre total
 * de vérifications réalisées.
 *
 * @property isHealthy Indique si l'application est en état de fonctionnement nominal (`true` si aucune anomalie critique n'est relevée).
 * @property issues La liste de toutes les anomalies [ResourceIssue] détectées lors du diagnostic.
 * @property checkedCount Le nombre total de ressources ou dictionnaires XML contrôlés.
 */
data class DiagnosticReport(
    val isHealthy: Boolean,
    val issues: List<ResourceIssue>,
    val checkedCount: Int
)

/**
 * Audit et contrôle d'intégrité des ressources XML au démarrage de l'application.
 *
 * `ResourceHealthChecker` vérifie la présence, l'accessibilité et la non-vacuité des dictionnaires
 * et tables de ressources XML (verbes d'action, unités de mesure, connecteurs, diacritiques, en-têtes).
 * Il s'assure ainsi que le pipeline OCR et les moteurs métier disposent de tous les éléments nécessaires
 * pour fonctionner sans crashs dus à des ressources manquantes ou vides (`Resources.NotFoundException`).
 *
 * @see ResourceIssue
 * @see DiagnosticReport
 */
object ResourceHealthChecker {

    /** Tag de journalisation utilisé par le gestionnaire d'audit. */
    private const val TAG = "ResourceHealthChecker"

    /** Nombre total de contrôles de ressources effectués lors de l'exécution de [check]. */
    private const val TOTAL_CHECKED_COUNT = 12

    private fun safeGetString(
        res: Resources,
        @StringRes id: Int,
        fallback: String,
        vararg args: Any
    ): String =
        runCatching {
            if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback

    /**
     * Contrôle l'existence et la taille minimale d'un tableau de chaînes XML (`R.array`).
     *
     * Tente de charger le tableau de ressources spécifié par [id]. Si le tableau est manquant
     * ou contient moins d'éléments que [minExpected], une anomalie [ResourceIssue] est ajoutée à la liste [issues].
     *
     * @param res Le gestionnaire [Resources] Android de l'application.
     * @param domain Le nom du domaine fonctionnel (ex: "OCR - Verbes").
     * @param name Le nom identificateur de la ressource XML pour le rapport.
     * @param id L'identifiant de ressource Android `R.array.*`.
     * @param minExpected Le nombre d'éléments minimum attendu dans le tableau (défaut: 1).
     * @param issues La liste mutable dans laquelle enregistrer les éventuelles anomalies constatées.
     */
    internal fun checkArrayResource(
        res: Resources,
        domain: String,
        name: String,
        id: Int,
        minExpected: Int = 1,
        issues: MutableList<ResourceIssue>
    ) {
        try {
            val array = res.getStringArray(id)
            if (array.size < minExpected) {
                LogManager.w(TAG, TraceMessages.ResourceHealth.arrayIncomplete(name, array.size, minExpected))
                issues.add(
                    ResourceIssue(
                        domain = domain,
                        resourceName = name,
                        description = safeGetString(
                            res,
                            R.string.diag_issue_array_incomplete,
                            "Tableau XML vide ou incomplet (${array.size}/$minExpected items attendus)",
                            array.size,
                            minExpected
                        )
                    )
                )
            }
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.ResourceHealth.arrayInaccessible(name),
                throwable = e,
                fallbackMessage = TraceMessages.ResourceHealth.NOT_FOUND_FALLBACK
            )
            issues.add(
                ResourceIssue(
                    domain = domain,
                    resourceName = name,
                    description = safeGetString(
                        res,
                        R.string.diag_issue_array_not_found,
                        "Ressource R.array.$name introuvable ou inaccessible",
                        name
                    )
                )
            )
        }
    }

    /**
     * Contrôle l'existence et la non-vacuité d'une chaîne de caractères XML (`R.string`).
     *
     * Tente de charger la chaîne de caractères spécifiée par [id]. Si la chaîne est manquante
     * ou composée uniquement d'espaces blancs, une anomalie [ResourceIssue] est ajoutée à la liste [issues].
     *
     * @param res Le gestionnaire [Resources] Android de l'application.
     * @param domain Le nom du domaine fonctionnel (ex: "OCR - En-têtes").
     * @param name Le nom identificateur de la ressource XML pour le rapport.
     * @param id L'identifiant de ressource Android `R.string.*`.
     * @param issues La liste mutable dans laquelle enregistrer les éventuelles anomalies constatées.
     */
    internal fun checkStringResource(
        res: Resources,
        domain: String,
        name: String,
        id: Int,
        issues: MutableList<ResourceIssue>
    ) {
        try {
            val str = res.getString(id)
            if (str.isBlank()) {
                LogManager.w(TAG, TraceMessages.ResourceHealth.stringBlank(name))
                issues.add(
                    ResourceIssue(
                        domain = domain,
                        resourceName = name,
                        description = safeGetString(
                            res,
                            R.string.diag_issue_string_blank,
                            "Chaîne R.string.$name vide",
                            name
                        )
                    )
                )
            }
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.ResourceHealth.stringInaccessible(name),
                throwable = e,
                fallbackMessage = TraceMessages.ResourceHealth.NOT_FOUND_FALLBACK
            )
            issues.add(
                ResourceIssue(
                    domain = domain,
                    resourceName = name,
                    description = safeGetString(
                        res,
                        R.string.diag_issue_string_not_found,
                        "Ressource R.string.$name introuvable",
                        name
                    )
                )
            )
        }
    }

    /**
     * Effectue un bilan de santé complet de l'ensemble des dictionnaires et chaînes de ressources de l'application.
     *
     * Inspecte l'ensemble des dictionnaires métier nécessaires au pipeline OCR (verbes d'action, unités culinaires,
     * dictionnaires d'ingrédients, réparations orthographiques et diacritiques, en-têtes canoniques).
     * Les détails du diagnostic sont consignés dans les journaux système et synthétisés dans le [DiagnosticReport] retourné.
     *
     * @param context Le contexte Android de l'application.
     * @return Le [DiagnosticReport] récapitulatif contenant l'état de santé globale, la liste des anomalies et le nombre de vérifications.
     */
    fun check(context: Context): DiagnosticReport {
        val res = context.resources
        val issues = mutableListOf<ResourceIssue>()

        // 1. Contrôles du Domaine OCR (Dictionnaires & Verbes)
        val commonIngrs = try {
            res.getStringArray(R.array.common_ingredients_no_qty)
        } catch (_: Exception) {
            null
        }

        val commonIngrsSize: Int
        val containsThymRomarin: Boolean
        if (commonIngrs != null) {
            commonIngrsSize = commonIngrs.size
            containsThymRomarin = commonIngrs.contains("du thym et du romarin frais")
        } else {
            commonIngrsSize = 0
            containsThymRomarin = false
        }

        LogManager.d(
            TAG,
            TraceMessages.ResourceHealth.commonIngredientsSummary(commonIngrsSize, containsThymRomarin)
        )

        val domainVerbs = safeGetString(res, R.string.diag_domain_ocr_verbs, "OCR - Verbes")
        val domainUnits = safeGetString(res, R.string.diag_domain_ocr_units, "OCR - Unités")
        val domainIngredients = safeGetString(res, R.string.diag_domain_ocr_ingredients, "OCR - Ingrédients")
        val domainConnectors = safeGetString(res, R.string.diag_domain_ocr_connectors, "OCR - Connecteurs")
        val domainRepairs = safeGetString(res, R.string.diag_domain_ocr_repairs, "OCR - Réparations")
        val domainDiacritics = safeGetString(res, R.string.diag_domain_ocr_diacritics, "OCR - Diacritiques")
        val domainDurations = safeGetString(res, R.string.diag_domain_ocr_durations, "OCR - Durées")
        val domainTitles = safeGetString(res, R.string.diag_domain_ocr_titles, "OCR - Titres")
        val domainPunctuation = safeGetString(res, R.string.diag_domain_ocr_punctuation, "OCR - Ponctuation")
        val domainHeaders = safeGetString(res, R.string.diag_domain_ocr_headers, "OCR - En-têtes")

        checkArrayResource(res, domainVerbs, "step_start_verbs", R.array.step_start_verbs, 5, issues)
        checkArrayResource(res, domainVerbs, "step_secondary_verbs", R.array.step_secondary_verbs, 10, issues)
        checkArrayResource(res, domainUnits, "culinary_measurement_units", R.array.culinary_measurement_units, 10, issues)
        checkArrayResource(res, domainIngredients, "common_ingredients_no_qty", R.array.common_ingredients_no_qty, 10, issues)
        checkArrayResource(res, domainConnectors, "ingredient_connectors", R.array.ingredient_connectors, 5, issues)
        checkArrayResource(res, domainRepairs, "ocr_spelling_repairs", R.array.ocr_spelling_repairs, 5, issues)
        checkArrayResource(res, domainDiacritics, "ocr_diacritic_repairs", R.array.ocr_diacritic_repairs, 5, issues)
        checkArrayResource(res, domainDurations, "duration_units", R.array.duration_units, 3, issues)
        checkArrayResource(res, domainTitles, "title_keywords", R.array.title_keywords, 5, issues)
        checkArrayResource(res, domainPunctuation, "sentence_ending_punctuation", R.array.sentence_ending_punctuation, 3, issues)

        // 2. Contrôles des Cibles Canoniques
        checkStringResource(res, domainHeaders, "ocr1_canonical_ingredients_header", R.string.ocr1_canonical_ingredients_header, issues)
        checkStringResource(res, domainHeaders, "ocr1_canonical_instructions_header", R.string.ocr1_canonical_instructions_header, issues)

        val isHealthy = issues.none { it.isCritical }
        if (isHealthy) {
            LogManager.i(TAG, TraceMessages.ResourceHealth.checkOk(TOTAL_CHECKED_COUNT))
        } else {
            LogManager.u(TAG, TraceMessages.ResourceHealth.checkIssuesDetected(issues.size, TOTAL_CHECKED_COUNT))
        }
        return DiagnosticReport(
            isHealthy = isHealthy,
            issues = issues,
            checkedCount = TOTAL_CHECKED_COUNT
        )
    }
}
