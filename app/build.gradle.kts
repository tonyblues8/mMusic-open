plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// 发布签名信息放在 ~/.gradle/gradle.properties（不入仓库），没有就退化成 debug 签名
val releaseStoreFile = providers.gradleProperty("MMUSIC_STORE_FILE").orNull
val sentryDsn = providers.gradleProperty("MMUSIC_SENTRY_DSN").orNull?.trim().orEmpty()
val sentryTestCrash = providers.gradleProperty("MMUSIC_SENTRY_TEST_CRASH").orNull?.toBooleanStrictOrNull() ?: false

android {
    namespace = "cn.mmusic.app"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "cn.mmusic.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 510
        versionName = "1.01.021"
        buildConfigField("String", "SENTRY_DSN", "\"${sentryDsn.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        buildConfigField("boolean", "SENTRY_TEST_CRASH", sentryTestCrash.toString())
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = providers.gradleProperty("MMUSIC_STORE_PASSWORD").orNull
                keyAlias = providers.gradleProperty("MMUSIC_KEY_ALIAS").orNull
                keyPassword = providers.gradleProperty("MMUSIC_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (releaseStoreFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-gif:2.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")

    implementation("androidx.media:media:1.7.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    // R-617 SEC-108: media3-common 1.5.1 pulls Guava 33.3.1-android (GHSA-xxph-c9ww-hj94 / CVE-2026-102554).
    // Fixed in 33.7.2-android; override the transitive version (same Android flavor, additive bug fix).
    implementation("com.google.guava:guava:33.7.2-android")

    implementation("androidx.datastore:datastore-preferences:1.1.7")

    // R-574：崩溃/ANR 上报（Sentry 协议；DSN 为空时不初始化）
    implementation("io.sentry:sentry-android:8.69.1")

    // MP4/M4A 标签（ilst）：手写 moov 容易破坏 chunk offsets / 让 ExoPlayer 播不了，
    // 用 mp4parser 解析并按需修正 stco/co64（R-268）
    implementation("org.mp4parser:isoparser:1.9.56")


}

