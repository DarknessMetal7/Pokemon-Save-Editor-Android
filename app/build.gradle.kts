plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "br.com.darknessmetal7.saveeditor"
    compileSdk = 35
    // NDK/CMake fixados: o CI instala exatamente estas versoes via
    // sdkmanager (ver .github/workflows/build.yml).
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "br.com.darknessmetal7.saveeditor"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0-debug"

        ndk {
            // Redmi 13C = arm64-v8a; armeabi-v7a cobre aparelhos
            // 32-bit antigos; x86_64 cobre emuladores de PC.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++20", "-fexceptions", "-frtti")
                arguments += listOf("-DANDROID_STL=c++_shared")
            }
        }
    }

    buildTypes {
        debug {
            // Assinatura debug padrao do Android (chave de debug do
            // SDK/CI). Nao e uma assinatura de loja: o APK serve
            // para teste no aparelho do dono, via instalacao manual.
            isMinifyEnabled = false
        }
        release {
            // Sem assinatura de release configurada de proposito:
            // o fluxo atual gera somente o APK debug no CI.
            isMinifyEnabled = false
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    androidResources {
        // sprites.zip ja e um zip: nao comprimir de novo no APK.
        noCompress += listOf("zip")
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    // org.json real nos testes JVM (no aparelho vem do Android).
    testImplementation("org.json:json:20240303")
}
