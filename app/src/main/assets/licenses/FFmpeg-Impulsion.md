# FFmpeg et FFprobe dans Impulsion Music depuis la version 1.3.0

Sur arm64-v8a et x86_64, le wrapper youtubedl-android 0.18.1 charge les exécutables et bibliothèques partagées de la [distribution Android GPL de tqk2811](https://github.com/tqk2811/FFmpegBuild/releases/tag/Release-Android-2026-08-06). Les fichiers sont reconditionnés dans l’AAR par les tâches `prepareFFmpeg` et `patchedFFmpeg` de `app/build.gradle.kts`.

| Archive Android GPL shared full | SHA-256 |
|---|---|
| arm64-v8a | `de9dc93d99378f6c5fa42fc041c8dc534cddc8665a6fd748d6163f75085eefad` |
| x86_64 | `4c4c6150603ba5f11884053ab9b6bb8ee3a02371493a9dc2925ede6010fe2b60` |

Copyright des contributeurs FFmpeg. [Sources FFmpeg n8.1.2-21-gce3c09c101](https://github.com/FFmpeg/FFmpeg/tree/ce3c09c101) et [scripts de construction des bibliothèques](https://github.com/tqk2811/FFmpegBuild/tree/af6cd3f/android). Le texte de la GPL version 3 est fourni dans `GPL-3.0.txt`. Les composants tiers conservent leurs licences.

La variante armeabi-v7a conserve le FFmpeg 7.1.1 de [youtubedl-android 0.18.1](https://github.com/yausername/youtubedl-android).
