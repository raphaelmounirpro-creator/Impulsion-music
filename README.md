# Impulsion Music

Application Android qui réunit **Pulse Music** (lecteur hors ligne) et **AudioForge** (récupération et conversion audio).

Gratuite, sans publicité, sans compte et sans collecte de données. La lecture fonctionne entièrement hors ligne.

**Impulsion Music 1.3.3** · [Guide Deezer](docs/PLAYLIST_DEEZER.md) · [Guide Spotify](docs/PLAYLIST_SPOTIFY.md) · [Nouveautés](CHANGELOG.md)

## En bref

- **Écouter** la musique enregistrée sur le téléphone : albums, artistes, favoris, playlists, recherche, égaliseur, minuterie, statistiques.
- **Importer** de l’audio à partir d’un lien (YouTube, SoundCloud, Bandcamp…) ou sélectionner les titres d’un artiste, d’un album ou d’une playlist Deezer ou Spotify, en MP3, M4A, Opus ou FLAC.
- **Modifier** le titre, l’artiste et la pochette d’un fichier, ou le **convertir** dans un autre format, sans réseau.

## Importer une playlist Deezer ou Spotify

Gardez votre application installée. Ouvrez la playlist et utilisez son menu de partage.

- **[Depuis Deezer](docs/PLAYLIST_DEEZER.md)**, touchez l’icône de partage de la playlist ou les trois points près de son nom, puis **Partager**.
- **[Depuis Spotify](docs/PLAYLIST_SPOTIFY.md)**, touchez les trois points en haut de la liste, puis **Partager**.

Choisissez **Impulsion Music** si elle apparaît, puis touchez **Analyser**. Sinon, choisissez **Copier le lien**, puis **Importer → Coller → Analyser** dans Impulsion Music.

Le menu d’un morceau partage uniquement ce titre. Pour la liste entière, cherchez `/playlist/` dans l’adresse complète. Les deux guides expliquent aussi comment utiliser Chrome en version ordinateur.

## Installer

Android 8.0 ou plus récent.

1. Depuis votre téléphone, téléchargez l’APK qui correspond à votre appareil :

### [⬇️ Télécharger pour téléphone (arm64-v8a)](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases/download/v1.3.3/Impulsion-Music-1.3.3-arm64-v8a.apk)

   Convient à presque tous les téléphones sortis depuis 2017. **En cas de doute, prenez celui-ci.**

   Autres versions, seulement si celle du dessus ne s’installe pas :
   - [⬇️ Ancien téléphone 32 bits (armeabi-v7a)](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases/download/v1.3.3/Impulsion-Music-1.3.3-armeabi-v7a.apk)
   - [⬇️ Émulateur PC, BlueStacks ou Android Studio (x86_64)](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases/download/v1.3.3/Impulsion-Music-1.3.3-x86_64.apk)

   Si vous utilisez déjà Impulsion Music, terminez vos imports et installez la 1.3.3 par-dessus la version précédente, sans désinstallation.

   Toutes les versions : page [Releases](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases).
2. Ouvrez le fichier téléchargé. Android demande d’autoriser l’installation depuis votre navigateur ou votre gestionnaire de fichiers : acceptez pour cette application uniquement.
3. Au premier lancement, autorisez l’accès à la musique : Impulsion en a besoin pour lister vos fichiers. Autorisez les notifications pour suivre les téléchargements.

L’application n’est pas sur le Play Store : Play Protect peut afficher un avertissement, c’est normal pour une application installée à la main. Identifiant `be.raph.impulsion` : elle s’installe à côté de Pulse Music sans la remplacer.

## Usage responsable

Impulsion Music est un outil. Vous êtes responsable de ce que vous en faites. N’importez que des contenus que vous avez le droit d’enregistrer : vos propres créations, des œuvres sous licence libre ou dans le domaine public, ou des contenus dont l’auteur autorise le téléchargement. La copie d’œuvres protégées sans autorisation peut être illégale dans votre pays, et les conditions d’utilisation de plusieurs plateformes, dont YouTube et Spotify, interdisent le téléchargement. Impulsion n’héberge et ne fournit aucun contenu.

