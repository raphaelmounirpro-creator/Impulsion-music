# Impulsion Music 1.3.0 · validation locale du 12 décembre 2026

L’APK arm64-v8a signé est installé sur le Samsung SM-S921B. Le paquet `be.raph.impulsion` (code 5) cohabite avec `be.raph.pulse`. Aucune publication GitHub. Les numéros ci-dessous correspondent aux APK locaux issus du code de travail basé sur `1553915`.

## Résultats

| Environnement | Contrôle | Résultat |
|---|---|---|
| JVM | Tests métier, dont doublons, versions live, autorisation réseau, redirection de pochette et durées invalides | 102/102 en debug et 102/102 en release. Mêmes cas, aucun ignoré. |
| Android Lint | Debug et release | 0 erreur, 9 avertissements par variante. Ils concernent Gradle, des dépendances, le service exporté et les règles de sauvegarde Android. |
| Samsung, Android 17, API 37, ARM64, pages de 4 Kio | Paquet de test isolé, sans accès global à la musique | 26/26. Une conversion multiformat, cinq réécritures et récupérations, huit cas de bibliothèque et sauvegarde, trois de téléchargement, neuf d’import. |
| Même Samsung, APK release signé | Installation, démarrage à froid et vérification du processus | Version 1.3.0 ouverte au premier plan. Pas d’entrée de plantage pour ce processus. Les deux paquets de test ont été retirés. |
| Émulateur Android 11, API 30, x86_64 | Suite instrumentée complète | 46/46, dont lecture Media3, persistance, migrations, tests MediaStore et navigation. |
| Même émulateur, release | Mise à jour 1.2.1 vers 1.3.0 sans désinstallation | Sept titres visibles. La commande ADB défectueuse ne fait plus tomber le lecteur. Les boutons de notification répondent. |
| Émulateur Android 16, API 36, x86_64, pages de 16 Kio | Premier démarrage du moteur, conversions, récupération, file, import et lecture Media3 écran éteint | 19/19. `getconf PAGE_SIZE` renvoie `16384`. FFmpeg et le moteur yt-dlp se lancent tous deux. |
| Même émulateur, release | Lecture d’un WAV de silence de 100 s, commandes ADB pause, lecture, pause | États 3 → 2 → 3 → 2. Processus inchangé, aucune entrée de plantage pour ce processus. |
| APK 64 bits | Contrôle de chaque segment ELF de type `PT_LOAD`, archives extraites incluses | 154 fichiers ARM64 et 156 x86_64 compatibles avec l’alignement de 16 Kio. |

Les tests Android sur téléphone et émulateur se recoupent. Les fichiers de test sont générés sur place. Les tests de conversion utilisent quatre secondes de silence et comparent l’empreinte de l’original après conversion et réécriture en MP3, AAC/M4A, Opus et FLAC. La commande `ffmpeg -version` a renvoyé `n8.1.2-21-gce3c09c10` sur les deux architectures 64 bits.

## Suivi de l’[audit 1.2.1](../AUDIT_AMELIORATIONS.md)

