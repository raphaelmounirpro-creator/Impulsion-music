# Signature de production et licence

Le code propre à Pulse Music est sous licence **MIT**, conformément au choix de l’utilisateur. Les bibliothèques conservent leurs licences respectives ; les textes et l’inventaire sont embarqués dans `assets/licenses/`.

## Signature locale pérenne

Une clé RSA 3072 bits a été créée pour Pulse Music, avec une validité de 10 000 jours. Elle reste dans `.tools/signing/pulse-release.jks`, hors Git. Son mot de passe aléatoire est chiffré par Windows DPAPI dans `password.dpapi` ; seul le compte Windows qui l’a créé peut le déchiffrer. Le dossier est limité à ce compte et à SYSTEM.

Le certificat public est identifié par `release-certificate-sha256.txt`. Le script de compilation compare ce certificat avant chaque build pour éviter de signer accidentellement avec une autre clé. Ce fichier public ne permet pas de signer une application.

Sur ce PC, lancer avec le compte Windows propriétaire de la clé, JAVA_HOME et ANDROID_HOME définis :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/build-release.ps1
```

Ce script vérifie la clé, exécute les tests JVM et Lint de la variante release, puis produit `app/build/outputs/apk/release/app-release.apk` avec réduction de code et de ressources. Il ne transmet pas la clé à un service et ne publie pas l’APK.

Pour une nouvelle installation de développement, créer une signature uniquement si aucune n’existe :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/prepare-release-signing.ps1
```

Le script refuse de remplacer une clé existante. Ne pas en créer une nouvelle pour chaque version. Conserver la clé est indispensable aux mises à jour des APK signés avec celle-ci.

## Sauvegarde de récupération à effectuer par le propriétaire

DPAPI protège le secret sur ce PC mais ne remplace pas une sauvegarde portable. Avant une distribution durable, lancer :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/export-signing-backup.ps1
```

Ce script demande un mot de passe de récupération, puis exporte la même clé dans un conteneur PKCS12 chiffré. Copier ce fichier sur un support sûr hors de ce PC et conserver le mot de passe séparément. Cette opération nécessite le choix et la conservation du mot de passe par le propriétaire ; elle n’est pas présentée comme réalisée automatiquement.

Pour reconstruire sur un autre système, configurer `PULSE_RELEASE_KEYSTORE`, `PULSE_RELEASE_STORE_PASSWORD`, `PULSE_RELEASE_KEY_ALIAS` et éventuellement `PULSE_RELEASE_KEY_PASSWORD`, puis exécuter `assembleRelease`. Ne jamais écrire leurs valeurs dans un fichier versionné, une ligne de commande journalisée ou le README.

## Clé des APK publiés (Impulsion Music)

Les APK des releases GitHub v1.0 et v1.1 (variante debug) et v1.2 (variante release) sont signés avec `.tools/android-user/debug.keystore` (empreinte SHA-256 du certificat : `e8de99cd466a9959faa1d6f95a1f828110bb058049e4c5cead6cbdff96e1062e`). `app/build.gradle.kts` utilise cette clé pour les builds debug et, sans `PULSE_RELEASE_*`, pour les builds release : la 1.2 s’installe ainsi par-dessus la 1.1 en conservant les données. Les builds release restent non débogables et réduits par R8. L’absence de la clé fait échouer la compilation locale (la CI GitHub, jamais publiée, utilise la clé par défaut). Une autre clé empêcherait les utilisateurs de mettre à jour l’app sans la désinstaller, donc sans perdre leurs données. Ce fichier n’est pas versionné : en garder une copie hors de ce PC.

`scripts/build-release.ps1` signe avec la clé de production `pulse-release.jks` (identifiant historique Pulse Music). Ne pas l’utiliser pour les APK Impulsion publiés : Android refuserait de mettre à jour les versions déjà installées. Changer de clé exigerait une sauvegarde, une désinstallation puis une restauration, à annoncer clairement aux utilisateurs.

## Passage depuis l’APK debug

L’APK de débogage 0.1.0 et le nouvel APK debug 0.2.0 utilisent la même signature locale. Le nouvel APK debug peut donc mettre à jour la version précédente en conservant ses données, sous réserve des contrôles habituels d’Android.

La signature de production est différente. Android refusera une mise à jour directe de debug vers release avec le même identifiant d’application. Procédure : mettre d’abord à jour vers le debug 0.2.0, exporter une sauvegarde depuis Paramètres, vérifier que le fichier existe, puis seulement envisager la désinstallation du debug et l’installation de la release. Importer ensuite la sauvegarde et actualiser la bibliothèque. **Ne pas désinstaller avant la sauvegarde.** Les fichiers audio ne sont pas inclus dans le JSON.

## Conditions avant une diffusion de production

La présence d’une signature valide ne prouve pas que tous les usages matériels ont été testés. Confirmer sur téléphone réel Android récent : Bluetooth, appels, focus audio, casque, notifications, batterie et lecteur d’écran. Vérifier la sauvegarde de la clé de récupération. Aucun compte cloud, abonnement ou service de publication payant n’est imposé pour distribuer un APK signé.
