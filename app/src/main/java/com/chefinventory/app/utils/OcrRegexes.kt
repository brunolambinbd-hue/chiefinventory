package com.chefinventory.app.utils

import java.util.regex.Pattern

/**
 * Registre centralisé des expressions régulières pré-compilées du pipeline OCR.
 *
 * Responsabilités :
 * - Pré-compiler et réutiliser les expressions régulières statiques pour éliminer les ré-allocations CPU.
 * - Offrir un cache memoized (`getUnitPattern`) pour les motifs d'unités de mesure dynamiques.
 * - Offrir une documentation KDoc pédagogique complète expliquant chaque motif Regex avec des exemples réels.
 */
object OcrRegexes {

    /**
     * Motifs d'expressions régulières liés aux Quantités et Chiffres.
     */
    object Quantities {
        /**
         * Capture une plage de quantités entre deux nombres.
         *
         * Structure du motif :
         * - `^\s*` : Début de ligne, espaces facultatifs.
         * - `(\d+)` : **Groupe 1** - Premier chiffre/nombre (ex: "10").
         * - `\s*(?:ou|à|-)\s*` : Séparateur de plage ("ou", "à" ou "-").
         * - `(\d+[.,]?\d*)` : **Groupe 2** - Second chiffre/nombre (ex: "15").
         *
         * Exemples :
         * - `"10 à 15 minutes"` ➔ Groupe 1 = `"10"`, Groupe 2 = `"15"`
         * - `"1 ou 2 gousses"` ➔ Groupe 1 = `"1"`, Groupe 2 = `"2"`
         * - `"2-3 cuillères"` ➔ Groupe 1 = `"2"`, Groupe 2 = `"3"`
         */
        val RANGE: Regex = Regex("^\\s*(\\d+)\\s*(?:ou|à|-)\\s*(\\d+[.,]?\\d*)", RegexOption.IGNORE_CASE)

        /**
         * Capture les fractions sous forme numérateur/dénominateur.
         *
         * Structure du motif :
         * - `(\d+)` : **Groupe 1** - Numérateur (ex: "1" dans 1/2).
         * - `/` : Symbole de division.
         * - `(\d+)` : **Groupe 2** - Dénominateur (ex: "2" dans 1/2).
         *
         * Exemples :
         * - `"1/2 verre d'eau"` ➔ Numérateur = `1`, Dénominateur = `2` (valeur calculée = `0.5`)
         * - `"3/4 de litre"` ➔ Numérateur = `3`, Dénominateur = `4` (valeur calculée = `0.75`)
         */
        val FRACTION: Regex = Regex("(\\d+)/(\\d+)")

        /** Détecte un nombre entier ou une fraction simple (`"2"`, `"1/2"`). */
        val NUMBER_OR_FRACTION: Regex = Regex("\\d+(?:/\\d+)?")

        /**
         * Extrait la quantité numérique au début d'une ligne d'ingrédient et isole le reste de la chaîne.
         *
         * Structure du motif :
         * - `^\s*` : Début de ligne.
         * - `(\d+[.,]?\d*)` : **Groupe 1** - Nombre entier ou décimal (avec point ou virgule).
         * - `\s*` : Espaces de séparation.
         * - `(.*)$` : **Groupe 2** - Tout le reste du texte (unité + nom de l'aliment).
         *
         * Exemples :
         * - `"250 g de farine"` ➔ Groupe 1 = `"250"`, Groupe 2 = `"g de farine"`
         * - `"1.5 l d'eau"` ➔ Groupe 1 = `"1.5"`, Groupe 2 = `"l d'eau"`
         */
        val STANDARD: Pattern = Pattern.compile("^\\s*(\\d+[.,]?\\d*)\\s*(.*)$")

        /** Règles de détection et normalisation des fractions (ex: "I12" -> "1/2"). */
        val FRACTION_RULES: List<Pair<Regex, String>> = listOf(
            Regex("(?i)(?<![\\p{L}\\p{N}])[1il!|]{2}2(?![\\p{L}\\p{N}])") to "1/2",
            Regex("(?i)(?<![\\p{L}\\p{N}])[1il!|]{2}4(?![\\p{L}\\p{N}])") to "1/4",
            Regex("^1\\s*12\\b") to "1/2",
            Regex("^1\\s*14\\b") to "1/4",
            Regex("(?i)\\b[uw]2\\b") to "1/2",
            Regex("(?i)\\b11?2\\s+(?!(?:po|pc|pce|pces|cm|mm|g|cl|ml|oz|kg)\\b)([\\p{L}]+)\\b(?!s)") to "1/2 $1"
        )

        /** Corrections des erreurs de chiffres et d'articles (ex: "|c" -> "1 c", "l d'eau" -> "1 l d'eau"). */
        val NUMBER_CORRECTIONS: List<Pair<Regex, String>> = listOf(
            Regex("(?i)^[|il!I]\\s+(?=\\p{L})") to "1 ",
            Regex("(?i)^[|il!]c(?=[\\s.àa])") to "1 c",
            Regex("(?i)(?<=\\d)\\s*d\\s+(?=de\\b|d['’]|du\\b|des\\b)") to " dl ",
            Regex("(?i)(?<=\\d)\\s*l\\s*d['’\\s]*eau\\b") to " l d'eau",
            Regex("(?i)^l\\s*d['’\\s]*eau\\b") to "1 l d'eau",
            Regex("(?i)\\b1 ajout\\b") to "l'ajout",
            Regex("(?i)^[|il!]\\s*(?=\\d)") to "1",
            Regex("(?i)(?<!\\p{L})[|il!](?=/)") to "1",
            Regex("\\s+\\|\\s+") to " 1 ",
            Regex("(?i)\\bdel\\b") to "de 1",
            Regex("(?i)(\\b\\d{1,3}\\s*\\(?\\s*)po\\b(?=[\\s.),]|$)(?![a-z])") to "$1pc"
        )
    }

    /**
     * Motifs d'expressions régulières liés à l'Analyse des Ingrédients.
     */
    object Ingredients {
        /**
         * Extrait le texte complémentaire placé entre parenthèses dans une ligne d'ingrédient.
         *
         * Structure du motif :
         * - `\s*\(` : Espace facultatif suivi d'une parenthèse ouvrante.
         * - `(.*?)` : **Groupe 1** - Contenu capturé de manière paresseuse (*lazy*).
         * - `\)` : Parenthèse fermante.
         *
         * Exemples :
         * - `"4 petites tomates (ou 2 grosses)"` ➔ Groupe 1 = `"ou 2 grosses"`
         * - `"120 g de surimi (poisson au goût de crabe)"` ➔ Groupe 1 = `"poisson au goût de crabe"`
         */
        val PARENTHESES: Regex = Regex("\\s*\\((.*?)\\)")

        /**
         * Détecte si le contenu d'une parenthèse introduit explicitement une alternative,
         * une substitution ou un exemple d'ingrédient (ex. `"ou crème fraîche"`, `"à défaut de..."`,
         * `"remplaçable par..."`, `"noisettes par exemple"`, `"type muscadet"`).
         */
        val PARENTHETICAL_ALTERNATIVE: Regex = Regex(
            "(?i)^(?:ou\\b|ex\\s*:|ex\\.|type\\b)|\\b(?:rempla[cç](?:able|er)|[àa]\\s+d[ée]faut|par\\s+exemple)\\b"
        )

