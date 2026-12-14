# Pistes d’amélioration

Le NAS/OpenSubsonic est **reporté** : aucune évolution réseau n’est prévue pour le moment. Les priorités ci-dessous restent locales, hors ligne et gratuites.

Depuis cette relecture, l’application a intégré le jeton MediaStore persistant, l’actualisation au premier plan, les exclusions de dossiers, le M3U8 et les périodes de statistiques. La [feuille de route](ROADMAP.md) indique leur état actuel.

## Version 0.3.0 — corrections issues de l’analyse du code

Statut : **réalisé dans la version 0.3.0**, sauf mention contraire. Les contrôles exécutés figurent dans [VALIDATION_0.3.md](VALIDATION_0.3.md).

### Égaliseur (signalé « ne fonctionne pas » en 0.2.0)

- **Cause constatée** : l’effet Android était bien attaché à la session de lecture, mais restait désactivé. L’égaliseur est éteint par défaut et déplacer un curseur ou appliquer un profil ne l’allumait pas : les réglages étaient enregistrés sans être entendus.
- **Corrigé** : déplacer un curseur ou appliquer un profil active l’égaliseur ; l’écran indique s’il est réellement actif sur la lecture et affiche les bandes de l’appareil avec le gain appliqué. Nouvelle tentative d’attache au démarrage de la lecture si l’appareil a refusé l’effet, et réapplication des réglages quand un autre effet rend le contrôle. Vérifié par AudioFlinger (`Enabled y`) et par un test instrumenté qui relit le gain de chaque bande.

### Performances

- **Recompositions limitées** : la position de lecture est publiée séparément de l’état du lecteur, la file n’est reconstruite qu’au changement de la timeline, les favoris sont un ensemble et les regroupements (albums, artistes, écoutes récentes) sont calculés hors de l’interface. Critère : aucun écran de bibliothèque ne se recompose à chaque tic de position.
- **Persistance de la file économe** : la file complète est enregistrée seulement lorsqu’elle change ; l’index et la position toutes les 10 secondes pendant la lecture, ainsi qu’à la pause, au changement de titre et à l’arrêt du service. Critère : plus d’écriture de la file entière chaque seconde.
- **Pochettes en parallèle** : suppression du verrou global, parallélisme borné, `loadThumbnail` sur Android 10+, aucun rechargement lié à la connexion du lecteur, aucun échec mémorisé quand l’autorisation manque.
- **Analyse sans écriture inutile** : au retour dans l’application, l’analyse est sautée si la version et les générations MediaStore n’ont pas changé (Android 11+). Sinon, seules les lignes modifiées sont écrites. Critère : une actualisation sans changement n’invalide pas la table des titres.
- **Progression de l’analyse** : compteur « titres analysés / total » pendant le calcul des empreintes.

### Ergonomie

- **Ordre des albums** : numéro de disque, numéro de piste, artiste d’album, année et date d’ajout lus depuis MediaStore (migration Room 2→3 non destructive). Une compilation reste un seul album ; un double album se lit dans l’ordre.
- **Retour Android** : depuis un album ou un artiste ouvert, Retour revient à la liste de la bibliothèque.
- **File d’attente** : toucher un titre de la file le lit ; titre et artiste affichés.
- **Précédent** : redémarre le titre après quelques secondes de lecture, sinon passe au titre précédent.
- **Icônes explicites** : cœur vide/plein pour les favoris et icône de liste musicale pour les playlists.
- **Permission refusée** : bouton vers les réglages Android de l’application lorsque la demande ne peut plus s’afficher.
- **Accueil utile** : carte « Reprendre l’écoute » ou « Lecture aléatoire » au lieu du premier titre alphabétique ; section « Ajouts récents » basée sur la date d’ajout réelle.
- **Tout lire / Aléatoire** : sur les titres, albums, artistes, favoris et playlists.
- **Pluriels** : « 1 écoute », « 2 écoutes », « 1 titre »…
- **Titres indisponibles** : masqués des listes principales, regroupés dans un filtre dédié.

### Données et identités

- **Relier manuellement un titre indisponible** : candidats limités au même titre, au même artiste et à une durée proche (±2 s), puis confirmation explicite. Favoris, playlists, humeurs et écoutes sont transférés. Jamais de rapprochement automatique sur le titre.
- **Retirer les titres indisponibles** : action unitaire ou groupée, toujours confirmée, avec invitation à sauvegarder auparavant.
- **Journal de diagnostic local** : erreurs techniques horodatées (type d’erreur, code, zone), sans titre, chemin ni URI. Limité en taille, exportable avec le sélecteur de documents et effaçable.

### Écoute

- **Reprise après erreur de lecture** : « Réessayer » ou « Passer le titre », sans toucher aux favoris ni aux références.
- **Minuterie de sommeil** : arrêt après 15, 30, 45 ou 60 minutes, ou à la fin du titre ; visible et annulable dans le lecteur ; gérée par le service pour fonctionner écran verrouillé.

