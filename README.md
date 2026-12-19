# DerpOwl Clock

Module LSPosed/Xposed pour DerpFest qui affiche une chouette à côté de l’horloge de SystemUI.

## Fonctionnalités

- Chouette chargée depuis les assets de l’APK, sans lecture de `/data/adb` ou `/data/local`.
- Ciblage de l’horloge gauche, droite, des deux ou aucune.
- Position de la chouette avant ou après l’horloge.
- Taille et rotation selon les minutes réglables.
- Marge réglable en dp pour espacer la chouette de l’horloge.
- Une couleur personnalisable pour chacune des 24 heures avec sélecteur RVB.
- Aperçu actualisé chaque seconde avec horloge factice, rotation fluide, réactions simulées, état de charge réel et réinitialisation dans l’application.
- Déplacement de l’horloge et de la chouette à gauche ou à droite de l’écran.
- Thème violet, cartes arrondies, boutons stylisés et icône dédiée.
- Sauvegarde synchrone des préférences pour éviter leur perte lors d’un redémarrage.
- Réactions désactivables individuellement :
  - augmentation du volume : la chouette se décale à gauche ou à droite ;
  - vibration : la chouette se secoue et cligne des yeux, avec un clignement toutes les secondes ;
  - charge : lorsque le téléphone est branché/en charge, la chouette grandit et affiche un éclair de couleur réglable, légèrement décalé vers la droite.
- Application instantanée des réglages dans SystemUI via un observateur de contenu.

## Compilation

Prérequis : JDK 17, Android SDK Platform 33 et Android Build Tools 34.0.0.

```bash
./gradlew assembleDebug
```

L’APK est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

## Installation

1. Installer l’APK sur le téléphone.
2. Activer **DerpOwl Clock** dans le gestionnaire LSPosed.
3. Redémarrer le téléphone.
4. Ouvrir l’application **DerpOwl Clock** pour configurer la chouette.

L’aperçu dans l’application et les réglages sur le téléphone sont appliqués instantanément.

Limitation des réactions : Android n’expose pas de diffusion pour chaque vibration d’une application. La réaction de vibration réagit aux appels `Vibrator.vibrate` de SystemUI et au passage en mode vibreur, pas aux vibrations des autres applications.

## Préférences

Les préférences sont stockées dans le stockage privé du module. SystemUI les lit via le provider en lecture seule `fr.gabi.derpowlclock.settings`. Aucune donnée sensible n’est exposée.

## Diagnostic après redémarrage

Si les réglages semblent réinitialisés, vérifie les logs du module et de son provider :

```bash
adb logcat -c
adb reboot
adb logcat -d | grep -E "DerpOwlClock|DerpOwlClockSettings"
```
