plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// La clave de firma no está en el repositorio: GitHub Actions la genera en cada compilación
// a partir del secreto MONSO_SIGNING_PASSPHRASE (ver tools/derive_keystore.py), y siempre
// sale la misma, así que cada APK se instala encima del anterior.
val keystorePath: String? = System.getenv("MONSO_KEYSTORE")
val keystorePassword: String? = System.getenv("MONSO_KEYSTORE_PASSWORD")
val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

// Librerías nativas solo para el procesador del móvil (arm64). La prueba en emulador
// añade x86_64 con -Pmonso.abis=arm64-v8a,x86_64.
val abis = (project.findProperty("monso.abis") as String?)
    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
    ?: listOf("arm64-v8a")

android {
    namespace = "com.monso.launcher"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.monso.launcher"
        minSdk = 31
        targetSdk = 36
        versionCode = runNumber
        versionName = "0.1.$runNumber"
        ndk {
            abiFilters.addAll(abis)
        }
    }

    signingConfigs {
        if (keystorePath != null && keystorePassword != null) {
            create("monso") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "monso"
                keyPassword = keystorePassword
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Sin el secreto se compila igual (para comprobar el código), pero el APK sale sin firmar.
            signingConfig = signingConfigs.findByName("monso")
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

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        // LiteRT-LM trae su librería nativa por más de un camino.
        jniLibs {
            pickFirsts.add("**/liblitertlm_jni.so")
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")

    // «Oye Monso»: reconocimiento de voz dentro del móvil
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    // El cerebro del móvil: Gemma 4 con LiteRT-LM (sin internet ni IA de pago)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.1")

    testImplementation("junit:junit:4.13.2")
}