### Qualité du code

- Écrans séparés par fonctionnalité (`feature/home`, `library`, `search`, `playlists`, `player`, `statistics`, `settings`), réglages dans un ViewModel dédié, code reformaté.
- Humeurs dans une énumération unique ; vérification d’humeur par requête `EXISTS`.
- Suppression groupée de l’index de recherche lors des changements de métadonnées.

### Tests et CI

- Tests JVM : numérotation disque/piste, regroupement des albums, pluriels, règle de candidats à la liaison, plan d’écriture de l’analyse, humeurs, messages d’erreur de lecture, minuterie.
- Tests Android : migration 2→3, actualisation sans écriture, liaison et retrait des titres indisponibles, minuterie de sommeil.
- Dependabot (gratuit) pour Gradle et GitHub Actions ; workflow manuel d’exécution des tests sur émulateur. Sur un dépôt privé, il consomme le quota gratuit de minutes GitHub Actions : il n’est donc pas lancé à chaque envoi.
- **Non réalisé** : analyse de style ktlint/detekt. Son ajout demande de télécharger un nouveau plugin Gradle et de traiter ses premiers signalements ; il reste à planifier.

## Pistes suivantes

### Fiabilité sur téléphone

- **Matrice matérielle audio** : vérifier Android 13 et Android 15/16, Bluetooth, appels, casque et restrictions de batterie. Critère : aucune interruption inattendue, erreurs compréhensibles et commandes système cohérentes. L’émulateur ne remplace pas ces essais.
- **Observation MediaStore en direct** : proposer une actualisation lorsque des fichiers changent pendant que l’application est ouverte. Garder l’analyse complète pour les remplacements que les métadonnées ne permettent pas de détecter.

### Organisation musicale

- **Import/export M3U8** en complément des sauvegardes JSON : prévisualiser les rapprochements, garder les titres manquants et refuser les correspondances ambiguës. Ne jamais déduire une identité du seul titre.
- **Règles de mix explicables** : compléter le classement manuel des humeurs par des règles locales choisies par l’utilisateur, comme durée, artiste, favoris et dernière écoute. Une éventuelle analyse de tempo doit être locale, facultative, mesurée et corrigeable ; ne pas présenter une estimation comme une émotion certaine.
- **Filtres de collection** : dossiers à exclure et durée minimum facultative (le choix du tri des titres existe depuis la version suivant la 0.3.0). Ne jamais supprimer les fichiers depuis un simple filtre.
- **Doublons probables** : proposer, avec confirmation, les fichiers de même titre, même artiste et durée proche mais de contenu différent (MP3 et FLAC). Seuls les fichiers identiques sont regroupés automatiquement aujourd’hui.
- **Empreinte du flux audio** : calculer l’empreinte sans les blocs de tags (ID3, métadonnées FLAC) pour qu’une modification de tags conserve l’identité. Nécessite une version d’empreinte et une migration qui garde les anciennes valeurs.
- **Textes dans les ressources Android** : déplacer les libellés dans `strings.xml` si une traduction devient nécessaire. L’interface reste en français pour le moment.

### Confort d’écoute

- **Égaliseur plus précis** : les fréquences réelles de l’appareil sont affichées depuis la 0.3.0 ; restent un réglage par bande, une préamplification négative pour réduire le risque de saturation et des essais selon les sorties audio (haut-parleur, casque, Bluetooth).
- **Continuité entre albums** : vérifier la lecture sans interruption et les métadonnées de gain lorsqu’elles existent. Ajouter une normalisation uniquement avec une stratégie locale documentée et des mesures audio ; ne pas inventer une valeur de gain.
- **Actions dans la notification** : favori et lecture aléatoire depuis la notification média.

## Pistes issues de la relecture du code 0.3.0

Constats tirés de la lecture du code source, **non mesurés ni vérifiés sur appareil**. Chaque point doit être confirmé (mesure, test ou essai) avant correction. Priorité suggérée : 1) jeton MediaStore persistant et double analyse ; 2) statistiques recalculées pendant l’écoute ; 3) égaliseur logiciel Media3.

### Performance et fiabilité

