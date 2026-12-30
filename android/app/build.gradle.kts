import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val versionProps = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }

// Khoá ký chỉ lấy từ biến môi trường (GitHub Secrets), không bao giờ để trong repo.
val ksFile: String? = System.getenv("ANCAR_KEYSTORE")?.takeIf { it.isNotBlank() }

android {
    namespace = "vn.ancarauto.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "vn.ancarauto.app"
        minSdk = 26
        targetSdk = 35
        versionName = versionProps.getProperty("versionName")
        versionCode = versionProps.getProperty("versionCode").toInt()
        // Đổi tên miền: sửa ở đây và ở worker/wrangler.jsonc
        buildConfigField("String", "API", "\"https://ancarauto.thaiduykhang.com\"")
    }
    signingConfigs {
        if (ksFile != null) create("release") {
            storeFile = file(ksFile)
            storePassword = System.getenv("ANCAR_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANCAR_KEY_ALIAS")
            keyPassword = System.getenv("ANCAR_KEY_PASSWORD")
        }
    }
    buildTypes {
        // Bản debug trỏ được vào máy chủ thử: -Papi=http://10.0.2.2:8799
        debug { (project.findProperty("api") as String?)?.let { buildConfigField("String", "API", "\"$it\"") } }
        release {
            isMinifyEnabled = false
            // Chưa có khoá thật thì ký bằng khoá debug để cài thử được
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false; abortOnError = false }
}

android.applicationVariants.all {
    outputs.all {
        (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName = "AnCarAuto-$versionName.apk"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