## Fonctions

**Lecteur (Pulse Music)** : bibliothèque MediaStore, albums, artistes, favoris, playlists, humeurs, recherche sans accents, file d’attente, lecteur vinyle, égaliseur (Paramètres → Égaliseur), minuterie, statistiques, import/export M3U8, sauvegarde. Détails : [docs/README-PULSE.md](docs/README-PULSE.md).

Dans le lecteur, balaie le centre du disque vers la gauche pour passer au titre suivant, ou vers la droite pour revenir au titre précédent. Le bord du disque permet de se déplacer dans le titre en cours.

**Commandes multimédias externes**

Pour arrêter la lecture et fermer Impulsion, ouvre les applications récentes et balaie la carte Impulsion. Revenir à l’accueil ou verrouiller le téléphone laisse la musique jouer.

Wear OS, les écouteurs Bluetooth et les commandes système pilotent la même file que le lecteur d’Impulsion. Android Auto peut parcourir la file en cours. Démarrez une sélection sur le téléphone pour remplir cette file.

ExoPlayer détermine les sauts selon la position dans la file, l’ordre aléatoire et le mode de répétition. La commande « précédent » peut redémarrer le titre en cours. La variante « titre précédent » va directement au titre précédent quand il existe. La sélection directe d’un titre depuis la liste Android Auto peut recalculer l’ordre aléatoire à partir de ce titre.

Pour vérifier une télécommande, lancez une file de trois titres et essayez lecture/pause, suivant et précédent, puis recommencez au premier et au dernier titre, avec et sans répétition de la file. Dans **Paramètres → Diagnostic → Exporter le journal**, le journal local indique le type de contrôleur, les commandes disponibles et les sauts traités, sans titre de morceau, nom d’appareil ni URI.

**Métadonnées musicales** :
- **Paramètres → Métadonnées musicales** : recherche automatique après une actualisation, pochettes automatiques, Wi-Fi uniquement, « Compléter les infos manquantes », « Analyser toute la bibliothèque », propositions à accepter ou refuser, taille et vidage du cache des pochettes.
- Dans le menu **⋮** d’un titre : **Modifier les informations affichées** (titre, artiste, album, artiste de l’album, genre, année, ou retour aux valeurs du fichier) et **Changer la pochette** (image du téléphone ou recherche en ligne). Ces corrections restent dans Impulsion, sans toucher au fichier, et survivent aux actualisations.
- La recherche en ligne interroge MusicBrainz et Cover Art Archive, gratuits et sans clé. Elle n’envoie que le titre, l’artiste et l’album, et seulement si vous la lancez ou l’activez. Elle n’est jamais requise pour la lecture.

