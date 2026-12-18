# 🧪 Plan de test sur émulateur — Qualification Phase 0 (ChefInventory)

Ce plan permet de valider méthodiquement sur **émulateur Android** toutes les nouvelles fonctionnalités avant de passer sur ton smartphone réel puis celui de ta femme (aligné sur la **Phase 0** de [plan_demarrage_utilisateur.md](plan_demarrage_utilisateur.md)).

---

## 0. Préparation de l'émulateur (5 min)

### A. Déployer l'application
- Lancer l'application depuis Android Studio sur l'émulateur (ou installer `app/build/outputs/apk/release/app-release.apk`).
- Partir idéalement d'une **base propre** (désinstaller l'ancienne version ou *App Info ➔ Storage ➔ Clear storage* sur l'émulateur) pour tester le parcours réel d'un nouvel utilisateur.

### B. Les fichiers XML de test (déjà stockés dans le projet)

Les fichiers prêts à l'emploi sont versionnés dans `app/src/main/assets/test_xml/` :
- `test_congelateur.xml` (4 articles : `GARDEN` + `PERMANENT` + apostrophe)
- `test_cave.xml` (2 articles : `Eau plate` en pack de 6 + `Confiture de fraises maison`)
- `test_vide.xml` (0 octet — fichier vide)
- `test_format_json.xml` (contenu JSON déguisé en `.xml`)
- `test_xml_tronque.xml` (XML mal formé / balises non fermées)
- `test_xml_mauvais_schema.xml` (XML valide mais sans `<string-array>`)

Pour les pousser sur un émulateur ou téléphone neuf (dans **Téléchargements / Downloads**) :
```powershell
adb push app/src/main/assets/test_xml/test_congelateur.xml /sdcard/Download/
adb push app/src/main/assets/test_xml/test_cave.xml /sdcard/Download/
adb push app/src/main/assets/test_xml/test_vide.xml /sdcard/Download/
adb push app/src/main/assets/test_xml/test_format_json.xml /sdcard/Download/
adb push app/src/main/assets/test_xml/test_xml_tronque.xml /sdcard/Download/
adb push app/src/main/assets/test_xml/test_xml_mauvais_schema.xml /sdcard/Download/
adb push app/src/main/assets/test_backup/test_backup_corrompu.db /sdcard/Download/
adb push app/src/main/assets/test_backup/test_backup_autre_appli.db /sdcard/Download/
adb push app/src/main/assets/test_backup/test_backup_version_future.db /sdcard/Download/
```

---

## 1. Scénario 1 — Import XML externe par segment (Mode additif)

**Objectif** : vérifier qu'on peut importer le stock segment par segment sans jamais écraser l'existant.

