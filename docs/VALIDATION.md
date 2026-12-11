# Validation du premier lot — 8 novembre 2026

Version : **0.1.0**, APK de développement. Validation locale Windows et émulateur Android 11/API 30, `Pulse_QA`, 432 × 936 px, densité 180. Aucun téléphone physique connecté pendant cette validation.

## Résultats exécutés

| Vérification | Résultat |
| --- | --- |
| Compilation Android et APK de tests | Réussite |
| Tests unitaires JVM | 9 tests, 0 échec |
| Android Lint | 0 erreur ; avertissements non bloquants détaillés dans le rapport Gradle |
| Tests instrumentés Android via ADB | 4 tests, 0 échec |
| Inventaire des licences runtime | 92 artefacts, 0 licence manquante dans les POM et parents Maven |
| Permissions du manifeste de l'APK, contrôlées avec AAPT | Aucun accès Internet ni à l'état réseau ; audio, service de lecture, veille et permission interne AndroidX seulement |
| Inspection visuelle | Accueil et lecteur avec police à 130 %, commandes lisibles, contenu défilant, barres système et navigation corrigées |
| Reprise après arrêt forcé et réouverture | File retrouvée, position 38 827 ms, session Android en pause (`state=2`, vitesse 0) |

Les tests JVM couvrent les identités après déplacement, remplacement, doublons ambigus, identité déjà attribuée et seuils de comptabilisation d'écoute, y compris une durée inconnue.

Les tests Android vérifient la conservation réelle en base après fermeture/réouverture de Room, les favoris, les playlists et leur ordre, la disparition/réapparition de fichiers, un refus de permission sans perte de bibliothèque, la recherche littérale `%_`, les événements d'écoute sans double comptage et la sauvegarde du lecteur. Le test Compose parcourt recherche, création, renommage, annulation et confirmation de suppression de playlist, paramètres et Retour.

Le test audio crée un vrai fichier WAV dans MediaStore, le découvre par `LocalMusicSource`, le lit avec ExoPlayer via MediaSession, exerce la progression, l'aléatoire, la répétition et la file, puis vérifie que la position avance pendant que l'écran est verrouillé. Les fichiers de test ne sont pas livrés avec l'application. Un second WAV synthétique a servi au contrôle visuel et à la vérification de reprise ; aucune musique personnelle n'a été utilisée.

Le test de recherche a d'abord révélé un échappement SQLite incorrect. L'utilisation explicite de `ESCAPE '!'` et l'échappement des caractères réservés ont corrigé ce défaut ; la suite Android repasse intégralement. Les corrections visuelles portent sur le contraste des icônes système et le libellé de navigation à texte agrandi.

## Commandes et preuves locales

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build.ps1
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/test-device.ps1 -Serial emulator-5556
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/audit-licenses.ps1
```

La dernière reconstruction du manifeste a également exécuté `lintDebug`, `assembleDebug` et `assembleDebugAndroidTest`, puis les quatre tests Android sur cet APK final. Les neuf tests JVM avaient réussi sur le même code Kotlin avant ce dernier changement de permission.

Le lanceur UTP de `connectedDebugAndroidTest` n'a pas renvoyé de résultats dans cet environnement. Il ne compte pas comme une validation réussie. Les APK de tests ont été installés avec ADB et exécutés directement par `AndroidJUnitRunner` ; le runner a renvoyé **OK (4 tests)**. `scripts/test-device.ps1` contrôle ce résultat, plutôt que le seul code de sortie ADB.

Rapports et captures locaux, exclus de Git :

- `app/build/reports/tests/testDebugUnitTest/index.html`.
- `app/build/reports/lint-results-debug.html`.
- `output/qa/instrumentation.txt`.
- `output/qa/home-font130.png`, `output/qa/player-font130.png`, `output/qa/restart-paused.png`.
- Logs de compilation et d'exécution dans `.tools/`.

## APK livré

`output/apk/Pulse-Music-0.1.0-debug.apk`

SHA-256 : `3768E3F44EB11E8DB879C10199790A74B7B45FC9819EE4766B1BFACB673FC4B5`

Également disponible au chemin Gradle standard : `app/build/outputs/apk/debug/app-debug.apk`. Signature de débogage locale ; une distribution de production nécessite une stratégie de signature pérenne distincte.

## Vérifications restantes

- Téléphone physique : Bluetooth, casque filaire, appels entrants, qualité sonore et comportement du constructeur en économie d'énergie.
- Android 13+ et Android 15/16 : permissions audio, restrictions de service/focus et comportements système propres à ces versions. Le code compile contre l'API 36, mais l'exécution actuelle a été vérifiée sur API 30.
- Grande collection réelle, performances du calcul d'empreinte et de la recherche, métadonnées et pochettes variées, fichiers endommagés de plusieurs formats.
- Tablettes, lecteurs d'écran et autres tailles d'accessibilité ; le contrôle à 130 % sur téléphone n'est pas une certification d'accessibilité complète.
- Évolution NAS/OpenSubsonic et téléchargements : non implémentés, conformément au périmètre local de cette première version.