        /**
         * Identifie les quantifieurs vagues ou articles en début de ligne pour les placer en information complémentaire.
         *
         * Structure du motif :
         * - `^` : Début de ligne.
         * - `(quelques|plusieurs|un peu de|...)` : **Groupe 1** - Le mot vague ou l'article.
         * - `\s+` : Un ou plusieurs espaces obligatoires.
         *
         * Exemples :
         * - `"quelques branches de persil"` ➔ Groupe 1 = `"quelques"`
         * - `"un peu de sel"` ➔ Groupe 1 = `"un peu de"`
         * - `"des petites feuilles"` ➔ Groupe 1 = `"des"`
         */
        val VAGUE_QUANTITY: Regex = Regex("^(quelques|plusieurs|un peu de|une poignée de|des|du|de la|de l'|le|la|les|l['’]|un|une)\\s+", RegexOption.IGNORE_CASE)

        /**
         * Détecte un article singulier initial (`un ` ou `une `) en début de ligne d'ingrédient.
         */
        val SINGULAR_ARTICLE_PREFIX: Regex = Regex("^(?:un|une)\\s+", RegexOption.IGNORE_CASE)

        /**
         * Identifie les locutions figées commençant par `un`/`une` qui ne représentent pas la quantité `1`
         * (`un peu de`, `une poignée de`, `une dizaine de`, `un quart de`, `une demi-...`).
         */
        val PRESERVED_UN_PHRASE: Regex = Regex(
            "^(?:un\\s+peu\\s+d[e'’]|une\\s+poign[ée]e\\s+d[e'’]|une\\s+dizaine\\s+d[e'’]|" +
                "un\\s+quart\\s+d[e'’]|une\\s+demi[\\s-])",
            RegexOption.IGNORE_CASE
        )

        /**
         * Détecte un préfixe d'approximation en début de ligne d'ingrédient uniquement lorsqu'il est
         * suivi d'une quantité numérique (`Environ 600 g`, `env. 250 ml`, `à peu près 2 œufs`, `~100 g`, `± 200 g`).
         * Groupe 1 : le préfixe d'approximation tel qu'il figure dans la recette.
         */
        val APPROXIMATION_PREFIX: Regex = Regex(
            "^(à\\s+peu\\s+près|a\\s+peu\\s+pres|environ|env\\.|env|[±~])(?:\\s+|(?<=[±~]))(?=\\d)",
            RegexOption.IGNORE_CASE
        )

        /**
         * Capture les adjectifs de taille ou de forme en début de ligne d'ingrédient.
         *
         * Structure du motif :
         * - `^` : Début de ligne.
         * - `(petites?|petits?|grosses?|gros|...)` : **Groupe 1** - Adjectif au singulier/pluriel.
         * - `\s+` : Espace suivant.
         *
         * Exemples :
         * - `"4 petites tomates"` ➔ Adjectif = `"petites"`
         * - `"1 beau chicon"` ➔ Adjectif = `"beau"`
         */
        val ADJECTIVE_PREFIX: Regex = Regex("^(petites?|petits?|grosses?|gros|fines?|fins?|belles?|beau|beaux)\\s+", RegexOption.IGNORE_CASE)

        /**
         * Isole les préfixes de préparation de découpe ou d'extraction d'aliment en début de ligne.
         *
         * Structure du motif :
         * - `^(?:le\s+|la\s+|l['’])?` : Article optionnel (*"le "*, *"la "*, *"l'"*).
         * - `(jus|zeste|zestes|morceau|morceaux|tranche|tranches)` : **Groupe 1** - Nom de préparation.
         * - `\s+(?:de\s+|d['’]\s*)` : Préposition de liaison *"de "* ou *"d'"*.
         *
         * Exemples :
         * - `"le jus de 1/2 citron"` ➔ Groupe 1 = `"jus"` (l'aliment reste `"citron"`)
         * - `"zeste de 1 orange"` ➔ Groupe 1 = `"zeste"` (l'aliment reste `"orange"`)
         */
        val PREPARATION_PREFIX: Regex = Regex("^(?:le\\s+|la\\s+|l['’])?(jus|zeste|zestes|morceau|morceaux|tranche|tranches)\\s+(?:de\\s+|d['’]\\s*)", RegexOption.IGNORE_CASE)

        /**
         * Nettoie la préposition de liaison *"de "* ou *"d'"* en début de nom d'aliment.
         *
         * Structure du motif :
         * - `^` : Début de chaîne.
         * - `(?:de\s+|d['’]\s*)` : Préposition *"de "* ou *"d'"*.
         *
         * Exemples :
         * - `"de farine"` ➔ Reste : `"farine"`
         * - `"d'huile d'olive"` ➔ Reste : `"huile d'olive"`
         */
        val DE_PREFIX: Regex = Regex("^(?:de\\s+|d['’]\\s*)", RegexOption.IGNORE_CASE)

        /** Extrait le complément d'un liquide de base avec préposition de liaison obligatoire (ex: "de vin", "d'olive", "d’orgeat"). */
        val COMPOUND_LIQUID_CONNECTOR: Regex = Regex("(?i)^\\s+(?:(?:de|du|des)\\s+|d['’]\\s*)([\\p{L}]+)")

        /** Extrait le complément d'une base culinaire avec préposition `au`/`aux`/`à la`/`à l'` (ex: "au madère", "aux herbes", "à la camomille", "à l'anis"). */
        val COMPOUND_AU_CONNECTOR: Regex = Regex("(?i)^\\s+(?:(?:au|aux|[aà]\\s+la)\\s+|[aà]\\s+l['’]\\s*)([\\p{L}]+)")

        /** Détecte un composé de tête suivi de `de`/`d'` + aliment (ex: "concassé de tomates", "jus de goyave", "coulis de mangue"). */
        val NOMINALIZED_DE_COMPOUND: Regex = Regex("(?i)\\b(concasse|jus|coulis)\\s+(?:(?:de|du|des)\\s+|d['’]\\s*)([\\p{L}]+)")

        /** Extrait le complément d'appellation d'un vin ou alcool avec préposition optionnelle (ex: "de Bordeaux", "Bordeaux"). */
        val WINE_APPELLATION_CONNECTOR: Regex = Regex("(?i)^\\s+(?:de|du|d'|des)?\\s+([\\p{L}\\-\\s]+)")

        /** Efface les articles et prépositions de liaison en début de nom d'aliment (ex: "de la farine" -> "farine", "l'huile" -> "huile"). */
        val ARTICLE_PREFIX_FULL: Regex = Regex("(?i)^(?:de\\s+la|de\\s+l['’]|du|de|d['’]|des|la|le|l['’]|un|une)\\s+")

        /**
         * Efface les articles et prépositions de liaison en début de mot :
         * les formes élidées avec apostrophe (`l'`, `d'`, `de l'`) tolèrent un espace optionnel,
         * tandis que les articles non élidés (`de la`, `du`, `de`, `des`, `la`, `le`, `un`, `une`)
         * exigent un espace afin de ne jamais tronquer un nom commun (ex. `"langoustines"`, `"lardons"`).
         */
        val ARTICLE_PREFIX_OPTIONAL_SPACE: Regex = Regex(
            "(?i)^(?:(?:de\\s+l|d|l)['’]\\s*|(?:de\\s+la|du|de|des|la|le|un|une)\\s+)"
        )

        /** Détecte les pourcentages de concentration, cacao ou matière grasse (ex: "20%", "15 %", "70%"). */
        val PERCENTAGE_SPECIFIER: Regex = Regex("(?i)\\b\\d+\\s*%")

        /** Détecte les mentions de matière grasse, degré ou volume (ex: "M.G.", "M.G", "mg", "vol.", "vol", "matière grasse"). */
        val FAT_OR_VOLUME_SPECIFIER: Regex = Regex("(?i)\\b(?:m\\.g\\.?|mg|vol\\.?|mati[eè]re\\s+grasse)\\b")

