import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Load signing properties once, at the top level of the script
val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("keystore.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    if (project.hasProperty("noHexagon")) {
        sourceSets.getByName("main").jniLibs.srcDir("src/nohex/jniLibs")
    }

    namespace = "com.dfdx047.lsdelite"
    compileSdk = 36
    ndkVersion = "27.3.13750724"

    defaultConfig {
        applicationId = "com.dfdx047.lsdelite"
        minSdk = 31
        targetSdk = 36
        versionCode = 10
        versionName = "1.0.0"

        // Apenas Snapdragon 64-bit (Adreno + Hexagon). Nenhuma ABI x86/armv7.
        ndk { abiFilters += listOf("arm64-v8a") }

        vectorDrawables { useSupportLibrary = true }
    }
    signingConfigs {
        create("release") {
            if (keystoreProperties.isNotEmpty()) {
                val storeFilePath = keystoreProperties.getProperty("storeFile")
                if (!storeFilePath.isNullOrBlank()) storeFile = file(storeFilePath)
                val storePasswordStr = keystoreProperties.getProperty("storePassword")
                if (!storePasswordStr.isNullOrBlank()) storePassword = storePasswordStr
                val keyAliasStr = keystoreProperties.getProperty("keyAlias")
                if (!keyAliasStr.isNullOrBlank()) keyAlias = keyAliasStr
                val keyPasswordStr = keystoreProperties.getProperty("keyPassword")
                if (!keyPasswordStr.isNullOrBlank()) keyPassword = keyPasswordStr
            } else {
                // Fallback to environment variables
                val keystorePath = System.getenv("KEYSTORE_PATH")
                if (!keystorePath.isNullOrBlank()) storeFile = file(keystorePath)
                val storePasswordEnv = System.getenv("KEYSTORE_PASSWORD")
                if (!storePasswordEnv.isNullOrBlank()) storePassword = storePasswordEnv
                val keyAliasEnv = System.getenv("KEY_ALIAS")
                if (!keyAliasEnv.isNullOrBlank()) keyAlias = keyAliasEnv
                val keyPasswordEnv = System.getenv("KEY_PASSWORD")
                if (!keyPasswordEnv.isNullOrBlank()) keyPassword = keyPasswordEnv
            }
        }
    }

    androidResources {
        // Gera automaticamente o locale config para a troca de idioma por app (API 33+)
        generateLocaleConfig = true
    }

    // Duas edições do mesmo código:
    //  - personal: uso próprio, com todos os modelos (inclusive os de licença não comercial).
    //  - store:    Play Store, só modelos com licença comercial (ver docs/COMMERCIAL.md).
    flavorDimensions += "edition"
    productFlavors {
        create("personal") {
            dimension = "edition"
            applicationIdSuffix = ".personal"
            versionNameSuffix = "-personal"
            resValue("string", "app_name", "LSD Elite Pessoal")
            buildConfigField("boolean", "COMMERCIAL_EDITION", "false")
            buildConfigField("boolean", "QNN_ENABLED", "true")
            buildConfigField("boolean", "IMAGES_ENABLED", "true")
        }
        create("store") {
            dimension = "edition"
            resValue("string", "app_name", "LSD Elite")
            buildConfigField("boolean", "COMMERCIAL_EDITION", "true")
            buildConfigField("boolean", "QNN_ENABLED", "true")
            // TODO(store): set true when a sellable image model exists
            buildConfigField("boolean", "IMAGES_ENABLED", "false")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = when {
                keystoreProperties.isNotEmpty() -> signingConfigs.getByName("release")
                else -> signingConfigs.getByName("debug")
            }
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // Bibliotecas nativas QNN/GenieX precisam ficar descomprimidas para carregar do APK
        jniLibs { useLegacyPackaging = true }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)

    // Core / Compose / Material 3
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0") // troca de idioma por app (API 31/32)
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.2")
    // Lifecycle / ViewModel / StateFlow
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Room
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Downloader de modelos (Stable Diffusion / QNN) com retomada via HTTP Range
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Preview de imagens (no flavor personal, usado em ImageScreen)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Preferências de aparência (vidro fosco, intensidade do blur, papel de parede importado)
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    // Unit tests
    testImplementation("junit:junit:4.13.2")

    // GenieX: motor real de Chat/Coder (LLM em NPU/GPU Snapdragon) e Stable Diffusion via QNN —
    // SDK da Qualcomm BSD-3-Clause, redistribuição permitida em ambos os flavors.
    implementation("com.qualcomm.qti:geniex-android:0.3.5")
}
