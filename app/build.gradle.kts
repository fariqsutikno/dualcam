import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Nilai kosong dianggap belum diatur: CI mengisi secret yang tidak ada dengan string kosong.
fun readEnv(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

val keystorePath = readEnv("KEYSTORE_PATH")
val keystorePassword = readEnv("KEYSTORE_PASSWORD")
val releaseKeyAlias = readEnv("KEY_ALIAS")
val releaseKeyPassword = readEnv("KEY_PASSWORD")
val hasReleaseKey =
    listOf(keystorePath, keystorePassword, releaseKeyAlias, releaseKeyPassword).all { it != null }

android {
    namespace = "com.fariq.dualcam"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.fariq.dualcam"
        minSdk = 29
        targetSdk = 35
        versionCode = readEnv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "0.1"
    }
    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug" }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation("androidx.activity:activity:1.13.1")
    // API-nya @UnstableApi, jadi versinya dikunci dan hanya record/Mp4Writer.kt yang mengimpornya
    implementation("androidx.media3:media3-muxer:1.11.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    constraints {
        // viewpager2 membawa Fragment lama yang merusak permintaan izin lewat ActivityResult
        implementation("androidx.fragment:fragment:1.8.9")
    }
    testImplementation("junit:junit:4.13.2")
}

// Diperiksa setelah daftar task jadi, supaya build debug tetap jalan tanpa kunci rilis.
gradle.taskGraph.whenReady {
    if (!hasReleaseKey && allTasks.any { it.project == project && it.name in setOf("packageRelease", "packageReleaseBundle") }) {
        throw GradleException("Kunci rilis belum diatur")
    }
}