**Importer (repris d’AudioForge)**, nouvel onglet de la barre de navigation :
- Coller un lien ou utiliser **Partager → Impulsion Music** depuis YouTube, YouTube Music, SoundCloud, Bandcamp ou tout site pris en charge par yt-dlp. Un lien partagé remplit seulement le champ : l’analyse commence quand vous touchez **Analyser**. Seuls les liens `https://` sont acceptés. Les playlists et chaînes sont listées (2 000 entrées maximum).
- **Artiste Spotify ou Deezer** — Dans Importer, collez le lien de la fiche artiste et touchez **Analyser**. Impulsion présente les titres populaires fournis par la page publique Spotify ou les dix premiers titres proposés par Deezer. Cette sélection peut être incomplète. Pour une sortie précise, utilisez le lien de son album ou du titre. L’analyse seule ne télécharge aucun fichier audio.
- **Titres, albums et playlists** — Impulsion lit les catalogues publics Deezer et Spotify sans compte. Lors du téléchargement, il compare le titre, l’artiste et la durée de chaque source avec le catalogue. La tolérance est de 2 secondes avec ISRC et de 5 secondes sans ISRC. Il peut essayer jusqu’à 8 sources compatibles.
- Pour les playlists Spotify de 100 titres ou plus, Impulsion tente de récupérer la suite dans le lecteur web public, jusqu’à 5 000 titres. La lecture peut prendre plusieurs minutes et rester partielle. Si elle échoue, les 100 premiers titres restent listés.
- **Importer une liste TXT ou M3U** : un rapport texte avec un lien par ligne, ou une playlist M3U/M3U8 en UTF-8 (2 000 liens maximum). Chaque lien est analysé et ses titres sont réunis dans une seule liste. Les commentaires, les chemins locaux et les flux HLS sont ignorés.
- Les titres déjà présents sont décochés : même titre et même artiste, ou même **ISRC** qu’un fichier déjà téléchargé par Impulsion, toujours présent et de même durée (±2 s). Les ISRC proviennent de Deezer, sont écrits dans le fichier et sont conservés localement (`isrc-index.json`).
- À partir de 20 titres, Impulsion affiche la taille estimée des fichiers et l’espace libre avant de lancer le lot.
- Formats MP3, M4A (AAC), Opus et FLAC, meilleure qualité disponible. Titre, artiste et album sont écrits dans le fichier ; pochette carrée pour MP3 et M4A.
- File de téléchargement avec progression, annulation, nouvel essai, notification. Elle continue écran éteint.
- Fichiers enregistrés dans `Musique/Impulsion`, ajoutés automatiquement à la bibliothèque.
- Le moteur yt-dlp se met à jour uniquement quand vous touchez **Mettre à jour**. La nouvelle version n’est installée que si sa somme SHA-256 correspond à celle publiée par yt-dlp (`SHA2-256SUMS`) ; sinon le moteur actuel est conservé.

Téléchargez uniquement des contenus que vous avez le droit d’enregistrer.

**Outils de fichiers (repris d’AudioForge)**, dans le menu **⋮** d’un titre présent sur le téléphone :
- **Modifier titre, artiste et pochette du fichier** : MP3, FLAC, M4A, Opus, Ogg et WAV de 256 Mio maximum. L’audio est recopié sans conversion. La pochette (JPEG ou PNG) n’est modifiable qu’en MP3, M4A et FLAC. Android demande votre accord pour un fichier qu’Impulsion n’a pas créé. Le fichier modifié doit garder sa durée à ±2 s, sinon l’original est conservé. Favoris, playlists, humeurs et écoutes restent attachés au titre. Les corrections manuelles du titre, de l’artiste et de l’album (et de la pochette si elle est remplacée) sont retirées, puisque le fichier contient désormais ces valeurs. Indisponible pour le titre en cours de lecture.
- **Convertir dans un autre format** : MP3 (V0), M4A (AAC 256 kb/s), Opus (160 kb/s) ou FLAC. La copie est créée dans `Musique/Impulsion` avec les balises, et l’original n’est pas modifié.
- Tout se fait sur le téléphone avec le FFmpeg déjà intégré, sans réseau.

## Construire

```powershell
.\scripts\build.ps1
```

Le script utilise le JDK 17, le SDK Android et Gradle 8.13 déjà présents dans `Desktop\Sport\.tools`. APK produits : `app/build/outputs/apk/debug/app-<architecture>-debug.apk`.

APK publiés (non débogables, réduits par R8, signés avec la clé des versions précédentes) :

```powershell
.\scripts\build.ps1 -Tasks testReleaseUnitTest,lintRelease,assembleRelease
```

Résultat : `app/build/outputs/apk/release/app-<architecture>-release.apk`. Ne pas définir `PULSE_RELEASE_*` pour ces APK : la clé de production produirait des APK incapables de mettre à jour ceux déjà installés (voir [docs/PRODUCTION.md](docs/PRODUCTION.md)).

