# Pulse Music — règles de développement

Le cahier des charges complet `PULSE_MUSIC.md` fait autorité. Toutes ses règles de développement, de gratuité, de confidentialité et de validation s'appliquent au projet et à ses évolutions.

## Priorités permanentes

- Projet 100 % gratuit : aucun abonnement, publicité, achat intégré, API payante, quota payant, cloud imposé ou collecte de données personnelles.
- Vérifier licences et conditions des dépendances avant intégration ; documenter les notices nécessaires. Aucun service payant ajouté automatiquement.
- Android natif : Kotlin, Compose, Material 3, Media3/ExoPlayer, MediaSessionService, Room, MediaStore, Coroutines/Flow, DataStore, Navigation Compose, Gradle Kotlin DSL.
- V1 locale, utilisable entièrement hors ligne, sans compte. Seule exception réseau autorisée (décision du propriétaire, 25/11/2026) : recherche facultative de métadonnées et pochettes via MusicBrainz/Cover Art Archive, gratuits et sans clé, déclenchée par l'utilisateur ou un réglage explicite, n'envoyant que titre/artiste/album, jamais requise pour la lecture. Seconde exception (décision du propriétaire, 11/12/2026) : intégration complète des fonctions d'AudioForge, téléchargement compris (yt-dlp/FFmpeg via youtubedl-android, catalogues publics Spotify/Deezer), toujours déclenchée par l'utilisateur et jamais requise pour la lecture ; l'APK combiné relève de la GPL-3.0. NAS/OpenSubsonic ultérieurement, sans faux serveur ni données fictives.
- MVVM avec Repository, un module Android, responsabilités séparées. KISS, SOLID utile, noms explicites, fonctions ciblées, erreurs explicites, pas de code mort ni abstractions superflues.
- Identités internes stables distinctes des identifiants MediaStore et des URI. Ne jamais fusionner sur un titre seul. Conserver les références aux morceaux temporairement indisponibles.
- Service audio indépendant des écrans, une seule instance du lecteur et une seule source de vérité. Navigation sans interruption audio, focus audio et commandes système gérés.
- Room avec schémas exportés et migrations explicites. Pas de migration destructive normale. Favoris, playlists et état de reprise persistants.
- Permissions minimales par version Android ; jamais MANAGE_EXTERNAL_STORAGE. Ne pas journaliser les secrets. Protéger les futurs identifiants NAS.
- Interface sombre suivant la palette du cahier des charges, commandes tactiles accessibles, texte agrandi, animations sobres respectant les préférences système.
- Développer dans l'ordre : fondations, bibliothèque réelle, lecture, gestion musicale, statistiques, finitions. Compiler et tester à chaque grande étape, corriger avant de continuer.
- Tester persistance, favoris, playlists, identités, indisponibilité, recherche, écoute et file. Vérifier sur Android si disponible. Ne jamais annoncer un test non exécuté ou une fonction non opérationnelle.
- Préserver les données et fonctionnalités existantes. Documenter les limites, commandes, permissions, tests, APK et prochaines étapes NAS dans le README.
- Git : changements cohérents, commits explicites, aucun secret ou fichier généré inutile. Aucun envoi ni publication sans demande.

## Gestion adaptative de l'effort

Employer le niveau minimal fiable : faible pour les tâches locales simples, Medium pour plusieurs fichiers, High pour architecture, sécurité, logique complexe ou bugs difficiles. XHigh/Max seulement si nécessaire. Réduire ensuite l'effort. Exécuter les tests pertinents et vérifier les régressions avant de terminer.
