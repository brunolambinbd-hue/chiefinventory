# 📱 Scénarios de test smartphone — Validation v1.4.x (ChefInventory)

Ce document rassemble les scénarios de test terrain sur **smartphone réel** (en **Mode Sombre** et **Mode Clair**) couvrant l'ensemble des évolutions majeures apportées depuis la v1.3.0 :
- Disponibilité canonique 2 états dans les recettes, clic intelligent et choix de variantes à l'achat ;
- Option manuelle **« 🛒 À acheter »** (`toBuy`, DB v43) et enrichissement packaging non destructif ;
- Règle homogène du seuil minimum (`qty < minThreshold`) et réconciliation automatique de la liste de courses ;
- Cascade multi-bases **Open*Facts** (*Food → Beauty → Products → PetFood*), priorité langue utilisateur et protection anti faux amis ;
- Apprentissage local des codes-barres inconnus, liaison à un ingrédient existant et support complet du **vrac GS1 (`20`–`29` / poids `27…`)**.

> [!IMPORTANT]
> Les deux derniers correctifs (*Priorité langue / Emmental Râpé* et *« 🔗 Associer à un ingrédient existant »*) ont été ajoutés **après** le tag `v1.4.1`. Pour tester l'intégralité de cette grille (en particulier les **Scénarios 3 et 4B**), pense à recompiler et installer une build incluant les derniers changements (ex. `1.4.2`).

---

## Scénario 1 — Ergonomie & Mode Sombre du dialogue Scanner (Accueil)

**Objectif** : vérifier la lisibilité en Mode Sombre, l'absence de troncature de texte et la bascule visuelle des modes.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 1.1 | Activer le **Mode Sombre** Android, ouvrir l'accueil et appuyer sur l'icône **📷 Scanner Code-Barres** | Popup affiché dans un `ScrollView` : aucun texte coupé sur les 3 boutons, libellés en minuscules/majuscules naturelles (pas tout en MAJUSCULES), contraste clair et lisible sur *« 🔴 Sortie / Cuisine »* et *« Rechercher manuellement »* | ⬜ |
| 1.2 | Appuyer sur **🔴 Sortie / Cuisine (Consommation)** puis revenir sur **🟢 Entrée / Courses (Rangement)** | Le bouton actif passe en **fond vert plein + texte blanc** et le bouton inactif en **contour vert + texte clair lisible** (rendu symétrique sans ombre parasite) | ⬜ |
| 1.3 | Taper manuellement un code avec espaces (`3 596200 056116`) dans le champ manuel | Le clavier numérique permet la saisie/collage avec espaces ; le hint `Code-barres manuel (EAN-13 / EAN-8)` n'est pas tronqué | ⬜ |

---

## Scénario 2 — Cascade multi-bases Open*Facts & enrichissement packaging

**Objectif** : vérifier la reconnaissance des produits alimentaires, cosmétiques/hygiène et ménagers, ainsi que l'enrichissement non destructif.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 2.1 | Depuis l'accueil (**Mode Entrée**), scanner ou saisir **`3 596200 056116`** (*Weleda*) | Indicateur de chargement (`ProgressBar`), puis fiche affichée via **Open Beauty Facts** : titre `Weleda Skin Food Super Serum`, marque `Weleda`, contenance `30ml`, photo packaging entière (`fitCenter`, cliquable plein écran), bouton *« ➕ Ajouter à mon Garde-Manger »* non tronqué | ⬜ |
| 2.2 | Cliquer **➕ Ajouter à mon Garde-Manger** | Ouvre `EditIngredientActivity` pré-remplie : nom `Weleda Skin Food Super Serum`, quantité `1`, politique `🛒 À la demande`, photo chargée, et **`EAN: 3596200056116`** dans *Description / Notes* | ⬜ |
| 2.3 | Ouvrir une fiche existante contenant uniquement une marque dans *Info supplémentaire* (ex. `Campina`), puis appuyer sur **🔍 Chercher une photo packaging** et sélectionner un produit de `500 ml` | *Info supplémentaire* devient **`Campina • 500 ml`** (marque préservée, contenance ajoutée), photo appliquée, et `EAN: …` ajouté dans *Description / Notes* sans écraser les notes existantes | ⬜ |
| 2.4 | Dans **🔍 Chercher une photo packaging**, chercher `"Weleda"` (produit non alimentaire) | Bascule automatique vers **Open Beauty Facts** et affiche des résultats packaging *Weleda* | ⬜ |

---

## Scénario 3 — Priorité à la langue active & faux amis (*Emmental Râpé*, *Beurre salé*)