La première compilation de la 1.3.0 requiert `curl`, `tar` et une connexion pour récupérer les deux archives FFmpeg vérifiées. Voir [Dépendances](docs/DEPENDENCIES.md).

Pour les tests complets, utiliser un émulateur dédié. Après `.\scripts\build.ps1 -Tasks assembleDebug,assembleDebugAndroidTest`, exécuter `.\scripts\test-device.ps1 -Serial emulator-5554` en adaptant le numéro. Le paquet de test `be.raph.impulsion.qa` possède son propre stockage. Les tests MediaStore créent temporairement des fichiers dans Musique.

## Utiliser les protections de la 1.3.0

- **Modification audio** — Si le fichier change pendant la demande d’autorisation, actualisez la bibliothèque. En cas d’interruption, relancez l’application. Si elle ne peut pas identifier la cible avec certitude, cherchez la copie « (original) » dans Musique/Impulsion.
- **Sauvegarde** — Créez un nouveau document et conservez l’ancienne copie jusqu’à confirmation. Le format v2 accepte la restauration de la v1. Il inclut les corrections de texte et le tri dans l’export de bibliothèque. Les fichiers audio, images, dossiers exclus, accès Android, choix réseau et files en cours restent sur l’appareil. Le document JSON est lisible en clair et peut contenir l’historique d’écoute. Gardez-le en lieu sûr.
- **Wi-Fi uniquement** — Le réglage des métadonnées couvre MusicBrainz et les pochettes, y compris les recherches manuelles et les redirections. Il accepte un Wi-Fi facturé au volume. Les imports AudioForge et mises à jour du moteur lancés séparément peuvent consommer des données mobiles.
- **Interruption** — Dans Importer, demandez la reprise des tâches interrompues. Un titre peut être téléchargé de nouveau depuis le début. Une annulation volontaire le retire de la reprise.

## Vérifications du 12/12/2026 (version 1.2.0)

- 97 tests unitaires et 40 tests Android (émulateur Android 11 x86_64) réussis. Lint debug et release réussis.
- Nouveaux tests Android : réécriture d’un fichier et restauration de l’original après interruption (`FileRewriteTest`), file de téléchargement avec le vrai yt-dlp sans réseau (`DownloadQueueTest`), écran d’import (`ImportViewModelTest`), écrans des métadonnées (`MetadataTest`), migration 5 → 6 et empreinte rapide sur de vrais fichiers MediaStore (`QuickFingerprintTest`, `LibraryBackupTest`).
- Mise à jour réelle sur l’émulateur : la 1.1.0 publiée, avec un titre indexé, un favori et une playlist, a été remplacée par l’APK release 1.2.0 installé par-dessus. Pas de plantage. Le titre, le favori et la playlist sont conservés. Avec R8, le moteur démarre, la mise à jour vérifiée de yt-dlp a installé la 2026.12.06 et l’analyse d’un lien YouTube (court-métrage Blender, CC-BY) a réussi.
- Pas encore testé : la release sur un vrai téléphone ARM, Android 8–10, un téléchargement complet avec l’APK release.

## Vérifications du 11/12/2026 (import complet)

- 74 tests unitaires réussis, dont les 6 de `ImportListsTest` (liste de liens, estimation, ISRC, lecture d’une ligne Spotify). Lint et build réussis.
- Sur l’émulateur Android 11, une playlist Spotify de 150 titres a donné les 100 premiers titres et le message de repli. La WebView de l’émulateur (Chromium 83, 2020) ne peut pas exécuter le lecteur web Spotify actuel (`SyntaxError`). La lecture complète n’a donc pas pu être vérifiée : elle dépend d’une WebView à jour sur le téléphone.
- Pas encore testé sur appareil : l’import d’un fichier de liens, la détection par ISRC après un vrai téléchargement Deezer, la fenêtre d’estimation d’espace et les 8 sources.

## Vérifications du 11/12/2026 (outils de fichiers)

