# Journal des versions

## 1.4.0 — 14 décembre 2026

- Dans le lecteur, balayez le centre du disque vers la gauche ou la droite pour changer de titre. Retirer Impulsion des applications récentes arrête la musique.
- Le [tutoriel Android illustré](docs/Impulsion-Music-Tuto-Android.pdf) explique l’installation, les autorisations, Google Play Protect, les gestes, la Galaxy Watch et Android Auto. Le QR code ouvre l’APK ARM64 stable.

- Les contrôleurs multimédias Android peuvent changer de morceau, mettre en pause et reprendre la file active, y compris si Android omet le nom de l’émetteur. Ce cas ne donne aucun droit de parcourir la bibliothèque.
- Android Auto peut demander les titres, favoris, playlists et albums locaux. La sélection conserve l’ordre de la liste et les identifiants de lecture du téléphone. Aucun compte, permission supplémentaire ou service réseau nécessaire.

## 1.3.3 — 12 décembre 2026

- Dans **Importer → Partager une playlist Spotify ou Deezer**, retrouvez les étapes propres à Deezer, le partage direct, le copier-coller et la méthode avec Chrome.
- Le [guide Deezer](docs/PLAYLIST_DEEZER.md) explique aussi les liens courts, les playlists privées et la limite de 2 000 entrées.

## 1.3.2 — 12 décembre 2026

- Dans **Importer**, ouvrez **Partager une playlist Spotify** pour voir le partage direct, la copie du lien et la solution avec Chrome en version ordinateur. Le lien reste dans le champ quand vous fermez l’aide.
- [Guide pas à pas](docs/PLAYLIST_SPOTIFY.md) pour distinguer playlist, artiste et morceau et comprendre les limites des listes privées ou longues.
- Cette version réunit aussi les correctifs locaux des versions 1.3.0 et 1.3.1.

## 1.3.1 — 12 décembre 2026 · locale

- L’importeur reconnaît les fiches artistes Spotify, dont les liens français `/intl-fr/artist/…`, et les fiches artistes Deezer. Il présente les titres populaires du catalogue public en conservant les artistes crédités sur chaque morceau.
- Les pages Spotify et Deezer non reconnues proposent les types de liens acceptés. Les véritables erreurs de protection DRM sont expliquées en français.
- Sur petit écran, les formats audio passent à la ligne pour garder le bouton FLAC lisible.

### Vérifications de la 1.3.1

- 105 tests unitaires réussis dans chaque variante. Lint remonte 0 erreur et 9 avertissements en debug comme en release.
- Sur Samsung sous Android 17, deux tests ciblés en stockage isolé ont vérifié le lien artiste Spotify réel et le refus explicite d’une page non prise en charge. La fiche a fourni 10 titres avec artistes et durées sans démarrage du moteur audio.
- Sur émulateur Android 16 à pages de 16 Kio, la suite complète compte 48 tests réussis. L’APK release a présenté 10 titres pour la fiche Spotify et 10 pour une fiche Deezer. À 360 dp de largeur, FLAC est entièrement visible sur une seconde ligne. Ces essais portent sur l’analyse des fiches, sans transfert audio.
- Les trois APK locaux ont conservé la signature de la 1.3.0. Les contrôles d’alignement portent sur 154 fichiers natifs ARM64 et 156 x86_64.

## 1.3.0 — 12 décembre 2026 · locale

- Les modifications audio vérifient la piste, la durée et les octets avant et après écriture. Une copie de secours est conservée jusqu’à la mise à jour de la bibliothèque.
- La sauvegarde v2 valide le contenu avant l’écriture et vérifie le document enregistré. Elle ajoute les corrections de métadonnées et le tri. La v1 reste lisible.
- La recherche de doublons et de sources vérifie mieux l’artiste, la version et la durée. Une copie visible reste disponible quand son autre dossier est masqué.
- Les métadonnées et les pochettes utilisent la connexion autorisée. Désactiver la recherche automatique annule les tâches automatiques.
- Les téléchargements interrompus peuvent être relancés sur demande. Une panne de l’index ISRC après publication ne lance plus une autre copie.
- Une commande média Android 11 sans identité d’émetteur est ignorée. FFmpeg passe en 8.1.2 sur les deux architectures 64 bits.
- [Résultats et limites](docs/VALIDATION_1.3.0.md).


