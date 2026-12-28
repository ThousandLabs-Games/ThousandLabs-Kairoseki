plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "com.thousandlabs.kairoseki"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.thousandlabs.kairoseki"
        minSdk = 29
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.$buildNumber"
        vectorDrawables { useSupportLibrary = true }
    }

    // Clé de signature : le fichier est dans le dépôt, mais son mot de passe reste un secret GitHub
    // (SIGNING_PASSWORD), connu seulement du propriétaire. Sans lui, impossible de fabriquer une fausse mise à jour.
    val signingPassword = System.getenv("SIGNING_PASSWORD")?.takeIf { it.isNotBlank() }
    val releaseKeystore = rootProject.file("signing/kairoseki-release.p12")
    val canSign = signingPassword != null && releaseKeystore.exists()
    signingConfigs {
        create("release") {
            if (canSign) {
                storeFile = releaseKeystore
                storePassword = signingPassword
                keyAlias = "kairoseki"
                keyPassword = signingPassword
            }
        }
    }
    testOptions { unitTests.isReturnDefaultValues = true }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // sans le secret (branches de test), l'APK est signé avec une clé de test et n'est jamais publié
            signingConfig = signingConfigs.getByName(if (canSign) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.foundation:foundation")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
