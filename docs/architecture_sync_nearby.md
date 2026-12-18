# 📡 Architecture : Synchronisation Maître / Esclave via Nearby Connections

Ce document spécifie la synchronisation locale multi-smartphones pour **ChefInventory** (foyer de 3 personnes : 1 smartphone **Maître** qui fait autorité + 2 smartphones **Esclaves** pour les courses d'appoint), sans serveur cloud ni connexion internet.

> 🎯 **Positionnement dans la feuille de route** : prévu pour la **v1.1** (après validation du stock et de la liste de courses en Phase 4 du [plan_demarrage_utilisateur.md](plan_demarrage_utilisateur.md)), suivi du retour des achats par delta en **v1.2**.

---

## 1. Principe métier : Modèle Maître / Esclave

| Rôle | Qui ? | Droits & Comportement |
| :--- | :--- | :--- |
| **👑 Maître (`MASTER`)** | Smartphone principal (ta femme) | **Source de vérité unique.** Peut *envoyer* un snapshot complet vers un Esclave ; **refuse toujours** de se faire écraser par un snapshot entrant. En v1.2, accepte uniquement des *deltas d'achats* soumis à validation manuelle. |
| **📱 Esclave (`SLAVE`)** | Smartphones d'appoint (Bruno, fils) | Reçoit un snapshot du Maître avant de partir faire les courses (remplace ses tables métier localement). En v1.2, journalise les articles cochés au magasin pour renvoyer uniquement ce *delta* au Maître au retour. |

**Pourquoi ce modèle ?**
- **Zéro conflit de fusion** : pas besoin de résolution complexe multi-maîtres.
- **100 % local & privé** : aucune donnée familiale sur un cloud externe, zéro abonnement, zéro compte utilisateur à gérer.
- **Indépendant du Wi-Fi et de la 4G** : fonctionne même sans réseau grâce à **Google Nearby Connections**.

---

## 2. Pourquoi Google Nearby Connections (`play-services-nearby`) ?

L'API officielle **Nearby Connections** (Google Play Services, déjà présents dans le projet via ML Kit) offre exactement le geste *« rapprocher deux téléphones »* :

1. **Découverte par proximité** : utilise **Bluetooth Low Energy (BLE)** pour détecter le smartphone voisin sans appairage Bluetooth manuel dans les paramètres Android.
2. **Transfert haute vitesse automatique** : négocie de façon transparente un lien **Wi-Fi Direct / Bluetooth** pour transférer les données en **1 à 2 secondes**.
3. **Chiffrement & authentification intégrés** : connexion chiffrée de bout en bout avec un **code de vérification court** (`authenticationDigits`, ex. `4821`) affiché sur les deux écrans pour éviter toute connexion accidentelle avec un appareil tiers.
4. **Stratégie recommandée** : `Strategy.P2P_POINT_TO_POINT` (1 Maître ⇄ 1 Esclave à la fois, débit maximal et simplicité maximale).

---

## 3. Flux utilisateur

### 3.1. Flux v1.1 — Synchronisation Aller (`Maître ➔ Esclave`, avant les courses)

```mermaid
sequenceDiagram
    actor M as 👑 Maître (Femme)
    actor E as 📱 Esclave (Bruno / Fils)

    M->>M: Ouvre "Synchroniser" ➔ "Envoyer mon stock"
    Note over M: startAdvertising(SERVICE_ID)
    E->>E: Ouvre "Synchroniser" ➔ "Recevoir du Maître"
    Note over E: startDiscovery(SERVICE_ID)

    E->>M: Demande de connexion (requestConnection)
    M-->>M: Affiche code "4821" + "Accepter Bruno ?"
    E-->>E: Affiche code "4821" + "Accepter ?"
    M->>E: Connexion acceptée (chiffrée)

    M->>M: Exporte snapshot JSON métier + GZIP (~30 Ko)
    M->>E: Envoie Payload (BYTES / FILE)
    E->>E: Valide protocolVersion + schéma
    E->>E: Import @Transaction Room (locations, ingredients, recipes)
    E-->>M: Accusé de réception (ACK_OK)
    M->>M: Arrête advertising (disconnectAll)
    E-->>E: Affiche "✅ Stock synchronisé (142 ingrédients, 9 articles à acheter)"
```

**Points clés UX :**
- **Aucun redémarrage de l'application** : contrairement au Backup/Restore `.db`, l'import passe par une transaction Room (`@Transaction`), les écrans `LiveData` se mettent à jour instantanément.
- **Timeout automatique (2 min)** et arrêt dans `onStop()` : aucune consommation batterie résiduelle.

---

### 3.2. Flux v1.2 — Retour de courses par Delta (`Esclave ➔ Maître`, sans écrasement)

Si pendant que Bruno ou son fils fait les courses, ta femme sort un sachet du congélateur sur le Maître, **l'Esclave ne doit surtout jamais écraser la base du Maître**.

À la place, l'Esclave renvoie uniquement un **delta d'achats** (~2 Ko) :

```mermaid
sequenceDiagram
    actor E as 📱 Esclave (Retour magasin)
    actor M as 👑 Maître (Femme)

    Note over E: Au magasin, chaque case cochée crée un<br/>PendingPurchaseDelta (+6 L Lait, +250 g Beurre)
    E->>M: Envoie Payload PURCHASE_DELTA (4 articles achetés)
    M-->>M: Dialogue de confirmation :<br/>"Appliquer 4 achats ramenés par Bruno ?"<br/>• Lait demi-écrémé : +6 L<br/>• Beurre : +250 g
    M->>M: Valide ➔ incrémente les quantités dans sa BDD
    M->>E: Envoie ACK_APPLIED
    E->>E: Vide sa file PendingPurchaseDelta
```

---

## 4. Format des échanges (JSON métier compressé GZIP)

### Pourquoi un JSON métier plutôt que le fichier `.db` complet ?

| Critère | Fichier `.db` complet | Snapshot JSON métier + GZIP |
| :--- | :--- | :--- |
| **Taille transférée** | Plusieurs Mo (inclut `openfoodfacts_taxonomy`) | **20 à 50 Ko** compressé |
| **Redémarrage requis** | Oui (`exitProcess(0)`) | **Non** (transaction Room + `LiveData`) |
| **Compatibilité inter-versions APK** | Exige exactement la même `DATABASE_VERSION` | Tolérant (champs optionnels, `protocolVersion`) |
| **Support du delta retour (v1.2)** | Impossible | **Natif** |

> ℹ️ La table `openfoodfacts_taxonomy` n'est **pas** transférée car elle est déjà identique dans l'APK de chaque téléphone. Les photos locales (`imageUri`) ne sont pas transférées en v1.1 pour garder une synchro quasi instantanée.

### Exemple de payload `SYNC_SNAPSHOT` (v1.1)

```json
{
  "protocolVersion": 1,
  "type": "SYNC_SNAPSHOT",
  "exportedAt": 1799600400000,
  "sourceDevice": "Téléphone Maître",
  "locations": [
    { "id": 1, "name": "Frigo", "parentId": null, "type": "INGREDIENT" },
    { "id": 3, "name": "Surgélateur", "parentId": null, "type": "INGREDIENT" },
    { "id": 10, "name": "Tiroir 1 - Légumes", "parentId": 3, "type": "INGREDIENT" }
  ],
  "ingredients": [
    {
      "id": 12,
      "name": "Haricots verts du jardin",
      "quantity": 4.0,
      "unit": "sachets",
      "category": "Potager",
      "locationId": 10,
      "stockPolicy": "GARDEN",
      "minThreshold": 0.0,
      "packSize": 1.0,
      "expirationDate": 1785542400000,
      "supplementalInfo": null,
      "description": null
    }
  ],
  "recipes": [],
  "recipeIngredients": []
}
```

### Exemple de payload `PURCHASE_DELTA` (v1.2)

```json
{
  "protocolVersion": 1,
  "type": "PURCHASE_DELTA",
  "createdAt": 1799604000000,
  "sourceDevice": "Bruno",
  "items": [
    { "ingredientName": "Lait demi-écrémé", "quantityAdded": 6.0, "unit": "l" },
    { "ingredientName": "Beurre", "quantityAdded": 250.0, "unit": "g" }
  ]
}
```

---

## 5. Dépendances & permissions Android (API 26 – 35)

### Dépendance Gradle (`gradle/libs.versions.toml` & `app/build.gradle.kts`)
- `com.google.android.gms:play-services-nearby` *(vérifier la dernière version stable au moment de l'implémentation)*.

### Permissions `AndroidManifest.xml` (selon la version Android)

| Version Android | Permissions requises | Remarque |
| :--- | :--- | :--- |
| **Android 8 – 11** (API 26–30) | `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` | Borner `BLUETOOTH` / `BLUETOOTH_ADMIN` avec `android:maxSdkVersion="30"` |
| **Android 12** (API 31) | `BLUETOOTH_ADVERTISE`, `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `ACCESS_FINE_LOCATION` | Demande runtime requise à l'ouverture de l'écran Sync |
| **Android 13+** (API 33–35) | `BLUETOOTH_ADVERTISE`, `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT`, `NEARBY_WIFI_DEVICES` | `ACCESS_FINE_LOCATION` non requis si `neverForLocation` est déclaré sur `BLUETOOTH_SCAN` et `NEARBY_WIFI_DEVICES` |

> ⚠️ Les permissions ne doivent être demandées **qu'au moment où l'utilisateur ouvre l'écran de synchronisation** (jamais au premier lancement de l'application).

---

## 6. Architecture logicielle proposée (alignée sur ChefInventory)

Pour rester 100 % testable en unitaires (JVM / Robolectric) sans dépendre de matériel Bluetooth en CI :

```text
app/src/main/java/com/chefinventory/app/
├── sync/
│   ├── DeviceSyncRole.kt              # Enum MASTER / SLAVE + stockage SharedPreferences
│   ├── SyncModels.kt                  # Data classes SyncSnapshot, PurchaseDelta, SyncPayloadType
│   ├── SyncSerializer.kt              # Sérialisation/désérialisation JSON + GZIP (tests pure JVM)
│   ├── DatabaseSyncManager.kt         # Export snapshot & import @Transaction Room (tests Robolectric)
│   ├── NearbySyncTransport.kt         # Interface découplée (startAdvertising, startDiscovery, send, stop)
│   └── GoogleNearbySyncTransport.kt   # Implémentation Google Nearby ConnectionsClient
└── ui/
    ├── viewmodel/SyncViewModel.kt     # Machine à états (Idle, Searching, ConfirmCode, Transferring, Success, Error)
    └── actvity/SyncActivity.kt        # UI simple : choix rôle (protégé), bouton Partager / Recevoir, code 4 chiffres
```

### Garanties d'intégrité & garde-fous
1. **Protection de rôle stricte** :
   - Sur un appareil en mode `MASTER`, l'action « Recevoir un snapshot complet » est **désactivée** (impossible d'écraser le Maître par erreur).
   - Changer un appareil de `MASTER` à `SLAVE` exige une boîte de confirmation explicite.
2. **Import atomique sur l'Esclave** :
   - Le JSON est entièrement reçu, décompressé, parsé et validé (`protocolVersion` supportée, listes non corrompues) **avant** toute modification en base.
   - Le remplacement des tables (`locations`, `ingredients`, `recipes`, `recipe_ingredients`) s'exécute dans un unique `database.withTransaction { ... }` : en cas d'erreur, rollback complet et zéro perte.
3. **Sauvegarde de sécurité avant premier import** *(optionnel)* : conserver le dernier snapshot reçu dans le cache interne de l'Esclave.

---

## 7. Plan d'implémentation progressif (v1.1 puis v1.2)

### Jalons v1.1 (Aller : Maître ➔ Esclave)
1. **Étape 1 — Modèles & sérialisation (`SyncModels`, `SyncSerializer`)** + tests unitaires pure JVM (round-trip complet JSON + GZIP, gestion JSON corrompu / version inconnue).
2. **Étape 2 — Export & import transactionnel Room (`DatabaseSyncManager`)** + tests unitaires Robolectric (intégrité des IDs `parentId` des tiroirs, `locationId` des ingrédients, conservation de `openfoodfacts_taxonomy`, rollback sur erreur).
3. **Étape 3 — Transport Nearby (`NearbySyncTransport`, `GoogleNearbySyncTransport`) & `SyncViewModel`** + tests unitaires avec un `FakeNearbySyncTransport` (vérification de toute la machine à états et du blocage `MASTER` contre un snapshot entrant).
4. **Étape 4 — UI `SyncActivity` + permissions Android 12–15 + entrée dans le menu / `BackupActivity`** + test réel sur vos 2 smartphones.

### Jalons v1.2 (Retour : Esclave ➔ Maître par Delta)
5. **Étape 5 — Table locale `pending_purchase_deltas`** (migration Room propre `N -> N+1` + test de migration) alimentée quand un Esclave coche un article en liste de courses.
6. **Étape 6 — Envoi du `PURCHASE_DELTA` vers le Maître** avec écran de revue et validation manuelle avant application sur le stock du Maître.