        /**
         * Motif de découpe des puces et tirets de séparation entre ingrédients combinés.
         * Exemples : "200 g de farine • 100 g de sucre", "200 g de farine - 100 g de sucre"
         */
        val BULLET_OR_HYPHEN_SPLITTER: Regex = Regex("\\s*[•*]\\s*|\\s+-\\s+")

        /**
         * Détecte et décape les séquences de 2 chiffres ou plus isolés par des espaces en début de ligne OCR (ex: "1 2 3 200 g de farine").
         */
        val PREFIX_NUMBERS_NOISE: Regex = Regex("^(?:\\d+\\s+){2,}(?=\\d+\\s+[a-zA-Z\\p{L}])|^(?:\\d+\\s+){2,}\\d*")

        /**
         * Détecte les fragments de phrases d'instructions narratives associant deux ingrédients ("de X et une Y").
         *
         * Exemples :
         * - `"de jus d'orange et une pincée de sel."` ➔ Match !
         * - `"d'huile d'olive et un brin de romarin."` ➔ Match !
         */
        val NARRATIVE_COMPOUND_PATTERN: Regex = Regex("(?i)^d['’e]\\s+\\p{L}+.*\\b(?:et|plus)\\s+(?:une?|1)\\s+\\p{L}+")

        /** Motif de détection des espaces multiples internes (délègue à [TextNormalizer.MULTI_SPACES]). */
        val MULTI_SPACES: Regex = TextNormalizer.MULTI_SPACES

        /**
         * Détecte un préfixe d'unité de type cuillère/tasse précédant immédiatement `CAFE` ou `SOUPE`
         * dans une ligne normalisée en majuscules sans accents (ex. `"CUILLERE A "`, `"CUIL. A "`, `"C. A "`).
         */
        val UNIT_A_PREFIX: Regex = Regex("(?:CUILLERE?E?S?|CUILLERS?|CUIL\\.?|TASSES?|C\\.?)\\s+A\\s+$")

        /**
         * Détecte un préfixe de négation `"non "` immédiatement avant un mot candidat ingrédient
         * (ex. `"non sucré"`, `"non salé"`) afin d'éviter un faux lien cliquable.
         */
        val NON_NEGATION_PREFIX: Regex = Regex("(?i)(?:^|\\s)non\\s+$")

        /**
         * Détecte le début d'un avertissement éditorial `"Attention : ..."` dans une ligne d'ingrédient
         * afin de tronquer la recherche de liens d'ingrédients avant le texte d'avertissement.
         */
        val ATTENTION_DISCLAIMER: Regex = Regex("(?i)\\battention\\s*:")

        /** Motif de décapage de la ponctuation, puces et symboles en début de nom d'ingrédient. */
        val LEADING_PUNCTUATION: Regex = Regex("^[.\\-,•*!;:?\\s]+")

        /** Motif de suppression des lettres parasites isolées en fin de nom d'ingrédient. */
        val TRAILING_ISOLATED_LETTER_NOISE: Regex = Regex("\\s+[b-fB-Fh-kH-Km-zM-Z]$")

        /** Motif de purge des scories OCR courtes (1 à 2 lettres ASCII + point optionnel) en fin de ligne d'ingrédient (ex. `"Poivre H"`, `"Sel St."`). */
        val TRAILING_SHORT_OCR_NOISE: Regex = Regex("(?i)\\s+\\b[a-z]{1,2}\\.?$")

        /** Capture un sous-en-tête d'ingrédients de style wiki entouré de `=== ... ===`. */
        val SUB_HEADER_WIKI: Regex = Regex("^={2,}\\s*(.+?)\\s*={2,}$")

        /** Détecte une quantité chiffrée ou fraction Unicode en tête d'une ligne candidate sous-en-tête. */
        val SUB_HEADER_LEADING_QUANTITY: Regex = Regex("^(?:\\d|[½¼¾⅓⅔⅛])")

        /** Détecte un sous-en-tête d'ingrédients normalisé débutant par `"pour la/le/les/l'"`. */
        val SUB_HEADER_POUR_ARTICLE: Regex = Regex("^pour\\s+(?:la\\s+|le\\s+|les\\s+|l')")

        /** Détecte le début d'une ligne d'ingrédient par quantité, fraction, puce typographique ou article/quantificateur. */
        val LEADING_QUANTITY_OR_ARTICLE: Regex = Regex(
            "^(?:[\\d\\-*•¼½¾]|un\\b|une\\b|des\\b|du\\b|de la\\b|de l'|le\\b|la\\b|les\\b|l['’]|quelques\\b|plusieurs\\b|un\\s+peu\\b)",
            RegexOption.IGNORE_CASE
        )

        /** Détecte un reste de nom réduit à une unité/préposition suspendue après une quantité (`"c. à soupe"`, `"g"`, `"à"`). */
        val HANGING_UNIT_ONLY_NAME: Regex = Regex(
            "(?i)^(?:[àa]|soupe|café|c\\.?|c\\.?\\s*[àa]|c\\.?\\s*[àa]\\s*(?:soupe|café)|g|kg|cl|ml|l)$"
        )

        /** Motif de décapage de la ponctuation terminale résiduelle. */
        val TRAILING_PUNCTUATION: Regex = Regex("[,:;\\s.]+$")

        /**
         * Assainit et purge un nom d'ingrédient des scories typographiques OCR
         * (espaces multiples, puces initiales, lettres parasites et ponctuation terminale).
         *
         * @param rawName Le nom brut d'ingrédient à assainir.
         * @return Le nom d'ingrédient nettoyé.
         */
        fun sanitizeIngredientName(rawName: String): String {
            var clean = MULTI_SPACES.replace(rawName, " ").trim()
            clean = LEADING_PUNCTUATION.replace(clean, "").trim()
            clean = TRAILING_ISOLATED_LETTER_NOISE.replace(clean, "").trim()
            return TRAILING_PUNCTUATION.replace(clean, "").trim()
        }
    }

    /**
     * Motifs d'expressions régulières liés au Correcteur de Première Étape ([Ocr1Corrector]).
     */
    object Corrector {
        /** Protège les mots-clés de sections ("Ingrédients", "Instructions"). */
        val PROTECTED_KEYWORDS: Regex = Regex("(?i)^(?:i|l)\\s*(ngrédients|nstructions)\\b")

        /** Suppression du préfixe 't' devant un chiffre (ex: "t10 min" -> "10 min"). */
        val PREFIX_T_BEFORE_DIGIT: Regex = Regex("(?i)(?<!\\p{L})t\\s*(?=\\d)")

        /** Suppression du mot de tolérance 'environ' (ex: "environ 250 g" -> "250 g"). */
        val ENVIRON_WORD: Regex = Regex("(?i)\\benviron\\b")

        /** Suppression du symbole '+' de tolérance/approximation devant un chiffre ou une fraction (ex: "+ 1/2 heure" -> "1/2 heure"). */
        val PLUS_TOLERANCE_SYMBOL: Regex = Regex("(?<=\\s|^)\\+\\s*(?=\\d|1/2|1/4|3/4)")

        /** Suppression des puces/symboles parasites devant un chiffre (ex: "! 100 g" -> "100 g"). */
        val SYMBOL_BEFORE_DIGIT: Regex = Regex("(?i)^[!|il!|•\\-*]\\s+(?=\\d)")

        /** Correction de la confusion du chiffre '1' au début des puces. */
        val OCR_ONE_CORRECTION: Regex = Regex("(?i)(^|•\\s*|[\\-*]\\s*|\\()([|!|](?=[\\s\\p{L}])|[Iil](?=\\s+\\p{L}))")