## 1.2.1 — 12 décembre 2026

- Le moteur de téléchargement (yt-dlp, Python, FFmpeg) ne démarre plus à chaque lancement de l’application : afficher sa version lit seulement la préférence enregistrée. Il démarre à la première analyse, au premier téléchargement, à la première modification de fichier ou à une mise à jour.

## 1.2.0 — 12 décembre 2026

- APK publiés en variante release : non débogables, réduits par R8 (55 Mo au lieu de 68 pour arm64), signés avec la même clé que la 1.0 et la 1.1, donc installables par-dessus sans perte de données.
- Métadonnées musicales accessibles : section Paramètres → Métadonnées musicales, et « Modifier les informations affichées » / « Changer la pochette » dans le menu d’un titre. La recherche automatique, si elle est activée, part après une actualisation.
- Empreinte rapide des fichiers (taille, premier et dernier Mio) : au premier scan et après une modification, un fichier n’est plus lu en entier, mais 2 Mio au plus. Migration Room 5 → 6 sans réécrire d’empreinte. Les identités, favoris, playlists, sauvegardes antérieures et doublons restent reconnus grâce au SHA-256 complet conservé.
- Sécurité réseau : mise à jour de yt-dlp seulement à la demande et vérifiée par sa somme SHA-256 publiée ; liens `https://` uniquement ; un lien partagé n’est plus analysé sans accord ; réponses des catalogues limitées en taille ; cookies et stockage de la vue Spotify effacés après usage ; journaux FFmpeg et yt-dlp absents des versions publiées.
- Fiabilité : file de téléchargement et index ISRC écrits de façon atomique ; annulation de la recherche de sources.
- Dépendances mises à jour (Compose, Room 2.8.5, Media3 1.11.1, WorkManager 2.12, coroutines 1.11…), licences réinventoriées.
- Nouveaux tests Android : réécriture et restauration des fichiers, file de téléchargement, écran d’import, métadonnées, empreinte rapide et migration.

## 1.1.0 — 11 décembre 2026

- Outils de fichiers repris d’AudioForge, dans le menu d’un titre : modification du titre, de l’artiste, de l’album et de la pochette directement dans le fichier, sans réencodage, avec accord Android ; conversion en MP3, M4A, Opus ou FLAC vers Musique/Impulsion.
- L’identité d’un titre modifié par Impulsion est conservée (nouvelle empreinte adoptée), avec ses favoris, playlists, humeurs et écoutes. Aucune migration Room.
- Publication dans Musique/Impulsion regroupée pour les téléchargements et les conversions.
- Import : liste TXT/M3U de liens, playlists Spotify au-delà de 100 titres via le lecteur web public, doublons reconnus par ISRC (Deezer), jusqu’à 8 sources par titre, estimation de la taille et de l’espace libre dès 20 titres.

## 0.5.0 — 25 novembre 2026

- Import/export M3U8 avec aperçu et rapprochement manuel ; entrées indisponibles conservées.
- Exclusion réversible de dossiers, jeton MediaStore persistant et actualisation au premier plan.
- Statistiques sur 7 jours, le mois, l’année ou tout l’historique.
- Tags et pochettes intégrés aux fichiers, corrections locales des informations.
- Recherche facultative MusicBrainz/Cover Art Archive (seule fonction réseau) : nouvel essai si le service est chargé, échecs repris, pochette de l’album en repli.
- Migrations Room 3→4→5 sans perte de données.
## 0.4.1 — 24 novembre 2026

- Écran En écoute : vinyle noir, bras de lecture, progression circulaire et barre de progression.
- Vinyle animé pendant la lecture, avec arrêt en pause et respect des réglages système d’animation.
- Recherche par toucher ou glissement sur le cercle et commandes directes pour l’aléatoire, la répétition du titre et celle de la file.

## 0.4.0 — 17 novembre 2026

- Tri des titres et des favoris par titre, artiste, album, ajout récent ou durée, mémorisé entre deux lancements.
- Doublons retirés automatiquement : les fichiers identiques (même empreinte SHA-256) n’apparaissent qu’une fois et leurs favoris, playlists, humeurs et écoutes sont regroupés sur la copie gardée. Aucun fichier audio n’est effacé ; aucune migration Room.

