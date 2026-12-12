# Impulsion Music 1.2.1 — Audit et plan d’amélioration

> **Suivi du 12 décembre 2026** — Les constats ci-dessous décrivent la version 1.2.1. Consulter [le bilan des correctifs et des essais de la 1.3.0](docs/VALIDATION_1.3.0.md) pour les points A1 à A6, B1 et B2.

**12 décembre 2026 · branche `main` · révision `1553915` · Android 8 minimum (API 26), cible Android 16 (API 36)**

## Décision proposée

Conserver le lecteur local et consacrer la prochaine version à la fiabilité des imports, des modifications de fichiers et des réglages réseau. La lecture hors ligne, l’égaliseur, la persistance Room et la reprise disposent déjà de tests utiles. Les plus grands risques se situent aux moments où l’application choisit un enregistrement, remplace un fichier ou relance un travail en arrière-plan.

| Ordre | Action | Résultat attendu |
|---|---|---|
| 1 | Protéger l’original pendant une modification et fiabiliser les sauvegardes | Aucun écrasement d’un fichier qui a changé entre-temps. Toute sauvegarde annoncée comme réussie se restaure. |
| 2 | Durcir l’identification des titres et des sources | Un homonyme, une reprise ou un concert ne reçoit plus automatiquement les balises du morceau recherché. |
| 3 | Appliquer les préférences réseau à chaque requête | Désactiver l’automatisation interrompt les recherches automatiques restantes. |
| 4 | Stabiliser l’import et la reprise des lots | Une annulation reste définitive. Une interruption système reste récupérable. |
| 5 | Valider le lecteur et les composants natifs sur téléphone | Vérifier les commandes physiques, les permissions récentes et les appareils à pages mémoire de 16 Kio avant de généraliser les résultats. |

Ce document décrit les améliorations à faire. Aucun correctif applicatif n’a été appliqué. Les priorités sont des recommandations. **Reproduit** désigne un comportement observé pendant cet audit. **Code** désigne un chemin démontrable à la lecture des sources. **Risque** désigne un scénario dont l’effet reste à mesurer.

## Vérifications effectuées

Le dépôt contient 70 fichiers Kotlin de production, 17 de tests JVM et 13 de tests Android. La revue couvre le code, le manifeste, les schémas Room, les scripts, les workflows et les APK. Elle s’appuie sur le [cahier des charges](PULSE_MUSIC.md), les [décisions du propriétaire](AGENTS.md), le [README](README.md) et la [note de version](docs/releases/v1.2.1.md). Les deux exceptions réseau autorisées sont prises en compte.

Les chemins Kotlin abrégés partent de [la racine des sources](app/src/main/java/be/raph/pulse). Les journaux de ce contrôle sont conservés localement hors Git dans `output/audit/`, notamment `build.log`, `rebuild.log`, `instrumentation.txt`, `instrumentation2.txt` et `elf.txt`.

| Contrôle | Résultat du jour |
|---|---|
| Tests JVM, réexécutés hors ligne | **97/97 en debug et 97/97 en release**, 17 suites par variante, aucun test ignoré. Ce sont les mêmes 97 cas. |
| Lint debug et release | **0 erreur et 9 avertissements par variante**. Six signalements de dépendances, un sur Gradle, un sur le service exporté et un sur les règles de sauvegarde avant Android 12. |
| Compilation | Les trois APK debug et l’APK de tests se compilent. Recompilation release isolée avec R8 réussie pour les trois architectures. Comparaison des archives en B4. |
| Android 11, API 30, x86_64 | **40/41 au premier passage, 41/41 au second**, mêmes APK, sans modification du code. Détail en A4. |
| Release 1.2.1 locale | Signatures vérifiées avec `apksigner`. Les trois SHA-256 correspondent à [la note 1.2.1](docs/releases/v1.2.1.md). Les trois APK 1.0.0 locaux portent le même certificat que les trois APK 1.2.1. |
| Mise à jour x86_64 | Installation de la 1.0.0 locale, lancement, remplacement par la release 1.2.1 avec `install -r`, redémarrage réussi, code de version 4. Une ancienne installation de test signée autrement a été refusée. Essai sur une copie temporaire de l’émulateur. La conservation d’une bibliothèque utilisateur complète n’a pas été mesurée pendant cette mise à jour. |
| Lecture réelle en release | Sans réseau par défaut, 7 pistes affichées. Après retour à l’accueil Android et extinction de l’écran, session active et position en progression. Pause, lecture puis pause depuis la notification ont fonctionné dans le même processus. Le mini-lecteur a permis de reprendre après redémarrage. Émulateur sans sortie sonore, qualité audio non évaluée. |
| Interface | Accueil et import examinés sur un écran de 432 × 936 pixels. À 150 % de taille de police, quatre libellés de navigation sont tronqués. |
| Dépendances d’exécution | 130 coordonnées Maven en debug, 129 en release. Seul `ui-test-manifest` disparaît en release. L’inventaire debug concorde avec Gradle et la notice Markdown embarquée dans les sources correspond à celle de `docs/`. |

