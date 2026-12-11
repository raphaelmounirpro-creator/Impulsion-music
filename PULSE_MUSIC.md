# PROMPT CODEX — PULSE MUSIC

## Rôle et mission

Tu es un développeur Android senior spécialisé en Kotlin, Jetpack Compose, AndroidX Media3 et architecture logicielle.

Ta mission est de créer **Pulse Music**, une application Android de lecture musicale locale, moderne, stable et évolutive vers un serveur NAS personnel.

L'application doit s'inspirer de l'expérience utilisateur de Deezer et Spotify tout en possédant sa propre identité graphique.

Tu dois produire une application Android fonctionnelle, et non une simple interface de démonstration.

Travaille de manière autonome, méthodique et progressive.

**Source de vérité :** utilise le cahier des charges Pulse Music fourni avec ce prompt. En cas d'ambiguïté, privilégie la solution la plus simple compatible avec les objectifs.

---

## 1. Initialisation obligatoire

Commence par examiner les fichiers existants du projet.

Si le projet est vide, initialise une application Android native.

Avant de développer les fonctionnalités, crée ou mets à jour les fichiers :

- `AGENTS.md`
- `README.md`
- `.gitignore`

`AGENTS.md` doit contenir l'ensemble des règles de développement définies dans ce prompt.

Si des règles existent déjà, conserve celles qui sont compatibles et signale les conflits éventuels.

## 2. Stack technique imposée

Utilise :

- Kotlin.
- Jetpack Compose.
- Material 3.
- AndroidX Media3 / ExoPlayer.
- MediaSessionService.
- Room / SQLite.
- MediaStore.
- Kotlin Coroutines.
- StateFlow et Flow.
- DataStore.
- Navigation Compose.
- Gradle avec Kotlin DSL.

Utilise les versions stables et compatibles des dépendances, vérifiées dans la documentation officielle.

Ne choisis pas de versions arbitraires.

Ne mélange pas des générations incompatibles de bibliothèques.

Pour la version initiale, aucune connexion serveur n'est nécessaire.

## 3. Règles de développement permanentes

### KISS

Utilise toujours la solution la plus simple qui répond correctement au besoin.

Évite la sur-ingénierie.

### SOLID

Applique les principes SOLID lorsque cela améliore réellement la maintenabilité.

Une classe, un module ou une fonction doit avoir une responsabilité claire.

### Clean Code

- Noms explicites.
- Fonctions courtes.
- Aucun code mort.
- Aucune duplication injustifiée.
- Gestion explicite des erreurs.
- Commentaires seulement lorsqu'ils apportent une valeur réelle.
- Pas de classes abstraites inutiles.
- Pas de dépendances superflues.

### Architecture

Utilise une architecture MVVM avec Repository.

Sépare clairement :

1. Interface utilisateur.
2. Gestion des états.
3. Logique métier.
4. Persistance des données.
5. Accès aux fichiers musicaux.
6. Gestion de la lecture audio.

Évite de créer de nombreux modules Gradle dès le début.

Un module Android bien structuré en packages est suffisant pour la V1.

### Qualité

- L'application doit compiler après chaque étape.
- Les nouvelles fonctionnalités doivent être testées.
- Les erreurs de compilation doivent être corrigées avant de poursuivre.
- Ne jamais remplacer une fonctionnalité réelle par des données fictives sans le signaler.
- Ne jamais annoncer qu'un test est réussi sans l'avoir exécuté.
- Ne jamais supprimer une fonctionnalité existante sans justification.
- Préserver les données utilisateur pendant les évolutions.

## 4. Structure de projet recommandée

Organise le code de manière claire :

```text
app/
  src/main/java/.../
    MainActivity.kt

    core/
      model/
      designsystem/
      utils/

    data/
      local/
      database/
      repository/
      source/

    playback/
      PlaybackService.kt
      PlayerController.kt

    feature/
      home/
      library/
      search/
      playlists/
      player/
      statistics/
      settings/

    navigation/
      AppNavigation.kt
```

