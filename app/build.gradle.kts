import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * mpv's engine and NextLib each bring their own FFmpeg, in files with the same names. mpv's copies get other
 * names of the same length (libavcodec.so becomes libmpcodec.so), inside the files as well, so both fit in one app.
 */
abstract class MpvParts : DefaultTask() {
    @get:InputFiles abstract val aar: ConfigurableFileCollection
    @get:OutputDirectory abstract val native: DirectoryProperty
    @get:OutputDirectory abstract val assets: DirectoryProperty

    @TaskAction fun run() {
        val clash = listOf("libavcodec.so", "libavdevice.so", "libavfilter.so", "libavformat.so", "libavutil.so", "libswresample.so", "libswscale.so")
        fun other(name: String) = "libmp" + name.drop(5)
        val out = native.get().asFile.apply { deleteRecursively(); mkdirs() }
        ZipFile(aar.singleFile).use { zip ->
            zip.entries().asSequence().filter { !it.isDirectory && (it.name.startsWith("jni/arm64-v8a/") || it.name.startsWith("jni/x86_64/")) }.forEach { e ->
                val bytes = zip.getInputStream(e).readBytes()
                for (name in clash) {
                    val old = name.toByteArray()
                    val new = other(name).toByteArray()
                    var i = 0
                    while (i <= bytes.size - old.size) {
                        if (bytes[i] == old[0] && old.indices.all { bytes[i + it] == old[it] }) { new.copyInto(bytes, i); i += old.size } else i++
                    }
                }
                val file = e.name.substringAfterLast('/')
                File(out, e.name.removePrefix("jni/").substringBeforeLast('/') + "/" + if (file in clash) other(file) else file).apply { parentFile.mkdirs() }.writeBytes(bytes)
            }
            val certificates = assets.get().asFile.apply { mkdirs() }
            File(certificates, "cacert.pem").writeBytes(zip.getInputStream(zip.getEntry("assets/cacert.pem")).readBytes())
        }
    }
}

val mpvAar: Configuration by configurations.creating { isTransitive = false }
val mpvClasses = tasks.register<Copy>("mpvClasses") {
    from({ zipTree(mpvAar.singleFile) }) { include("classes.jar"); rename { "mpv-classes.jar" } }
    into(layout.buildDirectory.dir("mpv-classes"))
}

androidComponents {
    onVariants { variant ->
        val parts = tasks.register<MpvParts>("mpvParts" + variant.name.replaceFirstChar { it.uppercase() }) { aar.from(mpvAar) }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(parts, MpvParts::native)
        variant.sources.assets?.addGeneratedSourceDirectory(parts, MpvParts::assets)
    }
}

android {
    namespace = "app.secondshow"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.wheezyturbo.secondshow"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Phones get a small app with their own processor's code. x86_64 is for virtual phones.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        release {
            // Left unsigned on purpose. No signing key belongs in this repository, see README.md.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        // Two engines are big. Packed, the download stays near the size of a player with one.
        jniLibs { useLegacyPackaging = true }
        resources { excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/*.version", "META-INF/versions/**", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/INDEX.LIST", "org/bouncycastle/**/*.properties") }
    }
    lint { abortOnError = false; checkReleaseBuilds = false }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core:1.17.0")

    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    val nextlib = "1.11.1-0.19.0"
    implementation("io.github.anilbeesetti:nextlib-media3ext:$nextlib")
    implementation("io.github.anilbeesetti:nextlib-mediainfo:$nextlib")

    // mpv's own engine, for what the phone's chip can't play or can't do.
    mpvAar("io.github.marlboro-advance:mpv-android:1.0.0@aar")
    implementation(files(layout.buildDirectory.file("mpv-classes/mpv-classes.jar")).builtBy(mpvClasses))

    // Folders on other computers.
    implementation("com.hierynomus:smbj:0.14.0")
    implementation("com.rapid7.client:dcerpc:0.12.13") { exclude(group = "com.hierynomus") } // Lists the shares on a computer.
    implementation("commons-net:commons-net:3.13.0")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
