---
description: Guardrails, terminology, visual identity, and APK delivery rules for FitbitRunCoach.
---

# FitbitRunCoach — Project Rules

## Terminology & Language
- All user-facing text, TTS prompts, and watch notifications are in **French**.
- Always use the term **« séance » / « séances »** — never « palier » / « paliers ».

## Workout Structure & Coaching Rules
- Every session follows the chronological 3-step order:
  1. **Début** : Marche (échauffement)
  2. **Alternance** : `N ×` Course (temps en secondes **ou** distance en mètres via GPS) / Marche active (temps)
  3. **Fin de séance** : Marche calme (auto-complétée pour atteindre la durée minimale, 30 min par défaut)
- At session completion, include a vocal and watch reminder to stop the native exercise tracking on the Fitbit Charge 6.
- Voice speed slider stays within **90 % – 130 %** (step 5 %), with `LoudnessEnhancer` boost and live test button.

## UI & Visual Style
- Keep the bold OLED dark theme (`CoachPalette`), tabular numerals for BPM/timers, and clean vector icons/badges (**no emojis** in UI or notifications).
- In the Programme tab, tapping a program card activates it without opening details; only the **« Voir les séances »** button opens the session list.
- In WorkoutScreen, keep the BLE panel auto-collapsing once connected with live BPM, and keep the HR simulator slider directly underneath the Heart Rate card.

## Build & Delivery
- Increment `versionCode` and `versionName` in `app/build.gradle.kts` before every APK build.
- Update the existing Google Drive APK in-place (`FILE_ID`: `1RSYBDDQPuga5_ctDsd17m66sAsCPaNNe`) using `--mime-type "application/vnd.android.package-archive"`.