Adapte la structure si nécessaire, mais justifie toute complexité supplémentaire.

## 5. Design System — Dark Premium

Créer une identité visuelle originale nommée Pulse Music.

Palette de base :

- Background : `#0B0B10`
- Surface : `#171720`
- Elevated Surface : `#242431`
- Primary : `#8B5CF6`
- Secondary : `#EC4899`
- Text Primary : `#F8FAFC`
- Text Secondary : `#A1A1AA`

### Direction artistique

Créer une interface :

- Moderne.
- Premium.
- Sombre.
- Musicale et immersive.
- Minimaliste.
- Fluide.
- Lisible.

### Composants communs

Créer des composants réutilisables :

- `MusicCard`
- `AlbumCard`
- `ArtistCard`
- `TrackRow`
- `PlaylistCard`
- `MiniPlayer`
- `PlayerControls`
- `ProgressSlider`
- `EmptyState`
- `LoadingState`
- `ErrorState`

Les composants doivent être accessibles et correctement dimensionnés pour le tactile.

### Animations

Animations légères uniquement :

- Apparition des écrans.
- Transition mini-lecteur vers lecteur complet.
- Changements d'état des commandes.
- Animations des pochettes lorsque cela est pertinent.

Éviter les animations permanentes coûteuses en batterie.

Respecter les préférences d'accessibilité, notamment la réduction des animations lorsque disponible.

## 6. Navigation

Créer les écrans suivants :

1. Accueil.
2. Bibliothèque.
3. Recherche.
4. Playlists.
5. Lecteur plein écran.
6. Statistiques.
7. Paramètres.

Prévoir une navigation inférieure pour les sections principales.

Le mini-lecteur doit rester visible dans les écrans principaux lorsqu'un morceau est chargé.

La navigation ne doit jamais interrompre la lecture.

Gérer correctement le bouton Retour Android et la navigation par gestes.

## 7. Bibliothèque musicale locale

Créer `LocalMusicSource`.

Utiliser Android MediaStore pour lire les fichiers musicaux indexés par le système.

Gérer correctement les autorisations selon la version Android :

- `READ_MEDIA_AUDIO` sur Android 13+.
- `READ_EXTERNAL_STORAGE` uniquement sur les versions qui le nécessitent.

Ne pas demander d'accès général à tous les fichiers.

Ne pas demander de permissions inutiles.

### Fonctionnalités

- Scanner les fichiers musicaux.
- Extraire les métadonnées.
- Récupérer les pochettes si disponibles.
- Classer les titres.
- Indexer les albums et artistes.
- Permettre la recherche rapide.
- Rafraîchir la bibliothèque.
- Détecter les fichiers supprimés ou déplacés.
- Gérer les fichiers corrompus.

Les opérations lourdes doivent être exécutées hors du thread principal.

Prévoir des états explicites de chargement, succès, bibliothèque vide et erreur.

## 8. Identifiants musicaux persistants

Ne jamais utiliser uniquement l'identifiant MediaStore comme clé permanente des données utilisateur.

Créer un identifiant interne stable pour chaque morceau.

Distinguer :

- `trackId` : identité interne.
- `sourceId` : source musicale.
- `externalId` : identifiant dans cette source.
- `contentUri` : ressource de lecture actuelle.

Prévoir des informations complémentaires pour rapprocher les fichiers lors d'une réindexation.

Le rapprochement doit être prudent et déterministe.

Ne jamais considérer que deux fichiers sont identiques sur la seule base du titre.

Ne jamais effacer définitivement les favoris ou playlists lors d'une disparition temporaire.

Documenter les limites éventuelles de détection des déplacements et remplacements de fichiers.

## 9. Moteur de lecture audio

Utiliser AndroidX Media3 et ExoPlayer.

Créer un service de lecture indépendant des écrans.