- 68 tests unitaires réussis, dont les 5 nouveaux de `AudioEditRulesTest`. Lint et build réussis.
- Sur l’émulateur Android 11 (x86_64) : les encodeurs libmp3lame, aac, libopus et flac sont présents dans le FFmpeg intégré. Un MP3 non créé par l’app, mis en favori, a reçu un nouveau titre : l’accord Android a été demandé, le fichier a été réécrit avec la même durée et le même identifiant interne, et le favori a été conservé. Sa conversion en Opus a été publiée dans Musique/Impulsion avec ses balises et ajoutée à la bibliothèque ; l’original n’a pas changé.
- Pas encore testé sur appareil : le choix d’une pochette, le refus de l’accord, Android 8–10 (permission de stockage et RecoverableSecurityException), un vrai téléphone ARM.

## Vérifications du 10/12/2026

- Tests unitaires (Pulse et nouveaux tests `CatalogTest`), lint et build réussis.
- Sur l’émulateur Android 11 : partage d’un lien vers l’app, analyse d’un album Deezer (14 titres), mise à jour de yt-dlp, téléchargement YouTube en MP3 (vidéo Blender sous licence CC-BY), fichier publié dans Musique/Impulsion et affiché dans la bibliothèque avec titre, artiste et pochette.
- Pas encore testé de bout en bout : le téléchargement d’un titre de catalogue Spotify/Deezer (recherche puis téléchargement), Android 8–9, un vrai téléphone.

## Limites

- ISRC : contrairement à AudioForge sous Windows, Impulsion ne lit pas les ISRC des fichiers qu’il n’a pas téléchargés. Il n’interroge pas non plus Songlink, et les titres Spotify n’ont donc pas d’ISRC : pour eux, la correspondance se fait par titre et artiste.
- La lecture complète Spotify dépend de la page publique de Spotify, qui peut changer, et d’une WebView Android à jour.
- Un fichier modifié par une autre application change d’empreinte et perd ses favoris dans Impulsion, comme avant. Seules les modifications faites par Impulsion conservent l’identité.
- Empreinte rapide (1.2) : un fichier nouveau ou modifié est reconnu par sa taille, son premier et son dernier Mio, sans être lu en entier. Deux fichiers qui ne différeraient qu’au milieu auraient la même empreinte rapide. Dans ce cas, et pour retrouver une piste créée avant la 1.2, le SHA-256 complet est calculé, une seule fois par fichier. Une actualisation complète d’une bibliothèque créée avant la 1.2 relit donc encore les fichiers concernés une fois.
- Mise à jour de yt-dlp : la somme SHA-256 vient de la même page GitHub que le fichier. Elle protège contre un téléchargement corrompu ou modifié en route, pas contre une publication compromise chez yt-dlp (pas de signature vérifiée).
- Depuis la 1.3.0, Impulsion utilise FFmpeg 8.1.2 sur arm64-v8a et x86_64. Le paquet armeabi-v7a utilise encore FFmpeg 7.1.1. N’importez que des fichiers de confiance. Voir [la provenance et les empreintes des archives natives](app/src/main/assets/licenses/FFmpeg-Impulsion.md).
- Les APK sont signés avec une clé de développement locale, pas par Google Play. Ils ne sont pas distribués sur le Play Store, ce qui n’est pas un objectif du projet.
- YouTube peut refuser les requêtes d’un appareil (« Please sign in »). Mettre à jour le moteur règle généralement ce problème.
- Licences : youtubedl-android (GPL-3.0), yt-dlp (Unlicense), FFmpeg (GPL). L’APK combiné relève donc de la GPL-3.0 (texte : [COPYING](COPYING)) ; le code Pulse Music reste sous MIT ([LICENSE](LICENSE)). Notices complètes : [docs/RUNTIME_LICENSES.md](docs/RUNTIME_LICENSES.md), aussi incluses dans l’APK (`assets/licenses/`).
