# Validation Pulse Music 0.3.0 — 10 novembre 2026

Rapport des contrôles locaux de la version 0.3.0 (debug et candidate signée pour la production). Les changements sont décrits dans [AMELIORATIONS.md](AMELIORATIONS.md) et les [notes de version](releases/v0.3.0.md).

## Contrôles exécutés

| Contrôle | Résultat |
| --- | --- |
| Tests JVM debug | 39 tests, 0 échec |
| Tests JVM release | Les mêmes 39 tests, 0 échec |
| Tests instrumentés sur émulateur Android 11/API 30 | 15 tests, 0 échec |
| Android Lint debug | 0 erreur, 4 avertissements non bloquants (versions Gradle/coroutines plus récentes disponibles, service média exporté, règle de sauvegarde Android 12) |
| Android Lint release | 0 erreur, 17 avertissements non bloquants |
| Compilation release avec R8 et réduction des ressources | Réussite |
| Certificat debug | Identique à la 0.2.0 debug (SHA-256 `82236384…6032a24`) : mise à jour directe possible |
| Certificat de production | Identique à la 0.2.0 release et à `release-certificate-sha256.txt` (SHA-256 `c1832e1e…84ff04a`) |
| Mise à jour 0.2.0 debug → 0.3.0 sur émulateur | Les tests instrumentés ont été installés par-dessus une installation 0.2.0 existante : migration Room 2→3 exécutée sur la base réelle, sans erreur |
| Mise à jour 0.2.0 release → 0.3.0 release sur un second émulateur | Démarrage, analyse, lecture et égaliseur vérifiés ; journal des plantages vide |
| Inventaire des dépendances d’exécution | Inchangé par rapport à la 0.2.0 |

Il y a **54 cas de test distincts** (39 JVM et 15 Android) ; les tests JVM exécutés sur les deux variantes ne sont pas comptés deux fois.

## Égaliseur

Le défaut signalé sur la 0.2.0 a été reproduit sur émulateur : l’effet Android `Equalizer` était attaché à la bonne session audio, contrôlé par l’application, mais **désactivé** (`dumpsys media.audio_flinger` : `Enabled n`). Les curseurs et profils n’activaient pas l’égaliseur, désactivé par défaut.

Après correction :

- déplacer le curseur des basses dans la **version release** active l’effet (`Enabled y`) et l’écran affiche « Égaliseur actif sur la lecture en cours » avec `60 Hz +6 dB · 230 Hz +6 dB · 910 Hz 0 dB…` ;
- le test `readsMediaStorePlaysInBackgroundAndPersistsQueue` règle +6/−3/+4 dB pendant une lecture réelle, puis relit le niveau de chaque bande de l’effet de l’appareil (tolérance 1 dB) et son état actif.

Aucune mesure acoustique ni appréciation subjective du son n’est revendiquée. Le rendu dépend de l’effet fourni par chaque appareil.

## Couverture fonctionnelle ajoutée

- Migration Room 2→3 (colonnes piste, disque, artiste d’album, année, date d’ajout) avec favoris et humeurs conservés ; chaîne complète 1→3 ouverte par Room avec recherche et playlist intactes.
- Actualisation sans changement : aucune invalidation de la table des titres (observateur Room) ; un vrai changement reste écrit.
- Liaison manuelle d’un titre indisponible après modification de ses tags : seul le candidat de même titre, même artiste et durée proche est proposé ; un fichier différent est refusé ; favoris, playlist, humeur et écoute transférés ; sauvegarde exportée puis réimportée sans erreur.
- Retrait : un titre disponible ne peut jamais être retiré ; le retrait groupé supprime uniquement les indisponibles et leurs références.
- Minuterie de sommeil appliquée par le service, écran verrouillé, sans aucun écran ouvert.
- Règles JVM : décodage disque/piste MediaStore, regroupement des compilations, ordre d’un double album, tri français accentué, pluriels, règle de liaison, plan d’écriture de l’analyse, journal de diagnostic sans message ni chemin et borné en taille, messages d’erreur de lecture, minuterie.

Scénario synthétique de 10 000 titres (deux analyses et recherches) : **4 195 ms** sur l’émulateur, contre 12 785 ms relevés pour la 0.2.0. La seconde analyse n’écrit plus rien ; la mesure reste indicative (métadonnées synthétiques, émulateur, pas de lecture de fichiers réels).

## Contrôle visuel sur émulateur

Fichiers WAV générés localement et indexés par MediaStore, téléphone 432 × 936 px :

- accueil avec carte « Lecture aléatoire », pluriels et collection ;
- albums, détail d’album avec « Tout lire » et « Aléatoire », **Retour Android revenant à la liste des albums** ;
- lecteur : progression, saut dans la file en touchant un titre, minuterie « Arrêt dans 30 min » ;
- filtre « Indisponibles » et menu « Relier à un fichier présent » / « Retirer de la bibliothèque » ;
- Paramètres : retrait des indisponibles, journal de diagnostic, version 0.3.0 ;
- égaliseur actif avec les bandes réelles de l’appareil.

Une file restaurée qui pointe vers un fichier supprimé affichait une erreur dès l’ouverture : la file restaurée n’est plus préparée avant que l’utilisateur lance la lecture.

## Non vérifié

- Téléphone réel, Android 13/15/16, Bluetooth, casque, appels, restrictions de batterie constructeur et TalkBack complet.
- Workflow GitHub « Tests Android sur émulateur » : ajouté, mais lancement manuel non effectué.
- Comportement de `loadThumbnail` avec de vraies pochettes : les fichiers de test n’en contiennent pas.
- Analyse de style ktlint/detekt : non ajoutée.

## Artefacts locaux

| APK | SHA-256 |
| --- | --- |
| output/apk/Pulse-Music-0.3.0-debug.apk | BF4AEB0CBA35A6F490B626D73D2F02A7EBA1DF18797A25A6DFBFD29D8A92854B |
| output/apk/Pulse-Music-0.3.0-release.apk | 38F90FDFF84E1AE002A18100F33677A98BECDD65E2487A0E3F10D9D0BEC2F64C |

Résultat Android final : `output/qa/instrumentation.txt`. Rapports Gradle : `app/build/reports/`.