**Objectif** : vérifier qu'un produit déjà nommé en français n'est jamais corrompu par un faux ami étranger, tout en conservant la traduction FR des vrais produits étrangers.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 3.1 | Scanner (ou ajouter via fiche produit) **`Emmental Râpé` — Bonneterre • 400 g** | Le nom pré-rempli reste **`Emmental Râpé`** (et **jamais** `Navet` !) ; *Info supplémentaire* = `Bonneterre • 400 g` | ⬜ |
| 3.2 | Scanner un produit **`Beurre salé`** ou **`Cacahuètes salées`** | Le nom reste en français (`Beurre salé` / `Cacahuètes salées`), **jamais** remplacé par `Sel` (faux ami italien `sale`) | ⬜ |
| 3.3 | Scanner un produit étranger (ex. **`8015602000466`** *Lasaña integral* ou **`5410138004866`** *Jacqmotte Koffie Moka 500GR*) en langue FR | Nom traduit en français canonique (`Lasagnes` / `Café`), libellé commercial d'origine + marque + contenance dédupliquée conservés dans *Info supplémentaire* (`Jacqmotte Koffie Moka • 500 g`) | ⬜ |

---

## Scénario 4 — Apprentissage local des codes inconnus & association à un existant

**Objectif** : valider qu'un produit local / petite marque absent d'Internet est appris en 1 scan et ne crée pas de doublon.

### 4A. Nouveau produit inconnu (*Lame De Rasoir Bambaw*)
| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 4.1 | Accueil ➔ Scanner (**Mode Entrée**) ➔ scanner/saisir **`5407007650477`** | Écran propre **« Produit introuvable »** (aucune carte vide, pas de section *Synonymes*), message mentionnant `5407007650477`, boutons **« ➕ Créer manuellement dans le Garde-Manger »** et **« 🔗 Associer à un ingrédient existant »** | ⬜ |
| 4.2 | Cliquer **➕ Créer manuellement**, saisir `Lame De Rasoir`, *Info supp.* `Bambaw • 5 lames`, prendre une photo, vérifier `EAN: 5407007650477` dans *Description / Notes*, puis **ENREGISTRER** | Fiche enregistrée dans le garde-manger **et** code-barres appris localement dans Room | ⬜ |
| 4.3 | Passer le smartphone en **Mode Avion** (hors ligne) puis rescanner **`5407007650477`** en Mode Entrée | Fiche *Lame De Rasoir* reconnue **instantanément (0 ms)** avec sa marque, sa contenance et sa photo locale ! | ⬜ |

### 4B. Association à une fiche existante (*Skyr*) & Mode Sortie
| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 4.4 | Accueil ➔ Scanner (**Mode Entrée**) ➔ scanner/saisir **`5430002484518`** (*Skyr*) | Écran *« Produit introuvable »* ➔ cliquer **🔗 Associer à un ingrédient existant** | ⬜ |
| 4.5 | Dans le sélecteur, taper `"skyr"` dans la barre de filtre et choisir ta fiche **`Skyr`** existante | Ouvre la fiche **existante** (`Modifier ingrédient`, aucun doublon !) avec **`EAN: 5430002484518`** ajouté dans *Description / Notes* (tes notes/photo/Bio existantes sont intactes) ➔ **ENREGISTRER** | ⬜ |
| 4.6 | Rescanner **`5430002484518`** en **Mode Entrée** | Reconnu instantanément comme `Skyr` (avec photo et badge Bio si renseignés) | ⬜ |
| 4.7 | Vérifier que `Skyr` a une quantité `>= 1`, puis scanner **`5430002484518`** en **🔴 Mode Sortie / Cuisine** | Toast de consommation affiché et quantité de `Skyr` décrémentée automatiquement de **`-1`** | ⬜ |

---

## Scénario 5 — Produits vrac GS1 (`27…`) : préfixe 7 chiffres & poids automatique

**Objectif** : vérifier qu'un produit vrac est reconnu à chaque nouvel achat malgré un poids et une clé de contrôle différents.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 5.1 | Accueil ➔ Scanner (**Mode Entrée**) ➔ scanner/saisir **`2720150006308`** (`630 g`) | Réponse **instantanée (0 ms, aucun appel réseau)** : message **`Code vrac / magasin détecté (préfixe 2720150 • poids : 630 g)`** | ⬜ |
| 5.2 | Cliquer **➕ Créer manuellement** (ou **🔗 Associer** à une fiche vrac existante) | Quantité pré-remplie à **`630`**, unité **`g`**, et **`EAN: 2720150`** (les 7 chiffres fixes) dans *Description / Notes* ➔ saisir le nom (ex. *Pommes bio vrac*) et **ENREGISTRER** | ⬜ |
| 5.3 | Scanner un second sachet du même produit à un **autre poids** : **`2720150004809`** (`480 g`) | Reconnu **immédiatement** comme *Pommes bio vrac*, affiche **`⚖️ Poids scanné : 480 g`**, et *« Ajouter à mon Garde-Manger »* pré-remplit **`480` / `g`** | ⬜ |
| 5.4 | Scanner **`2720150001507`** en **🔴 Mode Sortie / Cuisine** | Retrouve *Pommes bio vrac* via `EAN: 2720150` et décrémente la fiche | ⬜ |

---

## Scénario 6 — Seuil minimum (`qty < minThreshold`), cohérence Accueil ↔ Courses & option « 🛒 À acheter »

