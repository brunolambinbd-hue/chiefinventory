# 📘 Mode d'emploi : Remplir et importer le fichier XML du stock

Ce guide explique comment compléter le catalogue de stock de **ChefInventory** (en commençant par le congélateur / les produits du jardin) puis l'importer dans l'application.

---

## 1. Quel fichier modifier ?

Le fichier de stock initial se trouve ici :

`app/src/main/res-catalog/values/standard_catalog_ingredients.xml`

Il est découpé en **6 tableaux `<string-array>`**, chacun associé automatiquement à un emplacement de la maison :

| Tableau XML (`name="..."`) | Emplacement dans l'app | Contenu typique |
| :--- | :--- | :--- |
| `catalog_cremerie` | ❄️ **Frigo** | Produits frais, crémerie, fromages, sauces ouvertes |
| `catalog_epicerie` | 🧺 **Placard** | Farine, sucres, pâtes, riz, boulangerie, pâtisserie |
| `catalog_epices_condiments` | 🧺 **Placard** | Sels, poivres, épices, conserves, huiles, vinaigres |
| `catalog_legumes_fruits` | 🧺 **Placard** | Légumes secs, fruits & légumes frais, herbes |
| `catalog_surgeles` | 🧊 **Surgélateur** | Produits du jardin congelés, viandes, légumes/plats surgelés |
| `catalog_boissons_cave` | 🍷 **Cave** | Eaux, jus, vins, bières |

---

## 2. Format d'une ligne `<item>`

Chaque ingrédient s'écrit sur **une seule ligne** à l'intérieur du bon `<string-array>`, avec des champs séparés par le caractère `|` :

```xml
<item>Nom|Quantité|Unité|Catégorie|PolitiqueStock|SeuilMin|TaillePack</item>
```

### Détail des 7 champs

| # | Champ | Obligatoire ? | Exemples | Explication |
| :-: | :--- | :-: | :--- | :--- |
| 1 | **Nom** | Oui | `Haricots verts du jardin` | Nom affiché dans l'app et utilisé pour la correspondance avec les recettes. |
| 2 | **Quantité** | Non (`1` par défaut) | `4`, `250`, `0.5` | Quantité actuellement en stock. Utiliser un **point** `.` pour les décimales (`0.5`, pas `0,5`). |
| 3 | **Unité** | Non (vide si omis) | `sachets`, `portions`, `g`, `kg`, `L`, `pièces`, `boîte` | Unité de mesure. Pour le pas des boutons `−`/`+` : `g`, `ml`, `cl` avancent de **50**, les autres de **1**. |
| 4 | **Catégorie** | Non (`Épicerie` par défaut) | `Potager`, `Surgelés`, `Viandes`, `Crémerie` | Sous-catégorie libre affichée sur la carte et utilisée pour trier la liste de courses. |
| 5 | **PolitiqueStock** | Non (`PERMANENT` par défaut) | `GARDEN`, `PERMANENT`, `ON_DEMAND` | Voir section 3 ci-dessous. |
| 6 | **SeuilMin** | Non | `0`, `50`, `0.25`, `2` | Seuil d'alerte « Stock faible » (uniquement utile pour `PERMANENT`). Vaut automatiquement `0` pour `GARDEN` et `ON_DEMAND`. |
| 7 | **TaillePack** | Non (`1` par défaut) | `1`, `6` | Taille du lot d'achat au supermarché (ex. `6` pour un pack de 6 bouteilles). Toujours `1` pour `GARDEN` et `ON_DEMAND`. |

---

## 3. Les 3 politiques de stock (`PolitiqueStock`)

| Valeur XML | Signification | Pré-coché à l'import initial ? | Alerte « Stock bas » / Liste de courses ? | Affichage dans la liste |
| :--- | :--- | :---: | :---: | :--- |
| **`GARDEN`** | 🌱 **Jardin / Maison (Sans réassort)** | **Oui** | **Non** (jamais) | Vert doux `🌱 Disponible (Jardin / Maison)` puis gris neutre `⚪ Épuisé` à `0` |
| **`PERMANENT`** | 🔄 **Stock permanent (Supermarché)** | **Oui** | **Oui** (si quantité ≤ `SeuilMin`) | Bleu (sain), orange (faible) ou rouge (rupture) |
| **`ON_DEMAND`** | 🛒 **À la demande (Sans réassort)** | **Non** | **Non** (jamais) | Bleu `🟢 Disponible` puis gris neutre `⚪ Épuisé` à `0` |

### Cas particulier : Congélateur & produits du jardin (`GARDEN`)

Pour vos légumes, fruits ou plats maison au congélateur, utilisez **`GARDEN`** dans `<string-array name="catalog_surgeles">`.
Les champs 6 (`SeuilMin`) et 7 (`TaillePack`) peuvent être mis à `0|1` **ou simplement omis** (ils vaudront automatiquement `0` et `1`) :

```xml
<string-array name="catalog_surgeles">
    <!-- Produits du jardin / maison (sans notion de réassort) -->
    <item>Haricots verts du jardin|4|sachets|Potager|GARDEN|0|1</item>
    <item>Courgettes en dés|3|sachets|Potager|GARDEN|0|1</item>
    <item>Tomates concassées maison|5|bocaux|Potager|GARDEN|0|1</item>
    <item>Soupe de potimarron|2|portions|Plats maison|GARDEN|0|1</item>
    <item>Rhubarbe du jardin|2|sachets|Potager|GARDEN</item>

    <!-- Produits surgelés achetés en magasin (si réassort voulu) -->
    <item>Frites surgelées|1|kg|Surgelés|PERMANENT|0.3|1</item>
    <item>Steaks hachés 15%|4|pièces|Surgelés|PERMANENT|1|1</item>

    <!-- Produit surgelé ponctuel (sans réassort) -->
    <item>Poisson pané|4|pièces|Surgelés|ON_DEMAND|0|1</item>
</string-array>
```