Le moteur doit prendre en charge :

- Lecture.
- Pause.
- Précédent.
- Suivant.
- Recherche dans le morceau.
- Répétition.
- Lecture aléatoire.
- File d'attente dynamique.
- Réorganisation de la file.
- Lecture en arrière-plan.
- Notification média.
- Commandes Bluetooth et casque.
- Gestion de l'audio focus.
- Gestion du débranchement audio.
- Reprise de lecture lorsque possible.

Le lecteur doit rester actif lorsque l'application passe en arrière-plan et pendant le verrouillage de l'écran.

Utiliser une seule source de vérité pour l'état du lecteur.

Les écrans Compose doivent observer cet état sans créer leurs propres instances d'ExoPlayer.

## 10. Base de données Room

Créer les entités et DAO nécessaires :

- Track.
- MusicSource.
- Playlist.
- PlaylistTrack.
- Favorite.
- ListeningEvent.
- PlaybackState.

Prévoir les identifiants, index et relations utiles.

Créer une structure pour les futurs téléchargements seulement si elle apporte une utilité concrète dès la V1 ; ne pas implémenter de système réseau fictif.

Utiliser Flow pour observer les changements pertinents.

Prévoir les migrations Room.

Ne pas utiliser `fallbackToDestructiveMigration` comme stratégie normale.

Les playlists et favoris doivent être conservés après redémarrage.

## 11. Playlists et favoris

Implémenter :

- Création de playlist.
- Modification du nom.
- Suppression après confirmation.
- Ajout de morceaux.
- Suppression de morceaux.
- Réorganisation.
- Lecture d'une playlist.
- Ajout et retrait des favoris.
- Écran regroupant les favoris.

Toutes les opérations doivent être persistées.

## 12. Recherche

Implémenter une recherche réactive dans la bibliothèque.

La recherche doit fonctionner sur :

- Titres.
- Artistes.
- Albums.

Utiliser les capacités de Room appropriées, avec des requêtes indexées lorsque nécessaire.

Prévoir un debounce raisonnable pour éviter les requêtes inutiles à chaque frappe.

## 13. Statistiques

Enregistrer les événements d'écoute utiles.

Implémenter :

- Nombre de lectures.
- Temps d'écoute.
- Dernière écoute.
- Titres populaires.
- Artistes populaires.
- Historique récent.

Éviter les comptages multiples provoqués par une recréation d'Activity ou par un simple changement d'écran.

Documenter la règle de comptabilisation d'une écoute.

## 14. Préparation du futur NAS

L'application est d'abord locale.

Ne développe pas de serveur NAS pendant cette mission.

Prévois toutefois une architecture permettant de brancher une source musicale distante.

Définir un contrat simple du type :

```kotlin
interface MusicSource {
    val sourceId: String

    suspend fun getTracks(): List<Track>
    suspend fun getAlbums(): List<Album>
    suspend fun getArtists(): List<Artist>

    suspend fun search(query: String): List<Track>

    suspend fun resolvePlayback(
        trackId: String
    ): PlaybackResource
}
```

Ce contrat est indicatif et peut être ajusté selon les besoins réels, notamment pour la pagination et les résultats réactifs.

`PlaybackResource` doit représenter une ressource lisible, sans supposer qu'il s'agit toujours d'un chemin local.

L'implémentation initiale est `LocalMusicSource`.

Une future implémentation `NasMusicSource` permettra d'utiliser un serveur musical compatible OpenSubsonic.

Prévoir conceptuellement :

- Pistes locales.
- Pistes distantes.
- Pistes téléchargées.
- États de disponibilité.
- Identifiants de source.
- Résolution d'une URL ou URI de lecture.

Ne pas créer un faux serveur ou de données NAS artificielles.

## 15. Préparation du cache

Séparer la logique de lecture de la logique de stockage.

Prévoir la possibilité future de :