| # | Action sur l'émulateur | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 1.1 | Menu latéral ➔ **Initialiser mon Garde-Manger** ➔ bouton **Importer un fichier XML** ➔ sélectionner `test_congelateur.xml` | Boîte de dialogue : **`4 ingrédient(s) ajouté(s). 0 déjà en stock (ignoré(s), aucune donnée écrasée).`** | ⬜ |
| 1.2 | Aller dans **Mon Stock d'Ingrédients** ➔ onglet **`🧊 Surgélateur`** | Les 4 articles sont présents, dont `Soupe d'oignons maison` (apostrophe correctement affichée) | ⬜ |
| 1.3 | Diminuer `Haricots verts du jardin` de `4` à `3` avec **`−`** | Quantité affichée : `3 sachets` | ⬜ |
| 1.4 | Revenir dans **Initialiser mon Garde-Manger** ➔ **Importer un fichier XML** ➔ réimporter **`test_congelateur.xml`** | Dialogue : **`0 ingrédient(s) ajouté(s). 4 déjà en stock (ignoré(s)...)`** et `Haricots verts du jardin` vaut **toujours `3`** (pas écrasé par `4` !) | ⬜ |
| 1.5 | Importer ensuite **`test_cave.xml`** | Dialogue : **`2 ingrédient(s) ajouté(s). 0 déjà en stock`**. L'onglet **`🍷 Cave`** contient `Eau plate` et `Confiture de fraises maison` ; **`🧊 Surgélateur`** est intact (`4` articles) | ⬜ |
| 1.6a | Importer **`test_vide.xml`** (0 octet) | Message d'erreur propre (**Échec de l'import XML**) ; aucun crash, stock intact (`6` articles au total) | ⬜ |
| 1.6b | Importer **`test_format_json.xml`** (JSON déguisé en `.xml`) | Message d'erreur propre (**Échec de l'import XML**) ; aucun `Produit JSON intrus` inséré, stock intact (`6` articles) | ⬜ |
| 1.6c | Importer **`test_xml_tronque.xml`** (XML cassé / balises non fermées) | Message d'erreur propre (**Échec de l'import XML**) ; aucun `Produit tronqué` inséré, stock intact (`6` articles) | ⬜ |
| 1.6d | Importer **`test_xml_mauvais_schema.xml`** (XML valide sans `<string-array>`) | Message d'erreur propre (*« Aucun ingrédient valide trouvé dans ce fichier XML »*) ; stock intact (`6` articles) | ⬜ |

---

## 2. Scénario 2 — Politique `GARDEN`, boutons `−`/`+`, Date & Liste de courses

**Objectif** : vérifier l'ergonomie quotidienne et la correction de la liste de courses.

| # | Action sur l'émulateur | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 2.1 | Dans **`🧊 Surgélateur`**, observer la carte `Haricots verts du jardin` | Fond vert doux, statut **`🌱 Disponible (Jardin / Maison)`**, badge `🌱 Jardin / Maison` | ⬜ |
| 2.2 | Cliquer 3 fois sur **`−`** sur `Haricots verts du jardin` jusqu'à `0` | Passe à `0 sachets`, carte **gris neutre** (`⚪ Épuisé`), bouton **`−`** grisé/désactivé | ⬜ |
| 2.3 | Ouvrir **Liste de courses** (`ShoppingListActivity`) | `Haricots verts du jardin` **n'apparaît PAS** (jamais de réassort pour `GARDEN`) | ⬜ |
| 2.4 | Revenir dans **`🧊 Surgélateur`**, remonter `Haricots verts du jardin` à `3` avec **`+`** ; ouvrir sa fiche ➔ toucher **Date (congélation / DLC)** ➔ choisir aujourd'hui ➔ Enregistrer | Les champs *Seuil* et *Pack* sont **masqués** en mode `GARDEN`. Sur la carte, la date apparaît (`📅 Congelé le ...`) | ⬜ |
| 2.5 | Dans **`🍷 Cave`**, descendre `Eau plate` (`PERMANENT`, seuil `2`, pack `6`) de `6` à **`2`** avec **`−`** | La carte passe en **orange (Stock faible)** | ⬜ |
| 2.6 | Ouvrir **Liste de courses** | `Eau plate` apparaît **NON cochée et NON barrée** *(correction du bug `isItemBought`)*, avec suggestion de pack (`6 L`) | ⬜ |
| 2.7 | Cocher `Eau plate` dans la Liste de courses | L'article passe coché et son stock remonte automatiquement dans **`🍷 Cave`** | ⬜ |

---

## 3. Scénario 3 — Tiroirs hiérarchiques, compteurs `(N)` et barre de puces (Chips)

**Objectif** : vérifier les **2 sens** (*Ingrédient ➔ Tiroir* et *Tiroir ➔ Ingrédients*) et l'absence de fuite vers `Cave`.

| # | Action sur l'émulateur | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 3.1 | Menu latéral ➔ **Gérer les emplacements** ➔ toucher l'icône crayon de **`Surgélateur`** ➔ *Ajouter un sous-emplacement* ➔ créer **`Tiroir 1 - Légumes`** puis **`Tiroir 2 - Viandes`** | L'arbre affiche `Surgélateur (4)`, `↳ Tiroir 1 - Légumes (0)`, `↳ Tiroir 2 - Viandes (0)` | ⬜ |
| 3.2 | Ouvrir **Mon Stock d'Ingrédients** ➔ onglet **`🧊 Surgélateur`** | La barre de puces (Chips) apparaît sous les onglets : **`Tous (4)`**, **`À ranger (4)`**, **`Tiroir 1 - Légumes (0)`**, **`Tiroir 2 - Viandes (0)`** | ⬜ |
| 3.3 | Basculer sur l'onglet **`❄️ Frigo`** *(qui n'a pas de sous-emplacement)* | La barre de puces est **masquée** (zéro encombrement) | ⬜ |
| 3.4 | Revenir sur **`🧊 Surgélateur`** ➔ ouvrir `Haricots verts du jardin` ➔ ouvrir le menu déroulant **Emplacement** | Les emplacements sont triés par hiérarchie (`Surgélateur`, `Surgélateur > Tiroir 1 - Légumes`, `Surgélateur > Tiroir 2 - Viandes`). Sélectionner **`Surgélateur > Tiroir 1 - Légumes`** et Enregistrer | ⬜ |
| 3.5 | Vérifier l'affichage de `Haricots verts du jardin` dans **`🧊 Surgélateur`** | Chemin complet affiché (`🧊 Surgélateur > Tiroir 1 - Légumes • 📍 Potager`) **sans couper** le badge `🌱 Jardin / Maison`. Puces mises à jour : **`À ranger (3)`**, **`Tiroir 1 - Légumes (1)`** | ⬜ |
| 3.6 | Basculer sur l'onglet **`🍷 Cave`** | `Haricots verts du jardin` **n'apparaît PAS** dans `Cave` (malgré le mot *"Légumes"* dans le nom du tiroir !) | ⬜ |
| 3.7 | Revenir sur **`🧊 Surgélateur`** ➔ toucher la puce **`Tiroir 1 - Légumes (1)`** ➔ toucher le bouton **`+`** (FAB) | La fiche d'ajout s'ouvre avec **`Surgélateur > Tiroir 1 - Légumes`** ET **`🌱 Jardin / Maison`** déjà pré-remplis ! Ajouter `Petits pois du jardin` (`2`, `sachets`) ➔ Enregistrer | ⬜ |
| 3.8 | Vérifier la recherche | Taper **`Tiroir 1`** dans la barre de recherche ➔ affiche `Haricots verts du jardin` et `Petits pois du jardin`. Effacer et taper **`haricots`** ➔ affiche immédiatement son tiroir | ⬜ |
| 3.9 | Ouvrir **Gérer les emplacements** | Les compteurs affichent **`Surgélateur (5)`**, **`↳ Tiroir 1 - Légumes (2)`**, **`↳ Tiroir 2 - Viandes (0)`** | ⬜ |
| 3.10 | Toucher directement la ligne **`Tiroir 1 - Légumes`** | Ouvre la liste filtrée **uniquement** sur ce tiroir (titre : `Surgélateur > Tiroir 1 - Légumes`, onglets masqués, 2 articles affichés) | ⬜ |

---

## 4. Scénario 4 — Test destructif Backup & Restore (Sécurité maximale)

**Objectif** : prouver que le **checkpoint WAL**, le **staging temporaire** et le **redémarrage propre** garantissent zéro perte de données.

| # | Action sur l'émulateur | Résultat attendu | Statut |
| :-: | :--- | :--- | :-: |
| 4.1 | Dans **`🧊 Surgélateur`**, modifier juste avant la sauvegarde `Petits pois du jardin` de `2` à **`7`** avec **`+`** *(sans fermer l'app : teste le flush WAL à chaud)* | Quantité affichée : `7 sachets` | ⬜ |
| 4.2 | Menu latéral ➔ **Sauvegarde & Restauration** ➔ **Sauvegarder** ➔ enregistrer `chef_inventory_backup_....db` dans *Téléchargements* | Toast **`Sauvegarde réussie !`** | ⬜ |
| 4.3a | **Protection fichier vide** : cliquer **Restaurer une sauvegarde** ➔ `test_vide.xml` | Toast : *« Le fichier sélectionné est vide. »* ; base active intacte | ⬜ |
| 4.3b | **Protection fichier non-SQLite** : **Restaurer** ➔ `test_congelateur.xml` | Toast : *« Ce fichier n'est pas une sauvegarde ChefInventory valide. »* ; base active intacte | ⬜ |
| 4.3c | **Protection SQLite corrompu** : **Restaurer** ➔ `test_backup_corrompu.db` | Toast : *« Ce fichier n'est pas une sauvegarde ChefInventory valide. »* ; base active intacte | ⬜ |
| 4.3d | **Protection BDD autre appli** : **Restaurer** ➔ `test_backup_autre_appli.db` *(table `albums` type ParaBDCollector)* | Toast : *« Ce fichier n'est pas une sauvegarde ChefInventory valide. »* ; base active intacte | ⬜ |
| 4.3e | **Protection version future** : **Restaurer** ➔ `test_backup_version_future.db` *(BDD v99)* | Toast : *« Cette sauvegarde provient d'une version plus récente (BDD v99 > v38). »* ; base active intacte | ⬜ |
| 4.4 | **Destruction volontaire** : ouvrir `Petits pois du jardin` et le **supprimer** ; passer `Courgettes en dés` à `0` | `Petits pois du jardin` a disparu, `Courgettes en dés` vaut `0` | ⬜ |
| 4.5 | Ouvrir **Sauvegarde & Restauration** ➔ **Restaurer** ➔ choisir le fichier `chef_inventory_backup_....db` créé en 4.2 | Boîte de dialogue non annulable : **`Restauration réussie — L'application doit redémarrer pour charger vos données`** | ⬜ |
| 4.6 | Cliquer **Redémarrer l'application** | L'app redémarre proprement sur l'écran d'accueil sans crash | ⬜ |
| 4.7 | Vérifier l'intégrité à 100 % | `Petits pois du jardin` est revenu avec exactement **`7 sachets`** (preuve que le WAL a bien été flushé !), dans **`Surgélateur > Tiroir 1 - Légumes`**, avec la date de congélation de `Haricots verts du jardin`, et `Courgettes en dés` est revenu à **`3`** | ⬜ |

---

## 5. Bilan de session émulateur

| Scénario | Résultat | Anomalies / Remarques à corriger |
| :--- | :-: | :--- |
| 1. Import XML par segment | ⬜ OK / ⬜ KO | |
| 2. Politique `GARDEN`, `−`/`+`, Date & Courses | ⬜ OK / ⬜ KO | |
| 3. Tiroirs, compteurs `(N)` & puces Chips | ⬜ OK / ⬜ KO | |
| 4. Backup / Restore destructif (WAL + Restart) | ⬜ OK / ⬜ KO | |
