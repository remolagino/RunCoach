# Fitbit Run Coach

Application Android native (Kotlin + Jetpack Compose) de coaching de course à pied fractionnée en français, conçue pour fonctionner avec un bracelet **Fitbit Charge 6**.

## Fonctionnalités

- **Programmes et séances structurées** en 3 étapes chronologiques :
  1. **Début** : marche d'échauffement
  2. **Alternance** : `N ×` course (durée en secondes **ou** distance en mètres via GPS) / marche active
  3. **Fin de séance** : marche calme (auto-complétée pour atteindre la durée minimale configurée, 30 min par défaut)
- **Fréquence cardiaque en direct (BLE)** : connexion Bluetooth Low Energy au Fitbit Charge 6 pour lire les BPM en temps réel et suivre les zones cardiaques, avec simulateur de fréquence cardiaque intégré pour les tests.
- **Coaching vocal (TTS) & vibrations montre** :
  - Annonces vocales en français avec réglage de la vitesse (90 % – 130 %, par pas de 5 %), amplification `LoudnessEnhancer` et bouton de test en direct.
  - Notifications Android relayées vers le Fitbit Charge 6 pour les vibrations au poignet lors des changements de phase et alertes de zone.
  - Rappel vocal et notification en fin de séance pour arrêter le suivi d'exercice natif sur la montre.
- **Coaching écran éteint** : service de premier plan (`WorkoutForegroundService`) combinant BLE, GPS, vibrations et `WakeLock`.
- **Interface OLED sombre** : thème contrasté avec chiffres tabulaires pour les BPM et chronomètres.

## Architecture du projet

```text
app/src/main/java/com/fitbitruncoach/
├── MainActivity.kt
├── model/
│   ├── AppRepository.kt           # Persistance et gestion des programmes/réglages
│   ├── HeartRateZones.kt          # Calcul et seuils des zones cardiaques
│   └── WorkoutModels.kt           # Modèles de programmes, séances et intervalles
├── service/
│   ├── BleHeartRateManager.kt     # Scan et réception BLE Heart Rate (Fitbit Charge 6)
│   ├── CoachAlertManager.kt       # Synthèse vocale (TTS), boost audio et notifications
│   └── WorkoutForegroundService.kt# Service de premier plan (chronomètre, GPS, BLE)
└── ui/
    ├── CoachTheme.kt              # Palette OLED sombre et typographie
    ├── PlanSummaryComponents.kt   # Composants de résumé des séances
    ├── PlansScreen.kt             # Onglet Programmes et liste des séances
    ├── SettingsScreen.kt          # Onglet Réglages (voix, zones FC, préférences)
    ├── SplashScreen.kt            # Écran de démarrage
    └── WorkoutScreen.kt           # Onglet Séance en direct, BLE et simulateur FC
```

## Prérequis techniques

- **Android** : `minSdk = 26` (Android 8.0), `targetSdk = 35` (Android 15)
- **Toolchain** : JDK 17, Android Gradle Plugin 8.5.2, Kotlin 2.0.21, Jetpack Compose (BOM 2024.10.01)
- **Permissions utilisées** :
  - `BLUETOOTH_SCAN`, `BLUETOOTH_CONNECT` (réception FC en BLE)
  - `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` (intervalles de course basés sur la distance GPS)
  - `POST_NOTIFICATIONS`, `VIBRATE` (alertes et relais vers la montre)
  - `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `FOREGROUND_SERVICE_LOCATION`, `WAKE_LOCK`

## Compilation

```bash
./gradlew assembleDebug
```

Pour générer un APK release :

```bash
./gradlew assembleRelease
```

## Conventions

Voir [AGENTS.md](AGENTS.md) pour les règles de terminologie, de coaching et de livraison du projet.
