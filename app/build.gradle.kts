plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.thecorner"
    compileSdk = 37
    // Les plateformes Android sont désormais publiées par version mineure.
    // AndroidX 2026.09 exige au minimum l'API 37.2.
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "com.thecorner"
        minSdk = 26
        // Compilation contre l'API la plus récente (exigée par AndroidX), mais
        // targetSdk reste à 36 : passer à 37 active de nouveaux comportements
        // d'exécution qui n'ont pas encore été validés sur un appareil réel.
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Les modèles de reconnaissance embarqués apportent ~58 Mo de bibliothèques
    // natives, réparties sur quatre architectures. Produire un APK par ABI évite
    // d'en installer trois inutiles : un téléphone n'en exécute qu'une.
    // L'APK universel reste généré pour les cas où l'on ignore la cible.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        // Les erreurs font échouer la construction : un avertissement de sécurité
        // ou d'API silencieusement ignoré finit toujours par coûter plus cher.
        abortOnError = true
        warningsAsErrors = false
        checkDependencies = true
        // Le correcteur orthographique de lint raisonne en anglais ; l'interface
        // de l'application est en français, ce qui produit uniquement du bruit.
        disable += "Typos"
        // Ressources déjà traduites et utilisées par les phases suivantes
        // (scanner, codes, propriétaire) : les signaler comme inutilisées
        // n'apporte rien tant que ces écrans ne sont pas écrits.
        disable += "UnusedResources"
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

// Le plugin Room exporte les schémas dans app/schemas/ et les met automatiquement
// à disposition des tests instrumentés : c'est ce qui permet d'écrire de vrais
// tests de migration au lieu de détruire les données à chaque évolution.
room {
    schemaDirectory("$projectDir/schemas")
}

ksp {
    arg("room.generateKotlin", "true")
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.biometric)

    // Phase 4 : partage familial. La BoM aligne les versions entre elles ;
    // les artefacts ci-dessous n'ont donc volontairement pas de version.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    // Bridges the Play Services Task API to coroutines, so Firebase calls
    // are plain suspend functions instead of nested callbacks.
    implementation(libs.kotlinx.coroutines.play.services)

    // Phase 2 : caméra, OCR local et codes
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.androidx.exifinterface)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.barcode.scanning)
    implementation(libs.zxing.core)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.ext.compiler)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    // Tests unitaires JVM : volontairement limités à des bibliothèques légères.
    // Toute la logique métier est testable sans Android, donc sans Robolectric :
    // les tests restent rapides et n'exigent aucun artefact lourd.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.work.testing)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
