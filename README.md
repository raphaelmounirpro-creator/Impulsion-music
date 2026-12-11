# Impulsion Music

Application Android qui réunit **Pulse Music** (lecteur hors ligne) et **AudioForge** (récupération et conversion audio).

Gratuite, sans publicité, sans compte et sans collecte de données. La lecture fonctionne entièrement hors ligne.

## En bref

- **Écouter** la musique enregistrée sur le téléphone : albums, artistes, favoris, playlists, recherche, égaliseur, minuterie, statistiques.
- **Importer** de l’audio à partir d’un lien (YouTube, SoundCloud, Bandcamp…) ou d’une playlist Deezer ou Spotify, en MP3, M4A, Opus ou FLAC.
- **Modifier** le titre, l’artiste et la pochette d’un fichier, ou le **convertir** dans un autre format, sans réseau.

## Installer

Android 8.0 ou plus récent.

1. Depuis votre téléphone, téléchargez l’APK qui correspond à votre appareil :

### [⬇️ Télécharger pour téléphone (arm64-v8a, 47 Mo)](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases/download/v1.0.0/Impulsion-Music-1.0.0-arm64-v8a-debug.apk)

   Convient à presque tous les téléphones sortis depuis 2017. **En cas de doute, prenez celui-ci.**

   Autres versions, seulement si celle du dessus ne s’installe pas :
   - [⬇️ Ancien téléphone 32 bits (armeabi-v7a, 45 Mo)](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases/download/v1.0.0/Impulsion-Music-1.0.0-armeabi-v7a-debug.apk)
   - [⬇️ Émulateur PC : BlueStacks, Android Studio (x86_64, 49 Mo)](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases/download/v1.0.0/Impulsion-Music-1.0.0-x86_64-debug.apk)

   Toutes les versions : page [Releases](https://github.com/raphaelmounirpro-creator/Impulsion-music/releases).
2. Ouvrez le fichier téléchargé. Android demande d’autoriser l’installation depuis votre navigateur ou votre gestionnaire de fichiers : acceptez pour cette application uniquement.
3. Au premier lancement, autorisez l’accès à la musique : Impulsion en a besoin pour lister vos fichiers. Autorisez les notifications pour suivre les téléchargements.

L’application n’est pas sur le Play Store : Play Protect peut afficher un avertissement, c’est normal pour une application installée à la main. Identifiant `be.raph.impulsion` : elle s’installe à côté de Pulse Music sans la remplacer.

## Usage responsable

Impulsion Music est un outil. Vous êtes responsable de ce que vous en faites. N’importez que des contenus que vous avez le droit d’enregistrer : vos propres créations, des œuvres sous licence libre ou dans le domaine public, ou des contenus dont l’auteur autorise le téléchargement. La copie d’œuvres protégées sans autorisation peut être illégale dans votre pays, et les conditions d’utilisation de plusieurs plateformes, dont YouTube et Spotify, interdisent le téléchargement. Impulsion n’héberge et ne fournit aucun contenu.

## Fonctions

**Lecteur (Pulse Music, inchangé)** : bibliothèque MediaStore, albums, artistes, favoris, playlists, humeurs, recherche sans accents, file d’attente, lecteur vinyle, égaliseur (Paramètres → Égaliseur), minuterie, statistiques, import/export M3U8, sauvegarde, MusicBrainz facultatif. Détails : [docs/README-PULSE.md](docs/README-PULSE.md).

**Importer (repris d’AudioForge)**, nouvel onglet de la barre de navigation :
- Coller un lien ou utiliser **Partager → Impulsion Music** depuis YouTube, YouTube Music, SoundCloud, Bandcamp ou tout site pris en charge par yt-dlp. Les playlists et chaînes sont listées (2 000 entrées maximum).
- Titres, albums et playlists **Deezer** (API publique, 2 000 titres maximum) et **Spotify**, sans compte. Pour chaque titre, Impulsion cherche une source, vérifie titre, artiste et durée (±20 s, préférence aux chaînes officielles et « - Topic », rejet des live, covers, remix…) et essaie jusqu’à 8 sources.
- Playlists Spotify de plus de 100 titres : comme AudioForge, Impulsion lit la liste complète (5 000 titres maximum) dans le lecteur web public Spotify, ouvert dans une vue cachée, sans compte. La lecture peut prendre plusieurs minutes. Si elle échoue, les 100 premiers titres restent listés.
- **Importer une liste TXT ou M3U** : un rapport texte avec un lien par ligne, ou une playlist M3U/M3U8 en UTF-8 (2 000 liens maximum). Chaque lien est analysé et ses titres sont réunis dans une seule liste. Les commentaires, les chemins locaux et les flux HLS sont ignorés.
- Les titres déjà présents sont décochés : même titre et même artiste, ou même **ISRC** qu’un fichier déjà téléchargé par Impulsion, toujours présent et de même durée (±2 s). Les ISRC proviennent de Deezer, sont écrits dans le fichier et sont conservés localement (`isrc-index.json`).
- À partir de 20 titres, Impulsion affiche la taille estimée des fichiers et l’espace libre avant de lancer le lot.
- Formats MP3, M4A (AAC), Opus et FLAC, meilleure qualité disponible. Titre, artiste et album sont écrits dans le fichier ; pochette carrée pour MP3 et M4A.
- File de téléchargement avec progression, annulation, nouvel essai, notification. Elle continue écran éteint.
- Fichiers enregistrés dans `Musique/Impulsion`, ajoutés automatiquement à la bibliothèque.
- Le moteur yt-dlp se met à jour automatiquement une fois par jour au premier usage, ou avec **Mettre à jour**.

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
- YouTube peut refuser les requêtes d’un appareil (« Please sign in »). Mettre à jour le moteur règle généralement ce problème.
- Licences : youtubedl-android (GPL-3.0), yt-dlp (Unlicense), FFmpeg (GPL). L’APK combiné relève donc de la GPL-3.0 (texte : [COPYING](COPYING)) ; le code Pulse Music reste sous MIT ([LICENSE](LICENSE)). Notices complètes : [docs/RUNTIME_LICENSES.md](docs/RUNTIME_LICENSES.md), aussi incluses dans l’APK (`assets/licenses/`).
