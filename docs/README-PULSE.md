# Pulse Music

## [Télécharger l’APK Android 0.5.2 — préversion debug](https://github.com/raphaelmounirpro-creator/Lecteur-Audio-/releases/download/v0.5.2/Pulse-Music-0.5.2-debug.apk)

La 0.5.2 permet de supprimer définitivement un fichier audio depuis le menu du morceau. Pulse Music conserve les favoris, les playlists et l’historique d’écoute. L’APK utilise la même signature debug que la 0.5.1.

[Notes de la 0.5.2](https://github.com/raphaelmounirpro-creator/Lecteur-Audio-/releases/tag/v0.5.2) · [Empreinte SHA-256](https://github.com/raphaelmounirpro-creator/Lecteur-Audio-/releases/download/v0.5.2/SHA256SUMS-0.5.2.txt)

**Android 8.0 minimum · Préversion de test · environ 15 Mo.** Le dépôt reste privé : connectez-vous à un compte GitHub autorisé pour télécharger les fichiers.

**Nouveau en 0.5.0** : import/export M3U8, exclusion réversible de dossiers, actualisation automatique de la bibliothèque, statistiques par période et recherche facultative de pochettes et d’informations via MusicBrainz (seule fonction qui utilise Internet, désactivable ; la lecture reste hors ligne).

**Nouveau en 0.4.1** : vinyle à sillons fins avec bras de lecture, progression circulaire interactive et commandes directes pour répéter le titre ou la file.

**Nouveau en 0.4.0** : tri des titres (titre, artiste, album, ajout récent, durée) et retrait automatique des doublons identiques, sans effacer aucun fichier. Comprend l’égaliseur logiciel de la 0.3.1 et le bouton Précédent du mini-lecteur de la 0.3.2. Voir [la validation 0.4.0](docs/VALIDATION_0.4.md).

La 0.5.0 a la même signature que les APK debug 0.4.1, 0.4.0, 0.3.2 et 0.3.1 publiés. La mise à jour directe conserve les données.

**Attention : la signature de la 0.5.0 diffère de celle des APK 0.3.0 et plus anciens. Android refuse une mise à jour directe depuis ces versions. Exportez d’abord une sauvegarde (Paramètres → Tout sauvegarder) et vérifiez le fichier, puis désinstallez, installez la 0.5.0 et importez la sauvegarde. Ne désinstallez jamais l’application contenant vos données avant d’avoir cette sauvegarde.** Cette version n’est pas non plus une mise à jour directe des APK signés pour la production. Voir [les précautions de changement de signature](docs/PRODUCTION.md).

[Notes et fichiers de la version 0.5.0](https://github.com/raphaelmounirpro-creator/Lecteur-Audio-/releases/tag/v0.5.0) · [Empreinte SHA-256](https://github.com/raphaelmounirpro-creator/Lecteur-Audio-/releases/download/v0.5.0/SHA256SUMS-0.5.0.txt)

Cette préversion fournit un APK debug.

**Nouveau en 0.3.2** : bouton Précédent dans le mini-lecteur, à gauche de Lecture/Pause et Suivant.

**Nouveau en 0.3.1** : égaliseur logiciel et accès entre Recherche et Playlists. Voir [les vérifications et limites du correctif](docs/VALIDATION_0.3.1.md). L’écoute sur le téléphone ayant rencontré les coupures reste à confirmer.

**Nouveau en 0.3.0** : égaliseur corrigé, albums dans l’ordre des pistes, minuterie de sommeil, reprise après erreur de lecture, liaison des titres indisponibles et application plus fluide. Voir le [journal des versions](CHANGELOG.md).

Pulse Music lit et organise les fichiers musicaux du téléphone, entièrement hors ligne. Aucun compte, abonnement, achat intégré, publicité, collecte ou service externe obligatoire. L’application ne fournit pas de catalogue musical. Elle demande l’accès Internet uniquement pour la recherche facultative MusicBrainz/Cover Art Archive.

## Interface et fonctions

L’interface bleu nuit/violet reprend la direction visuelle fournie par l’utilisateur : surfaces translucides, lecteur circulaire et collection d’albums en vinyles numériques. Elle utilise les vraies métadonnées et pochettes de la bibliothèque, sans faux artistes ou recommandations inventées.

<table>
  <tr><td><img src="docs/images/v02-collection.png" alt="Collection de vinyles Pulse Music" width="260"></td><td><img src="docs/images/v02-player.png" alt="Lecteur circulaire Pulse Music" width="260"></td></tr>
</table>

Captures natives avec fichiers de test : [égaliseur](docs/images/v02-equalizer.png), [paysage](docs/images/v02-landscape.png) et [grand écran](docs/images/v02-tablet.png). Aucun morceau de démonstration n’est embarqué dans l’APK.

- Bibliothèque locale : titres, albums, artistes, favoris, playlists et recherche avec accents normalisés. Albums lus dans l’ordre des disques et des pistes ; une compilation avec artiste d’album reste un seul album. « Tout lire » et « Aléatoire » sur chaque sélection.
- Tri des titres et des favoris par titre, artiste, album, ajout récent ou durée (bouton **Trier** de la bibliothèque) ; le choix est mémorisé. « Tout lire » suit l’ordre choisi.
- Doublons retirés automatiquement : un fichier identique à un autre n’apparaît qu’une fois, et ses favoris, playlists, humeurs et écoutes sont regroupés. Aucun fichier n’est effacé (voir ci-dessous).
- Media3/ExoPlayer dans un service indépendant : lecture, pause, précédent (redémarre d’abord le titre), suivant, progression, aléatoire, répétition, file modifiable (toucher un titre le lit), notification et commandes système.
- Dans « En écoute », touchez ou faites glisser le curseur sur le bord du vinyle pour changer de position. Le disque tourne pendant la lecture et respecte le réglage système des animations.
- Activez « Aléatoire » et « Boucler la file » ensemble pour rejouer la file dans son ordre mélangé. « Boucler le titre » répète le morceau en cours.
- Minuterie de sommeil : 15, 30, 45 ou 60 minutes, ou fin du titre ; appliquée par le service, même écran verrouillé.
- En cas d’erreur de lecture, « Réessayer » ou « Passer le titre », sans toucher aux favoris ni aux playlists.
- Reprise de la file et de la position en pause, sans lecture automatique à l’ouverture.
- Égaliseur logiciel basses/médiums/aigus de −12 à +12 dB avec profils nommés, accessible entre Recherche et Playlists dans la barre ou le rail de navigation. Le traitement PCM intégré à Media3 remplace l’effet système susceptible de couper le son sur certains téléphones. Son activation ne recrée pas la sortie audio. Déplacer un curseur ou appliquer un profil l’active ; l’état affiché confirme le passage effectif des données audio dans le traitement. Filtres basses à 250 Hz, médiums à 1 kHz et aigus à 4 kHz, adaptés aux faibles taux d’échantillonnage. Un gain élevé peut saturer le son ; les profils existants sont conservés.
- Mix Calme, Énergie, Concentration et Entraînement : classez vos morceaux depuis leur menu d’actions, puis choisissez une humeur à l’accueil. Ce classement est manuel, local et modifiable ; il n’utilise aucune API d’IA.
- Collection interactive : touchez un vinyle pour ouvrir l’album et lancer ses titres.
- Historique, temps réellement joué et classements persistants.
- Navigation par rail sur grand écran et lecteur en deux colonnes en paysage/tablette. Libellés d’accessibilité, curseurs natifs ajustables et contenu défilant avec grands caractères.

## Utilisation

1. Installer l’APK debug pour mettre à jour une ancienne installation debug.
2. Copier les fichiers musicaux sur le téléphone et laisser Android les indexer.
3. Autoriser l’accès audio et choisir **Actualiser la musique**.
4. Toucher un titre ; son menu permet l’ajout à une playlist, à la file ou à un mix d’humeur.
5. Ouvrir **Paramètres → Égaliseur et profils audio** pour régler le son pendant une lecture.
6. Dans le lecteur, **Minuterie** arrête la lecture après la durée choisie.

Le mini-lecteur reste accessible pendant la navigation. L’interface n’a pas besoin d’authentification.

## Bibliothèque et grandes collections

Le scan utilise MediaStore hors du thread principal. L’identité interne UUID reste distincte de l’identifiant MediaStore, de la source et de l’URI de lecture. Un index FTS4 normalisé permet de rechercher « ecole » pour « École » et « coeur » pour « Cœur ». Les mots sont recherchés par préfixes, combinés entre eux ; les 500 premiers résultats sont affichés pour les requêtes larges. Les requêtes de ponctuation utilisent une recherche littérale avec échappement.

Le rapprochement des identités est indexé par empreinte plutôt qu’une comparaison de chaque titre avec tous les autres. Le scan réutilise les empreintes si taille, date de modification et génération MediaStore disponible sont inchangées. **Analyse complète** relit tous les fichiers : elle reste nécessaire si un contenu a été remplacé sans changement observable de ces métadonnées. Modifier les tags intégrés ou réencoder un fichier change son empreinte ; la conservation de son identité n’est alors pas garantie.

Les fichiers nouveaux ou modifiés sont sondés avec MediaExtractor avant indexation. Les fichiers illisibles sont signalés dans Paramètres, sans supprimer leurs anciens favoris ou références de playlist. Une corruption située plus loin dans un flux peut n’être détectée qu’à la lecture et être remontée par Media3. La progression « titres analysés / total » s’affiche pendant le calcul des empreintes.

Au retour dans l’application, l’analyse est sautée si Android (11 et plus) indique qu’aucun média n’a changé. Une analyse n’écrit que les lignes réellement modifiées : sans changement, la bibliothèque n’est pas rechargée.

**Titres indisponibles** : ils sont retirés des listes principales et regroupés dans Bibliothèque → Indisponibles, avec leurs favoris et playlists. Depuis le menu d’un titre, **Relier à un fichier présent** propose uniquement les fichiers de même titre, même artiste et durée proche (±2 s), puis demande confirmation avant de transférer favoris, playlists, humeurs et écoutes. **Retirer** (unitaire ou depuis Paramètres) supprime ces références dans Pulse Music, jamais un fichier audio. Exportez une sauvegarde avant un retrait groupé.

**Suppression d’un fichier audio** — Ouvrez le menu **⋮** d’un morceau disponible, choisissez **Supprimer du téléphone**, vérifiez le chemin affiché et confirmez. Android 11 et versions ultérieures affichent leur propre demande de confirmation. Android 10 peut demander un accord pour le fichier, et Android 8 et 9 peuvent demander l’autorisation d’écriture sur le stockage partagé. Après l’effacement définitif, le fichier quitte la file de lecture et le morceau passe dans **Indisponibles** avec ses favoris, playlists, humeurs et écoutes. Si une copie identique existe encore, elle prend le relais dans la bibliothèque.

**Doublons** : deux fichiers de même empreinte SHA-256 (contenu identique à l’octet près, par exemple une copie « titre (1).mp3 ») sont un seul morceau. À chaque analyse, Pulse Music garde la copie la plus anciennement ajoutée au téléphone (puis l’identifiant MediaStore le plus bas, pour un choix stable) et masque les autres dans la bibliothèque, les albums, les artistes, la recherche et les mix. Leurs favoris, entrées de playlist, humeurs et écoutes passent sur la copie gardée ; une playlist qui contenait les deux copies n’en garde qu’une. Si le fichier gardé disparaît, ses données passent automatiquement sur une copie identique encore présente, sans passer par Indisponibles. Paramètres → Bibliothèque indique le nombre de doublons retirés. Le masquage des doublons conserve les fichiers sur le téléphone. Deux fichiers qui partagent seulement le titre, l’artiste ou la durée (un MP3 et un FLAC, une version live, des tags modifiés) ne sont **jamais** considérés comme doublons.

Les pochettes sont chargées en parallèle hors du thread principal (`loadThumbnail` sur Android 10+), échantillonnées à 512 px maximum et mises en cache en mémoire (16 Mo). Les images intégrées au fichier servent de repli. Les fichiers audio ne sont jamais effacés par l’application.

## Bibliothèque et playlists M3U8

En premier plan, Pulse Music actualise la bibliothèque après les changements signalés par Android. À partir d’Android 11, un jeton MediaStore persistant permet de sauter l’analyse quand les volumes et leur contenu n’ont pas changé depuis la dernière analyse réussie. Les empreintes restent calculées séquentiellement. **Analyse complète**, dans Paramètres, reste disponible pour les modifications que MediaStore ne signale pas.

**Paramètres → Bibliothèque → Dossiers à exclure** masque un dossier et ses sous-dossiers de la collection, de la recherche et de l’accueil. Les fichiers, les favoris enregistrés, les playlists, la file actuelle et l’historique sont conservés. Les exclusions sont des préférences locales liées aux chemins de l’appareil.

Dans **Playlists**, importez un M3U8 UTF-8 (jusqu’à 2 Mo et 5 000 entrées). L’aperçu montre les fichiers reconnus par leur chemin et permet de choisir manuellement parmi les candidats incertains. Les entrées sans fichier confirmé restent indisponibles dans la playlist. Vous pouvez les relier depuis Bibliothèque → Indisponibles lorsque le fichier devient visible. Une playlist conserve une seule entrée par titre déjà associé. L’export M3U8 conserve l’ordre et inclut les chemins des fichiers lorsqu’ils sont connus. Ce fichier peut révéler l’organisation de votre stockage. Sélectionnez sa destination avec le sélecteur Android.

Dans **Statistiques**, choisissez les 7 derniers jours, le mois en cours, l’année en cours ou tout l’historique. Une écoute apparaît dans la période où elle a commencé, selon l’heure locale de l’appareil. Les [mesures de validation](docs/ROADMAP.md#mesures-sur-émulateur-android-11) détaillent le temps de contrôle et les requêtes par date.

## Sauvegardes et restauration

Dans **Paramètres → Sauvegardes locales** :

- **Exporter les playlists** : listes, ordre et métadonnées d’identification des morceaux associés.
- **Tout sauvegarder** : playlists, favoris, humeurs, écoutes, préférence de reprise et égaliseur/profils.
- **Importer une sauvegarde** : sélectionner un JSON Pulse Music et confirmer sa fusion.

La destination est choisie avec le sélecteur de documents Android, sans accès général aux fichiers ni cloud imposé. Le JSON ne contient pas les fichiers audio, les droits d’accès aux URI ou la file de lecture courante. Il peut contenir votre historique musical et les chemins des entrées M3U8 indisponibles : conservez-le dans un emplacement adapté.

L’import valide le format, les tailles et les références avant d’écrire. Les données Room sont fusionnées dans une transaction, sans supprimer les playlists actuelles. Un second import ne duplique pas les favoris, liens de playlist ou événements. Les titres sont rapprochés prudemment par identité/empreinte ; les nouveaux titres restent indisponibles jusqu’au prochain scan. Les noms et ordres déjà présents sont conservés ; les éléments manquants sont ajoutés à la suite. Les profils audio sont fusionnés par identifiant, avec une limite de 50 profils.

Limite : 32 Mo par fichier de sauvegarde pour borner la mémoire. Les réglages DataStore sont enregistrés après la transaction Room ; en cas d’erreur de stockage à ce stade, les données musicales peuvent déjà avoir été fusionnées. La restauration est répétable. Une désinstallation efface les données internes : **exporter avant de désinstaller**.

## Compilation et installation

Prérequis gratuits : JDK 17, SDK Android avec plateforme 36 et Build Tools 35, Android Studio ou outils en ligne de commande. Android 8.0/API 26 minimum. Internet sert au téléchargement des dépendances de compilation, jamais au fonctionnement de l’APK.

```bash
git clone https://github.com/raphaelmounirpro-creator/Lecteur-Audio-.git
cd Lecteur-Audio-
```

Ouvrir le dossier dans Android Studio, choisir JDK 17 et synchroniser Gradle. Pour la ligne de commande, définir JAVA_HOME et ANDROID_HOME, ou renseigner sdk.dir dans un local.properties non versionné.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/test-device.ps1 -Serial emulator-5556
```

Sur Linux/macOS : `bash ./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest`. Adapter le numéro de série à `adb devices`. Le script ADB contrôle le résultat du runner, au-delà du seul code de sortie, et conserve le rapport dans `output/qa/instrumentation.txt`.

Sur le PC de développement, `scripts/build.ps1` peut réutiliser les outils Android existants. L’option PowerShell ExecutionPolicy Bypass ne s’applique qu’au processus lancé.

APK debug : `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

La variante release active la réduction de code et de ressources et exige les secrets de signature locaux : voir [PRODUCTION.md](docs/PRODUCTION.md). **Une release signée avec une autre clé ne peut pas mettre à jour directement une installation debug.** Sauvegarder avant toute désinstallation.

## Architecture et données

Un module `app`, MVVM avec Repository. `core/model` définit les contrats et règles (recherche, identités, numérotation, liaison) ; `data/source` interroge MediaStore ; `data/database` contient Room et ses migrations ; `data/backup` gère le JSON portable ; `data/diagnostics` tient le journal local. `playback` possède l’unique lecteur, l’égaliseur de session et la minuterie. `feature/*` regroupe un écran par fonctionnalité (accueil, bibliothèque, recherche, playlists, lecteur, statistiques, paramètres) ; `MusicViewModel` et `SettingsViewModel` séparent la musique des réglages. DataStore conserve les préférences et profils.

Le schéma Room 2 ajoute l’index de recherche, les métadonnées de scan et les humeurs. Le schéma 3 ajoute numéro de piste et de disque, artiste d’album, année et date d’ajout ; ces valeurs sont remplies à la prochaine analyse, sans recalculer les empreintes. Les migrations 1→2 et 2→3 préservent les données. Le schéma 4 ajoute le chemin des titres, le jeton MediaStore et un index sur la date des écoutes. La migration 3→4 préserve les données et la première analyse complète les chemins connus. Les schémas sont exportés dans `app/schemas`. Aucune migration destructive de secours.

Une écoute compte une seule fois après 30 secondes réellement jouées, ou la moitié de la durée pour un titre plus court. Les pauses et déplacements dans le morceau n’ajoutent pas de temps. La file est enregistrée quand elle change ; l’index et la position toutes les 10 secondes pendant la lecture, ainsi qu’à la pause, au changement de titre et à l’arrêt. Une fermeture brutale peut perdre jusqu’à 10 secondes de position.

## Permissions et confidentialité

Accès audio selon Android : READ_MEDIA_AUDIO à partir d’Android 13, READ_EXTERNAL_STORAGE jusqu’à Android 12L. Service audio au premier plan et verrou de veille. L’égaliseur logiciel ne demande aucune permission supplémentaire. Aucun accès général aux fichiers, réseau, contacts, localisation ou microphone. Sauvegardes cloud automatiques désactivées ; l’export reste une action choisie par l’utilisateur. Si l’autorisation audio a été refusée définitivement, un bouton ouvre les réglages Android de l’application.

**Journal de diagnostic** (Paramètres → Diagnostic) : heure, zone et type des erreurs techniques, limité à 64 Ko, dans le stockage privé de l’application. Il ne contient ni titre, ni nom de fichier, ni chemin, ni message d’erreur. Il ne quitte le téléphone que si vous l’exportez ; l’export ajoute la version de l’application, la version d’Android et le modèle de l’appareil.

## Validation et évolutions

Voir [la validation 0.4.0](docs/VALIDATION_0.4.md), [la validation 0.3.1](docs/VALIDATION_0.3.1.md), [la validation 0.3.0](docs/VALIDATION_0.3.md), [la validation 0.2.0](docs/VALIDATION_0.2.md), [la validation initiale](docs/VALIDATION.md), [la feuille de route](docs/ROADMAP.md) et [les pistes d’amélioration](docs/AMELIORATIONS.md).

Le workflow [Android CI](.github/workflows/android.yml) exécute les tests JVM, Lint et la compilation des APK debug et de tests sur GitHub. Le workflow [Tests Android sur émulateur](.github/workflows/android-device.yml) exécute les tests instrumentés ; il se lance **manuellement** (onglet Actions) car, sur un dépôt privé, il consomme le quota gratuit de minutes. Aucun workflow ne publie d’APK ni de clé. Dependabot propose chaque semaine les mises à jour Gradle et chaque mois celles des actions, sous forme de pull requests à vérifier (licences, gratuité, tests) avant fusion. Un résultat local ne vaut pas confirmation d’une CI distante.

Le NAS/OpenSubsonic, le streaming et les téléchargements sont **reportés**. L’architecture résout déjà une ressource de lecture par source, sans serveur fictif. Le fonctionnement local restera autonome et gratuit.

## Licences

Code du projet : [MIT](LICENSE). Bibliothèques : [inventaire des licences](docs/RUNTIME_LICENSES.md) et [dépendances](docs/DEPENDENCIES.md). Aucun SDK commercial payant, publicité ou API à crédits. Les textes MIT, Apache et protobuf BSD sont embarqués dans l’APK.
