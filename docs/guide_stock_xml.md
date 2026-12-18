# 📘 Mode d'emploi : Remplir et importer son stock par fichiers XML

Ce guide explique comment préparer de **petits fichiers XML par segment** (ex. `congelateur.xml`, `cave.xml`, `frigo.xml`, `placard.xml`) et les importer directement dans **ChefInventory**, sans recompiler l'application et sans jamais écraser les segments déjà saisis.

---

## 1. Principe : importer par petits fichiers autonomes

Tu peux créer autant de petits fichiers `.xml` que tu veux (un par pièce ou par étape de ton plan de démarrage), les transférer sur le téléphone (Google Drive, câble USB, Téléchargements), puis les importer un par un dans l'app :

- **Import strictement additif** :
  - Chaque nouvel ingrédient du fichier est ajouté à la base dans le bon emplacement.
  - Si un ingrédient portant déjà le même nom est présent en stock, il est **ignoré** (aucune donnée saisie ou ajustée dans l'app n'est écrasée).
  - Les autres emplacements déjà remplis ne sont **jamais touchés**.
- **Usage unique** : une fois un fichier XML importé (ex. `congelateur.xml`), tu n'en as plus besoin — toutes les modifications suivantes se font directement dans l'application.

### Tableaux `<string-array>` reconnus et emplacements associés

| Tableau XML (`name="..."`) | Alias simplifié accepté | Emplacement dans l'app | Contenu typique |
| :--- | :--- | :--- | :--- |
| `catalog_surgeles` | `catalog_congelateur` | 🧊 **Surgélateur** | Produits du jardin congelés, viandes, surgelés |
| `catalog_boissons_cave` | `catalog_cave` | 🍷 **Cave** | Eaux, jus, vins, bières, bocaux, réserves |
| `catalog_cremerie` | `catalog_frigo` | ❄️ **Frigo** | Produits frais, crémerie, fromages, sauces ouvertes |
| `catalog_epicerie` | `catalog_placard` | 🧺 **Placard** | Farine, sucres, pâtes, riz, boulangerie, pâtisserie |
| `catalog_epices_condiments` | `catalog_placard` | 🧺 **Placard** | Sels, poivres, épices, conserves, huiles, vinaigres |
| `catalog_legumes_fruits` | `catalog_placard` | 🧺 **Placard** | Légumes secs, fruits & légumes frais, herbes |

> 💡 Le catalogue intégré par défaut dans le code source reste également disponible dans `app/src/main/res-catalog/values/standard_catalog_ingredients.xml` et utilise exactement le même format.

---

## 2. Exemples de petits fichiers prêts à copier

### Exemple 1 : `congelateur.xml`
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string-array name="catalog_congelateur">
        <!-- Produits du jardin / maison (sans notion de réassort) -->
        <item>Haricots verts du jardin|4|sachets|Potager|GARDEN|0|1</item>
        <item>Courgettes en dés|3|sachets|Potager|GARDEN|0|1</item>
        <item>Tomates concassées maison|5|boîtes|Potager|GARDEN|0|1</item>
        <item>Soupe de potimarron|2|portions|Plats maison|GARDEN|0|1</item>
        <item>Rhubarbe du jardin|2|sachets|Potager|GARDEN</item>

        <!-- Produits surgelés achetés en magasin -->
        <item>Frites surgelées|1|kg|Surgelés|PERMANENT|0|1</item>
        <item>Steaks hachés 15%|4|pièces|Surgelés|PERMANENT|1|1</item>
        <item>Poisson pané|4|pièces|Surgelés|ON_DEMAND|0|1</item>
    </string-array>
</resources>
```

### Exemple 2 : `cave.xml`
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string-array name="catalog_cave">
        <item>Eau plate|6|l|Boissons|PERMANENT|2|6</item>
        <item>Eau pétillante|6|l|Boissons|PERMANENT|2|6</item>
        <item>Confiture de fraises maison|4|pots|Bocaux maison|GARDEN|0|1</item>
        <item>Coulis de tomates maison|6|bocaux|Bocaux maison|GARDEN|0|1</item>
    </string-array>
</resources>
```

