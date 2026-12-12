# Dépendances et gratuité

Vérification initiale : 8 novembre 2026 ; mise à jour par lots le 12 décembre 2026 (dernières versions compatibles avec AGP 8.11 et compileSdk 36 : Compose BOM 2026.08+ exige AGP 9.1 et compileSdk 37). Versions stables épinglées pour une chaîne cohérente, sans chercher à utiliser systématiquement la version la plus récente. Aucun SDK publicitaire, analytics, API à crédits ou service cloud. Les téléchargements Maven concernent la compilation, pas le fonctionnement de l'APK.

| Famille | Versions retenues | Licence déclarée |
| --- | --- | --- |
| Android Gradle Plugin / Gradle | 8.11.1 / 8.13 | Apache-2.0 |
| Kotlin et plugin Compose | 2.2.20 | Apache-2.0 |
| KSP | 2.2.20-2.0.3 | Apache-2.0 |
| Compose BOM / Material 3 / icônes | 2026.06.01 | Apache-2.0 |
| Activity Compose | 1.12.4 | Apache-2.0 |
| Lifecycle / Navigation Compose | 2.10.0 / 2.9.8 | Apache-2.0 |
| Room et compilateur | 2.8.5 | Apache-2.0 |
| DataStore Preferences | 1.3.0 (inclut protobuf, BSD-3-Clause) | Apache-2.0 |
| Coroutines Android | 1.11.0 | Apache-2.0 |
| Media3 ExoPlayer / Session | 1.11.1 | Apache-2.0 |
| WorkManager | 2.12.0 | Apache-2.0 |
| kotlinx-serialization (contrainte, via Navigation et room-testing) | 1.8.1 | Apache-2.0 |
| JUnit (tests) | 4.13.2 | EPL-1.0 |
| AndroidX Test | Runner 1.7.0 / JUnit extension 1.3.0 | Apache-2.0 |

Sources officielles consultées :

- [Compatibilité AGP 8.11, Gradle 8.13 et JDK 17](https://developer.android.com/build/releases/agp-8-11-0-release-notes).
- [Versions Kotlin](https://kotlinlang.org/docs/releases.html), [KSP](https://github.com/google/ksp/releases), [plugin du compilateur Compose](https://developer.android.com/jetpack/androidx/releases/compose-kotlin).
- [Compose BOM](https://developer.android.com/develop/ui/compose/bom/bom-mapping), [Activity](https://developer.android.com/jetpack/androidx/releases/activity), [Lifecycle](https://developer.android.com/jetpack/androidx/releases/lifecycle), [Navigation](https://developer.android.com/jetpack/androidx/releases/navigation).
- [Room](https://developer.android.com/jetpack/androidx/releases/room), [DataStore](https://developer.android.com/jetpack/androidx/releases/datastore), [Media3](https://developer.android.com/jetpack/androidx/releases/media3).
- Licences [AndroidX](https://github.com/androidx/androidx/blob/androidx-main/LICENSE.txt), [Media3](https://github.com/androidx/media/blob/release/LICENSE), [Kotlin](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt), [Coroutines](https://github.com/Kotlin/kotlinx.coroutines/blob/master/LICENSE.txt), [JUnit](https://github.com/junit-team/junit4/blob/main/LICENSE-junit.txt).

## Outils d’intégration continue (hors APK)

Vérification : 10 novembre 2026. Ces outils ne sont pas embarqués dans l’application.

| Outil | Version épinglée | Licence | Usage |
| --- | --- | --- | --- |
| [ReactiveCircus/android-emulator-runner](https://github.com/ReactiveCircus/android-emulator-runner) | v2.38.0 (`a421e438…`) | Apache-2.0 | Workflow manuel des tests instrumentés |
| Dependabot (fonction GitHub) | — | Service gratuit de GitHub | Propositions de mises à jour Gradle et Actions, relues avant fusion |

Sur un dépôt privé, les workflows consomment le quota gratuit de minutes GitHub Actions ; le workflow émulateur n’est donc lancé qu’à la demande. La version 0.3.0 n’ajoute aucune dépendance d’exécution : l’inventaire `runtime-dependencies.txt` est inchangé.

Les 130 coordonnées Maven du debug incluent le wrapper FFmpeg et le manifeste de test Compose. Voir [les licences Maven](RUNTIME_LICENSES.md) et [la provenance des binaires natifs](../app/src/main/assets/licenses/FFmpeg-Impulsion.md). Le code de Pulse Music reste sous MIT. L’APK combiné relève de la GPL-3.0.

La première compilation de la 1.3.0 demande `curl` et `tar` avec prise en charge de XZ. Gradle vérifie les deux archives avant extraction et les conserve dans son cache pour les compilations hors ligne. Cette étape ne s’exécute jamais sur le téléphone.
