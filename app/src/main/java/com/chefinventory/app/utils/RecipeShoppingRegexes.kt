package com.chefinventory.app.utils

/**
 * Registre centralisé des expressions régulières pré-compilées utilisées par
 * [RecipeShoppingBeautifier] pour la normalisation typographique, le découpage des lignes
 * multi-ingrédients et l'extraction des unités/prépositions de courses.
 *
 * Les motifs transversaux de normalisation d'espaces/accents restent centralisés dans [TextNormalizer].
 */
object RecipeShoppingRegexes {

    /** Harmonise l'orthographe archaïque `cuiller(s)` en `cuillère(s)`. */
    val CUILLER_WORD: Regex = Regex("(?<!\\p{L})([Cc])uiller(s?)(?!\\p{L})")

    /** Restaure l'accent grave manquant dans `cuillère a soupe/café/thé/dessert` ou `c. a café`. */
    val CUILLERE_A_UNACCENTED: Regex = Regex(
        "(?<!\\p{L})([Cc](?:uill(?:ère|erée)s?|\\.))(\\s+)[Aa](\\s+(?:soupe|caf[ée]|th[ée]|dessert)(?!\\p{L}))"
    )

    /** Harmonise `oeuf(s)` en ligature typographique `œuf(s)` en préservant la casse initiale. */
    val OEUF_WORD: Regex = Regex("(?<!\\p{L})(?:[Oo]e|[Œœ])uf(s?)(?!\\p{L})")

    /** Supprime les points de suspension terminaux (`...`, `…`). */
    val TRAILING_ELLIPSIS: Regex = Regex("(?:\\s*(?:\\.{2,}|…))+$")

    /** Extrait une clause finale explicite de transformation `réduit(e)(s) en poudre`. */
    val TRAILING_REDUCED_TO_POWDER: Regex = Regex(
        "(?:,\\s*|\\s+et\\s+|\\s+)(r[eé]duite?s?\\s+en\\s+poudre)$",
        RegexOption.IGNORE_CASE
    )

    /** Détecte un verbe d'action introducteur (`Prendre`, `Ajouter`, `Prévoir`…) devant une quantité/article. */
    val LEADING_ACTION_VERB_PREFIX: Regex = Regex(
        "^(?:prendre|prenez|pr[ée]voir|pr[ée]voyez|compter|comptez|utiliser|utilisez|acheter|achetez|ajouter|ajoutez)\\s+(?:([ée]ventuellement)\\s+)?(?=\\d|un\\b|une\\b|des\\b|du\\b|de\\b|d['’])",
        RegexOption.IGNORE_CASE
    )

    /** Retire une conjonction `et ` orpheline en début de segment. */
    val LEADING_CONJUNCTION_ET: Regex = Regex("^et\\s+", RegexOption.IGNORE_CASE)

    /** Détecte une alternative `ou` / `et/ou` hors parenthèses empêchant le découpage automatique. */
    val ALTERNATIVE_OU: Regex = Regex("\\b(?:et/ou|ou)\\b", RegexOption.IGNORE_CASE)

    /** Détecte un segment débutant par une quantité ou une locution quantitative (`200 g`, `un peu`, `environ`…). */
    val QUANTIFIED_SEGMENT_START: Regex = Regex(
        "^(?:\\d|un\\s+peu\\b|une?\\s+pinc[ée]e?\\b|quelques\\b|plusieurs\\b|environ\\b|env\\.?\\s*\\d|[±~]\\s*\\d|à\\s+peu\\s+près\\b)",
        RegexOption.IGNORE_CASE
    )

    /** Détecte un segment autonome commençant par un chiffre ou un article partitif/indéfini. */
    val STANDALONE_QTY_OR_ARTICLE_START: Regex = Regex(
        "^(?:\\d|un\\s+|une\\s+|des\\s+|du\\s+|de\\s+la\\s+|de\\s+l['’])",
        RegexOption.IGNORE_CASE
    )

    /** Détecte un segment débutant par un modificateur (`sans`, `avec`, `non`, `puis`, `seulement`…). */
    val MODIFIER_SEGMENT_PREFIX: Regex = Regex(
        "^(?:(?:sans|avec|non|bien|très|tres|plus|puis|soit|dont|comme|surtout|seulement|idéalement|idealement|préférablement|preferablement|selon|pour|en|de(?!\\s+(?:la\\b|l['’])))\\s+|d['’])",
        RegexOption.IGNORE_CASE
    )

    /** Détecte un participe ou qualificatif de préparation (`épluché`, `haché`, `écaillée`, `épaisse`…). */
    val PREPARATION_PARTICIPLE: Regex = Regex(
        "^(?:épluché|epluche|pelé|pele|coupé|coupe|haché|hache|lavé|lave|égoutté|egoutte|dénoyauté|denoyaute|ébouillanté|ebouillante|écaillé|ecaille|vidé|vide|désossé|desosse|râpé|rape|mixé|mixe|battu|fondu|grillé|grille|émincé|emince|écrasé|ecrase|dessalé|dessale|moulu|concassé|concasse|grossièrement|grossierement|finement|légèrement|legerement|frais|fraîche|fraiche|fraîches|fraiches|sec|sèche|seche|secs|sèches|seches|épais|epais|épaisse|epaisse)[es]*(?=$|[\\s,;.)])",
        RegexOption.IGNORE_CASE
    )

    /** Détecte une fourchette numérique (`entre 0,5 et 6…`) ou note contextuelle (`Suivant…`, `Selon…`) non découpable. */
    val NON_SPLITTABLE_RANGE_OR_NOTE: Regex = Regex(
        "^(?:entre\\s+\\d|(?:suivant|selon)\\s+)",
        RegexOption.IGNORE_CASE
    )

    /** Masque un bloc parenthésé `(...)` sans consommer les espaces voisins. */
    val PARENTHESES_BLOCK: Regex = Regex("\\([^)]*\\)")

    /** Extrait une préposition de liaison (`de la`, `de l'`, `du`, `des`, `de`, `d'`) après une unité culinaire. */
    val LEADING_PREPOSITION: Regex = Regex(
        "^(?:de\\s+la\\s+|de\\s+l['’]\\s*|du\\s+|des\\s+|de\\s+|d['’]\\s*)",
        RegexOption.IGNORE_CASE
    )

    /** Vérifie si un nom d'ingrédient commence déjà par une préposition ou une ouverture de parenthèse/guillemet. */
    val EXISTING_UNIT_PREPOSITION: Regex = Regex(
        "^(?:de\\s+|d['’]|du\\s+|des\\s+|à\\s+|a\\s+|ou\\s+|[(\"«])",
        RegexOption.IGNORE_CASE
    )
}
