# 🗓️ Plan de démarrage réaliste ChefInventory (Décembre 2026 – Janvier 2027)

Ce plan tient compte de **4 réalités essentielles** :
1. **Une vraie semaine de qualification solo pour toi avant d'impliquer ta femme (Phase 0)** : 7 jours effectifs de tests réels et de corrections entre le 18 et le 30 décembre (hors pause Noël). Ta femme ne touche pas à l'application avant le **lundi 4 janvier**, sur une version stabilisée.
2. **Zéro perte de données (niveau ParaBDCollector)** : avant toute saisie réelle, **Backup & Restore** (avec checkpoint WAL, staging temporaire et redémarrage propre) et la **persistance lors d'une mise à jour d'APK** (sans `fallbackToDestructiveMigration`) sont validés sur téléphone réel.
3. **Pause complète pendant les fêtes** : aucune session autour de **Noël (24–27 déc.)** ni du **Nouvel An (31 déc.–3 janv.)**.
4. **Boucle courte « 1 session test (15 min) ➔ 1 jour de correction/adaptation »** : dès le 4 janvier, chaque retour terrain de ta femme est absorbé et livré dans un nouvel APK (avec `APP_VERSION_CODE` incrémenté) avant la session suivante.

> 💡 **Règle d'or à partir du 4 janvier** : chaque session avec ta femme dure **15 minutes maximum** ; laisse-la manipuler seule sans lui souffler où cliquer, et note chaque friction dans le journal en fin de document.

---

## 🛡️ Phase 0 — Une semaine de qualification solo & corrections (Bruno : 18 – 30 décembre)

**Objectif** : éprouver tous les parcours clés sur ton propre téléphone (Backup/Restore, import XML par segment, tiroirs hiérarchiques, stock, courses, recettes) et corriger tous les défauts bloquants **avant** que ta femme ne commence en janvier.

### Vendredi 18 décembre (Jour 1) — Qualification Backup/Restore & Import XML externe
- [ ] Installer l'APK Release (`app-release.apk`) contenant les correctifs WAL / staging / redémarrage propre et l'import XML externe.
- [ ] Tester l'**import d'un petit fichier XML externe** (ex. `congelateur.xml` — voir [guide_stock_xml.md](guide_stock_xml.md)) depuis *Initialiser mon Garde-Manger* ➔ **Importer un fichier XML** :
  - Vérifier le bilan (*X ajoutés, Y ignorés*).
  - Réimporter le même fichier pour vérifier qu'aucun doublon n'est créé ni aucune quantité écrasée.