- **Statistiques recalculées toutes les 10 secondes pendant l’écoute** : l’événement d’écoute est enregistré toutes les 10 s ([PlaybackService.kt](../app/src/main/java/be/raph/pulse/playback/PlaybackService.kt)), ce qui relance l’agrégation `GROUP BY` sur tout l’historique ([MusicDatabase.kt](../app/src/main/java/be/raph/pulse/data/database/MusicDatabase.kt)) puis les calculs « écoutes récentes », accueil et statistiques. Pistes : agrégats incrémentaux ou émission filtrée (`distinctUntilChanged`, fréquence limitée). Critère : coût constant quelle que soit la taille de l’historique.
- **Jeton de changement MediaStore conservé en mémoire seulement** : `lastChangeToken` ([MusicRepository.kt](../app/src/main/java/be/raph/pulse/data/repository/MusicRepository.kt)) est perdu à chaque arrêt du processus, donc chaque démarrage à froid relance une analyse. Le conserver dans DataStore. Critère : aucun scan au démarrage si Android ne signale aucun changement.
- **Premier scan long sur une grande bibliothèque** : chaque fichier est lu en entier pour l’empreinte SHA-256, l’un après l’autre ([LocalMusicSource.kt](../app/src/main/java/be/raph/pulse/data/source/LocalMusicSource.kt)). Un parallélisme borné (2 à 4 fichiers) réduirait la durée sans modifier les identités.
- **Double analyse possible** : `refreshIfChanged()` vérifie `scanning` avant le `launch`, mais l’indicateur n’est positionné qu’à l’intérieur ([MusicViewModel.kt](../app/src/main/java/be/raph/pulse/feature/MusicViewModel.kt)). Deux reprises rapprochées peuvent enchaîner deux analyses ; le mutex évite la corruption, pas le travail en double.
- **Écriture bloquante à l’arrêt du service** : `runBlocking` sur le thread principal dans `onDestroy` peut provoquer un ANR si la base est occupée. Borner la durée (`withTimeout`).
- **Baseline Profile** (`androidx.profileinstaller`, gratuit) : démarrage et défilement plus fluides en release. Vérifier la licence et l’inscrire dans [DEPENDENCIES.md](DEPENDENCIES.md).

### Écoute

- **Égaliseur logiciel Media3** : l’effet `android.media.audiofx.Equalizer` varie selon l’appareil (nombre de bandes, refus, reprise par un effet système). Un égaliseur à filtres biquad dans un `AudioProcessor` ExoPlayer serait identique sur toutes les sorties, avec préamplification et limiteur contre la saturation. Alternative : `DynamicsProcessing` (Android 9+).
- **Mode aléatoire conservé d’une sélection à l’autre** : toucher un titre garde le mode aléatoire précédent ([PlayerController.kt](../app/src/main/java/be/raph/pulse/playback/PlayerController.kt)) ; un album peut alors se lire dans le désordre. Choisir un comportement explicite par type de sélection.
- **Titre indisponible touché sans retour** : `play()` ne fait rien si le titre choisi est indisponible. Afficher un message ou proposer « Relier à un fichier présent ».

### Nouvelles fonctions locales

- **Android Auto, montres et Assistant** — La version 1.4.0 utilise `MediaLibraryService` pour les titres, albums, playlists et favoris. Les sélections externes sont résolues dans la bibliothèque du téléphone. Restent à vérifier la projection en voiture, les commandes d’une Galaxy Watch et la reconnaissance vocale réelle. La reprise Bluetooth après arrêt complet du service reste à traiter.
- **Statistiques par période** (semaine, mois, année, tout) : l’écran liste aujourd’hui tous les titres écoutés avant les artistes ([StatisticsScreen.kt](../app/src/main/java/be/raph/pulse/feature/statistics/StatisticsScreen.kt)), rendus difficiles d’accès sur un long historique. Limiter chaque section (par exemple 20 éléments, « Voir tout ») et regrouper par artiste d’album lorsqu’il est connu.
- **Paroles locales `.lrc`** (fichier voisin ou tag intégré), synchronisées avec la position.
- **Widget d’écran d’accueil** ou tuile de réglages rapides.

### Qualité et tests

- **Tests JVM manquants** pour `PlayerController`, `MusicViewModel` et la validation JSON de `BackupManager` (couverte seulement par des tests instrumentés, non exécutés par la CI). Extraire la validation des sauvegardes en logique pure testable dans `testDebugUnitTest`.
- **Clés de la file d’attente** `"$index:$mediaId"` ([PlayerScreen.kt](../app/src/main/java/be/raph/pulse/feature/player/PlayerScreen.kt)) : chaque déplacement change les clés suivantes, ce qui recompose la liste et empêche les animations de réordonnancement.

## Évolution NAS — reportée

OpenSubsonic/Navidrome, stockage sécurisé des identifiants, pagination distante et téléchargements reprenables restent envisagés plus tard. La bibliothèque locale doit rester autonome et toute solution gratuite pour le fonctionnement prévu.

Sources techniques : [MediaStore](https://developer.android.com/training/data-storage/shared/media), [lecture en arrière-plan Media3](https://developer.android.com/media/media3/session/background-playback), [effet Equalizer Android](https://developer.android.com/reference/android/media/audiofx/Equalizer), [accessibilité Compose](https://developer.android.com/develop/ui/compose/accessibility).
