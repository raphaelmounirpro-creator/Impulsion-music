plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
android {
    namespace = "be.raph.pulse"
    compileSdk = 36
    defaultConfig {
        applicationId = "be.raph.impulsion"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Contact sent in the User-Agent of MusicBrainz requests, as its rules require (project page, never a personal address).
        val metadataContact = (project.findProperty("pulse.metadataContact") as String?) ?: "https://github.com/raphaelmounirpro-creator/Impulsion-music"
        buildConfigField("String", "METADATA_CONTACT", "\"$metadataContact\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    // Key that signed the published v1.0.0 APKs: another key makes Android refuse updates (users would lose their data).
    // Not in git: back it up outside this PC.
    signingConfigs.getByName("debug") {
        val publishedKey = rootProject.file(".tools/android-user/debug.keystore")
        // GitHub CI builds are never published: they may use the default debug key.
        if (publishedKey.exists()) storeFile = publishedKey
        else require(System.getenv("CI") != null) { "Clé de signature absente : restaurer .tools/android-user/debug.keystore (voir docs/PRODUCTION.md)." }
    }
    val releaseStore = System.getenv("PULSE_RELEASE_KEYSTORE")
    if (!releaseStore.isNullOrBlank()) signingConfigs.create("production") {
        storeFile = file(releaseStore)
        storePassword = System.getenv("PULSE_RELEASE_STORE_PASSWORD")
        keyAlias = System.getenv("PULSE_RELEASE_KEY_ALIAS") ?: "pulse-release"
        keyPassword = System.getenv("PULSE_RELEASE_KEY_PASSWORD") ?: storePassword
    }
    buildTypes.getByName("release") {
        isMinifyEnabled = true
        isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        signingConfig = signingConfigs.findByName("production")
    }
    // One APK per architecture: yt-dlp/Python/FFmpeg binaries are large. arm64 = recent phones, armeabi-v7a = old phones, x86_64 = emulators.
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "armeabi-v7a", "x86_64"); isUniversalApk = false } }
    // youtubedl-android extracts its Python/FFmpeg payload from the native library folder.
    packaging { jniLibs.useLegacyPackaging = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets["androidTest"].assets.srcDir("schemas")
}
if (gradle.startParameter.taskNames.any { it.contains("assembleRelease", true) || it.contains("bundleRelease", true) }) {
    require(!System.getenv("PULSE_RELEASE_KEYSTORE").isNullOrBlank() && !System.getenv("PULSE_RELEASE_STORE_PASSWORD").isNullOrBlank()) {
        "Signature de production absente : utiliser scripts/build-release.ps1 ou les variables PULSE_RELEASE_* décrites dans docs/PRODUCTION.md."
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
tasks.register("dependencyInventory") {
    doLast {
        val coordinates = configurations.getByName("debugRuntimeClasspath").resolvedConfiguration.resolvedArtifacts
            .map { it.moduleVersion.id.toString() }.distinct().sorted()
        rootProject.file("docs/runtime-dependencies.txt").writeText(coordinates.joinToString("\n", postfix = "\n"))
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }
dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.08.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.3")
    implementation("androidx.navigation:navigation-compose:2.9.3")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.work:work-runtime-ktx:2.10.3")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    // Already shipped by the library; declared to update yt-dlp's version key after a verified update (EngineUpdater).
    implementation("io.github.junkfood02.youtubedl-android:common:0.18.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.room:room-testing:2.7.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.08.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