        /** Correction de la lettre 'I', 'l', 'L', '|' devant un chiffre (ex: "I25 g" -> "125 g", "(I25 g)" -> "(125 g)"). */
        val OCR_ONE_BEFORE_DIGITS: Regex = Regex("(?i)(?<=^|[(\\[\\s]|•|\\*|-)[IilL|](?=\\d{2,}|\\d+\\s*(?:g|kg|ml|cl|l|mg|cm|mm|min|s)\\b)")

        /** Suppression du bruit de dates, devises et prix. */
        val NOISE_REMOVAL: List<Pair<Regex, String>> = listOf(
            Regex("\\b\\d{1,2}[/\\-]\\d{1,2}[/\\-]\\d{2,4}\\b") to "",
            Regex("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:f|francs?)\\b") to "",
            Regex("(?i)\\b\\d+(?:[.,]\\d+)?\\s*(?:€|eur\\b|euros?\\b)") to ""
        )

        /** Corrections des articles et élisions (ex: "1 e " -> "le "). */
        val ARTICLE_CORRECTIONS: List<Pair<Regex, String>> = listOf(
            Regex("(?i)^1\\s+e\\s+") to "le ",
            Regex("(?i)^[t1]['’]") to "l'",
            Regex("(?i)\\s+[t1]['’]") to " l'"
        )

        /** Corrections linguistiques générales et liaisons d'apostrophes. */
        val LINGUISTIC_CORRECTIONS: List<Pair<Regex, String>> = listOf(
            Regex("(?i)\\b(avenue|av\\.?|rue|boulevard|bd\\.?|bvd|chaussée|chaussee|place|allée|allee|square|impasse|quai|route)\\s+([\\p{L}\\s'-]{2,30})\\s+(\\d{1,2})[lL|iI]\\b") to "$1 $2 $31",
            Regex("(?<=\\b0[1-9])[IilL|\\s]+(?=\\d{3})") to "/",
            Regex("(?i)(?<=\\s)e(?=\\s*$)") to "et",
            Regex("(?i)\\bd\\s+(?=[aeiouyéèêëàâôûh]\\p{L}+)") to "d'",
            Regex("(?i)([a-z])d['’]") to "$1 d'",
            Regex("(?i)d['’]\\s+") to "d'",
            Regex("(?i)\\beuf(s?)\\b") to "oeuf$1",
            Regex("(?i)\\blajout\\b") to "l'ajout",
            Regex("(?i)\\b[1il|!]?ongueur\\b") to "longueur",
            Regex("(?i)\\b[1il|!]\\s*es\\b") to "les",
            Regex("(?i)\\bgri[b6l]\\b") to "gris",
            Regex("(?i)\\b1\\s*oasts?\\b") to "toasts"
        )

        /** Normalisation des abréviations de cuillères (ex: "cas" -> "c. à soupe", "cac" -> "c. à café"). */
        val SPOON_NORMALIZATION: List<Pair<Regex, String>> = listOf(
            Regex("(?i)(^|[a-zà-ÿ]+)\\s+[IiLl|!]\\s+(?=c\\.?\\s*à)") to "$1 1 ",
            Regex("(?i)\\bc\\s+[àa]\\s+f[eé](?![a-z])") to "c. à café",
            Regex("(?i)\\b(supe|sope)(s?)\\b") to "soupe$2",
            Regex("(?i)c\\.?\\s*[àa]\\s*(s|soupe)\\b") to "c. à soupe",
            Regex("(?i)c\\.?\\s*[àa]\\s*(?:c|caf[eé]|f[eé])\\b") to "c. à café",
            Regex("(?i)\\bc[àa]s\\b") to "c. à soupe",
            Regex("(?i)\\bc[àa]c\\b") to "c. à café"
        )

        /** Séparation d'un nombre collé à son unité (ex: "500g" -> "500 g"). */
        val NUMBER_UNIT_SEPARATION: Regex = Regex("(?i)(?<!\\p{L})(\\d+)([a-z]+)")

        /** Nettoyage de la ponctuation finale parasite (virgules, deux-points, points-virgules). */
        val TRAILING_PUNCTUATION: Regex = Regex("[,:;\\s]+$")

        /** Effondrement des espaces multiples consécutifs en un espace unique (délègue à [TextNormalizer.MULTI_SPACES]). */
        val MULTIPLE_SPACES: Regex = TextNormalizer.MULTI_SPACES
    }

    /**
     * Motifs d'expressions régulières liés au Nettoyeur de Seconde Étape ([Ocr2Cleaner]).
     */
    object Cleaner {
        /** Détecte les dimensions techniques (ex: "5 mm sur 5 mm", "1 cm x 2 cm") pour ne pas les confondre avec des quantités. */
        val TECHNICAL_DIMENSION: Regex = Regex("\\d+\\s*(?:mm|cm|cm2|mm2)\\b", RegexOption.IGNORE_CASE)
    }

    /**
     * Motifs d'expressions régulières liés à l'Extracteur de Titres ([OcrTitleExtractor]).
     */
    object Titles {
        /** Détecte la présence d'une quantité explicite en début de ligne pour disqualifier les candidats titres. */
        val HAS_QUANTITY: Regex = Regex("(?i)^\\d+\\s*(?:g|kg|cl|ml|l|c\\.|cuillè|pincée)")

        /** Efface un numéro de recette ou de fiche en début de titre (ex: "12 Salade grecque" -> "Salade grecque"). */
        val RECIPE_NUMBER_PREFIX: Regex = Regex("(?i)^\\d{1,3}\\s+(?!(?:g|kg|cl|ml|l|c\\.|cuillè|pincée|soupe|café|gousse|gousses|botte|bocal|tranche|tranches)\\b)")

        /** Découpe une ligne d'ingrédients fusionnée contenant "sel et poivre" (ex: "sel et poivre Salade d'avocat"). */
        val SPLIT_SEL_POIVRE: Regex = Regex("(?i)sel et poivre\\s*")

        /** Détecte la présence d'unités d'ingrédients isolées. */
        val INGREDIENT_UNIT_WORD: Regex = Regex("(?i)\\b(?:g|kg|cl|ml|c\\.|cuillè|pincée|gousses?)\\b|(?<=\\d\\s)l\\b|(?<=\\d)l\\b")

        /** Disqualifie un candidat titre commençant par un petit numéro (1 à 20) suivi d'une lettre. */
        val DISQUALIFYING_NUMBER_START: Regex = Regex("(?i)^(?:[1-9]|1[0-9]|20)\\s+[a-zA-Z]")

        /** Disqualifie un candidat titre contenant une fraction. */
        val DISQUALIFYING_FRACTION: Regex = Regex("(?i)\\b\\d/\\d\\b")

        /** Disqualifie un candidat titre contenant une abréviation de cuillère. */
        val DISQUALIFYING_SPOON: Regex = Regex("(?i)\\bc\\.?\\s*[àa]\\s*(?:soupe|café|dessert)")

        /** Détecte si une ligne commence par un chiffre. */
        val STARTS_WITH_DIGIT: Regex = Regex("^\\d")

        /** Nettoie les caractères non alphabétiques en début de mot pour les lettrines. */
        val NON_LETTER_PREFIX: Regex = Regex("^[^\\p{L}]+")

        /** Supprime les symboles de séparateurs de lettrines. */
        val SLASH_PIPE_SYMBOLS: Regex = Regex("[/\\\\|]")

        /** Découpe un nom d'ingrédient en mots individuels. */
        val PUNCTUATION_SPLIT: Regex = Regex("[\\s,;.:'’\\-()]")

