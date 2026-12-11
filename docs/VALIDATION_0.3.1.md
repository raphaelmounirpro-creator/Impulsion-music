# Validation locale 0.3.1 — 12 novembre 2026

## Correctif

L’effet `android.media.audiofx.Equalizer` est remplacé par un traitement PCM dans l’unique lecteur Media3. Cela contourne l’effet système impliqué dans la piste de diagnostic des coupures ; la cause exacte sur le téléphone concerné n’a pas été reproduite ici.

Trois filtres logiciels (basses, médiums et aigus) utilisent un état indépendant par canal. Le traitement reste dans la chaîne même lorsqu’il est désactivé : les échantillons sont alors copiés sans modification. Activer ou désactiver l’égaliseur ne recrée pas la sortie audio et ne change pas la file. Le chemin PCM 16 bits est imposé pour éviter que l’offload, le passthrough ou la sortie flottante contournent les filtres. L’état actif est publié après le traitement d’un vrai tampon, et non sur la seule réception d’une préférence.

Les profils DataStore existants sont conservés. Aucune migration Room et aucune nouvelle dépendance. La permission `MODIFY_AUDIO_SETTINGS` n’est plus nécessaire et a été retirée. Fonctionnement toujours local, hors ligne, sans compte ni service payant. NAS/OpenSubsonic reste reporté.

L’égaliseur est une destination principale entre Recherche et Playlists, dans la barre du téléphone et dans le rail sur grand écran. Les réglages gardent aussi leur accès dans les paramètres ; le mini-lecteur reste présent.

## Résultats

- 41 tests JVM réussis, exécutés directement avec JUnitCore 4.13.2 sur les classes compilées : conservation exacte du signal désactivé ou neutre, réponse des trois bandes, activations répétées, séparation stéréo, saturation bornée, taux de 8 à 96 kHz, et tests existants de bibliothèque, identité, recherche, statistiques et minuterie.
- 16 tests Android réussis sur un émulateur Android 16 / API 36 isolé : traitement effectif de tampons PCM non silencieux après 12 basculements sans reconfiguration ; vraie lecture MediaStore avec trois cycles désactivation/activation et progression de lecture ; navigation, profils, persistance, migrations, favoris, playlists, recherche sur 10 000 titres, sauvegardes et fichiers indisponibles/corrompus.
- Lint : aucune erreur, 17 avertissements concernant principalement les mises à jour de dépendances, le service média exporté et la configuration des sauvegardes. Les dépendances n’ont pas été mises à jour dans ce correctif.
- APK de développement et APK de tests compilés. Version de l’application : 0.3.1, code 4.
- Vérification finale de navigation après l’ajustement des libellés : 2 tests sur téléphone (411 dp), puis 1 test sur grand écran (1067 dp), tous réussis. Captures natives inspectées sur les deux formats, en mode sombre et avec une taille de texte de 130 %. Les libellés de la barre restent sur une ligne avec ellipse si nécessaire ; leur texte complet reste disponible aux outils d’accessibilité. Paramètres d’affichage de l’émulateur rétablis après le contrôle.

Rapports locaux ignorés par Git : `output/qa/junit.txt`, `output/qa/instrumentation.txt`, `app/build/reports/lint-results-debug.html`. Les captures natives sont dans `output/qa/`.

## Commandes et environnement

JDK 17, SDK Android 36, Gradle Wrapper 8.13. JAVA_HOME et ANDROID_HOME pointent vers les outils locaux existants ; aucun outil ou service payant ajouté.

```powershell
.\gradlew.bat "-Pandroid.overridePathCheck=true" assembleDebug assembleDebugAndroidTest lintDebug --max-workers=2 --console=plain --no-daemon
adb -s emulator-5554 install -r app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5554 install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s emulator-5554 shell am instrument -w -r be.raph.pulse.test/androidx.test.runner.AndroidJUnitRunner
```

Le lanceur `testDebugUnitTest` échoue sur cet environnement Windows avant les assertions (`GradleWorkerMain` introuvable, chemin utilisateur accentué), y compris après une tentative avec des chemins courts. Il n’est donc pas annoncé comme réussi. Les 41 mêmes tests compilés ont été exécutés avec `org.junit.runner.JUnitCore`, en passant directement le classpath des classes et des dépendances JUnit, Hamcrest, Kotlin, annotations et Coroutines ; résultat `OK (41 tests)`. Le lancement des scripts PowerShell étant désactivé, les commandes ADB ont été exécutées directement.

APK local : `output/Pulse-Music-0.3.1-debug.apk`. La préversion GitHub 0.3.1 distribue cet APK debug et son empreinte SHA-256. La signature debug locale diffère de celle du debug 0.3.0 publié (certificats vérifiés avec apksigner) ; ne pas désinstaller l’application contenant les données pour contourner un refus de signature.

SHA-256 : `fc2f1263e1dc83f59715116f4bb2f2861916a0d57abc4f9cd95e04a0a626db8c`.

## Limites

La production d’un signal non silencieux est vérifiée numériquement, et la progression du lecteur est vérifiée sur l’émulateur. Le rendu acoustique du téléphone ayant rencontré le problème, ses sorties Bluetooth/USB et ses éventuels effets système externes restent à vérifier sur ce matériel. Des gains élevés peuvent saturer le signal ; commencer avec de petits réglages. Une écoute sur appareil réel reste nécessaire avant de publier une version de production.