**Mesures sur données synthétiques.** Sur les deux passages de `LibraryEvolutionTest`, le contrôle à chaud de 10 000 titres inchangés prend environ 0,67 ms en médiane et la réconciliation forcée 386 à 394 ms. Pour 100 000 événements, l’agrégation globale prend 44 à 55 ms et la requête sur les 100 derniers événements 1,34 à 1,61 ms. La source simulée ne comprend ni lecture des octets de 10 000 fichiers ni extraction de pochettes. Ces chiffres servent de référence pour une future comparaison sur ce même émulateur.

## A — À traiter en premier

### A1 · Sécuriser la modification d’un fichier et sa récupération

**Code et risque de perte de données.** Dans `feature/edit/AudioEditViewModel.kt:40–87`, la copie de travail est préparée avant l’accord Android. Dans `data/edit/LocalAudioTools.kt:142–197`, l’écriture et la récupération utilisent l’URI mémorisée sans revérifier que le contenu correspond encore à celui copié. Si une autre application modifie le titre pendant la confirmation, cette modification pourrait être écrasée. La restauration au lancement est lancée en parallèle du scan dans `PulseApplication.kt:54–61`. Aucun écrasement réel n’a été provoqué.

**Reproduit sur les fonctions compilées.** `sameDuration(0, 0)` et `sameDuration(1500, 0)` renvoient vrai. Or une durée nulle peut aussi signaler une extraction impossible. Un retour FFmpeg réussi ne suffit donc pas à établir que la copie est lisible.

- [ ] Vérifier identité, volume et contenu juste avant l’écriture. En cas de changement, interrompre et proposer de recharger le titre. Exiger une piste audio lisible et une durée positive avant remplacement, ou conserver une copie séparée si la validation est impossible.
- [ ] Conserver le secours jusqu’à la vérification des octets écrits et à la mise à jour de l’identité Room. Au redémarrage, distinguer une écriture incomplète d’un fichier valide modifié depuis. En cas de doute, restaurer à côté. Attendre la récupération avant la première indexation.
- [ ] Tester refus, modification concurrente, disque plein, arrêt pendant la copie et arrêt juste avant `adoptRewrittenFile`. Vérifier les octets, le même `trackId`, les favoris, la playlist et les écoutes.

### A2 · Empêcher les faux doublons et les mauvaises versions audio

**Reproduit sur les règles JVM**, sans requête externe. Le titre recherché était « Horizon » de « The North », durée de 180 s.

| Cas soumis | Réponse actuelle | Comportement attendu |
|---|---|---|
| Fichier « Horizon », « The South », 240 s | `SAME_SONG`, donc décoché | Le conserver sélectionnable sans le marquer présent avec certitude |
| Candidat « Horizon », chaîne « Elsewhere », 180 s | Admis, score 70 | Écarter ou demander confirmation faute de correspondance d’artiste |
| « Horizon (Live Cover) », « The North », 180 s | Admis, score 60 | Écarter si la version demandée est le studio |
| « Horizon », « Elsewhere », durée inconnue | Admis, score 40 | Signaler une correspondance incertaine |

`data/download/Catalog.kt:56–100` compare le premier mot de l’artiste pour la présence. La sélection des sources pénalise certaines variantes sans imposer de seuil minimal d’artiste. `MediaEngine.kt:91–105` trie les candidats et `DownloadQueue.kt:141–167` peut essayer les huit premiers puis écrire les balises demandées. C’est une erreur de présélection ou d’attribution potentielle. Aucune fusion de lignes Room n’est déclenchée par `sameSong`.