        /** Efface la préposition de liaison d'ingrédients en début de candidat titre (ex: "d'huile", "de farine"). */
        val DE_PREFIX_FULL: Regex = Regex("(?i)^(?:d'|de\\s+|du\\s+|des\\s+|de\\s+la\\s+|de\\s+l')")
    }

    /**
     * Motifs d'expressions régulières liés à l'Analyseur de Sources et Adresses ([SourceParser]).
     */
    object Sources {
        /** Détecte un code postal à 4 ou 5 chiffres (ex: "75001 Paris", "CP: 1000"). */
        val ZIP_CODE: Regex = Regex("\\b\\d{4,5}\\b")

        /** Détecte les numéros de téléphone aux formats nationaux et internationaux (ex: "02/542.42.42", "+32 2 542 42 42"). */
        val PHONE_NUMBER: Regex = Regex("(?:(?:\\+|00)\\d{1,3}[\\s./-]?)?(?:\\(0\\)[\\s./-]?)?\\d(?:[\\s./-]*\\d{2,3}){2,5}")

        /** Supprime la ponctuation et espaces résiduels en début de ligne de source (ex: ": 02/542.42.42" -> "02/542.42.42"). */
        val LEADING_PUNCTUATION: Regex = Regex("^[:\\-\\s.,]+")
    }

    /**
     * Motifs d'expressions régulières liés à l'Analyseur de Vins ([WineParser]).
     */
    object Wines {
        /** Détecte un millésime de vin (année 1900-2099). */
        val YEAR: Regex = Regex("\\b(?:19|20)\\d{2}\\b")

        /** Détecte un volume de boisson (ex: "75 cl", "750 ml", "1.5 l", "13.5 vol"). */
        val VOLUME: Regex = Regex("(?i)\\b\\d+(?:[\\s.,]\\d+)?\\s*(?:cl|ml|l|vol)\\b")

        /** Détecte une bouteille standard (ex: "75 cl", "750 ml", "1.5 l", "magnum"). */
        val STANDARD_BOTTLE: Regex = Regex("(?i)\\b(75\\s*cl|750\\s*ml|1\\s*5\\s*l|magnum)\\b")

        /** Efface le préfixe d'en-tête de recommandation de vin (ex: "Accord : Un vin blanc" -> "Un vin blanc"). */
        val HEADER_PREFIX: Regex = Regex("(?i)^(?:accord|boisson|boire|servir avec|suggestion)\\s*:?")

        /** Supprime les titres et en-têtes de section Vin (ex: "Notre vin conseillé :", "Vin suggéré :", "Conseil vin :"). */
        val REMOVE_HEADER_PATTERN: Regex = Regex("(?iu)^(?:notre\\s+)?vin\\s+(?:conseill[éÉėeèÈ]|sugg[éÉėeèÈ]r[éÉėeèÈ]|recommand[éÉėeèÈ])?\\s*:?|^conseil\\s+vin\\s*:?")

        /** Disqualifie une ligne de vin si elle contient des aliments liquides/culinaires ou plats préparés. */
        val CULINARY_EXCLUSIONS: Regex = Regex("(?i)\\b(huile|vinaigre|beurre|crème|creme|lait|bouillon|eau|jus|sirop|tarte|gâteau|gateau|poulet|veau|bœuf|boeuf|porc|poisson|soupe|salade|bûchettes|buchettes|jambon|melon|aubergine|aubergines|avocat|pâté|pate)\\b")

        /** Disqualifie une ligne de vin si elle contient des unités purement culinaires. */
        val CULINARY_UNITS: Regex = Regex("(?i)\\b(\\d+\\s*(?:dl|g|mg|kg)|c\\.?\\s*[àa]\\s*(?:soupe|caf[eé]|dessert))\\b")

        /** Supprime la ponctuation initiale d'une ligne de vin. */
        val LEADING_PUNCTUATION: Regex = Regex("^[:\\-\\s\\.]+")

        /** Liste de paires de corrections orthographiques œnologiques récurrentes. */
        val SPELLING_CORRECTIONS: List<Pair<Regex, String>> = listOf(
            Regex("(?i)\\bBordeau\\b") to "Bordeaux",
            Regex("(?i)\\bAtinum\\b") to "Atinium",
            Regex("(?i)\\bChậteau\\b") to "Château",
            Regex("(?i)\\b[I!l|](?=[12]?9\\d{2}\\b)") to "1",
            Regex("(?i)\\bI(\\d{3})\\b") to "1$1",
            Regex("(?i)\\b(\\d{2})\\s*d\\b") to "$1 cl",
            Regex("(?i)\\bvìn\\b") to "vin",
            Regex("(?i)\\bM[.\\s]*[0O]\\.?(?!\\w)") to "M.O."
        )
    }

    /**
     * Motifs d'expressions régulières liés à l'Analyseur de Méta-Données ([RecipeMetadataParser]).
     */
    object Metadata {
        private const val DURATION_STR = "([OoC]?\\s*\\d+\\s*[hH](?:\\s*\\d+)?|[OoC]?\\s*\\d+\\s*(?:mn|min|minute|u|h|heure))"
        private const val TIME_TYPE_STR = "(préparation|cuisson|repos|prép\\.?|prep\\.?|cuis\\.?|rest\\.?)"

        /** Détecte le nombre de portions ou personnes (ex: "pour 4 personnes", "6 personnes", "4 PERS.", "A4PERS"). */
        val SERVINGS: Regex = Regex("(?i)pour\\s+(\\d{1,2})\\s+personnes?|(?:pour|serves|portions?|servings?|pers\\.?|personnes?)\\s*:?\\s*(\\d+)(?:\\s*(?:personnes?|portions?|pers\\.?|servings?))?|\\bPOUR\\s+(\\d+)\\b|(?:(?<=\\p{L})|(?<=\\s)|^)(\\d{1,2})\\s*(?:(?:personnes?|portions?|servings?)\\b|pers(?:\\.|(?=\\b)))")

        /** Détecte l'apport calorique par portion (ex: "250 kcal", "450 kilo calories", "233 KCALPOR."). */
        val KCAL: Regex = Regex("(?i)(\\d{2,4})\\s*(?:kcal|kilo\\s*calories?)(?:[\\s/]*por(?:tion)?\\.?)?")

        /** Détecte le niveau de difficulté de la recette (ex: "difficulté : facile", "assez facile", "difficile") en offrant un garde-fou contre les termes de cuisson ("feu moyen", "chaleur moyenne"). */
        val DIFFICULTY: Regex = Regex("(?iu)(?<!feu\\s)(?<!chaleur\\s)(?<!à\\sfeu\\s)(?<!a\\sfeu\\s)(?<!coût\\s)(?<!cout\\s)(?<!prix\\s)(?<!budget\\s)(?<!\\p{L})(?:(?:très|tres|assez|moyennement)\\s+)?(?:facile|moyen|moyenne|difficile|diffcile)(?!\\p{L})")

        /** Détecte le temps combiné préparation + cuisson (ex: "15 min + 45 min de cuisson", "25 min 15 min de cuisson"). */
        val TIME_COMBINED: Regex = Regex("(?i)$DURATION_STR\\s*\\+?\\s*$DURATION_STR\\s+(?:de\\s+)?cuisson")

        /** Détecte deux durées/nombres consécutifs en en-tête d'icônes sans mot-clé cuisson (ex: "40 40 min", "15 30 min", "20 min 45 min"). */
        val TIME_COMBINED_HEADER_NO_KEYWORD: Regex = Regex("(?i)^\\s*(\\d{1,3}\\s*(?:min|mn|m|h|heure|heures)?)\\s+(?:\\+\\s*)?(\\d{1,3}\\s*(?:min|mn|m|h|heure|heures))\\b")

