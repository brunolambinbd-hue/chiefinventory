# 📦 Jeu de 20 codes-barres réels — Test Émulateur & Smartphone (Open Food Facts)

Ces **20 codes-barres réels** (Belgique / France / Europe, incluant le code-barres de lasagnes scanné en cave) ont tous été vérifiés sur l'API Open Food Facts v2 avec une **photo de packaging active** et couverts en TDD dans [EditIngredientBarcode20CasesTest.kt](../app/src/test/java/com/chefinventory/app/ui/actvity/EditIngredientBarcode20CasesTest.kt).

Dans **Ajouter / Modifier un ingrédient**, touchez **SCANNER CODE-BARRES** :
- Sur **émulateur** (ou si le code-barres est abîmé) : saisissez un des codes ci-dessous puis **Rechercher**.
- Sur **smartphone** : vous pouvez aussi toucher **📷 Caméra** pour viser directement le paquet.

| # | Code-barres | Produit Open Food Facts | Marque | Contenance nette | Cas limite testé |
| :-: | :--- | :--- | :--- | :--- | :--- |
| 1 | `8015602000466` | Lasaña integral | A. Barbagallo Di Mauro srl | 250 g | Nom espagnol (repli), poids net → info compl. |
| 2 | `8076809529433` | Pätes penne rigate blé complet integral 500g | Barilla | 500g | Sans espace entre nombre et unité |
| 3 | `5410013100003` | Spa reine | spa | 1,5 l | Marque déjà dans le nom (dédupliquée), virgule FR |
| 4 | `8005110192128` | Passata | Mutti | *(absente)* | Contenance nulle sur OFF |
| 5 | `5410028820705` | Farine 6cereales | Soubry | 2 kg | Produit belge en `kg` |
| 6 | `3083681139723` | Lunch bowl Légumes & épeautre 250g | Bonduelle | 250 g | Nom long + accent + poids |
| 7 | `8720182556738` | Maille Moutarde Fine de Dijon L'Originale Bocal 360g | Maille | 360 g | Marque déjà en début de nom |
| 8 | `5410138004866` | Jacqmotte Koffie Moka 500GR | Jacqmotte | 500 g | Nom néerlandais (café belge) |
| 9 | `54008304` | Minute Maid Orange | Minute Maid | 330ml | **EAN-8** (8 chiffres) |
| 10 | `3083681118056` | Lentille verte Service FR | Bonduelle restauration | 2500 g | Gros conditionnement en grammes |
| 11 | `3017620422003` | Nutella | Ferrero, Nutella | 400 g e | Multi-marques + symbole poids `e` |
| 12 | `3228857000166` | 100% mie complet | Harrys, Harris | 500 g | Nom commençant par un pourcentage |
| 13 | `3175680011480` | Sésame | Gerblé | 230 g | Nom court accentué |
| 14 | `3033710065967` | NESQUIK Cacao | Nesquik, Nestlé | 1 kg | Majuscules + multi-marques |
| 15 | `3274080005003` | isabelle | Cristaline | 1500 ml | Eau en `ml` (ne met pas 1500 en stock !) |
| 16 | `3029330003533` | Crousti Moelleux Complet Sans Sucre Ajouté 730gr | Jacquet | 730 g | Nom très long + `730gr` |
| 17 | `3229820129488` | muesli raisin,datte,figue | Bjorg | 375 g | Virgules sans espaces dans le nom |
| 18 | `3168930010265` | cruesly mélange de noix | Quaker, Cruesli | 450 g | Minuscule initiale + accents |
| 19 | `5410126116953` | Biscoff Smooth | Lotus | 400g | Produit belge, nom anglais |
| 20 | `3017760000109` | Le Véritable Petit Beurre | LU | 200 g e | Classique épicerie + symbole `e` |

## Vérifications rapides à faire sur l'émulateur
1. **Création d'un nouvel ingrédient** (ex. `8015602000466` ou `5410013100003`) :
   - La **photo du packaging** s'affiche en entier (`fitCenter`, non coupée), cliquable en **plein écran**, avec un bouton **Retirer la photo**.
   - La **quantité** démarre à **`1`** (jamais `250` ou `1500`) et la marque + contenance nette apparaissent en **Information supplémentaire**.
2. **Enrichissement d'un ingrédient existant** :
   - Ouvrir un ingrédient déjà nommé en français (ex. `Eau plate`, `6 l`) ➔ **SCANNER CODE-BARRES** ➔ saisir `5410013100003` (Spa Reine) :
   - La photo de la bouteille Spa Reine s'ajoute **sans écraser** `Eau plate` ni `6 l` !
3. **Liste de courses** :
   - Mettre cet ingrédient en Stock Faible (ex. `Eau plate` à `2 l`) ➔ ouvrir **Liste de courses** :
   - La **miniature du packaging** apparaît à droite de la ligne ; un tap sur la miniature l'ouvre en **plein écran** sans cocher la case !