Voir `docs/VALIDATION_0.4.md` pour les contrôles effectués et leurs limites.

## 0.3.2 — 12 novembre 2026

- Bouton Précédent ajouté au mini-lecteur, à gauche de Lecture/Pause et Suivant. Il utilise la même commande que le lecteur plein écran : redémarrer le morceau après quelques secondes, sinon revenir au précédent.

## 0.3.1 — 12 novembre 2026

- Égaliseur logiciel intégré au flux PCM Media3 à la place de l’effet du téléphone, pour contourner les coupures signalées à l’activation. Aucun changement de sortie audio lors du basculement ; profils existants conservés.
- Onglet Égaliseur entre Recherche et Playlists, dans la barre inférieure et le rail sur grand écran.
- Permission MODIFY_AUDIO_SETTINGS retirée ; aucune nouvelle dépendance.

## 0.3.0 — 10 novembre 2026

- Égaliseur corrigé : curseurs et profils l’activent, état réel et bandes de l’appareil affichés, nouvelle tentative d’attache à la lecture.
- Migration Room 2→3 : numéro de piste et de disque, artiste d’album, année et date d’ajout ; albums lus dans l’ordre, compilations regroupées.
- Minuterie de sommeil, reprise après erreur de lecture (« Réessayer », « Passer le titre »), saut dans la file, « Tout lire » et « Aléatoire ».
- Liaison manuelle confirmée et retrait des titres indisponibles ; journal de diagnostic local exportable.
- Performances : position publiée séparément, regroupements hors interface, pochettes en parallèle, actualisation sans écriture inutile, file enregistrée seulement quand elle change.
- Retour Android dans la bibliothèque, Précédent qui redémarre le titre, icônes de favoris et de playlists, pluriels, accès aux réglages Android si l’autorisation est refusée.
- Code découpé par fonctionnalité, Dependabot et workflow manuel de tests sur émulateur.

Voir `docs/VALIDATION_0.3.md` pour les contrôles effectués et leurs limites.

## 0.2.0 — 9 novembre 2026

- Refonte bleu/violet et surfaces translucides d’après la référence fournie, lecteur circulaire, navigation adaptative et collection de vinyles.
- Recherche normalisée FTS4, scan incrémental des empreintes, diagnostic des fichiers illisibles, cache de pochettes borné et repli sur l’image intégrée.
- Sauvegarde JSON complète ou de playlists seules ; import validé et fusion sans suppression des données existantes.
- Égaliseur basses/médiums/aigus et profils persistants avec signalement des capacités matérielles.
- Mix locaux Calme, Énergie, Concentration et Entraînement, classés manuellement et sauvegardés.
- Migration Room 1→2 et tests sur 10 000 titres, restauration et fichiers corrompus.
- Licence MIT, clé de production locale protégée par Windows, contrôle du certificat et scripts de compilation/récupération.

Voir `docs/VALIDATION_0.2.md` pour les contrôles effectués et leurs limites. Le propriétaire doit sauvegarder la clé de récupération avant une diffusion durable.

## 0.1.0 — 8 novembre 2026

Première version de développement de Pulse Music.

- Bibliothèque locale MediaStore avec métadonnées, pochettes, albums et artistes.
- Lecture Media3 dans un service indépendant des écrans, mini-lecteur et lecteur complet.
- File d'attente modifiable, aléatoire, répétition et restauration en pause.
- Favoris, playlists, historique et statistiques persistants avec Room.
- Recherche réactive par titre, artiste et album.
- Identités internes et conservation des références des fichiers indisponibles.
- Interface sombre en français et contrôle visuel à 130 % de taille de texte.
- Neuf tests JVM et quatre tests Android réussis localement sur émulateur Android 11 ; détails dans `docs/VALIDATION.md`.
- Documentation illustrée, inventaire des licences et workflow GitHub de compilation/tests JVM.

Cette version ne comprend pas de NAS, de streaming ou de téléchargement réseau. Les essais sur téléphone, Bluetooth et Android récent restent à effectuer. Aucune release de production n'est publiée.
