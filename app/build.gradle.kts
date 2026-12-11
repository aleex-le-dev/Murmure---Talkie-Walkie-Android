import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.google.services)
}

// Identifiants du serveur relais, lus dans local.properties (jamais envoyé sur GitHub).
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.alex.murmure"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.alex.murmure"
        minSdk = 26          // Android 8.0 — couvre ~98% des appareils
        targetSdk = 35
        versionCode = 8
        versionName = "0.8.0"
    }

    defaultConfig {
        listOf("TURN_HOST" to "turn.host", "TURN_USER" to "turn.user", "TURN_PASSWORD" to "turn.password")
            .forEach { (field, key) ->
                buildConfigField("String", field, "\"${localProps.getProperty(key, "").trim()}\"")
            }
    }

    buildTypes {
        release {
            // Même clé que les installations existantes : sans ça, Android refuse la mise à jour.
            // Sauvegarde ~/.android/debug.keystore : la perdre bloque toutes les mises à jour.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    applicationVariants.all {
        val variantName = name
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                if (variantName == "release") "Murmure-$versionName.apk"
                else "Murmure-$versionName-$variantName.apk"
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.ui.tooling)

    // Firebase (Auth + Firestore)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    // Mises à jour à distance (distribution hors Play Store : à retirer pour une version Play)
    implementation(libs.firebase.appdistribution)

    // Connexion Google (Credential Manager)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.coil.compose)

    // Voix en direct (WebRTC) + service arrière-plan
    implementation(libs.webrtc)
    implementation(libs.androidx.lifecycle.service)
}