- [ ] **Protocole destructif Backup / Restore (`BackupActivity`)** :
  1. Ajouter manuellement 2 produits tests dans `🧊 Surgélateur` (`🌱 Jardin / Maison`, quantité, date de congélation, notes) et modifier 2 quantités avec `−`/`+`.
  2. Lancer immédiatement une **Sauvegarde** (`chef_inventory_backup_....db`) vers Google Drive ou Téléchargements (sans fermer l'app avant, pour éprouver le checkpoint WAL à chaud).
  3. **Destruction volontaire** : supprimer ces produits (puis faire un second test en désinstallant/réinstallant complètement l'application).
  4. Lancer une **Restauration** depuis le fichier `.db` sauvegardé et valider le dialogue **Redémarrer l'application**.
  5. **Vérifier à 100 %** : les produits tests (nom, quantité, unité, emplacement, politique `GARDEN`, date de congélation, notes) et tout le stock sont revenus à l'identique.
  6. Tester aussi un fichier invalide/vide pour vérifier que la base active reste intacte.

### Samedi 19 décembre (Jour 2) — Corrections Backup/Restore & essai solo Congélateur par tiroirs
- [ ] Corriger tout éventuel problème relevé le 18 décembre sur Backup/Restore ou l'import XML.
- [ ] Dans **Gérer les emplacements**, créer 2 ou 3 tiroirs tests sous `Surgélateur` (`Tiroir 1 - Légumes`, `Tiroir 2 - Viandes`) :
  - Vérifier l'affichage des **compteurs récursifs `(N)`** (le compteur de `Surgélateur` = somme de ses tiroirs).
  - Toucher un tiroir pour vérifier qu'il ouvre bien la liste filtrée **uniquement** sur ce tiroir.
- [ ] Dans **Mon Stock d'Ingrédients** ➔ onglet **`🧊 Surgélateur`** :
  - Vérifier la **barre dynamique de puces (Chips)** : `Tous`, `À ranger` (si articles non affectés à un tiroir), `Tiroir 1 - Légumes`, `Tiroir 2 - Viandes`.
  - Sélectionner la puce `Tiroir 1 - Légumes` et toucher **`+`** : vérifier que `Surgélateur > Tiroir 1 - Légumes` et `🌱 Jardin / Maison` sont pré-remplis automatiquement.
  - Vérifier que `Tiroir 1 - Légumes` ne fuite **pas** dans l'onglet `🍷 Cave`, que la carte affiche bien le chemin complet sans couper le badge, et que la recherche trouve un produit par son nom **ou** par `"Tiroir 1"`.
  - Tester `−`/`+`, date de congélation et scan code-barres.

### Dimanche 20 décembre (Jour 3) — Corrections Congélateur/Tiroirs & essai solo Cave / Cuisine
- [ ] Appliquer les corrections ergonomiques de la veille.
- [ ] Essai solo de 15–20 min sur **`🍷 Cave`**, **`❄️ Frigo`** et **`🧺 Placard`** : DLC, seuils `PERMANENT`, produits `ON_DEMAND`, édition, sous-emplacements éventuels (ex. `Frigo > Bac à légumes`) et import d'un second petit XML (`cave.xml`) pour confirmer qu'il ne touche pas au congélateur.

### Lundi 21 décembre (Jour 4) — Corrections Stock & essai solo Liste de courses
- [ ] Appliquer les corrections sur le stock (Cave / Cuisine).
- [ ] Essai solo sur **`ShoppingListActivity`** :
  - Vérifier que les produits `GARDEN` et `ON_DEMAND` n'apparaissent pas en liste de courses.
  - Descendre 2 produits `PERMANENT` sous leur seuil : vérifier qu'ils apparaissent **non cochés** avec le bon nombre de packs.
  - Simuler l'achat en cochant : vérifier la remontée du stock.

### Mardi 22 décembre (Jour 5) — Corrections Courses & essai solo Recettes / OCR
- [ ] Appliquer les corrections sur la liste de courses.
- [ ] Essai solo sur **Match Recettes / Stock** (`MatchRecipeInventoryActivity`), scan OCR de 1 ou 2 fiches papier, et repérage des ingrédients manquants à acheter.

### Mercredi 23 décembre (Jour 6) — Corrections Recettes & point pré-Noël
- [ ] Corriger les points relevés sur les recettes / OCR.
- [ ] Vérifier que tous les tests unitaires passent et faire un commit propre avant la coupure de Noël.

---

### 🎄 Jeudi 24 au Dimanche 27 décembre — PAUSE FESTIVITÉS DE NOËL
*Aucune session de test ni de développement prévue. Profitez des fêtes !*

---

### Lundi 28 décembre (Jour 7) — Test d'endurance, mise à jour d'APK & second test Backup/Restore
- [ ] Incrémenter `APP_VERSION_CODE` dans `gradle.properties`, compiler un nouvel APK Release (signé avec la même clé `chiefinventory.jks`) et l'installer **par-dessus** la version déjà sur ton téléphone : vérifier que **100 % des ingrédients, tiroirs et recettes sont conservés**.
- [ ] Tester les cas limites : rotation d'écran, saisie rapide, recherche avec accents, second cycle complet Backup ➔ Restore.

### Mardi 29 décembre — Derniers correctifs & préparation des petits XML
- [ ] Absorber les derniers retours de la veille.
- [ ] Si tu le souhaites, préparer le premier petit fichier XML de base (ex. `cave.xml` ou `placard.xml` pour plus tard) selon [guide_stock_xml.md](guide_stock_xml.md). *(Pour le congélateur, ta femme découvrira le contenu tiroir par tiroir directement dans l'app.)*

### Mercredi 30 décembre — Gel de la version « Prête terrain »
- [ ] Lancer l'ensemble des tests unitaires et compiler l'**APK Release finalisé**.
- [ ] L'application est officiellement prête pour le lancement avec ta femme dès la rentrée du 4 janvier.

---

### 🎆 Jeudi 31 décembre au Dimanche 3 janvier — PAUSE FESTIVITÉS DU NOUVEL AN
*Aucune session prévue. Bon réveillon et bonne année 2027 !*

---

## 🧊 Phase 1 — Le Congélateur, tiroir par tiroir (Ta femme : 4 – 9 janvier)

### Lundi 4 janvier — Mise en place + Session 1 (15 min) : Création des tiroirs & Tiroir n° 1
- [ ] Installer l'APK Release validé sur le smartphone de ta femme et faire une sauvegarde de référence (`backup_J0_initial.db`).
- [ ] Dans **Gérer les emplacements**, créer avec elle les tiroirs/étages réels de votre congélateur sous **`Surgélateur`** (ex. `Tiroir 1`, `Tiroir 2`, `Tiroir 3`...).
- [ ] Ouvrir **Mon Stock d'Ingrédients** ➔ onglet **`🧊 Surgélateur`** ➔ toucher la puce **`Tiroir 1`**.
- [ ] Ouvrir physiquement le 1er tiroir et ajouter ce qui s'y trouve avec **`+`** (`Surgélateur > Tiroir 1` et `🌱 Jardin / Maison` sont déjà pré-remplis automatiquement, sans champs *Seuil* ni *Pack* !).
- [ ] Tester la saisie d'une date de congélation sur 1 ou 2 sachets.
- [ ] Faire un **Backup** en fin de session.

### Mardi 5 janvier — Journée correction & adaptation (Bruno)
- [ ] Analyser les retours de la Session 1 (ergonomie, libellés, unités manquantes, rapidité de saisie).
- [ ] Corriger / adapter, relancer les tests, incrémenter `APP_VERSION_CODE` et installer le nouvel APK sur son téléphone (vérifier que les données du Tiroir 1 sont intactes).

### Mercredi 6 janvier — Session 2 (15 min) : Congélateur, Tiroir n° 2
- [ ] Ouvrir **`🧊 Surgélateur`** ➔ toucher la puce **`Tiroir 2`**.
- [ ] Encoder le 2ᵉ tiroir (ex. viandes, poissons, boîtes du commerce) avec **`+`**.
- [ ] Tester **Scanner code-barres** sur 2 ou 3 boîtes surgelées du commerce.
- [ ] Choisir la politique adaptée (`🌱 Jardin / Maison`, `🛒 À la demande`, ou `🔄 PERMANENT` si réassort voulu).
- [ ] Faire un **Backup** en fin de session.

### Jeudi 7 janvier — Journée correction & adaptation (Bruno)
- [ ] Appliquer les ajustements issus de la Session 2 et livrer un APK mis à jour si nécessaire.

### Vendredi 8 janvier — Session 3 (15 min) : Fin du Congélateur & revue globale
- [ ] Encoder les derniers tiroirs du congélateur via leurs puces respectives.
- [ ] Vérifier les **2 sens de consultation** avec elle :
  - *« Où sont les haricots verts ? »* ➔ taper `"haricots"` dans la recherche ➔ la carte indique `🧊 Surgélateur > Tiroir 1`.
  - *« Qu'y a-t-il dans le Tiroir 2 ? »* ➔ puce `Tiroir 2 (N)` dans `🧊 Surgélateur` **ou** 1 tap sur `Tiroir 2 (N)` dans *Gérer les emplacements*.
- [ ] Tester `−` / `+` en 1 tap (comme si on sortait un sachet pour cuisiner).
- [ ] Faire un **Backup**.

### Samedi 9 janvier — Journée correction & consolidation Phase 1 (Bruno)
- [ ] Intégrer les retours finaux sur le congélateur avant de passer à la cave.

### Dimanche 10 janvier — Journée repos
*Pause dominicale.*

---

## 🍷 Phase 2 — La Cave (11 – 12 janvier)

### Lundi 11 janvier — Session 4 (15 min) : Stock de la Cave
- [ ] *(Optionnel)* Si tu as préparé un petit fichier `cave.xml`, l'importer via *Initialiser mon Garde-Manger* ➔ **Importer un fichier XML** (100 % additif : ne touche pas au congélateur).
- [ ] Passer sur l'onglet **`🍷 Cave`** (et créer des sous-emplacements/étagères dans *Gérer les emplacements* si utile).
- [ ] Ajuster les réserves principales (boissons, packs d'eau/lait, conserves, bocaux maison, réserves sèches).
- [ ] Pour les bocaux maison (confitures, coulis, compotes) : choisir **`🌱 Jardin / Maison`**.
- [ ] Pour les packs de réserve (eau, lait...) : vérifier **`🔄 PERMANENT`** avec un seuil réaliste.
- [ ] Faire un **Backup** en fin de session.

### Mardi 12 janvier — Journée correction & adaptation Cave (Bruno)
- [ ] Corriger les frictions relevées lors de la Session 4 et installer le nouvel APK si besoin.

---

## 🍳 Phase 3 — La Cuisine : Frigo & Placards (13 – 18 janvier)

### Mercredi 13 janvier — Session 5 (15 min) : Le Frigo
- [ ] *(Optionnel)* Importer un petit fichier `frigo.xml` (mode additif).
- [ ] Onglet **`❄️ Frigo`** : ajuster les produits frais courants (beurre, lait ouvert, œufs, fromages, yaourts, crème).
- [ ] Vérifier lesquels doivent être en **`🔄 PERMANENT`** (toujours au frigo) vs **`🛒 À la demande`** (occasionnels).
- [ ] Tester la date **DLC** sur 2 ou 3 produits.
- [ ] Faire un **Backup**.

### Jeudi 14 janvier — Journée correction & adaptation Frigo (Bruno)
- [ ] Corriger les frictions éventuelles sur le Frigo / DLC et livrer l'APK si besoin.

### Vendredi 15 janvier — Session 6 (15 min) : Les Placards (Épicerie, Féculents & Conserves)
- [ ] *(Optionnel)* Importer un petit fichier `placard.xml` (mode additif).
- [ ] Onglet **`🧺 Placard`** : vérifier et ajuster farine, sucre, pâtes, riz, conserves, huiles, vinaigres.
- [ ] Ajouter les produits spécifiques des placards (avec scan code-barres si pratique).
- [ ] Faire un **Backup**.

### Samedi 16 janvier — Journée correction & adaptation Placards (Bruno)
- [ ] Traiter les retours de la Session 6 et ajuster l'APK si besoin.

### Dimanche 17 janvier — Session 7 (15 min) : Épices, Légumes secs & Fruits/Légumes
- [ ] Compléter **`🧺 Placard`** (épices, pommes de terre, oignons, ail, fruits/légumes courants).
- [ ] Vérifier les compteurs des 4 onglets (`❄️ Frigo`, `🧺 Placard`, `🧊 Surgélateur`, `🍷 Cave`) ainsi que la vue chiffrée dans *Gérer les emplacements*.
- [ ] Faire un **Backup complet du stock maison**.

### Lundi 18 janvier — Journée correction & stabilisation Stock (Bruno)
- [ ] Ajustements finaux sur l'inventaire complet avant d'attaquer la liste de courses.

---

## 🛒 Phase 4 — Création et usage de la Liste de Courses (19 – 20 janvier)

### Mardi 19 janvier — Session 8 (15 min) : Liste de courses
- [ ] Ouvrir **Liste de courses** (`ShoppingListActivity`).
- [ ] Vérifier que les produits **`🌱 Jardin / Maison`** et **`🛒 À la demande`** n'y apparaissent pas, et que les produits **`🔄 PERMANENT`** sous leur seuil apparaissent bien **non cochés** avec la bonne quantité / pack.
- [ ] Tester le cycle complet sur 1 ou 2 articles :
  1. Passer un produit à son seuil (ou `0`) avec **`−`** ➔ il apparaît en liste de courses.
  2. Le cocher comme au magasin ➔ le stock remonte automatiquement.
- [ ] Ajuster 2 ou 3 seuils `PERMANENT` sur les vrais indispensables du foyer.

### Mercredi 20 janvier — Journée correction & adaptation Liste de courses (Bruno)
- [ ] Corriger toute friction sur le calcul de pack, l'affichage ou le cochage en magasin + **Backup**.

---

## 📖 Phase 5 — Recettes & détermination des ingrédients à acheter (21 – 24 janvier)

### Jeudi 21 janvier — Session 9 (15 min) : Trouver des recettes d'après le stock
- [ ] Ouvrir **Match Recettes / Stock** (`MatchRecipeInventoryActivity`) et la recherche de recettes.
- [ ] Choisir une recette utilisant des ingrédients de votre congélateur / cuisine.
- [ ] Vérifier comment l'app distingue les ingrédients **en stock** des ingrédients **manquants à acheter**.

### Vendredi 22 janvier — Journée correction & adaptation Recettes / Manquants (Bruno)
- [ ] Adapter l'affichage des ingrédients manquants (ex. afficher le tiroir où trouver l'ingrédient en stock) ou la passerelle *Recette ➔ Liste de courses* selon ses retours + **Backup**.

### Samedi 23 janvier — Session 10 (15 min) : Ajouter ses propres recettes
- [ ] Tester l'ajout d'1 ou 2 recettes de la maison (scan photo OCR d'une fiche papier ou import web).
- [ ] Croiser ces recettes avec le stock réel pour préparer la liste des ingrédients à acheter.

### Dimanche 24 janvier — Bilan global & feuille de route v1.1
- [ ] Revue complète de l'usage réel (congélateur par tiroirs, cave, cuisine, courses, recettes).
- [ ] Prioriser les améliorations de confort pour la suite.

---

## 📝 Journal de retours terrain & suivi des correctifs

| Date | Phase / Étape | Statut | Retours / Frictions constatées | Correctif / Action (jour suivant) |
| :--- | :--- | :-: | :--- | :--- |
| Ven. 18 déc. | Phase 0 (J1) — Import XML externe + Test destructif Backup/Restore | ⬜ | | |
| Sam. 19 déc. | Phase 0 (J2) — Corrections + essai Congélateur / Tiroirs / Chips | ⬜ | | |
| Dim. 20 déc. | Phase 0 (J3) — Corrections + essai Cave/Cuisine + 2ᵉ XML | ⬜ | | |
| Lun. 21 déc. | Phase 0 (J4) — Corrections + essai Liste de courses | ⬜ | | |
| Mar. 22 déc. | Phase 0 (J5) — Corrections + essai Recettes/OCR | ⬜ | | |
| Mer. 23 déc. | Phase 0 (J6) — Corrections Recettes + commit pré-Noël | ⬜ | | |
| 24–27 déc. | 🎄 Pause Noël | — | — | — |
| Lun. 28 déc. | Phase 0 (J7) — Endurance, MAJ APK (versionCode+) & 2ᵉ test Restore | ⬜ | | |
| Mar. 29 déc. | Phase 0 — Derniers correctifs & préparation petits XML | ⬜ | | |
| Mer. 30 déc. | Phase 0 — Gel APK Release « Prêt terrain » | ⬜ | | |
| 31 déc.–3 janv. | 🎆 Pause Nouvel An | — | — | — |
| Lun. 4 janv. | Session 1 — Installation + création tiroirs + Congélateur Tiroir 1 | ⬜ | | |
| Mar. 5 janv. | Corrections Session 1 | ⬜ | | |
| Mer. 6 janv. | Session 2 — Congélateur Tiroir 2 | ⬜ | | |
| Jeu. 7 janv. | Corrections Session 2 | ⬜ | | |
| Ven. 8 janv. | Session 3 — Fin Congélateur + tests recherche 2 sens | ⬜ | | |
| Sam. 9 janv. | Corrections Phase 1 | ⬜ | | |
| Dim. 10 janv. | Repos | — | — | — |
| Lun. 11 janv. | Session 4 — Cave | ⬜ | | |
| Mar. 12 janv. | Corrections Cave | ⬜ | | |
| Mer. 13 janv. | Session 5 — Frigo | ⬜ | | |
| Jeu. 14 janv. | Corrections Frigo | ⬜ | | |
| Ven. 15 janv. | Session 6 — Placards (Épicerie) | ⬜ | | |
| Sam. 16 janv. | Corrections Placards | ⬜ | | |
| Dim. 17 janv. | Session 7 — Épices & Fruits/Légumes + Backup complet | ⬜ | | |
| Lun. 18 janv. | Corrections fin Phase 3 | ⬜ | | |
| Mar. 19 janv. | Session 8 — Liste de courses | ⬜ | | |
| Mer. 20 janv. | Corrections Liste de courses | ⬜ | | |
| Jeu. 21 janv. | Session 9 — Recettes ➔ Manquants | ⬜ | | |
| Ven. 22 janv. | Corrections Recettes | ⬜ | | |
| Sam. 23 janv. | Session 10 — Ajout recettes maison | ⬜ | | |
| Dim. 24 janv. | Bilan global v1.1 | ⬜ | | |