| Réf. | Correctif | Limite ou prochaine vérification |
|---|---|---|
| A1 | Avant écriture, comparaison de l’identité en base, du chemin et du contenu. Contrôle de la piste audio, de la durée et du SHA-256. Secours privé conservé jusqu’à la mise à jour Room. Au redémarrage, la récupération précède le scan. | Changement concurrent, fichier vide, cible absente et arrêt simulé avant adoption testés. Si le contenu diffère, l’original est publié à côté. Restent à simuler un disque plein et une coupure matérielle. |
| A2 | Une empreinte rapide commune ne suffit plus à masquer deux fichiers. Les imports exigent un artiste principal, un titre et une durée compatibles. Un ancien nom de fichier seul ne prouve plus l’ISRC. | Le filtrage strict peut refuser une vraie correspondance dont les crédits sont incomplets. Une URL choisie directement reste possible. L’index ISRC utilise une empreinte rapide, sans reconnaissance acoustique. |
| A3 | Contrôle du transport à chaque connexion MusicBrainz ou Cover Art Archive. Connexion liée au réseau choisi. L’arrêt automatique et les exclusions sont relus en cours de tâche. | Les bascules réseau sont simulées, sans modifier la connexion du téléphone. Le réglage des métadonnées ne régit pas les téléchargements AudioForge. |
| A4 | L’analyse précédente ne peut plus effacer le résultat de la suivante. La progression disparaît avant la fin de l’analyse. | Échec sur un lien local et remplacement après annulation testés. |
| A5 | File écrite avant le travail réseau. L’expiration conserve les tâches interrompues, la reprise est manuelle. Annulation revérifiée avant publication. Une erreur de l’index secondaire ne relance plus un titre publié. | Tests avec une adresse de bouclage et simulation de l’interruption. Ni téléchargement public complet ni expiration réelle après plusieurs heures. La reprise peut recommencer le transfert. Une coupure entre publication Android et écriture de la file reste à tester. |
| A6 | Export v2 validé avant ouverture de la destination, contrôle par relecture et empreinte, restauration v1, corrections et tri. | Fusion répétée et rejet de données incohérentes testés. Document JSON en clair, limite de 32 Mio. Le fournisseur de documents ne garantit pas une écriture atomique. Conserver la sauvegarde précédente. |
| B1 | Contournement local du [défaut Media3](https://github.com/androidx/media/issues/3214) dans la méthode de bouton multimédia de Media3 1.11.1. Seule l’erreur d’identité vide est interceptée. Aucun contrôleur inconnu n’est autorisé. | Sur Android 11 pendant la lecture, `cmd media_session dispatch pause` puis `play` sont ignorées avec le même processus vivant. La notification passe de lecture à pause, reprise puis pause, états 3 → 2 → 3 → 2. Retester et retirer le contournement lors d’une mise à jour Media3. Casque physique non testé. |
| B2 | [FFmpeg et FFprobe 8.1.2 sur 64 bits](../app/src/main/assets/licenses/FFmpeg-Impulsion.md). Le démarrage de l’application ne décompresse pas le moteur. | Le paquet 32 bits conserve FFmpeg 7.1.1. Ne pas le présenter comme mis à jour. Android 8 à 10 et les appareils ARM à pages de 16 Kio restent à tester. |

## Reproduire les vérifications

Depuis la racine du dépôt sous PowerShell, après mise en cache des dépendances et archives natives, utiliser un émulateur de test pour la suite complète.

```powershell
.\scripts\build.ps1 -Tasks testDebugUnitTest,assembleDebug,assembleDebugAndroidTest,testReleaseUnitTest,assembleRelease,lintDebug,lintRelease,dependencyInventory,'--offline'
.\scripts\test-device.ps1 -Serial emulator-5554
java scripts/CheckNativeAlignment.java app/build/outputs/apk/release/app-arm64-v8a-release.apk app/build/outputs/apk/release/app-x86_64-release.apk
```

Le numéro de l’émulateur dépend de la session. Pour vérifier les pages mémoire, utiliser `adb -s emulator-5554 shell getconf PAGE_SIZE` et suivre le [guide Android](https://developer.android.com/guide/practices/page-sizes).

## APK locaux

Les trois signatures ont été vérifiées par `apksigner`. Empreinte SHA-256 du certificat historique `e8de99cd466a9959faa1d6f95a1f828110bb058049e4c5cead6cbdff96e1062e`.

| Architecture | Octets | SHA-256 de l’APK |
|---|---:|---|
| arm64-v8a | 43 088 327 | `afae7682bae25b4bbe537fba646271f88c658597658560c5859d85ce56ad9b42` |
| armeabi-v7a | 50 518 635 | `bc338114d216638d8832a1adb91f5dd52b7920a385112853f09708320f958e8d` |
| x86_64 | 46 198 947 | `eb8b2bfb879f019d01f336f3d60ac4978ee6e1fd246fb2baad5a6d516b76e2f9` |

Avant diffusion, relier les APK au commit final, archiver les sources correspondantes des composants natifs et vérifier les notices de chaque bibliothèque incluse. Aucune sauvegarde externe de la clé de signature n’a été contrôlée.