---

## 3. Format d'une ligne `<item>`

Chaque ingrédient s'écrit sur **une seule ligne** à l'intérieur d'un `<string-array>`, avec des champs séparés par `|` :

```xml
<item>Nom|Quantité|Unité|Catégorie|PolitiqueStock|SeuilMin|TaillePack</item>
```

### Détail des 7 champs

| # | Champ | Obligatoire ? | Exemples | Explication |
| :-: | :--- | :-: | :--- | :--- |
| 1 | **Nom** | Oui | `Haricots verts du jardin` | Nom affiché dans l'app et utilisé pour la correspondance avec les recettes. |
| 2 | **Quantité** | Non (`1` par défaut) | `4`, `250`, `1.5` | Quantité actuellement en stock. Utiliser un **point** `.` pour les décimales (`1.5`, pas `1,5`). |
| 3 | **Unité** | Non (vide si omis) | `sachets`, `portions`, `g`, `kg`, `L`, `pièces`, `boîte` | Unité de mesure. Pour le pas des boutons `−`/`+` : `g`, `ml`, `cl` avancent de **50**, les autres de **1**. |
| 4 | **Catégorie** | Non (`Épicerie` par défaut) | `Potager`, `Surgelés`, `Viandes`, `Crémerie` | Sous-catégorie libre affichée sur la carte et utilisée pour trier la liste de courses. |
| 5 | **PolitiqueStock** | Non (`PERMANENT` par défaut) | `GARDEN`, `PERMANENT`, `ON_DEMAND` | Voir section 4 ci-dessous. |
| 6 | **SeuilMin** | Non | `0`, `50`, `1`, `2` | Seuil d'alerte « Stock faible » (uniquement utile pour `PERMANENT`). Vaut automatiquement `0` pour `GARDEN` et `ON_DEMAND`. |
| 7 | **TaillePack** | Non (`1` par défaut) | `1`, `6` | Taille du lot d'achat au supermarché (ex. `6` pour un pack de 6 bouteilles). Toujours `1` pour `GARDEN` et `ON_DEMAND`. |

---

## 4. Les 3 politiques de stock (`PolitiqueStock`)

| Valeur XML | Signification | Alerte « Stock bas » / Liste de courses ? | Affichage dans la liste |
| :--- | :--- | :---: | :--- |
| **`GARDEN`** | 🌱 **Jardin / Maison (Sans réassort)** | **Non** (jamais) | Vert doux `🌱 Disponible (Jardin / Maison)` puis gris neutre `⚪ Épuisé` à `0` |
| **`PERMANENT`** | 🔄 **Stock permanent (Supermarché)** | **Oui** (si quantité ≤ `SeuilMin`) | Bleu (sain), orange (faible) ou rouge (rupture) |
| **`ON_DEMAND`** | 🛒 **À la demande (Sans réassort)** | **Non** (jamais) | Bleu `🟢 Disponible` puis gris neutre `⚪ Épuisé` à `0` |

### Règles de cohérence entre `Quantité`, `SeuilMin` et `TaillePack`

Pour les articles **`PERMANENT`**, éviter les valeurs décimales irréalistes (ex. `0.25 L` de lait) et les seuils égaux à la quantité de départ (ex. `1` / `1`, qui déclenchent immédiatement une alerte « Stock faible ») :

