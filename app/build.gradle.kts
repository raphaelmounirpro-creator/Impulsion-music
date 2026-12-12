import com.android.build.api.instrumentation.*
import org.objectweb.asm.*
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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
        versionCode = 8
        versionName = "1.3.3"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Contact sent in the User-Agent of MusicBrainz requests, as its rules require (project page, never a personal address).
        val metadataContact = (project.findProperty("pulse.metadataContact") as String?) ?: "https://github.com/raphaelmounirpro-creator/Impulsion-music"
        buildConfigField("String", "METADATA_CONTACT", "\"$metadataContact\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    // Keep instrumented tests away from the user's release database and edit journal.
    buildTypes.getByName("debug") { applicationIdSuffix = ".qa" }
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
        // Published APKs: signed with the key of v1.0/v1.1 so they install over them without data loss, but not
        // debuggable and shrunk by R8. The production key is used only when PULSE_RELEASE_* is set on purpose: its
        // APKs cannot update the ones already installed (see docs/PRODUCTION.md).
        signingConfig = signingConfigs.findByName("production") ?: signingConfigs.getByName("debug")
    }
    // One APK per architecture: yt-dlp/Python/FFmpeg binaries are large. arm64 = recent phones, armeabi-v7a = old phones, x86_64 = emulators.
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "armeabi-v7a", "x86_64"); isUniversalApk = false } }
    // youtubedl-android extracts its Python/FFmpeg payload from the native library folder.
    packaging { jniLibs.useLegacyPackaging = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    sourceSets["androidTest"].assets.srcDir("schemas")
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
tasks.register("dependencyInventory") {
    doLast {
        val coordinates = configurations.getByName("debugRuntimeClasspath").resolvedConfiguration.resolvedArtifacts
            .plus(configurations.getByName("ffmpegWrapper").resolvedConfiguration.resolvedArtifacts)
            .map { it.moduleVersion.id.toString() }.distinct().sorted()
        rootProject.file("docs/runtime-dependencies.txt").writeText(coordinates.joinToString("\n", postfix = "\n"))
    }
}
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// Keep the wrapper's ABI layout and extraction contract. The upstream AAR's 64-bit
// libwebp cannot load on 16 KiB devices. Its 32-bit fallback is still required on old phones.
val ffmpegWrapper by configurations.creating { isTransitive = false }
val nativeArchives = mapOf(
    "arm64-v8a" to "de9dc93d99378f6c5fa42fc041c8dc534cddc8665a6fd748d6163f75085eefad",
    "x86_64" to "4c4c6150603ba5f11884053ab9b6bb8ee3a02371493a9dc2925ede6010fe2b60",
)
val nativeDir = layout.buildDirectory.dir("generated/ffmpeg")
val prepareFFmpeg by tasks.registering {
    inputs.properties(nativeArchives)
    outputs.dir(nativeDir)
    val offline = gradle.startParameter.isOffline
    val cache = gradle.gradleUserHomeDir.resolve("caches/impulsion-ffmpeg")
    doLast {
        cache.mkdirs()
        nativeArchives.forEach { (abi, sha) ->
            val archive = cache.resolve("$sha.tar.xz")
            fun verified() = archive.isFile && MessageDigest.getInstance("SHA-256")
                .digest(archive.readBytes()).joinToString("") { "%02x".format(it) } == sha
            if (!verified()) {
                check(!offline) { "Archive FFmpeg $abi absente du cache. Relancer Gradle sans --offline." }
                val url = "https://github.com/tqk2811/FFmpegBuild/releases/download/Release-Android-2026-08-06/" +
                    "ffmpeg-n8.1.2-21-gce3c09c101-android-$abi-gpl-shared-full.tar.xz"
                check(ProcessBuilder("curl", "-fsSL", "--retry", "3", "--proto", "=https", url, "-o", archive.path)
                    .inheritIO().start().waitFor() == 0 && verified()) { "Archive FFmpeg $abi invalide" }
            }
            val unpack = temporaryDir.resolve(abi).apply { mkdirs() }
            check(ProcessBuilder("tar", "-xf", archive.path, "-C", unpack.path, "bin", "lib", "LICENSE.txt")
                .inheritIO().start().waitFor() == 0)
            val dest = nativeDir.get().dir(abi).asFile.apply { mkdirs() }
            for (name in listOf("ffmpeg", "ffprobe")) {
                unpack.resolve("bin/$name").copyTo(dest.resolve("lib$name.so"), overwrite = true)
            }
            ZipOutputStream(dest.resolve("libffmpeg.zip.so").outputStream().buffered()).use { zip ->
                unpack.resolve("lib").listFiles()!!.filter { it.extension == "so" }.sortedBy { it.name }.forEach { lib ->
                    zip.putNextEntry(ZipEntry("usr/lib/${lib.name}").apply { time = 0 })
                    lib.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }
}
val patchedFFmpeg by tasks.registering(Zip::class) {
    dependsOn(prepareFFmpeg)
    from(ffmpegWrapper.elements.map { zipTree(it.single().asFile) }) { exclude("jni/arm64-v8a/**", "jni/x86*/**") }
    from(nativeDir) { into("jni") }
    archiveFileName.set("ffmpeg-impulsion.aar")
    destinationDirectory.set(layout.buildDirectory.dir("native-wrapper"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

// AndroidX Media #3214. Android 11 sometimes delivers a legacy button with an
// empty controller package. Consume that invalid event before dispatch. Never
// invent a caller, grant trust, or mask any other IllegalArgumentException.
abstract class LegacyButtonGuard : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun isInstrumentable(classData: ClassData) =
        classData.className == "androidx.media3.session.MediaSessionLegacyStub"

    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
        object : ClassVisitor(Opcodes.ASM9, nextClassVisitor) {
            override fun visitMethod(access: Int, name: String, desc: String, signature: String?, exceptions: Array<out String>?): MethodVisitor {
                val original = super.visitMethod(access, name, desc, signature, exceptions)
                if (name != "onMediaButtonEvent" || desc != "(Landroid/content/Intent;)Z") return original
                return object : MethodVisitor(Opcodes.ASM9, original) {
                    override fun visitMethodInsn(op: Int, owner: String, method: String, descriptor: String, itf: Boolean) {
                        if (method != "getCurrentControllerInfo" || !owner.endsWith("/legacy/MediaSessionCompat")) {
                            super.visitMethodInsn(op, owner, method, descriptor, itf)
                            return
                        }
                        val begin = Label()
                        val end = Label()
                        val handler = Label()
                        val proceed = Label()
                        val rethrow = Label()
                        mv.visitTryCatchBlock(begin, end, handler, "java/lang/IllegalArgumentException")
                        mv.visitLabel(begin)
                        super.visitMethodInsn(op, owner, method, descriptor, itf)
                        mv.visitLabel(end)
                        mv.visitJumpInsn(Opcodes.GOTO, proceed)
                        mv.visitLabel(handler)
                        mv.visitInsn(Opcodes.DUP)
                        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Throwable", "getMessage", "()Ljava/lang/String;", false)
                        mv.visitLdcInsn("packageName should be nonempty")
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Objects", "equals", "(Ljava/lang/Object;Ljava/lang/Object;)Z", false)
                        mv.visitJumpInsn(Opcodes.IFEQ, rethrow)
                        mv.visitInsn(Opcodes.POP)
                        mv.visitInsn(Opcodes.ICONST_1)
                        mv.visitInsn(Opcodes.IRETURN)
                        mv.visitLabel(rethrow)
                        mv.visitInsn(Opcodes.ATHROW)
                        mv.visitLabel(proceed)
                    }
                }
            }
        }
}
androidComponents.onVariants { variant ->
    variant.instrumentation.transformClassesWith(LegacyButtonGuard::class.java, InstrumentationScope.ALL) {}
    variant.instrumentation.setAsmFramesComputationMode(FramesComputationMode.COMPUTE_FRAMES_FOR_INSTRUMENTED_METHODS)
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-session:1.11.1")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    ffmpegWrapper("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
    implementation(files(patchedFFmpeg))
    // Already shipped by the library; declared to update yt-dlp's version key after a verified update (EngineUpdater).
    implementation("io.github.junkfood02.youtubedl-android:common:0.18.1")
    constraints {
        // room-testing 2.8 reads schemas with kotlinx-serialization 1.8; tests run against the app's versions.
        implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.8.1")
    }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.room:room-testing:2.8.5")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.06.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