**Objectif** : valider la suppression totale des discordances entre la page d'accueil et la liste de courses, ainsi que le marquage manuel « À acheter ».

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 6.1 | Vérifier un article `PERMANENT` avec `Quantité = 1`, `Seuil minimum = 1`, `Pack = 1` (ex. *Sauce Tomate Petit Pot*) | Stock considéré **sain** : **absent** du compteur de l'accueil et **absent** des articles à acheter | ⬜ |
| 6.2 | Passer cet article à `Quantité = 0` (`Seuil = 1`, `Pack = 1`) ➔ aller dans **Liste de courses** ➔ le cocher comme acheté | Quantité passe à `1` (`1 >= 1`), l'article est barré en bas de liste, et le compteur d'accueil redescend immédiatement à **`0`** | ⬜ |
| 6.3 | **Sans cliquer « Effacer les barrés »**, cliquer sur le nom de cet article barré ➔ monter son `Seuil minimum` à **`2`** ➔ **ENREGISTRER** ➔ retour sur Liste de courses | Dès le retour (`onResume`), l'article est **automatiquement purgé des barrés** et remonte en haut de la liste **non coché** ; accueil et liste de courses affichent exactement le même décompte (`1`) | ⬜ |
| 6.4 | Ouvrir un article **`🛒 À la demande`** (ou **`🌿 Jardin`**) à `Quantité = 0` | La case **`🛒 À acheter (ajouter à la liste de courses)`** est visible ; la cocher ➔ **ENREGISTRER** ➔ l'article apparaît dans la Liste de courses et sur la carte d'accueil | ⬜ |
| 6.5 | Cocher cet article en Liste de courses (ou augmenter sa quantité à `1` avec **`+`** dans le stock), puis rouvrir sa fiche | La case **`🛒 À acheter`** est automatiquement **décochée et masquée** dès que `Quantité > 0` (et également masquée si la politique passe en `PERMANENT`) | ⬜ |

---

## Scénario 7 — Disponibilité canonique dans les recettes & sélecteur de variantes

**Objectif** : valider la lecture 2 états (Vert / Ambre) dans la fiche recette et les parcours d'achat par variante.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 7.1 | Ouvrir une fiche recette (ex. *Brioche* ou *Lasagnes faciles*) | Légende **`● Disponible   ● À acheter`** visible en haut des ingrédients : les ingrédients en stock sont en **vert**, ceux à acheter en **ambre** (aucun rouge agressif) | ⬜ |
| 7.2 | Cliquer un ingrédient **vert** correspondant à **2 fiches** du stock (ex. 2 types de lait ou 2 herbes) | Dialogue listant chaque fiche avec son badge de politique + quantité actuelle + option *« ➕ Créer un nouvel ingrédient »* | ⬜ |
| 7.3 | Mettre 2 variantes d'un même ingrédient à `0` (ex. `Lait entier` et `Lait demi-écrémé` en `ON_DEMAND`), puis cliquer sur `lait` (**ambre**) dans la recette | Dialogue d'achat proposant de choisir quelle variante ajouter à la liste de courses (+ option *sans fiche liée* + bouton *« Gérer les fiches »*) | ⬜ |
| 7.4 | Depuis la même recette, cliquer **🛒 Ajouter les manquants aux courses** | La ligne `lait` affiche **`(2 choix)`** ; à la validation, un sélecteur de variante s'ouvre pour choisir la marque/fiche avant insertion en liste de courses | ⬜ |
| 7.5 | Modifier la quantité d'un ingrédient de `0` à `1` depuis le clic recette ➔ **ENREGISTRER** | Au retour sur la fiche recette, le lien passe immédiatement d'**ambre** à **vert** sans perdre le scroll ni la position | ⬜ |

---

## Scénario 8 — Recherche « Que cuisiner » & recettes *Brioche*

**Objectif** : vérifier la précision de la recherche et le découpage en 3 recettes *Brioche*.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 8.1 | Ouvrir **🍳 Que cuisiner (Mon garde-manger)** et taper **`brioche`** | Seules les recettes contenant *brioche* dans leur **titre** ou leurs **ingrédients** apparaissent (`Brioche`, `Brioche (variante riche)`, `Brioche pour machine à pain`) — **plus de faux positifs** comme *Pastis landais* ou *Chrik* | ⬜ |
| 8.2 | Ouvrir *Brioche pour machine à pain* | Liste d'ingrédients propre sans doublons, avec `cuillères à soupe` accentué (`à`) | ⬜ |

---

## Scénario 9 — Sauvegarde & Restauration (persistance complète DB v43)

**Objectif** : vérifier que l'apprentissage local des codes-barres et les drapeaux `toBuy` sont bien conservés lors d'un backup/restore.

| # | Action sur le smartphone | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 9.1 | Menu latéral ➔ **Sauvegarde & Restauration** ➔ **Exporter la sauvegarde** | Fichier `.db` exporté sans erreur | ⬜ |
| 9.2 | Réimporter cette sauvegarde (ou la restaurer sur l'émulateur) puis tester en Mode Avion les codes **`5407007650477`**, **`5430002484518`** et **`2720150004809`** | Tous les produits appris localement (y compris le préfixe vrac `2720150`) ainsi que les articles marqués **`🛒 À acheter`** sont intégralement restaurés | ⬜ |