        /** Détecte et purge les parenthèses de temps secondaires sans champ dédié (ex: "(+ REFROIDISSEMENT)", "(+ MARINADE)"). */
        val TIME_EXTRA_PARENTHETICAL: Regex = Regex("(?i)\\(\\s*\\+\\s*(?:refroidissement|marinade|marinage|mac[eé]ration)\\s*\\)")

        /** Détecte le temps avec type en préfixe (ex: "préparation : 15 min"). */
        val TIME_PREFIX: Regex = Regex("(?i)$TIME_TYPE_STR\\s*:?\\s*(?:de\\s+)?$DURATION_STR")

        /** Détecte le temps avec type en suffixe (ex: "15 min de préparation"). */
        val TIME_SUFFIX: Regex = Regex("(?i)$DURATION_STR\\s+(?:de\\s+)?$TIME_TYPE_STR")

        /** Détecte un en-tête de temps orphelin ou suspendu sans chiffre (ex: "Temps de", "Temps de préparation :", "Temps de cuisson"). */
        val ORPHAN_TIME_HEADER: Regex = Regex("(?i)^(?:temps|dur[eé]e)(?:\\s+de)?$|^(?:temps|dur[eé]e)\\s+(?:de\\s+)?(?:pr[eé]paration|cuisson|repos|r[eé]alisation)\\s*:?|^(?:pr[eé]paration|cuisson|repos|r[eé]alisation)\\s*:")

        /**
         * Détecte une ligne de durée secondaire avec durée chiffrée obligatoire après `:`
         * (ex. `"Marinade : 2 heures"`, `"Macération : 12 h"`, `"Attente : 30 min"`, `"Refroidissement : 1 h"`),
         * sans jamais capturer un sous-titre ou une liste d'ingrédients (`"Marinade : huile d'olive, ail"`).
         */
        val SECONDARY_TIME_METADATA_LINE: Regex = Regex(
            "(?i)^(?:attente|marinade|marinage|mac[eé]ration|refroidissement)\\s*:\\s*\\d+(?:\\s*[-–àa]\\s*\\d+)?\\s*(?:mn|min|minutes?|h|heures?|j|jours?|nuits?)\\b"
        )

        /** Extrait les heures et minutes pour conversion en minutes (ex: "1 h 30 min"). */
        val HOURS_PATTERN: Regex = Regex("(\\d+)\\s*[hH]\\s*(\\d*)")

        /** Extrait les minutes (ex: "45 min", "30 mn"). */
        val MINUTES_PATTERN: Regex = Regex("(\\d+)\\s*(?:mn|min|minute|u)")

        /** Détecte un badge/macaron de temps isolé entre parenthèses ou bordures (ex: "(20", "(15 min)", "(30)"). */
        val STANDALONE_BADGE_TIME: Regex = Regex("(?i)^\\s*\\(?\\s*(\\d{1,3})\\s*(?:min|mn|m)?\\s*\\)?\\s*$")

        /** Détecte l'en-tête et la lettre du Nutri-Score (ex: "NUTRI-SCORE B", "NUTR-SCORE A", "NUTRScORE"). */
        val NUTRI_SCORE: Regex = Regex("(?i)\\b(?:nutri|nutr)[-_\\s]*sc[o0]re\\b(?:\\s*:?\\s*([a-eA-E]))?")

        /** Détecte et décape les en-têtes Nutri-Score pour l'isolation des pavés multi-lettres. */
        val NUTRI_SCORE_HEADER_STRIP: Regex = Regex("(?i)\\bnutri[-_\\s]*sc[o0]re\\b|\\bscore\\b|\\bnutri\\b")

        /** Supprime tout caractère qui n'est pas une lettre de grade Nutri-Score (A à E). */
        val NUTRI_SCORE_NON_GRADE_CHARS: Regex = Regex("[^a-eA-E]")

        /** Remplace toute séquence de caractères hors `[a-z0-9]` (espaces, apostrophes, ponctuation, `_`) par un unique `_` (délègue à [TextNormalizer.NON_ALNUM_LOWER]). */
        val FILENAME_SLUG_SEPARATOR: Regex = TextNormalizer.NON_ALNUM_LOWER

        /** Valide qu'une chaîne est constituée uniquement de lettres de grade Nutri-Score (A à E) et de séparateurs. */
        val NUTRI_SCORE_GRADE_LETTERS_ONLY: Regex = Regex("(?i)^[a-e\\s,.\\-*•:_]+$")

        /** Valide une bannière/chaîne multi-lettres de Nutri-Score (longueur de 2 à 5 lettres A à E, ex: "ABC", "ABCDE", "CD"). */
        val NUTRI_SCORE_MULTI_LETTER: Regex = Regex("(?i)^[a-e\\s,.\\-*•:_]{2,5}$")

        /** Détecte la présence d'un en-tête de valeurs nutritionnelles (ex: "VALEURS NUTRITIONNELLES", "PAR 1000", "POUR 100G"). */
        val NUTRITION_HEADER: Regex = Regex("(?i)\\bvaleurs?\\s*nutritionn?elles?\\b|\\bpar\\s*100\\s*[g0o]\\b|\\bpour\\s*100\\s*[g0o]\\b")

        /** Extrait les calories/énergie (ex: "156 KCAL", "198 NCAL", "K/CAL"). */
        val NUTRITION_KCAL: Regex = Regex("(?i)(\\d+)\\s*(?:kcal|ncal|k/cal|cal)")

        /** Extrait l'énergie en Kilojoules si aucune calorie KCAL n'est présente (ex: "646 KJ", "646 KI"). */
        val NUTRITION_KJ: Regex = Regex("(?i)(\\d+)\\s*(?:kj|ki)")

        /** Extrait les lipides/graisses (ex: "LIPIDES 9.7 G", "IPOUS 97 0", "IPO3 9,7", "P0US 970"). */
        val NUTRITION_FAT: Regex = Regex("(?i)(?:lipides?|ipous|ipo\\d?|p0us)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|\\d{1,2}(?:\\s*0)?)")

        /** Extrait les acides gras saturés (ex: "ACIDES GRAS SATURÉS 1.0 G", "ACIOUS GRAS SATURES L00"). */
        val NUTRITION_SAT_FAT: Regex = Regex("(?i)(?:ac[a-z]*\\s+gras\\s+satun?r[eé]s?|satun?r[eé]s?|satur[eé]s?)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|[lI1][0oO]\\d*|\\d{1,2})")

        /** Extrait les glucides (ex: "GLUCIDES 10.7 G", "QLUCIDES 10,70"). */
        val NUTRITION_CARBS: Regex = Regex("(?i)(?:glucides?|qlucides?)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|\\d{2,3})")

        /** Extrait les sucres (ex: "SUCRES 2.0 G", "SUCRIS20", "SUCRUS 120"). */
        val NUTRITION_SUGAR: Regex = Regex("(?i)(?:sucres?|sucris|sucrus)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|\\d{2,3})")

        /** Extrait les protéines (ex: "PROTÉINES 8.8 G", "PROTCINES 880", "PROTCINUS S,S0"). */
        val NUTRITION_PROTEIN: Regex = Regex("(?i)(?:prot[eéÉcinus]*es?|protcinus)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|[sS8][.,][sS8]0?|\\d{2,3})")

        /** Extrait le sel (ex: "SEL 0.40 G", "SL0,40"). */
        val NUTRITION_SALT: Regex = Regex("(?i)\\b(?:sel|sl)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|0,\\d{2}|\\d{2})")