- Télécharger un morceau distant.
- Télécharger un album.
- Utiliser un morceau en cache.
- Gérer un téléchargement interrompu.
- Supprimer des téléchargements.
- Contrôler l'espace disque.

La V1 n'a pas besoin d'effectuer de téléchargements réseau.

## 16. Sécurité et confidentialité

- Aucun compte obligatoire.
- Aucun accès réseau requis pour la V1. Exception facultative décidée par le propriétaire le 25/11/2026 : recherche de métadonnées et de pochettes via MusicBrainz et Cover Art Archive (gratuits, sans compte ni clé), à la demande ou par réglage explicite, limitée au titre, à l'artiste et à l'album. Toutes les autres fonctions restent hors ligne.
- Aucune collecte de données personnelles.
- Aucune clé secrète intégrée au code.
- Aucune permission excessive.
- Ne jamais demander `MANAGE_EXTERNAL_STORAGE` sans nécessité démontrée.
- Protéger les futures informations de connexion NAS.
- Ne pas enregistrer les futurs mots de passe ou jetons en clair.
- Ne pas journaliser de données sensibles.

## 17. Stratégie de développement

Travaille dans cet ordre :

### Étape 1 — Fondations

- Initialisation Android.
- Configuration Gradle.
- `AGENTS.md` et README.
- Architecture.
- Thème.
- Navigation.
- Écrans de base.

**Validation :** l'application compile et les écrans sont navigables.

### Étape 2 — Bibliothèque

- Permissions.
- MediaStore.
- Scan musical.
- Modèles.
- Room.
- Liste des titres, artistes et albums.

**Validation :** l'application affiche les véritables fichiers du téléphone.

### Étape 3 — Lecture

- Media3.
- Service de lecture.
- MediaSession.
- Lecture audio.
- Mini-lecteur.
- Lecteur plein écran.
- Notifications et commandes système.

**Validation :** la musique continue écran verrouillé.

### Étape 4 — Gestion musicale

- Recherche.
- Favoris.
- Playlists.
- File d'attente.
- Aléatoire.
- Répétition.

**Validation :** les données et paramètres restent corrects après redémarrage.

### Étape 5 — Statistiques

- Historique.
- Temps d'écoute.
- Classements.
- Écran de statistiques.

**Validation :** les statistiques correspondent aux événements réellement enregistrés.

### Étape 6 — Finitions

- Animations discrètes.
- États d'erreur.
- Optimisation des listes.
- Gestion des pochettes.
- Accessibilité.
- Tests.
- Correction des bugs.
- Documentation.
- APK de test si l'environnement le permet.

## 18. Tests obligatoires

Créer des tests pertinents pour :

- La persistance Room.
- Les favoris.
- Les playlists.
- Les identifiants musicaux.
- Les morceaux indisponibles.
- La recherche.
- La comptabilisation des écoutes.
- La gestion de la file d'attente.

Vérifier également les comportements de lecture et de permissions sur un appareil ou émulateur lorsque disponible.

Si aucun environnement Android opérationnel n'est disponible, identifier clairement les vérifications non réalisées.

## 19. Git et historique

- Faire des modifications cohérentes.
- Utiliser des commits explicites lorsque Git est disponible.
- Ne pas committer de fichiers générés inutiles.
- Ne pas inclure de secrets.
- Conserver un historique compréhensible des étapes.

## 20. Documentation

Le README doit expliquer :

- Le fonctionnement de Pulse Music.
- Les fonctionnalités disponibles.
- Les prérequis.
- L'installation dans Android Studio.
- La compilation.
- L'exécution sur émulateur ou smartphone.
- Les permissions.
- Les tests.
- La génération d'un APK.
- Les limites connues.
- L'architecture prévue pour le NAS.

## 21. Consignes d'exécution finales

Commence par examiner le projet existant.

Crée `AGENTS.md`, puis établis un plan court et concret.

