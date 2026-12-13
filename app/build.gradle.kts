import java.util.Properties
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.kapt")
}

android {
    namespace = "com.example.minimaltv"
    compileSdk = 35

    // local.properties에서 서명 정보 읽기
    val keystorePropertiesFile = rootProject.file("local.properties")
    val keystoreProperties = Properties()
    if (keystorePropertiesFile.exists()) {
        keystoreProperties.load(FileInputStream(keystorePropertiesFile))
    }

    defaultConfig {
        applicationId = "com.example.minimaltv"
        manifestPlaceholders["mobileLauncherLabel"] = "Minimal TV"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "1.0.8"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val dualPreview = providers.gradleProperty("dualEnginePreview").orNull == "true"
    val stableTv = providers.gradleProperty("stableTvPreview").orNull == "true"
    val parallelTv = providers.gradleProperty("parallelTvPreview").orNull == "true"
    flavorDimensions += "device"
    productFlavors {
        create("mobile") {
            dimension = "device"
            if (dualPreview) {
                applicationIdSuffix = ".mobile.dual"
                versionNameSuffix = "-dual.1"
                manifestPlaceholders["mobileLauncherLabel"] = "Minimal TV Dual"
                ndk.abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            } else if (stableTv) {
                applicationIdSuffix = ".mobile.stability"
                versionNameSuffix = "-stability.1"
                manifestPlaceholders["mobileLauncherLabel"] = "Minimal TV Stability"
            } else {
                applicationIdSuffix = ".local"
                ndk.abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            }
        }
        create("tv") {
            dimension = "device"
            applicationIdSuffix = when {
                dualPreview -> ".tv.dual"
                stableTv -> ".tv.stability"
                parallelTv -> ".tv.remote"
                else -> ".tv"
            }
            versionNameSuffix = "-tv"
            ndk.abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            manifestPlaceholders["tvLauncherLabel"] = when {
                dualPreview -> "Minimal TV Dual"
                stableTv -> "Minimal TV Stability"
                parallelTv -> "Minimal TV Preview"
                else -> "@string/tv_app_name"
            }
        }
    }

    signingConfigs {
        create("release") {
            // 프로젝트 루트에 있는 'master key.jks' 파일을 사용
            storeFile = rootProject.file("master key.jks")
            storePassword = keystoreProperties["signing.store.password"] as String?
            keyAlias = keystoreProperties["signing.key.alias"] as String?
            keyPassword = keystoreProperties["signing.key.password"] as String?
        }
    }

    val hasReleaseSigning = rootProject.file("master key.jks").isFile &&
        listOf("signing.store.password", "signing.key.alias", "signing.key.password")
            .all { !keystoreProperties.getProperty(it).isNullOrBlank() }

    buildTypes {
        release {
            isMinifyEnabled = true // 코드 압축 및 최적화 활성화
            isShrinkResources = true // 미사용 리소스 제거
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            isDebuggable = true
        }
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
    }
    packaging {
        resources {
            // Several Android artifacts carry these same standard texts.
            // Keep one upstream copy of each path instead of stripping both.
            // Canonical copies and attribution are also in the APK's assets.
            pickFirsts += setOf("META-INF/AL2.0", "META-INF/LGPL2.1")
        }
    }
}

dependencies {
    val localLibVlc = providers.gradleProperty("libVlcLocalAar").orNull
    if (localLibVlc == null) {
        implementation("org.videolan.android:libvlc-all:3.7.0")
    } else {
        val aar = rootProject.file(localLibVlc)
        require(aar.isFile && aar.extension.equals("aar", ignoreCase = true)) {
            "libVlcLocalAar must point to an existing .aar file"
        }
        implementation(files(aar))
        // Local file dependencies do not carry the Maven POM's dependencies.
        implementation("androidx.annotation:annotation:1.7.1")
        implementation("androidx.legacy:legacy-support-v4:1.0.0")
    }
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    
    implementation("androidx.compose.material:material-icons-extended")
    implementation("io.coil-kt:coil-compose:2.6.0")

    val media3Version = "1.4.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-exoplayer-hls:$media3Version")
    implementation("androidx.media3:media3-exoplayer-dash:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")
    implementation("androidx.media3:media3-common:$media3Version")

    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    kapt("androidx.room:room-compiler:$roomVersion")

    implementation("androidx.work:work-runtime-ktx:2.9.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("net.sf.kxml:kxml2:2.3.0")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
