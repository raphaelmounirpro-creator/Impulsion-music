# Pulse Music — Correction et amélioration des métadonnées musicales

## 1. Anomalies constatées

Sur BlueStacks, Pulse Music détecte et lit les fichiers musicaux, mais la récupération des titres et des pochettes ne fonctionne pas correctement. La recherche par titre, artiste et album reste à vérifier.

Auditer le code existant, reproduire les anomalies et identifier leur cause avant de proposer une correction.

## 2. Contraintes techniques

- Conserver Kotlin, Jetpack Compose, Media3 et Room.
- Garder une architecture simple, maintenable et évolutive vers un NAS. Appliquer les principes KISS et Clean Code.
- Utiliser des solutions gratuites pour un usage personnel, sans abonnement ni API payante obligatoire.
- Conserver le design et les fonctionnalités existantes.
- La V1 actuelle est définie comme hors ligne et sans réseau dans [AGENTS.md](../AGENTS.md). L’enrichissement en ligne décrit ci-dessous constitue une évolution facultative. Son intégration implique d’aligner les règles du projet sur ce périmètre tout en garantissant la lecture et la recherche locales hors ligne.

## 3. Extraction locale des métadonnées

Utiliser MediaStore et MediaMetadataRetriever pour récupérer le titre, l’artiste, l’album, l’artiste de l’album, le genre, l’année, le numéro de piste, la durée et la pochette intégrée.

Prendre en charge les tags ID3 et les commentaires Vorbis dans les formats compatibles. Rechercher aussi les pochettes dans le dossier du fichier audio, sous les noms `cover.jpg`, `folder.jpg`, `front.jpg` et leurs variantes PNG.

## 4. Enrichissement en ligne

- Rechercher les informations manquantes avec MusicBrainz et les pochettes avec Cover Art Archive.
- Prévoir Chromaprint et AcoustID pour identifier les morceaux dont le nom est inconnu. Calculer l’empreinte sur l’appareil et transmettre uniquement les données nécessaires à la requête. Garder les fichiers audio complets sur l’appareil.
- Vérifier les conditions d’utilisation, les modalités d’identification du client et les limites de requêtes avant l’intégration.
- Demander une validation quand le résultat est incertain. Préserver les métadonnées valides et les corrections manuelles.

## 5. Interface utilisateur

Ajouter une rubrique **Métadonnées musicales** dans les paramètres avec les commandes suivantes.

- Activer la recherche automatique des métadonnées.
- Activer le téléchargement automatique des pochettes.
- Limiter les recherches au Wi-Fi.
- Scanner toute la bibliothèque ou compléter uniquement les informations manquantes.
- Corriger manuellement les informations et rechercher une autre pochette.
- Vider le cache des pochettes.

Afficher la progression du scan, le nombre de morceaux identifiés et les échecs. Permettre également de modifier les informations depuis le menu contextuel d’un morceau.

## 6. Performances et conservation des données

- Exécuter les analyses en arrière-plan avec les coroutines et utiliser WorkManager lorsque nécessaire. Préserver la fluidité de l’interface et la continuité de la lecture.
- Stocker les résultats dans Room et les retrouver après redémarrage.
- Utiliser Coil pour charger les images et limiter la taille du cache. Éviter les requêtes Internet répétitives.
- Garantir la lecture musicale sans connexion.
- Préserver les identifiants des morceaux, les favoris, les playlists et les statistiques.
- Conserver les fichiers audio originaux. Toute modification d’un fichier demande une autorisation explicite.

## 7. Recherche dans la bibliothèque

Vérifier et corriger la recherche instantanée par titre, artiste, album, genre et nom du fichier. La recherche doit ignorer les accents et la casse.

## 8. Tests obligatoires

| Situation | Vérification attendue |
| --- | --- |
| MP3 avec métadonnées complètes | Informations et pochette récupérées. |
| MP3 sans métadonnées | Fichier lisible et retrouvable par son nom. |
| FLAC avec pochette intégrée | Tags compatibles et pochette affichés. |
| Morceau sans pochette | Pochette de dossier utilisée si disponible. L’interface gère aussi l’absence de toute pochette. |
| Morceau au nom de fichier incorrect | Les tags valides priment. La recherche par nom de fichier reste possible. |
| Morceau inconnu | Identification facultative et confirmation des résultats incertains. |
| Plusieurs albums du même artiste | Albums distincts et recherchables. |
| Plusieurs morceaux portant le même titre | Les identités et les données utilisateur restent distinctes. |
| Absence d’Internet | Lecture, recherche et extraction locales disponibles. |
| Service distant indisponible | Erreur explicite et données locales préservées. |
| Bibliothèque de 1 000 morceaux | Progression visible et interface réactive pendant le scan. |
| Redémarrage | Métadonnées, corrections, favoris, playlists et statistiques conservés. |
| BlueStacks et téléphone Android | Vérifier l’indexation, les pochettes, la recherche et la lecture sur les deux environnements. |

## 9. Livraison

- Corriger les anomalies reproduites lors de l’audit.
- Ajouter les tests automatisés nécessaires et vérifier les régressions.
- Mettre à jour le README et AGENTS.md.
- Compiler un nouvel APK debug et fournir son chemin exact.
- Fournir un rapport indiquant les tests exécutés, les résultats obtenus et les limites restantes.
