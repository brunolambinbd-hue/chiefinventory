# Stratégie de nommage des fichiers de tests — Activities (`ChefInventory`)

## 1. Constat sur l'existant

Le projet compte actuellement **389 fichiers** dans `app/src/test` et **12 fichiers** dans `app/src/androidTest`.  
Pour les Activities, plusieurs conventions coexistent historiquement :

- `src/test/.../ui/actvity/` : `MainActivitySummaryTest`, `BackupActivityUiTest`, `BarcodeScannerActivityTest`, `EditIngredientDefaultsTest`, `EditIngredientBarcode20CasesTest`, `*TypeBTest`, etc.
- `src/androidTest/` : mélange de dossiers hérités (`java/com/example/chiefinventory/java_ui/MainActivityTest.kt`, `.../ui/actvity/SetupInventoryActivityEndUserTest.kt`) et du nouveau dossier aligné (`java/com/chefinventory/app/testing/`).

Dès qu'une Activity possède 2 à 4 fichiers de tests (logique pure, UI Robolectric, instrumenté Espresso, Robot), l'absence de suffixe normé rend le tri dans Android Studio et le filtrage Gradle difficiles.

---

## 2. Règle d'or : un préfixe strict + un suffixe de couche

> **Toujours commencer le nom du fichier par le nom complet de l'Activity** (`<ActivityName>`), suivi d'un sous-domaine optionnel puis d'un **suffixe normalisé** indiquant la couche d'exécution.

```text
<ActivityName>[<SousDomaine>]<TypeDeTest>.kt
```

**Bénéfices immédiats :**
1. **Tri alphabétique naturel** : tous les tests d'une même Activity apparaissent regroupés ensemble dans l'arborescence IDE.
2. **Filtrage Gradle trivial** :
   - Tous les tests locaux d'une Activity : `--tests "*EditIngredientActivity*"`
   - Uniquement la logique pure : `--tests "*LogicTest"`
   - Uniquement les tests UI Robolectric : `--tests "*UiTest"`
   - Uniquement les tests instrumentés : `"-Pandroid.testInstrumentationRunnerArguments.class=com.chefinventory.app.ui.actvity.EditIngredientActivityInstrumentedTest"`

---

## 3. Taxonomie des suffixes (4 rôles clairs)

| Couche | Source set | Exécution | Pattern de nommage | Quand l'utiliser |
|---|---|---|---|---|
| **1. Logique pure** | `src/test` | JVM (rapide, 0 UI) | `<ActivityName>[<Domaine>]LogicTest.kt` | Fonctions pures du `companion object` ou helpers extraits (formatage, calculs, validations, mapping, pluriels/localisation FR-EN). |
| **2. Câblage UI local** | `src/test` | Robolectric (JVM) | `<ActivityName>[<Domaine>]UiTest.kt` | Inflation XML, observers LiveData, clics boutons/menus/drawer, `nextStartedActivity`, états vides/erreurs, dialogues. |
| **3. Instrumenté écran** | `src/androidTest` | Émulateur / Appareil (Espresso + Room réel) | `<ActivityName>InstrumentedTest.kt` | **Minimum vital** : vrai Room SQLite (`InMemoryDatabaseRule`), rendu réel, scroll `RecyclerView`, clavier/IME, `scenario.recreate()`, accessibilité. |
| **4. Support & E2E** | `src/androidTest` | Émulateur / Appareil | `<ActivityName>Robot.kt`<br>`<Parcours>E2eTest.kt` | Classes *Robot Pattern* réutilisables + **4 à 6 parcours critiques multi-Activities** de bout en bout. |

> **Règle de découpage d'un fichier :**  
> Commencer par **1 fichier par couche** (`<ActivityName>LogicTest.kt`, `<ActivityName>UiTest.kt`, `<ActivityName>InstrumentedTest.kt`).  
> N'introduire un `<Domaine>` (ex. `Form`, `Navigation`, `Scan`, `Filter`) que lorsqu'un fichier dépasse ~400–500 lignes (ex. `EditIngredientActivity`, `EditRecipeActivity`, `OpenFoodFactsProductDetailActivity`).

---

## 4. Arborescence cible (miroir strict de `src/main`)

```text
app/src/
├── main/java/com/chefinventory/app/ui/actvity/
│   ├── MainActivity.kt
│   ├── IngredientListActivity.kt
│   └── EditIngredientActivity.kt
│
├── test/java/com/chefinventory/app/ui/actvity/
│   ├── MainActivityLogicTest.kt
│   ├── MainActivityUiTest.kt
│   ├── IngredientListActivityLogicTest.kt
│   ├── IngredientListActivityUiTest.kt
│   ├── EditIngredientActivityDefaultsLogicTest.kt
│   ├── EditIngredientActivityBarcodeLogicTest.kt
│   ├── EditIngredientActivityFormUiTest.kt
│   └── EditIngredientActivityScanUiTest.kt
│
└── androidTest/java/com/chefinventory/app/
    ├── testing/                              # Socle transverse (InMemoryDatabaseRule, EspressoWaitUtils, ScreenRobot)
    ├── ui/actvity/                           # Tests instrumentés ciblés par écran
    │   ├── MainActivityInstrumentedTest.kt
    │   ├── IngredientListActivityInstrumentedTest.kt
    │   ├── EditIngredientActivityInstrumentedTest.kt
    │   └── robot/
    │       ├── MainActivityRobot.kt
    │       ├── IngredientListRobot.kt
    │       └── EditIngredientRobot.kt
    └── e2e/                                  # Parcours critiques multi-Activities (4–6 max)
        ├── PantryToShoppingE2eTest.kt
        └── RecipeMatchToShoppingE2eTest.kt
```

> Tous les **nouveaux** tests instrumentés doivent être créés sous `app/src/androidTest/java/com/chefinventory/app/` (en miroir de `src/main`) et non plus dans l'ancien répertoire `app/src/androidTest/java/com/example/chiefinventory/`.

---

## 5. Convention de nommage des méthodes de test

```kotlin
@Test
@CoveredRequirement("4.5.1.2") // optionnel si lié à une exigence de traçabilité
fun <actionOuMethode>_<condition>_<resultatAttendu>()
```

---

## 6. Règle de transition (zéro big-bang)

1. **Ne pas renommer en masse** les 389 fichiers de tests existants.
2. **Appliquer strictement** cette convention à **tout nouveau fichier** créé à partir de maintenant.
3. **Aligner opportunément** uniquement lorsqu'on retravaille une Activity précise.

---

## 7. Commandes PowerShell de référence

```powershell
# Tous les tests locaux (Logic + Ui) d'une Activity
./gradlew :app:testDebugUnitTest --tests "*MainActivity*"

# Uniquement les tests de logique pure
./gradlew :app:testDebugUnitTest --tests "*LogicTest"

# Uniquement les tests UI Robolectric
./gradlew :app:testDebugUnitTest --tests "*UiTest"

# Un test instrumenté précis (guillemets obligatoires sous PowerShell)
./gradlew :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.class=com.chefinventory.app.ui.actvity.MainActivityInstrumentedTest"

# Tous les tests instrumentés d'écrans (package ui.actvity)
./gradlew :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.package=com.chefinventory.app.ui.actvity"

# Tous les parcours E2E
./gradlew :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.package=com.chefinventory.app.e2e"
```
