# Validation Pulse Music 0.2.0 — 9 novembre 2026

Rapport de validation locale de la version de développement et de la candidate signée pour la production. La distribution GitHub correspondante est décrite dans les [notes de préversion 0.2.0](releases/v0.2.0.md). La version 0.1.0 reste distincte.

## Contrôles exécutés

| Contrôle | Résultat |
| --- | --- |
| Tests JVM debug | 15 tests, 0 échec |
| Tests JVM release | Les mêmes 15 tests, 0 échec |
| Tests instrumentés sur Android 11/API 30 | 10 tests, 0 échec |
| Android Lint debug | 0 erreur, 21 avertissements non bloquants |
| Android Lint release | 0 erreur, 23 avertissements non bloquants |
| Compilation debug et APK de tests | Réussite |
| Compilation release avec R8 et réduction des ressources | Réussite |
| Signature des APK | Vérifiée avec apksigner ; schéma v2 valide |
| Mise à jour debug 0.1.0→0.2.0 | Certificat identique vérifié |
| Certificat de production | Correspond à docs/release-certificate-sha256.txt, RSA 3072 bits |
| Démarrage de la release sur émulateur vierge | Réussite, aucun crash AndroidRuntime relevé |
| Export puis import via sélecteur de documents dans la release | JSON PulseMusic version 1 produit ; confirmation de fusion affichée |

Il y a **25 cas de test distincts** : les tests JVM ont été exécutés sur les deux variantes, sans être comptés deux fois dans ce total.

## Couverture fonctionnelle

- Identités stables, déplacements, remplacements, doublons et fichiers temporairement indisponibles.
- Migration Room 1→2 : favoris et playlists préservés, index de recherche reconstruit.
- Recherche sans accents/ligatures, requêtes multi-mots compatibles avec SQLite Android, ponctuation littérale et requêtes bornées.
- Collection synthétique de **10 000 titres** : deux synchronisations, identifiants conservés, recherche ciblée et limite de résultats contrôlées. Dernière mesure enregistrée : **12 785 ms** pour l’ensemble de ce scénario sur l’émulateur. Il s’agit de métadonnées synthétiques, sans lecture de 10 000 fichiers musicaux : ce n’est pas une mesure d’un scan physique complet.
- Sauvegardes complètes et playlists seules, fusion sur des identités locales différentes, second import sans doublons, restauration de morceaux absents en état indisponible, rejet d’un fichier avec références incohérentes.
- Humeurs et profils audio inclus dans la sauvegarde ; profils d’égaliseur créés, appliqués et supprimés depuis l’interface.
- Remplacement d’un WAV valide par des octets corrompus : problème signalé, favori conservé.
- Lecture réelle Media3 d’un WAV, progression, file, aléatoire, répétition et lecture écran verrouillé.
- Parcours Compose : recherche, création/renommage/suppression confirmée de playlist, paramètres, Retour et égaliseur.

L’égaliseur était signalé connecté au lecteur sur l’émulateur utilisé pour les captures. La correspondance des gains aux fréquences et leur bornage sont testés ; aucune mesure acoustique ou validation subjective de la qualité du son n’est revendiquée.

## Contrôle visuel et accessibilité

Captures natives contrôlées :

- Téléphone : 432 × 936 px, densité 180, thème sombre, police normale.
- Texte agrandi à **160 %** : lecteur et commandes accessibles par défilement.
- Paysage : 936 × 432 px, disque cadré et commandes dans une seconde colonne défilante.
- Grande fenêtre : 864 × 800 px, densité 160, rail de navigation et grille de vinyles.

Les textes sombres sur fond sombre et le cadrage du vinyle en paysage ont été corrigés après inspection. Les captures finales montrent les corrections. Les contrôles interactifs utilisent les composants Material natifs, des libellés d’action, des états et des cibles tactiles de 48 dp minimum. Les curseurs exposent une plage ajustable et la position de lecture.

Les scénarios de grande fenêtre ont été simulés sur émulateur ; aucun modèle de tablette physique n’a été testé. TalkBack complet sur appareil, navigation au lecteur d’écran, commandes Bluetooth/casque, appels, qualité sonore, batterie constructeur et Android 13/15/16 restent à vérifier.

## Vérification manuelle de la release

Un second émulateur vierge API 30 a reçu l’APK release signé. Le lancement a réussi. Depuis Paramètres, l’export complet a créé un JSON de 284 octets, valide et sans données musicales sur cette installation vide. Le même fichier a été sélectionné dans DocumentsUI au clavier, puis la fusion confirmée ; le message de réussite est apparu. Les restaurations avec données non vides sont couvertes par les tests instrumentés.

## Artefacts locaux

| APK | SHA-256 |
| --- | --- |
| output/apk/Pulse-Music-0.2.0-debug.apk | 26106FA4CDFC1EEE3881C80E5FA96409419DCD2FC83C38CCB832E3F4876C9C80 |
| output/apk/Pulse-Music-0.2.0-release.apk | 9910E6A3088AA487F89D318C24CB54567CCE22433D9A2ED3A06B4B509638C4D5 |

Le debug permet de mettre à jour le debug précédent avec la même clé. La release possède une autre signature : lire [PRODUCTION.md](PRODUCTION.md) avant d’envisager un changement de variante. Ne jamais désinstaller avant d’avoir exporté les données nécessaires.

Les empreintes figurent aussi dans `output/apk/SHA256SUMS-0.2.0.txt`. Rapports Gradle : `app/build/reports/tests/`, `lint-results-debug.html`, `lint-results-release.html`. Résultat Android final : `output/qa/instrumentation.txt`. Captures : `output/qa-v02/`, dont des copies représentatives dans `docs/images/v02-*.png`. Logs : `.tools/v02-final-layout-*.log`.

La clé privée et le mot de passe protégé restent hors Git. La sauvegarde portable de récupération **n’a pas été réalisée automatiquement** : elle exige que le propriétaire choisisse et conserve son mot de passe avec le script prévu.

## Limites techniques documentées

Le scan incrémental repose sur les métadonnées de modification ; un remplacement invisible à ces métadonnées impose l’analyse complète. Une modification des tags intégrés change l’empreinte. Les recherches larges sont limitées à 500 résultats, les JSON à 32 Mo. La transaction de restauration protège Room ; les préférences sont écrites séparément après celle-ci. Une corruption en cours de flux peut ne se révéler que pendant la lecture. Les mix sont classés manuellement et l’égaliseur dépend des effets disponibles sur l’appareil.