- [ ] Comparer les noms complets normalisés, les crédits et les durées disponibles. Pour l’ISRC, rattacher l’index à une identité vérifiable plutôt qu’au seul nom du fichier et à sa durée. Garder les cas ambigus visibles.
- [ ] Séparer les conditions d’admission du classement. Refuser les versions incompatibles, vérifier la durée du fichier obtenu avant de lui attribuer l’ISRC et offrir une confirmation quand la source reste incertaine.
- [ ] Distinguer artiste crédité et chaîne de publication dans `MediaEngine.kt:82–89`. Ajouter les quatre cas ci-dessus aux tests, avec comme témoins un vrai doublon et une version live explicitement demandée.

### A3 · Respecter « Wi-Fi uniquement » et l’arrêt des recherches automatiques

**Code.** `MetadataUi.kt:70–72` promet l’absence de recherche sur données mobiles. `MetadataViewModel.kt:66–71,93,126–138` et `MetadataWorker.kt:15–32,69–78` testent un réseau non facturé au volume. Android distingue [le mode de facturation et le transport Wi-Fi](https://developer.android.com/develop/connectivity/network-ops/reading-network-state). Accepter une proposition peut aussi déclencher une pochette sans le même contrôle. Désactiver la recherche automatique ne retire pas le travail déjà programmé.

- [ ] Distinguer les tâches manuelles et automatiques. Relire le réglage avant les requêtes, reprogrammer si le réseau autorisé change et arrêter uniquement les travaux automatiques lors de la désactivation.
- [ ] Appliquer la même règle aux pochettes depuis l’écran d’acceptation. Expliquer le périmètre des dossiers exclus, actuellement masqués à l’écran mais lus par le traitement des métadonnées. Par défaut, les écarter des recherches automatiques.
- [ ] Tester Wi-Fi facturé au volume, réseau mobile non facturé au volume, bascule Wi-Fi vers mobile, désactivation pendant l’attente et acceptation hors ligne. Compter les appels avec un faux client de test. Aucune fuite réseau n’a été constatée expérimentalement.

### A4 · Publier un état d’import cohérent

**Échec intermittent observé.** `ImportViewModelTest.unreachableLinkInAListEndsWithAClearMessage`, ligne 85, attendait une progression vide après la fin de l’analyse. Au premier passage, il restait « Lien 1 sur 1 · 0 titre(s) trouvé(s) ». Au deuxième, le test est passé. Dans `feature/importer/ImportViewModel.kt:130–161`, le bloc final publie `analyzing = false` avant d’effacer `progress`. Une ancienne analyse annulée peut aussi modifier l’état de sa remplaçante.

- [ ] Publier ensemble l’état, le résultat, le message et la progression. Empêcher une tâche remplacée de publier sa fin. Conserver l’assertion du test.
- [ ] Répéter 30 fois le scénario d’échec local et ajouter « commencer A, annuler, démarrer B ». Attendre zéro progression résiduelle et aucune interruption de B.

### A5 · Distinguer interruption système, annulation et publication terminée

**Code.** `DownloadService.kt:51–53` appelle `cancelAll()` à l’expiration du service. Dans `DownloadQueue.kt:32–35,87–91,110–115`, les éléments annulés sortent de la liste à restaurer, y compris ceux déjà interrompus. L’effet est différent d’un arrêt brutal du processus. Android précise les [limites des services de synchronisation en arrière-plan](https://developer.android.com/develop/background-work/services/fgs/timeout).

**Autre cas.** Après le transfert, une annulation pendant le balisage n’est plus vérifiée avant publication. Si l’écriture de l’index ISRC échoue après publication, le fichier peut exister alors que la tâche passe en échec. Un nouvel essai risque de le dupliquer (`DownloadQueue.kt:145–182`).

- [ ] Passer les travaux non terminés à `Interrupted` lors d’une expiration, enregistrer la file avant l’arrêt et reprendre uniquement sur demande. Vérifier l’annulation avant toute publication.
- [ ] Enregistrer le résultat de la publication séparément de l’index secondaire. Tester expiration avec trois éléments, annulation pendant le balisage, panne d’index puis relance. Attendre une seule copie validée et zéro reprise réseau spontanée.

### A6 · Garantir que « Tout sauvegarder » reste restaurable

**Code.** `data/backup/BackupManager.kt:20–44,47–98,119–138` exporte la bibliothèque, les playlists, favoris, humeurs, événements, la préférence de reprise et l’égaliseur. Les corrections persistantes `MetadataOverride`, pochettes manuelles, exclusions et tri ne sont pas exportés comme tels. Une correction visible dans le titre exporté peut disparaître à la réindexation. L’application annonce déjà l’exclusion de l’audio et de la file de lecture.

L’export fabrique tout le JSON avant de vérifier les 32 Mio. Le restaurateur a aussi des limites de lignes absentes de l’export, par exemple 10 000 playlists. `SettingsViewModel.kt:54–56` ouvre la destination avec troncature avant de savoir si l’export réussira.

- [ ] Préparer et valider la sauvegarde en privé avant d’ouvrir la destination. Partager les limites entre lecture et écriture. Préserver la sauvegarde précédente si la préparation échoue.
- [ ] Versionner le format, conserver la lecture de la v1, ajouter les corrections et documenter les réglages réellement portables. Ne jamais réactiver automatiquement les recherches en ligne à partir d’un fichier importé.
- [ ] Tester export, restauration sur une base vierge, réindexation et seconde restauration sans doublons. Inclure une piste absente, une correction manuelle, 10 001 playlists, la limite de taille et un manque d’espace.

## B — Contrôles à faire avant une nouvelle diffusion

### B1 · Isoler le plantage des commandes média

**Reproduit en release sur Android 11 x86_64.** Lancer une piste locale, puis envoyer `adb shell cmd media_session dispatch pause` sur l’émulateur de test. Le processus s’arrête avec `IllegalArgumentException: packageName should be nonempty`. Le journal de plantage contient trois occurrences sur trois processus, dont une reproduction isolée de cette commande.

Le fichier de correspondance R8 identifie `MediaSessionManager.RemoteUserInfo`, `MediaSessionCompat.MediaSessionImplApi28`, `MediaSessionLegacyStub` et `onMediaButtonEvent`. La pile se situe dans l’adaptation Media3 des commandes Android. Les boutons de la notification ont, eux, fonctionné. **L’effet sur un casque, un autoradio ou une télécommande physique reste inconnu.**

- [ ] Comparer les commandes issues d’ADB, de la notification, du verrouillage et d’un casque réel. Refaire le test sur Android récent et vérifier une version compatible de Media3 si nécessaire. Conserver le filtrage des contrôleurs dans `PlaybackService.kt:205–206`.
- [ ] Attendre un changement d’état ou un refus propre, sans arrêt du processus. Si le défaut reste limité à la commande ADB, documenter son périmètre et garder un test MediaController distinct.

### B2 · Vérifier FFmpeg et les téléphones à pages de 16 Kio

**Mesuré.** Sur l’émulateur, le binaire intégré déclare FFmpeg **7.1.1**. Le [bulletin officiel FFmpeg](https://ffmpeg.org/security.html) répertorie des corrections en 7.1.2, notamment CVE-2025-1594 et CVE-2025-9951. Le numéro de version seul ne permet pas de confirmer les correctifs rétroportés ni l’exposition de chaque format. La mise à jour intégrée de yt-dlp ne remplace pas FFmpeg.

**Mesuré dans les APK release.** Parmi les fichiers ELF 64 bits contrôlés, cinq bibliothèques de l’archive interne `libffmpeg.zip.so` présentent des segments `LOAD` alignés sur 4 096 octets, en arm64-v8a comme en x86_64. Il s’agit de `libsharpyuv.so`, `libwebp.so`, `libwebpdecoder.so`, `libwebpdemux.so` et `libwebpmux.so`. Le [guide Android sur les pages de 16 Kio](https://developer.android.com/guide/practices/page-sizes) recommande au moins 16 384 octets. L’émulateur utilisé avait des pages de 4 Kio. Aucun échec sur un appareil 16 Kio n’a donc été observé.

- [ ] Vérifier la provenance et les correctifs des binaires. Évaluer une distribution gratuite corrigée, avec ses licences et ses sources. Contrôler aussi les bibliothèques extraites à la première utilisation.
- [ ] Sur un système où `getconf PAGE_SIZE` donne 16384, tester démarrage sans moteur, première initialisation, édition de pochette et conversion MP3, M4A, Opus et FLAC. La lecture locale doit rester disponible en cas d’échec du moteur.

### B3 · Protéger la continuité des mises à jour

**Reproduit.** Android a refusé la mise à jour de la 1.0.0 de test portant le certificat `38c56867…`. Les APK locaux destinés à la diffusion portent `e8de99cd…`. Le certificat décrit dans `docs/release-certificate-sha256.txt` commence par `C1832E1E…` et correspond à une autre filière de signature.

`app/build.gradle.kts:24–44` emploie la clé historique de développement pour les versions distribuées par défaut. Hors CI, l’absence de cette clé bloque même la configuration d’une copie neuve. La [documentation Android sur la signature](https://developer.android.com/studio/publish/app-signing) précise les limites d’une clé de débogage.

- [ ] Garder le certificat historique pour les mises à jour compatibles. Vérifier sa sauvegarde chiffrée hors dépôt et sa restauration sur une machine isolée. L’existence d’une telle sauvegarde n’a pas été vérifiée.
- [ ] Permettre une compilation de développement avec une signature locale distincte. Bloquer toute livraison dont le certificat ne correspond pas à celui attendu. Ne jamais conseiller de désinstaller une application contenant des données sans sauvegarde vérifiée.
- [ ] Distinguer dans `docs/PRODUCTION.md` la procédure Impulsion de l’ancienne procédure Pulse. Refaire une mise à jour avec favoris, écoute, playlist, pochette manuelle et piste indisponible sur un vrai téléphone.

### B4 · Relier chaque APK au bon commit et aux bonnes notices

**Mesuré.** Les trois APK locaux conformes aux empreintes annoncées indiquent `e0a8016` dans `META-INF/version-control-info.textproto`. La recompilation indique `1553915`. Sur **457 entrées par APK, 455 sont identiques** par SHA-256 du contenu décompressé. Seuls ce fichier de provenance et `assets/dexopt/baseline.prof` changent. Les DEX, les binaires natifs et les ressources correspondent. Le fichier de correspondance R8 est identique. Les SHA-256 globaux de la reconstruction diffèrent donc de ceux de la note de version.

- [ ] Fixer version et code de version dans un commit propre avant compilation. Ajouter les sommes de contrôle après compilation dans la note de diffusion, avec la révision exacte. Vérifier certificat, ABI et provenance sur les trois APK.
- [ ] Corriger `docs/DEPENDENCIES.md`, qui mentionne encore 92 artefacts et omet les trois composants youtubedl-android déclarés GPL-3.0. L’inventaire réel en compte 130 en debug et 129 en release. Distinguer le code Pulse sous MIT et l’APK combiné sous GPL-3.0 conformément à la décision du projet.
- [ ] Compléter l’inventaire Maven par les composants livrés dans les archives Python et FFmpeg, leurs notices, versions et sources correspondantes. Vérifier la distribution à chaque changement. L’audit n’établit pas à lui seul la conformité juridique de tous les binaires.
- [ ] Pour la mise à jour de yt-dlp, conserver la validation SHA-256 et le remplacement atomique de `EngineUpdater.kt:58–74`. Étudier une vérification indépendante des sommes signées et prévoir un retour au dernier moteur fonctionnel si le nouveau ne démarre pas.

## C — Bibliothèque, performances et ergonomie

Chaque ligne propose un test pour décider si l’amélioration est terminée.

| Priorité | Constat et emplacement | Amélioration et preuve attendue |
|---|---|---|
| Haute | **Reproduit.** `feature/library/LibraryIndex.kt:39–44` choisit la copie à conserver avant de masquer les dossiers. Deux copies identiques, dont la plus ancienne est exclue, donnent **1 puis 0 titre visible**. | Choisir le représentant visible parmi les dossiers autorisés, tout en gardant les données utilisateur liées à l’identité de référence. Tester exclusion, réinclusion, favoris, recherche et lecture. Une copie autorisée doit rester visible. |
| Haute | **Risque.** `LocalMusicSource.kt:158–190,283–307`, `core/model/Music.kt:83–91` et `LibraryTracks.kt`. Si un fichier unique est remplacé au même identifiant et que seuls les octets centraux changent, l’empreinte rapide peut rester identique. Un ancien SHA complet peut alors être repris. La suppression vérifie l’empreinte rapide quand elle est au format `q1:`. | Recalculer le SHA complet s’il est connu et que le fichier a changé. En cas d’ambiguïté non résolue, suspendre toute fusion définitive. Tester deux fichiers de même taille et mêmes extrémités, successifs puis simultanés, ainsi qu’un échec de lecture du SHA. |
| Haute | **Code.** `MusicRepository.kt:172–183,211–237` transfère favoris, playlists, humeurs et événements, puis peut supprimer les corrections de la piste liée ou fusionnée. L’identifiant de la file sauvegardée peut rester ancien. | Préserver les corrections sans écraser celles de la cible. Signaler les conflits. Tester une nouvelle liaison après redémarrage avec pochette et file active. |
| Haute | **Code.** La conversion de `AudioEditViewModel.kt:64–72` va directement vers `MusicFolder.kt:44–51` sur Android 8–9. La demande d’écriture existe pour l’édition et le téléchargement, elle manque sur ce parcours. | Demander l’autorisation uniquement au moment nécessaire avant conversion. Tester sur API 26 et 28 avec lecture accordée, écriture refusée puis acceptée. Aucun fichier partiel ne doit subsister. |
| Moyenne | **Code.** `MusicDatabase.kt:100–104` limite la recherche à 500 avant que `MusicViewModel.kt:65–68` filtre dossiers exclus et doubles. | Filtrer avant la limite ou paginer. Avec 500 premiers résultats masqués et un 501e autorisé, celui-ci doit être proposé. |
| Moyenne | **Code.** `SpotifyWebReader.kt:76–100` peut retourner les lignes déjà reçues après stagnation. `ImportViewModel.kt:116–126` accepte une liste dès qu’elle dépasse le résultat initial. L’import TXT/M3U ne reprend pas les avertissements individuels. | Afficher le nombre attendu, lu, indisponible et manquant. Sur une liste de 150 arrêtée à 112, indiquer clairement le résultat partiel et conserver l’avertissement dans un lot. |
| Moyenne | **Risque.** `ImportViewModel.kt:88–108,137–144` et `ImportLists.kt:41–48` accumulent les résultats puis parcourent la bibliothèque pour chaque candidat. À 5 000 × 10 000, jusqu’à 50 millions de comparaisons de titres sont possibles. | Indexer une fois les noms normalisés et les identités fiables. Borner le total cumulé, rendre l’analyse annulable et mesurer temps et mémoire avant/après sur le même lot. |
| Moyenne | **Code.** `DownloadQueue.kt:79–91,115,187–188` lit le JSON à l’initialisation et reconstruit des listes à chaque progression. `cancelAll` répète un parcours pour chaque élément. `DownloadService.kt:32–45` notifie avant l’attente dans `collectLatest`. | Charger la file hors du fil principal. Annuler en un seul passage et limiter les notifications avant publication. Mesurer l’ouverture avec 5 000 tâches interrompues, puis l’annulation du lot. |
| Moyenne | **Code.** `MetadataViewModel.kt:96–100` lit l’image entière avant la limite de 16 Mio. `ArtworkStore.kt:33–48` trie les fichiers à chaque ajout et peut évincer une image manuelle. `LocalAudioTools.kt:94–122` peut laisser une copie partielle si le chargement échoue. | Limiter les lectures dès le flux, nettoyer les temporaires sur erreur et distinguer les images choisies du cache régénérable. Tester une image surdimensionnée, le dépassement de 150 Mio et un stockage saturé. |
| Moyenne | **Risque.** `PlaybackService.kt:102–108,165–176,212–225` date une écoute dès la sélection, y compris à la restauration en pause, limite chaque intervalle à 5 s et bloque la fermeture pendant l’écriture finale. | Dater l’événement au premier instant réellement joué. Tester une reprise le lendemain, les pauses, une charge prolongée et une base occupée à la fermeture. Mesurer l’écart de temps et la durée de fermeture avant optimisation. |
| Moyenne | **Observé.** À 150 %, `PulseNavigation.kt:116` affiche « Musiq… », « Reche… », « Playli… », « Impor… ». Dans `ImportScreen.kt:131–132`, FLAC est accessible par défilement horizontal peu évident. | Adapter les libellés, permettre le retour à la ligne des formats et contrôler les actions de lot à 100, 150 et 200 %, en portrait, paysage et avec TalkBack. Conserver le respect de la réduction des animations dans `PlayerRecord.kt`. |

## D — Outillage et documentation

- [ ] Réparer `scripts/test-device.ps1:10–14`. Il vise `app-debug.apk` et `be.raph.pulse.test`. Les métadonnées Gradle indiquent des APK par architecture et `be.raph.impulsion.test`. Lire les deux fichiers `output-metadata.json`, choisir l’ABI du terminal et vérifier le certificat avant installation. `scripts/build-release.ps1:27` annonce aussi un APK universel inexistant.
- [ ] Rendre la compilation portable. `scripts/build.ps1` privilégie une installation Gradle du projet Sport. Utiliser le wrapper versionné et des variables d’environnement documentées. Tester depuis un clone vierge sans accès à la clé de diffusion.
- [ ] Conserver le workflow Android manuel pour maîtriser les minutes gratuites. Ajouter la compilation release et des tests JVM release à la validation locale avant diffusion. Archiver les rapports et la correspondance R8 sans clé privée. Les workflows ont été lus, aucune exécution distante n’a été demandée.
- [ ] Examiner les neuf avertissements Lint sans suppression globale. Vérifier le refus des contrôleurs non autorisés du service média exporté et les règles de sauvegarde sur API 26–30. Planifier ensemble les mises à niveau compatibles de Gradle, AGP, Compose et Kotlin. Migrer ensuite les appels obsolètes de l’égaliseur et des tests.
- [ ] Harmoniser `PULSE_MUSIC.md` §§16 et 22, `AGENTS.md`, les réglages de confidentialité et le README. Décrire séparément lecture locale, recherche de métadonnées, import, WebView Spotify et mise à jour du moteur. Préciser que la file inachevée garde les liens en stockage privé et retirer les extraits bruts des journaux debug de `MediaEngine`, `SpotifyWebReader` et `LocalAudioTools`.
- [ ] Conserver [les anciennes améliorations Pulse](docs/AMELIORATIONS.md) comme historique. Reporter le NAS. Le contrat `MusicSource` et les identifiants internes existent déjà. Avant une deuxième source réelle, rendre la résolution par `sourceId` explicite et tester la conservation des références lorsque cette source est indisponible.

## Comment vérifier la prochaine version

Depuis la racine du projet, en PowerShell avec le JDK 17, le SDK et les dépendances en cache, la commande suivante reproduit les contrôles JVM, Lint et debug sur cette machine.

```powershell
.\scripts\build.ps1 -Tasks 'testDebugUnitTest','--rerun','testReleaseUnitTest','--rerun','lintDebug','lintRelease','assembleDebug','assembleDebugAndroidTest','--offline','--continue'
```

Pour la suite instrumentée, utiliser un émulateur de test dédié. Pendant cet audit, les deux APK ont été installés directement sur une session temporaire en lecture seule de l’AVD. La commande Gradle équivalente, sur un environnement où seul ce terminal de test est connecté, est `.\scripts\build.ps1 -Tasks connectedDebugAndroidTest`. Pour la release, la tâche `assembleRelease` a été exécutée hors ligne dans un répertoire de sortie séparé afin de préserver les APK déjà présents.

| Environnement à couvrir | Scénarios déterminants | État de cet audit |
|---|---|---|
| Android 8–10 | Écriture et refus, conversion, récupération après interruption, stockage saturé | À exécuter |
| Android 11 x86_64 | Migrations 1 à 6, recherche, favoris, playlists, M3U8, historique, file, lecture MediaStore, égaliseur, édition et import en erreur | Deux passages instrumentés et essais release décrits plus haut |
| Android 13–16 et téléphone ARM | Permissions audio et notifications, casque, Bluetooth, débranchement, appel, reprise après arrêt, expiration du service | À exécuter |
| ARM64 avec pages de 16 Kio | Chargement natif, traitement de pochettes et conversions | Contrôle statique effectué, exécution à faire |
| Réseau facultatif | Métadonnées après changement de préférence, playlist Spotify de plus de 100 titres, Deezer, import complet d’un contenu autorisé et reprise sans doublon | Parcours en ligne non exécutés pendant cet audit |

**Critère de clôture proposé.** Faire passer les tests existants et les nouveaux cas A1 à A6, vérifier B1 à B4, tester au moins un appareil ARM et consigner les limites restantes dans la note de version. Les résultats actuels concernent les fichiers locaux. Aucun APK distant, déploiement, nouveau service ni publication GitHub ne fait partie de cet audit.