        /** Extrait les fibres (ex: "FIBRES 1.0 G", "toRES LO0", "tIRES", "fioRUS 1L90"). */
        val NUTRITION_FIBER: Regex = Regex("(?i)(?:fibres?|fiorus|fior3|tores|tires)\\s*:?\\s*(\\d+(?:[.,]\\d+)?|[lI1][0oO]\\d*|1[lI]\\d+)")
    }

    /**
     * Motifs d'expressions régulières liés à l'Embellisseur de Présentation ([Ocr5InstructionBeautifier]).
     */
    object Beautifier {
        /** Supprime les numéros d'étapes en début de ligne (ex: "1. ", "2) ", "3- "). */
        val STEP_DIGIT_PREFIX: Regex = Regex("^\\d{1,2}[.)\\-]\\s*")

        /** Supprime un numéro d'étape isolé suivi d'un mot à majuscule initiale (ex: "1 Plongez" -> "Plongez"). */
        val STEP_NUMBER_BEFORE_CAPITAL: Regex = Regex("^\\d{1,2}\\s+(?=[\\p{Lu}])")

        /** Supprime les puces typographiques en début de ligne (ex: "• ", "- ", "* "). */
        val BULLET_PREFIX: Regex = Regex("^[•\\-*]\\s*")

        /** Ensemble des caractères de puces typographiques de numérotation. */
        val BULLET_CHARS: Set<Char> = setOf('•', '*', '-')

        /** Ensemble des représentations textuelles des puces typographiques. */
        val BULLET_STRINGS: Set<String> = setOf("•", "*", "-")

        /** Nettoie les commentaires entre crochets en fin de mot-clé (ex: "mot [note]"). */
        val BRACKET_COMMENT: Regex = Regex("\\s+\\[[^\\]]+\\]$")

        /** Vérifie qu'une ligne d'ingrédient contient au moins un mot alphabétique de 3 lettres ou plus. */
        val MEANINGFUL_WORD: Regex = Regex("\\p{L}{3,}")

        /** Découpe un nom d'ingrédient avant son complément en `de`/`d'`/`du`/`des` pour l'accord du pluriel. */
        val DE_COMPLEMENT_SPLIT: Regex = Regex("(?i)\\s+(?:de|d'|du|des)\\s+")

        /** Détecte le mot entier `"boule"` ou `"boules"` pour la désambiguïsation contextuelle moules/boules. */
        val BOULE_WORD: Regex = Regex("(?iu)\\bboules?\\b")

        /** Purge une lettre ASCII isolée en fin de ligne après un mot alphabétique (ex: `"Poivre H"`). */
        val TRAILING_SINGLE_LETTER_AFTER_WORD: Regex = Regex("(?i)(?<=\\b\\p{L}{2,20}\\s)[a-zA-Z]$")

        /** Purge un bloc final en MAJUSCULES terminé par `*` (ex: `"poivre du moulin FONDUE EE *"`). */
        val TRAILING_UPPERCASE_STAR_BLOCK: Regex = Regex("(?:^|\\s+)[\\p{Lu}]{2,}(?:\\s+[\\p{Lu}]{1,})*\\s*\\*\\s*$")

        /** Purge les pictogrammes OCR `3s`/`s3`/`3` ou scories de 1 à 2 lettres en fin de ligne d'ingrédient. */
        val TRAILING_3S_OR_SHORT_NOISE: Regex = Regex("(?i)\\s+\\b(?:3s|s3|3|[a-z]{1,2})\\.?$")

        /** Purge uniquement les pictogrammes OCR `3s`/`s3`/`3` en fin de ligne lorsque le dernier mot est un connecteur suspendu. */
        val TRAILING_3S_ONLY_NOISE: Regex = Regex("(?i)\\s+\\b(?:3s|s3|3)\\b$")

        /** Répare le pictogramme OCR `3s` en début de ligne devant un mot alphabétique (`"3s tomates"` → `"3 tomates"`). */
        val LEADING_3S_QUANTITY_NOISE: Regex = Regex("(?i)^[•*\\-\\s]*3s\\s+(?=[\\p{L}])")

        /** Remplace tout caractère hors lettre Unicode, chiffre Unicode et espace (comparaison fuite vin/instructions). */
        val NON_ALNUM_UNICODE_OR_SPACE: Regex = Regex("[^\\p{L}\\p{N}\\s]")

        /** Détecte un trait d'union résiduel en fin de mot dans une consigne (ex: `"blanche-"`). */
        val TRAILING_IMPOSSIBLE_HYPHEN: Regex = Regex("(?i)\\b(\\p{L}{2,})-+(?=\\s+|[,.;:!?]|$)")

        /** Détecte un marqueur explicite d'étape en tête de ligne (puce `•`, `-`, `*` ou numéro `1.`, `2)`, `3-`). */
        val EXPLICIT_STEP_MARKER: Regex = Regex("^\\s*(?:[•\\-*]|\\d{1,2}\\s*[.)\\-]\\s*)")

        /** Détecte une conjonction de coordination (`et`, `ou`) en tout début de ligne d'instruction. */
        val LEADING_CONJUNCTION: Regex = Regex("(?i)^\\s*(?:et|ou)\\b")
    }



    /**
     * Retourne le motif Pattern pré-compilé et mis en cache pour les réparations orthographiques d'Étape 1 ([Ocr1Corrector]).
     *
     * @param wrong Le terme fautif à rechercher.
     * @return L'expression régulière Pattern compilée correspondante.
     */
    fun getSpellingRepairPattern(wrong: String): Regex = OcrRegexesDynamicHelpers.getSpellingRepairPattern(wrong)

    /**
     * Retourne le motif Regex pré-compilé et mis en cache pour la recherche de racine de mots d'ingrédients ([OcrTitleExtractor]).
     *
     * @param stem La racine du mot d'ingrédient (ex: "mangue", "crabe").
     * @return L'expression régulière compilée correspondante.
     */
    fun getStemWordPattern(stem: String): Regex = OcrRegexesDynamicHelpers.getStemWordPattern(stem)

    /**
     * Retourne le motif Regex pré-compilé et mis en cache pour la vérification de mots entiers ([WineParser]).
     *
     * @param keyword Le mot-clé à rechercher.
     * @return L'expression régulière compilée correspondante.
     */
    fun getWholeWordPattern(keyword: String): Regex = OcrRegexesDynamicHelpers.getWholeWordPattern(keyword)

    /**
     * Retourne le motif Regex pré-compilé et mis en cache pour les préfixes de consignes basés sur les verbes d'action.
     *
     * @param stepActionKeywords La liste des verbes d'action culinaires issue de `step_keywords.xml`.
     * @return L'expression régulière compilée correspondante.
     */
    fun getInstructionPrefixPattern(stepActionKeywords: List<String>): Regex = OcrRegexesDynamicHelpers.getInstructionPrefixPattern(stepActionKeywords)

    /**
     * Retourne le motif Regex pré-compilé et mis en cache pour un préfixe téléphonique donné.
     *
     * @param prefix Le préfixe téléphonique (ex: "Tel", "Fax", "GSM").
     * @return L'expression régulière compilée correspondante.
     */
    fun getPhonePrefixPattern(prefix: String): Regex = OcrRegexesDynamicHelpers.getPhonePrefixPattern(prefix)

    /**
     * Retourne le motif Regex pré-compilé et mis en cache pour un motif publicitaire donné.
     *
     * @param rawPattern La chaîne du motif publicitaire issu de `ads_exclusions.xml`.
     * @return L'expression régulière compilée correspondante.
     */
    fun getAdPrefixPattern(rawPattern: String): Regex = OcrRegexesDynamicHelpers.getAdPrefixPattern(rawPattern)

