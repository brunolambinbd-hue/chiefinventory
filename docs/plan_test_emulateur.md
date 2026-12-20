# 🧪 Plan de test (Émulateur & Smartphone) — Qualification Phase 0 (ChefInventory)

Ce plan permet de valider méthodiquement sur **émulateur Android** puis sur **smartphone réel** toutes les nouvelles fonctionnalités avant déploiement chez ta femme (aligné sur la **Phase 0** de [plan_demarrage_utilisateur.md](plan_demarrage_utilisateur.md)).

---

## 0. Préparation (5 min)

### A. Déployer l'application
- Installer `app/build/outputs/apk/release/app-release.apk` (ou lancer depuis Android Studio sur l'émulateur).
- Partir d'une **base propre** (*App Info ➔ Stockage ➔ Vider les données* ou `adb shell pm clear com.chefinventory.app`).
- **État attendu en page d'accueil au démarrage vierge** :
  - **Mon Stock** : `0 ingrédient`
  - **Liste de courses** : `📋 Stock vide — aucun article à acheter`
  - **Mes Emplacements** : `4 emplacements`
  - **Mes Recettes** : `0 recette`

### B. Les fichiers de test (déjà stockés dans le projet)

Les fichiers prêts à l'emploi sont versionnés dans :
- `app/src/main/assets/test_xml/` : `test_congelateur.xml`, `test_cave.xml`, `test_vide.xml`, `test_format_json.xml`, `test_xml_tronque.xml`, `test_xml_mauvais_schema.xml`
- `app/src/main/assets/test_backup/` : `test_backup_corrompu.db`, `test_backup_autre_appli.db`, `test_backup_version_future.db`

Pour les pousser sur un appareil dans `Téléchargements / ChefInventory_tests` (puis rafraîchir MediaStore) :
```powershell
adb shell mkdir -p /sdcard/Download/ChefInventory_tests
Get-ChildItem app/src/main/assets/test_xml/*, app/src/main/assets/test_backup/* | ForEach-Object { adb push $_.FullName "/sdcard/Download/ChefInventory_tests/$($_.Name)" }
adb shell content call --uri content://media --method scan_volume --arg external_primary
```

---

## 1. Scénario 1 — Import XML externe par segment (Mode additif)

**Objectif** : vérifier qu'on peut importer le stock segment par segment sans jamais écraser l'existant.

| # | Action sur l'appareil | Résultat attendu (Écran courant) | État attendu (Page d'accueil) | Statut |
| :-: | :--- | :--- | :--- | :-: |
| 1.1 | Menu latéral ➔ **Initialiser mon Garde-Manger** ➔ bouton **Importer un fichier XML** ➔ sélectionner `test_congelateur.xml` | Boîte de dialogue : **`4 ingrédient(s) ajouté(s). 0 déjà en stock (ignoré(s), aucune donnée écrasée).`** | **`4 ingrédients`** • *Garde-manger au complet* • `4 emplacements` • `0 recette` | ⬜ |
| 1.2 | Aller dans **Mon Stock d'Ingrédients** ➔ onglet **`🧊 Surgélateur`** | Les 4 articles sont présents, dont `Soupe d'oignons maison` (apostrophe correctement affichée) | **`4 ingrédients`** (`4` dans Surgélateur) | ⬜ |
| 1.3 | Diminuer `Haricots verts du jardin` de `4` à `3` avec **`−`** | Quantité affichée : `📦 3 sachets` | **`4 ingrédients`** • *Garde-manger au complet* | ⬜ |
| 1.4 | Revenir dans **Initialiser mon Garde-Manger** ➔ **Importer un fichier XML** ➔ réimporter **`test_congelateur.xml`** | Dialogue : **`0 ingrédient(s) ajouté(s). 4 déjà en stock (ignoré(s)...)`** et `Haricots verts du jardin` vaut **toujours `3`** (pas écrasé par `4` !) | **`4 ingrédients`** (inchangé) | ⬜ |
| 1.5 | Importer ensuite **`test_cave.xml`** | Dialogue : **`2 ingrédient(s) ajouté(s). 0 déjà en stock`**. L'onglet **`🍷 Cave`** contient `Eau plate` et `Confiture de fraises maison` ; **`🧊 Surgélateur`** est intact (`4` articles) | **`6 ingrédients`** • *Garde-manger au complet* • `4 emplacements` | ⬜ |
| 1.6a | Importer **`test_vide.xml`** (0 octet) | Dialogue d'erreur propre (**Échec de l'import XML**) ; aucun crash | **`6 ingrédients`** (stock intact) | ⬜ |
| 1.6b | Importer **`test_format_json.xml`** (JSON déguisé en `.xml`) | Dialogue d'erreur propre avec ligne fautive ; aucun `Produit JSON intrus` inséré | **`6 ingrédients`** (stock intact) | ⬜ |
| 1.6c | Importer **`test_xml_tronque.xml`** (XML cassé / balises non fermées) | Dialogue d'erreur propre avec ligne fautive ; aucun `Produit tronqué` inséré | **`6 ingrédients`** (stock intact) | ⬜ |
| 1.6d | Importer **`test_xml_mauvais_schema.xml`** (XML valide sans `<string-array>`) | Dialogue d'erreur propre (*« Aucun ingrédient valide trouvé... »* + extrait de ligne) | **`6 ingrédients`** (stock intact) | ⬜ |

---

## 2. Scénario 2 — Politique `GARDEN`, boutons `−`/`+`, Date & Liste de courses

**Objectif** : vérifier l'ergonomie quotidienne et la correction de la liste de courses.

| # | Action sur l'appareil | Résultat attendu (Écran courant) | État attendu (Page d'accueil) | Statut |
| :-: | :--- | :--- | :--- | :-: |
| 2.1 | Dans **`🧊 Surgélateur`**, observer la carte `Haricots verts du jardin` | Fond vert doux, `📦 3 sachets`, statut **`🌱 Disponible (Jardin / Maison)`**, badge `🌱 Jardin / Maison` | **`6 ingrédients`** • *Garde-manger au complet* | ⬜ |
| 2.2 | Cliquer 3 fois sur **`−`** sur `Haricots verts du jardin` jusqu'à `0` | Passe à `📦 0 sachets`, carte **gris neutre** (`⚪ Épuisé`), bouton **`−`** grisé/désactivé | **`6 ingrédients`** • *Garde-manger au complet* *(GARDEN ne déclenche jamais d'alerte courses)* | ⬜ |
| 2.3 | Ouvrir **Liste de courses** (`ShoppingListActivity`) | `Haricots verts du jardin` **n'apparaît PAS** (liste vide), flèche retour `←` présente en haut | **`6 ingrédients`** • *Garde-manger au complet* | ⬜ |
| 2.4 | Revenir dans **`🧊 Surgélateur`**, remonter `Haricots verts du jardin` à **`3`** avec **`+`** ; ouvrir sa fiche ➔ toucher **Date de congélation** ➔ vérifier que les dates futures sont grisées ➔ choisir aujourd'hui ➔ Enregistrer | Les champs *Seuil* et *Pack* sont **masqués** en mode `GARDEN`. Sur la carte : `📦 3 sachets` et `📅 Congelé le ...` | **`6 ingrédients`** • *Garde-manger au complet* | ⬜ |
| 2.5 | Dans **`🍷 Cave`**, descendre `Eau plate` (`PERMANENT`, seuil `2`, pack `6`) de `6` à **`2`** avec **`−`** | La carte passe en **orange (Stock faible)** | **`6 ingrédients`** • **`1 article à acheter`** | ⬜ |
| 2.6 | Ouvrir **Liste de courses** | `Eau plate` apparaît **NON cochée et NON barrée** avec espace propre avant le tiret (`6 L — Eau plate`) et suggestion de pack | **`6 ingrédients`** • **`1 article à acheter`** | ⬜ |
| 2.7 | Cocher `Eau plate` dans la Liste de courses | L'article passe coché et son stock remonte automatiquement à **`8 L`** dans **`🍷 Cave`** | **`6 ingrédients`** • *Garde-manger au complet* | ⬜ |

---

## 3. Scénario 3 — Tiroirs hiérarchiques, compteurs `(N)` et barre de puces (Chips)

**Objectif** : vérifier les **2 sens** (*Ingrédient ➔ Tiroir* et *Tiroir ➔ Ingrédients*) et l'absence de fuite vers `Cave`.

| # | Action sur l'appareil | Résultat attendu (Écran courant) | État attendu (Page d'accueil) | Statut |
| :-: | :--- | :--- | :--- | :-: |
| 3.1 | Accueil ➔ carte **📍 MES EMPLACEMENTS** ➔ icône crayon de **`Surgélateur`** ➔ *Ajouter un sous-emplacement* ➔ créer **`Tiroir 1 - Légumes`** puis **`Tiroir 2 - Viandes`** | L'arbre affiche `Surgélateur (4)`, `↳ Tiroir 1 - Légumes (0)`, `↳ Tiroir 2 - Viandes (0)` | **`6 ingrédients`** • **`4 emplacements • 2 sous-emplacements`** | ⬜ |
| 3.2 | Ouvrir **Mon Stock d'Ingrédients** ➔ onglet **`🧊 Surgélateur`** | La barre de puces (Chips) apparaît sous les onglets : **`Tous (4)`**, **`À ranger (4)`**, **`Tiroir 1 - Légumes (0)`**, **`Tiroir 2 - Viandes (0)`** | **`6 ingrédients`** • `4 emplacements • 2 sous-emplacements` | ⬜ |
| 3.3 | Basculer sur l'onglet **`❄️ Frigo`** *(qui n'a pas de sous-emplacement)* | La barre de puces est **masquée** (zéro encombrement) | **`6 ingrédients`** | ⬜ |
| 3.4 | Revenir sur **`🧊 Surgélateur`** ➔ ouvrir `Haricots verts du jardin` ➔ ouvrir le menu déroulant **Emplacement** | Emplacements triés par hiérarchie (`Surgélateur`, `Surgélateur > Tiroir 1 - Légumes`, `Surgélateur > Tiroir 2 - Viandes`). Sélectionner **`Surgélateur > Tiroir 1 - Légumes`** et Enregistrer | **`6 ingrédients`** | ⬜ |
| 3.5 | Vérifier l'affichage de `Haricots verts du jardin` dans **`🧊 Surgélateur`** | Chemin complet affiché (`🧊 Surgélateur > Tiroir 1 - Légumes • 📍 Potager`) **sans couper** le badge `🌱 Jardin / Maison`. Puces mises à jour : **`À ranger (3)`**, **`Tiroir 1 - Légumes (1)`** | **`6 ingrédients`** | ⬜ |
| 3.6 | Basculer sur l'onglet **`🍷 Cave`** | `Haricots verts du jardin` **n'apparaît PAS** dans `Cave` (malgré le mot *"Légumes"* dans le nom du tiroir !) | **`6 ingrédients`** (`2` dans Cave) | ⬜ |
| 3.7 | Revenir sur **`🧊 Surgélateur`** ➔ toucher la puce **`Tiroir 1 - Légumes (1)`** ➔ toucher le bouton **`+`** (FAB) | La fiche d'ajout s'ouvre avec **`Surgélateur > Tiroir 1 - Légumes`** ET **`🌱 Jardin / Maison`** déjà pré-remplis ! Ajouter `Petits pois du jardin` (`2`, `sachets`) ➔ Enregistrer | **`7 ingrédients`** • *Garde-manger au complet* • `4 emplacements • 2 sous-emplacements` | ⬜ |
| 3.8 | Vérifier la recherche | Taper **`Tiroir 1`** ➔ affiche `Haricots verts du jardin` et `Petits pois du jardin`. Effacer et taper **`haricots`** ➔ affiche immédiatement son tiroir | **`7 ingrédients`** | ⬜ |
| 3.9 | Ouvrir **📍 MES EMPLACEMENTS** | Les compteurs affichent **`Surgélateur (5)`**, **`↳ Tiroir 1 - Légumes (2)`**, **`↳ Tiroir 2 - Viandes (0)`**, **`Cave (2)`** | **`7 ingrédients`** • `4 emplacements • 2 sous-emplacements` | ⬜ |
| 3.10 | Toucher directement la ligne **`Tiroir 1 - Légumes`** | Ouvre la liste filtrée **uniquement** sur ce tiroir (titre : `Surgélateur > Tiroir 1 - Légumes`, onglets masqués, `2` articles affichés) | **`7 ingrédients`** | ⬜ |

---

## 4. Scénario 4 — Test destructif Backup & Restore (Sécurité maximale)

**Objectif** : prouver que le **checkpoint WAL**, le **staging temporaire** et le **redémarrage propre** garantissent zéro perte de données.

| # | Action sur l'appareil | Résultat attendu (Écran courant) | État attendu (Page d'accueil) | Statut |
| :-: | :--- | :--- | :--- | :-: |
| 4.1 | Dans **`🧊 Surgélateur`**, modifier juste avant la sauvegarde `Petits pois du jardin` de `2` à **`7`** avec **`+`** *(sans fermer l'app : teste le flush WAL à chaud)* | Quantité affichée : `📦 7 sachets` | **`7 ingrédients`** • *Garde-manger au complet* | ⬜ |
| 4.2 | Menu latéral ➔ **Sauvegarde & Restauration** ➔ **Sauvegarder les données** ➔ enregistrer `chef_inventory_backup_....db` dans *Téléchargements / ChefInventory_tests* | Toast **`Sauvegarde réussie !`** | **`7 ingrédients`** | ⬜ |
| 4.3a | **Protection fichier vide** : **Restaurer une sauvegarde** ➔ `test_vide.xml` | **AlertDialog** citant `test_vide.xml` : *« Le fichier sélectionné est vide. »* ; base active intacte | **`7 ingrédients`** • `4 emplacements • 2 sous-emplacements` | ⬜ |
| 4.3b | **Protection fichier non-SQLite** : **Restaurer** ➔ `test_congelateur.xml` | **AlertDialog** citant `test_congelateur.xml` : *« Ce fichier n'est pas une sauvegarde ChefInventory valide. »* ; base active intacte | **`7 ingrédients`** | ⬜ |
| 4.3c | **Protection SQLite corrompu** : **Restaurer** ➔ `test_backup_corrompu.db` | **AlertDialog** citant `test_backup_corrompu.db` : *« Ce fichier n'est pas une sauvegarde ChefInventory valide. »* ; base active intacte | **`7 ingrédients`** | ⬜ |
| 4.3d | **Protection BDD autre appli** : **Restaurer** ➔ `test_backup_autre_appli.db` *(table `albums` type ParaBDCollector)* | **AlertDialog** citant `test_backup_autre_appli.db` : *« Ce fichier n'est pas une sauvegarde ChefInventory valide. »* ; base active intacte | **`7 ingrédients`** | ⬜ |
| 4.3e | **Protection version future** : **Restaurer** ➔ `test_backup_version_future.db` *(BDD v99)* | **AlertDialog** citant `test_backup_version_future.db` : *« Cette sauvegarde provient d'une version plus récente (BDD v99 > v38). »* ; base active intacte | **`7 ingrédients`** | ⬜ |
| 4.4 | **Destruction volontaire** : ouvrir `Petits pois du jardin` et le **supprimer** ; passer `Courgettes en dés` à **`0`** | `Petits pois du jardin` a disparu, `Courgettes en dés` vaut `0` | **`6 ingrédients`** • *Garde-manger au complet* | ⬜ |
| 4.5 | Ouvrir **Sauvegarde & Restauration** ➔ **Restaurer** ➔ choisir le fichier `chef_inventory_backup_....db` créé en 4.2 | Boîte de dialogue non annulable : **`Restauration réussie — L'application doit redémarrer pour charger vos données`** | *(Redémarrage en attente)* | ⬜ |
| 4.6 | Cliquer **Redémarrer l'application** | L'app redémarre proprement sur l'écran d'accueil sans crash | **`7 ingrédients`** • *Garde-manger au complet* • `4 emplacements • 2 sous-emplacements` | ⬜ |
| 4.7 | Vérifier l'intégrité à 100 % dans **Mon Stock** | `Petits pois du jardin` est revenu avec exactement **`7 sachets`** dans **`Surgélateur > Tiroir 1 - Légumes`**, `Haricots verts du jardin` vaut **`3 sachets`** avec sa date de congélation, `Courgettes en dés` est revenu à **`3`**, `Eau plate` vaut **`8 L`** | **`7 ingrédients`** • *Garde-manger au complet* • `4 emplacements • 2 sous-emplacements` | ⬜ |

---

## 5. Bilan de session

| Scénario | Émulateur | Smartphone | Anomalies / Remarques à corriger |
| :--- | :-: | :-: | :--- |
| 1. Import XML par segment | ⬜ OK / ⬜ KO | ⬜ OK / ⬜ KO | |
| 2. Politique `GARDEN`, `−`/`+`, Date & Courses | ⬜ OK / ⬜ KO | ⬜ OK / ⬜ KO | |
| 3. Tiroirs, compteurs `(N)` & puces Chips | ⬜ OK / ⬜ KO | ⬜ OK / ⬜ KO | |
| 4. Backup / Restore destructif (WAL + Restart) | ⬜ OK / ⬜ KO | ⬜ OK / ⬜ KO | |
