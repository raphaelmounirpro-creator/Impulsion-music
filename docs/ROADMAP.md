# Feuille de route Pulse Music

## Implémenté dans la version locale 0.3.0

- Égaliseur corrigé : activé par les curseurs et profils, état réel et bandes de l’appareil affichés.
- Albums dans l’ordre disque/piste, artiste d’album, année et ajouts récents (schéma Room 3).
- Minuterie de sommeil, reprise après erreur de lecture, saut dans la file, « Tout lire » et « Aléatoire ».
- Titres indisponibles regroupés, liaison manuelle confirmée et retrait ; journal de diagnostic local.
- Performances sur grandes bibliothèques et code découpé par fonctionnalité.

Les contrôles réels figurent dans [VALIDATION_0.3.md](VALIDATION_0.3.md).

## Implémenté dans la version 0.2.0

- Refonte inspirée de la référence : fond bleu/violet, surfaces translucides, lecteur circulaire et albums en vinyles.
- Recherche sans accents, cache des empreintes, diagnostics des fichiers illisibles et pochettes mises en cache.
- Export/import de playlists et sauvegarde des favoris, humeurs, écoutes et réglages.
- Égaliseur et profils audio locaux ; mix d’humeur classés manuellement.
- Rail sur grand écran, lecteur adaptatif et libellés d’accessibilité.
- Licence MIT et signature de production locale avec scripts de récupération.

## Priorité suivante : essais sur téléphone réel

Android 13 et Android 15/16 : permissions, Bluetooth, appels, casque, verrouillage, batterie, TalkBack, minuterie et égaliseur selon les sorties audio. Le journal de diagnostic exportable aide à rapporter les problèmes. Effectuer la sauvegarde portable de la clé de production ; le propriétaire choisit et conserve son mot de passe de récupération.

## Améliorations musicales réalisées localement

- Jeton MediaStore conservé après redémarrage et actualisation lorsque la bibliothèque change au premier plan.
- Import/export M3U8 avec aperçu, rapprochement manuel et conservation des entrées indisponibles.
- Exclusion réversible de dossiers dans la collection et la recherche.
- Statistiques sur sept jours, sur le mois ou l’année civile en cours, ou sur tout l’historique.

### Mesures sur émulateur Android 11

Les mesures utilisent la version debug et des données synthétiques. Les valeurs à chaud sont des médianes de sept exécutions.

| Contrôle | Résultat |
| --- | --- |
| Collection inchangée de 10 000 titres | 202 ms pour une analyse inchangée, 0,52 ms pour le contrôle du jeton à chaud et 5,65 ms après réouverture de Room. |
| Période de 100 événements sur un historique de 100 000 | 50,7 ms avant l’index de date, 2,1 ms avec l’index. |
| Agrégation des 100 000 événements | 48,5 ms sur la version avec l’index de date. |

Le test de collection mesure la couche dépôt et Room avec une source simulée. Un autre test valide les notifications MediaStore avec l’ajout puis la suppression d’un vrai fichier WAV. Ces résultats justifient l’index de date pour les périodes courtes. Les empreintes restent séquentielles et l’historique complet conserve son agrégation à la demande.

## Améliorations musicales suivantes

Voir [AMELIORATIONS.md](AMELIORATIONS.md) : règles de mix explicables, durée minimale facultative, empreinte du flux audio indépendante des tags, réglages audio plus fins et actions dans la notification.

## Évolution NAS — reportée

OpenSubsonic/Navidrome auto-hébergé, pagination, stockage sécurisé des identifiants, téléchargements reprenables et gestion du cache restent envisagés plus tard. Conserver le fonctionnement local et les écrans existants.

Toutes les évolutions restent soumises à la règle permanente **100 % gratuit**.
