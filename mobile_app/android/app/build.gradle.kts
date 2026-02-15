plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val defaultNominatimUrl =
    (project.findProperty("NOMINATIM_URL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "https://nominatim.openstreetmap.org/search"
val defaultOsrmUrl =
    (project.findProperty("OSRM_URL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "https://router.project-osrm.org/route/v1/driving"
val defaultOverpassEndpoints =
    (project.findProperty("OVERPASS_ENDPOINTS") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "https://overpass-api.de/api/interpreter,https://overpass.kumi.systems/api/interpreter"
val defaultOllamaUrl =
    (project.findProperty("OLLAMA_URL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "http://10.0.2.2:11434/api/generate"
val defaultLlamaModel =
    (project.findProperty("LOCAL_LLM_MODEL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "llama3.2:1b"
val defaultOnDeviceModelUrl =
    (project.findProperty("ONDEVICE_MODEL_URL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultOnDeviceModelFile =
    (project.findProperty("ONDEVICE_MODEL_FILE") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "gemma3-1b-it-int4.task"

android {
    namespace = "com.tararumpum.mobile"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tararumpum.mobile"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "2.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "NOMINATIM_URL", "\"$defaultNominatimUrl\"")
        buildConfigField("String", "OSRM_URL", "\"$defaultOsrmUrl\"")
        buildConfigField("String", "OVERPASS_ENDPOINTS", "\"$defaultOverpassEndpoints\"")
        buildConfigField("String", "OLLAMA_URL", "\"$defaultOllamaUrl\"")
        buildConfigField("String", "LOCAL_LLM_MODEL", "\"$defaultLlamaModel\"")
        buildConfigField("String", "ONDEVICE_MODEL_URL", "\"$defaultOnDeviceModelUrl\"")
        buildConfigField("String", "ONDEVICE_MODEL_FILE", "\"$defaultOnDeviceModelFile\"")
        buildConfigField("String", "APP_USER_AGENT", "\"TaraRumPumNative/2.0 (Android itinerary planner)\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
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
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.navigation:navigation-compose:2.8.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.google.android.material:material:1.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.squareup.moshi:moshi:1.15.1")
    implementation("com.squareup.moshi:moshi-kotlin:1.15.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.android.gms:play-services-location:21.3.0")

    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("com.google.mediapipe:tasks-genai:0.10.27")
}