    /**
     * Retourne le motif Regex pré-compilé et mis en cache pour une unité culinaire donnée.
     *
     * Structure du motif généré :
     * - `^` : Début de la chaîne après la quantité numérique.
     * - `Pattern.quote(unit)` : Échappe les caractères spéciaux de l'unité (comme le point dans `c.`).
     * - `(?:\s+|de\s+|d['’]\s*|\.|\b)` : Exige un espace, une préposition *"de"*, un point ou une limite de mot.
     *
     * Exemples :
     * - Pour `unit = "c. à soupe"`, matche `"c. à soupe de farine"` ou `"c. à soupe. de mayonnaise"`.
     * - Pour `unit = "g"`, matche `"g de sucre"` ou `"g. de beurre"`.
     *
     * @param unit Le nom ou l'abréviation de l'unité culinaire (ex: "c. à soupe", "g", "cl").
     * @return L'expression régulière compilée correspondante.
     */
    fun getUnitPattern(unit: String): Regex = OcrRegexesDynamicHelpers.getUnitPattern(unit)

    /**
     * Génère et pré-compile une expression régulière de détection de motifs de durée temporelle isolée (ex: "5 mn", "3 h", "15 minutes").
     *
     * @param units La liste des unités et abréviations de durée temporelle issue de `duration_units`.
     * @return L'expression régulière pré-compilée.
     */
    fun getDurationPrefixPattern(units: List<String>): Regex {
        val escapedUnits = units.filter { it.isNotBlank() }
            .sortedByDescending { it.length }
            .joinToString("|") { Pattern.quote(it) }
        val pattern = if (escapedUnits.isNotEmpty()) {
            "^\\d+(?:[/.,]\\d+)?\\s*(?:$escapedUnits)\\b"
        } else {
            "^\\d+(?:[/.,]\\d+)?\\s*(?:mn|min|sec|h)\\b"
        }
        return Regex("(?i)$pattern")
    }

    /**
     * Motifs d'expressions régulières pré-compilées pour le matching Garde-manger ↔ Recettes.
     */
    object Matching {
        /** Supprime tout caractère qui n'est ni une lettre Unicode ni un espace. */
        val NON_LETTER_OR_SPACE: Regex = Regex("[^\\p{L}\\s]")

        /** Motif neutre ne correspondant à rien lorsqu'aucune unité ni connecteur n'est fourni. */
        private val MATCH_NOTHING: Regex = Regex("\\b\\B")

        @Volatile
        private var cachedDefaultVocabRef: OcrVocabulary? = null

        @Volatile
        private var cachedDefaultPattern: Regex? = null

        /**
         * Motif compilé à partir du vocabulaire XML par défaut ([OcrVocabularyLoader.loadFromProjectResources]),
         * mis en cache tant que l'instance du vocabulaire par défaut reste inchangée.
         */
        val DEFAULT_UNIT_PREFIX_PATTERN: Regex
            get() {
                val defaultVocab = OcrVocabularyLoader.loadFromProjectResources()
                val existing = cachedDefaultPattern
                if (existing != null && cachedDefaultVocabRef === defaultVocab) {
                    return existing
                }
                val compiled = compileFromVocabulary(defaultVocab)
                cachedDefaultVocabRef = defaultVocab
                cachedDefaultPattern = compiled
                return compiled
            }

        /**
         * Retourne un motif pré-compilé de suppression des unités culinaires et connecteurs.
         * Réutilise directement [DEFAULT_UNIT_PREFIX_PATTERN] lorsque [vocab] est absent ou vide.
         *
         * @param vocab Vocabulaire OCR optionnel contenant les unités, connecteurs et homonymes alimentaires.
         * @return Expression régulière compilée prête à l'emploi.
         */
        fun buildUnitPrefixPattern(vocab: OcrVocabulary?): Regex {
            if (vocab == null || (vocab.culinaryMeasurementUnits.isEmpty() && vocab.ingredientConnectors.isEmpty())) {
                return DEFAULT_UNIT_PREFIX_PATTERN
            }
            return compileFromVocabulary(vocab)
        }

        /**
         * Compile une expression régulière insensible à la casse à partir des unités, connecteurs
         * et exclusions alimentaires de [vocab], en incluant automatiquement les variantes désaccentuées
         * (`à` → `a`, `boîte` → `boite`, `cuillère` → `cuillere`).
         *
         * @param vocab Vocabulaire OCR source.
         * @return L'expression régulière compilée, ou [MATCH_NOTHING] si aucun terme valide n'est présent.
         */
        internal fun compileFromVocabulary(vocab: OcrVocabulary): Regex {
            val excludedFoodWords = (vocab.contextualFoodUnits + vocab.spoonOrCupFoodUnits)
                .map { TextNormalizer.stripAccents(it) }
                .filter { it.isNotEmpty() }
                .toSet()
            val rawWords = vocab.culinaryMeasurementUnits + vocab.ingredientConnectors
            val expandedWords = LinkedHashSet<String>()
            for (word in rawWords) {
                val lower = word.trim().lowercase()
                if (lower.isEmpty()) continue
                val stripped = TextNormalizer.stripAccents(lower)
                if (stripped in excludedFoodWords) continue
                expandedWords.add(lower)
                expandedWords.add(stripped)
            }
            if (expandedWords.isEmpty()) {
                return MATCH_NOTHING
            }
            val patternBody = expandedWords
                .sortedByDescending { it.length }
                .joinToString("|") { Regex.escape(it) }
            return Regex("(?i)\\b($patternBody)\\b")
        }
    }

    /**
     * Motifs d'expressions régulières dédiés au scan d'étiquettes d'ingrédients,
     * à la lecture de contenances Open Food Facts et aux lignes `EAN:` en description.
     */
    object Packaging {
        /** Séquence numérique de 8 à 13 chiffres correspondant à un code-barres EAN/UPC. */
        val BARCODE_DIGITS: Regex = Regex("[0-9]{8,13}")

        /** Ligne OCR combinant au moins un chiffre suivi d'une lettre Unicode (ex. `"250 g de farine"`, `"2 œufs"`). */
        val QUANTITY_LETTER_LINE: Regex = Regex("\\d.*\\p{L}")

        /** Symbole métrologique estimatif final (`" e"` ou `" ℮"`) à retirer des contenances Open Food Facts. */
        val ESTIMATED_SIGN_SUFFIX: Regex = Regex("\\s+[e℮]$", RegexOption.IGNORE_CASE)

        /** Mesure de masse ou volume (`"500 g"`, `"1,5 L"`, `"250grs"`, `"1 lt"`). */
        val MEASURE: Regex = Regex(
            """(\d+(?:[.,]\d+)?)\s*(kg|grs|gr|g|ml|cl|dl|lt|l)\b""",
            RegexOption.IGNORE_CASE
        )

        /** Segment composé exclusivement d'une quantité/contenance (ex. `"500 g"`, `"6 x 1 L"`, `"2 boîtes"`). */
        val PURE_QUANTITY_SEGMENT: Regex = Regex(
            """^\d+([.,]\d+)?(\s*[x×]\s*\d+([.,]\d+)?)?\s*(k?g|m?l|cl|dl|oz|lb|pcs|pièces?|sachets?|bo[îi]tes?)?$""",
            RegexOption.IGNORE_CASE
        )

        /** Ligne de code-barres persistée dans la description d'un ingrédient (`"EAN: ..."`). */
        val EAN_LINE: Regex = Regex("(?i)^EAN\\s*:.*$")
    }
}