---

## 3 bis. Règles de cohérence entre `Quantité`, `SeuilMin` et `TaillePack`

Pour les articles **`PERMANENT`**, évitez les valeurs décimales irréalistes (ex. `0.25 L` de lait ou `0.3 kg` d'oignons) et les seuils égaux à la quantité de départ (ex. `1` / `1`, qui déclenchent immédiatement une alerte « Stock faible ») :

| Cas réel | Règle simple | Exemple |
| :--- | :--- | :--- |
| **Produit acheté en lot / plusieurs unités** | `Quantité` = stock plein (souvent `TaillePack`), `SeuilMin` = **entier ≥ 1** (et `< Quantité`) | `Lait demi-écrémé\|6\|l\|Crémerie\|PERMANENT\|2\|6` |
| **Produit en 1 seul exemplaire** (`1 pot`, `1 flacon`, `1 L`, `1 kg`) | `Quantité = 1`, **`SeuilMin = 0`** (sain tant qu'il est à `1`, passe en liste de courses quand on le met à `0`) | `Moutarde forte\|1\|pot\|Condiments\|PERMANENT\|0\|1` |
| **Produit en grammes (`g`)** | `SeuilMin` = multiple de **`50`** (cohérent avec le pas des boutons `−`/`+`) ou `0` | `Beurre\|250\|g\|Crémerie\|PERMANENT\|50\|1` |
| **Produit sans réassort (`GARDEN`, `ON_DEMAND`)** | Toujours **`SeuilMin = 0`** et **`TaillePack = 1`** | `Haricots verts du jardin\|4\|sachets\|Potager\|GARDEN\|0\|1` |

---

## 4. Règles XML indispensables (pour éviter toute erreur de compilation)

1. **Échapper toutes les apostrophes `'` avec un antislash `\'`** :
   * ✅ `<item>Huile d\'olive vierge extra|1|L|Huiles et Sels|PERMANENT|0.25|1</item>`
   * ❌ `<item>Huile d'olive vierge extra|...</item>` *(erreur de compilation Android)*
2. **Échapper le caractère `&` en `&amp;`** :
   * ✅ `<item>Pois &amp; carottes|2|sachets|Potager|GARDEN|0|1</item>`
   * ❌ `<item>Pois & carottes|...</item>`
3. **Utiliser un point `.` (pas une virgule `,`) pour les nombres décimaux** :
   * ✅ `0.5`, `1.5`, `0.25`
   * ❌ `0,5`
4. **Ne pas mettre le caractère `|` dans un nom ou une catégorie** (il sert de séparateur entre colonnes).
5. **Éviter les doublons de nom** (insensible à la casse) : à l'import, deux lignes portant le même nom fusionnent sur un seul ingrédient.

---

## 5. Procédure pour importer le XML dans l'application

### Étape 1 : Modifier le fichier XML
1. Ouvrir `app/src/main/res-catalog/values/standard_catalog_ingredients.xml`.
2. Ajouter ou ajuster vos lignes (ex. dans `catalog_surgeles`).
3. Vérifier rapidement en lançant le test unitaire `StandardCatalogLoaderTest` (ou un build de l'app).

### Étape 2 : Sauvegarder la base existante (recommandé)
* Dans l'application, ouvrir l'écran **Sauvegarde / Restauration** (`BackupActivity`) et créer une sauvegarde avant d'importer les modifications.

### Étape 3 : Lancer l'import dans l'application
1. Compiler et installer l'application mise à jour sur le téléphone.
2. Ouvrir l'assistant d'initialisation / mise à jour du stock (**`SetupInventoryActivity`**) :
   * **Premier import (stock vide ou mode Initialisation)** : tous les articles `PERMANENT` et `GARDEN` du XML sont **automatiquement pré-cochés** avec la quantité indiquée dans le XML.
   * **Mise à jour d'un stock déjà rempli (mode Mise à jour)** : seuls les articles déjà en stock sont pré-cochés ; allez sur l'onglet **Surgélateur** et cochez en 1 tap les nouveaux articles ajoutés au XML (ils prennent automatiquement la quantité du XML).
3. Cliquer sur le bouton **Valider le stock** en bas de l'écran pour enregistrer tout le lot en base.

### Étape 4 : Vie quotidienne après l'import (dans *Mon Stock d'Ingrédients*)
* **Ajustement rapide en 1 tap** : utilisez les boutons **`−`** et **`+`** directement sur chaque carte (pas besoin d'ouvrir la fiche).
* **Ajouter un nouvel article au congélateur** : depuis l'onglet **🧊 Surgélateur**, le bouton **`+`** pré-remplit automatiquement l'emplacement `Surgélateur` et la politique `🌱 Jardin / Maison` (les champs *Seuil* et *Pack* restent masqués).
* **Noter la date de congélation ou DLC** : ouvrir la fiche de l'article et toucher **Date (congélation / DLC)** ; la date s'affichera directement sur la carte (`📅 Congelé le ...`).
* **Produits du commerce avec emballage** : utiliser le bouton **Scanner code-barres** dans la fiche pour pré-remplir automatiquement le nom, la quantité et l'unité via Open Food Facts.