Développe ensuite l'application dans l'ordre défini.

Ne t'arrête pas à une simple proposition d'architecture.

Écris le code réel, les écrans, la persistance et le moteur audio.

Utilise de vrais fichiers locaux et des données persistantes.

Après chaque grande étape :

1. Vérifie la compilation si l'environnement le permet.
2. Exécute les tests disponibles.
3. Corrige les erreurs détectées.
4. Actualise la documentation.
5. Poursuis vers l'étape suivante.

Ne présente jamais une fonctionnalité comme terminée si elle n'est pas opérationnelle.

À la fin, fournis :

- Le résumé des fonctionnalités développées.
- L'architecture réellement créée.
- Les tests et leurs résultats.
- Les commandes de compilation.
- Le chemin du fichier APK si généré.
- Les limitations restantes.
- Les prochaines étapes pour intégrer un NAS.

**Priorité absolue : une application Android musicale locale réellement utilisable, stable et agréable, avant toute fonctionnalité réseau avancée.**

---

## 22. Résultat attendu — Pulse Music, version 1

### Objectif initial

- Une application Android fonctionnelle livrée sous forme d’APK.
- La lecture de la musique locale entièrement hors ligne.
- Des données persistantes : bibliothèque, playlists, favoris, historique, statistiques et état de lecture utile à la reprise.
- Aucun compte, aucune authentification et aucune infrastructure externe nécessaires au fonctionnement de la V1.

### Évolution ultérieure

Ajouter un serveur musical personnel compatible OpenSubsonic, le streaming depuis le NAS et le téléchargement de morceaux sur Android.

Construire dès maintenant une bibliothèque indépendante de sa source musicale. Lors du passage au NAS, les écrans de recherche, albums, playlists et lecteur doivent pouvoir rester largement identiques.

Commencer par les fondations, la bibliothèque locale et Media3, puis ajouter les fonctions de gestion musicale. Vérifier très tôt que l’application lit réellement la musique du téléphone, avant de développer une interface élaborée.

La V1 ne comprend ni serveur NAS, ni streaming distant, ni téléchargement réseau. Ces évolutions doivent être préparées par des contrats simples, sans implémentations fictives.

## 23. RÈGLE OBLIGATOIRE — PROJET 100 % GRATUIT

Pulse Music doit être développé exclusivement avec des technologies, bibliothèques, outils et services utilisables gratuitement pour les fonctionnalités prévues.

### Exigences absolues

- Aucun abonnement obligatoire.
- Aucun achat intégré.
- Aucune publicité.
- Aucune API payante.
- Aucun service cloud payant.
- Aucun SDK commercial nécessitant une licence payante.
- Aucun système de crédits ou de quotas payants.
- Aucune dépendance à un serveur commercial.
- Aucune fonction essentielle bloquée derrière un paiement.
- Aucune collecte ou vente de données personnelles.

### Logiciels et licences

Privilégier les solutions gratuites et open source, avec des licences compatibles avec le projet.

Vérifier la licence et les conditions d’utilisation de chaque dépendance avant son intégration.

Ne pas utiliser de service qui deviendrait payant pour assurer le fonctionnement normal de l’application.

### Fonctionnement autonome

L’application Android doit fonctionner entièrement hors ligne, sans authentification et sans infrastructure externe.

### Évolution NAS

Privilégier des solutions auto-hébergées gratuites comme Navidrome et les protocoles ouverts comme OpenSubsonic.

Ne pas imposer de plateforme cloud, d’hébergement payant ou d’abonnement pour accéder à la bibliothèque musicale.

### En cas de limitation

Si une fonctionnalité nécessite normalement un service payant, rechercher une alternative gratuite ou une implémentation locale.

Si aucune solution gratuite satisfaisante n’existe, expliquer la limitation et ne pas intégrer automatiquement de service payant.

**Cette règle est permanente et prioritaire pour toutes les futures évolutions de Pulse Music.**