| Cas réel | Règle simple | Exemple |
| :--- | :--- | :--- |
| **Produit acheté en lot / plusieurs unités** | `Quantité` = stock plein (souvent `TaillePack`), `SeuilMin` = **entier ≥ 1** (et `< Quantité`) | `Lait demi-écrémé\|6\|l\|Crémerie\|PERMANENT\|2\|6` |
| **Produit en 1 seul exemplaire** (`1 pot`, `1 flacon`, `1 L`, `1 kg`) | `Quantité = 1`, **`SeuilMin = 0`** (sain tant qu'il est à `1`, passe en liste de courses quand on le met à `0`) | `Moutarde forte\|1\|pot\|Condiments\|PERMANENT\|0\|1` |
| **Produit en grammes (`g`)** | `SeuilMin` = multiple de **`50`** (cohérent avec le pas des boutons `−`/`+`) ou `0` | `Beurre\|250\|g\|Crémerie\|PERMANENT\|50\|1` |
| **Produit sans réassort (`GARDEN`, `ON_DEMAND`)** | Toujours **`SeuilMin = 0`** et **`TaillePack = 1`** | `Haricots verts du jardin\|4\|sachets\|Potager\|GARDEN\|0\|1` |

---

## 5. Règles XML indispensables

1. **Échapper le caractère `&` en `&amp;`** :
   * ✅ `<item>Pois &amp; carottes|2|sachets|Potager|GARDEN|0|1</item>`
   * ❌ `<item>Pois & carottes|...</item>`
2. **Apostrophes `'` :**
   * Dans un **fichier XML externe** (`congelateur.xml`, `cave.xml`...), les deux écritures fonctionnent : `Huile d'olive` **et** `Huile d\'olive`.
   * Dans le fichier intégré du projet (`standard_catalog_ingredients.xml`), l'échappement `\'` reste obligatoire pour la compilation Android.
3. **Utiliser un point `.` (pas une virgule `,`) pour les nombres décimaux** : `0.5`, `1.5`.
4. **Ne pas mettre le caractère `|` dans un nom ou une catégorie** (il sert de séparateur entre colonnes).
5. **Enregistrer le fichier en UTF-8** pour conserver correctement les accents (`é`, `è`, `à`, `œ`, `ç`).

---

## 6. Procédure pour importer un fichier XML dans l'application

1. **Sauvegarde de précaution** *(recommandé avant chaque nouvel import)* : dans le menu, ouvrir **Sauvegarde & Restauration** (`BackupActivity`) et créer un backup `.db`.
2. **Copier le fichier XML** (ex. `congelateur.xml`) dans le dossier *Téléchargements* du téléphone ou sur *Google Drive*.
3. Dans **ChefInventory**, ouvrir le menu latéral ➔ **Initialiser mon Garde-Manger** (ou **Mettre à jour mon Garde-Manger**).
4. Toucher le bouton **« Importer un fichier XML »** en haut de l'écran et sélectionner `congelateur.xml`.
5. Une boîte de dialogue affiche immédiatement le bilan :
   > *« X ingrédient(s) ajouté(s). Y déjà en stock (ignoré(s), aucune donnée écrasée). »*
6. **C'est terminé !** Pas besoin de cliquer sur *Valider* en bas de l'écran : les ingrédients du fichier sont déjà enregistrés dans la base, et le fichier XML peut être archivé ou supprimé.

---

## 7. Vie quotidienne après l'import (dans *Mon Stock d'Ingrédients*)

* **Ajustement rapide en 1 tap** : utiliser les boutons **`−`** et **`+`** directement sur chaque carte.
* **Ajouter un nouvel article au congélateur** : depuis l'onglet **🧊 Surgélateur**, le bouton **`+`** pré-remplit automatiquement l'emplacement `Surgélateur` et la politique `🌱 Jardin / Maison` (les champs *Seuil* et *Pack* restent masqués).
* **Noter la date de congélation ou DLC** : ouvrir la fiche de l'article et toucher **Date (congélation / DLC)** ; la date s'affiche directement sur la carte (`📅 Congelé le ...`).
* **Produits du commerce avec emballage** : utiliser le bouton **Scanner code-barres** dans la fiche pour pré-remplir automatiquement le nom, la quantité et l'unité via Open Food Facts.
