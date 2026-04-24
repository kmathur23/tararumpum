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
        ?: "llama3.2"
val defaultLoraModel =
    (project.findProperty("LOCAL_LORA_MODEL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "tararumpum-grounded-lora:latest"
val defaultLlamaCppBinPath =
    (project.findProperty("LOCAL_LLAMACPP_BIN") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultLlamaCppGpuLayers =
    (project.findProperty("LOCAL_LLAMACPP_GPU_LAYERS") as String?)?.trim()?.toIntOrNull()
        ?: 0
val defaultLlamaCppThreads =
    (project.findProperty("LOCAL_LLAMACPP_THREADS") as String?)?.trim()?.toIntOrNull()
        ?: 0
val defaultOllamaNumCtx =
    (project.findProperty("OLLAMA_NUM_CTX") as String?)?.trim()?.toIntOrNull()
        ?: 1024
val defaultOllamaNumKeep =
    (project.findProperty("OLLAMA_NUM_KEEP") as String?)?.trim()?.toIntOrNull()
        ?: 192
val defaultOnDeviceModelUrl =
    (project.findProperty("ONDEVICE_MODEL_URL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultOnDeviceModelFile =
    (project.findProperty("ONDEVICE_MODEL_FILE") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "Llama-3.2-3B-Instruct-Q4_K_M.gguf"
val defaultFastApiBaseUrl =
    (project.findProperty("FASTAPI_BASE_URL") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultInMemoryDb =
    (project.findProperty("IN_MEMORY_DB") as String?)?.trim().takeUnless { it.isNullOrEmpty() }?.toBoolean()
        ?: false
val defaultGoogleWebClientId =
    (project.findProperty("GOOGLE_WEB_CLIENT_ID") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultMicrosoftClientId =
    (project.findProperty("MICROSOFT_CLIENT_ID") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultMicrosoftAuthority =
    (project.findProperty("MICROSOFT_AUTHORITY") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: "https://login.microsoftonline.com/consumers"
val defaultMicrosoftRedirectUri =
    (project.findProperty("MICROSOFT_REDIRECT_URI") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultFacebookAppId =
    (project.findProperty("FACEBOOK_APP_ID") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultFacebookClientToken =
    (project.findProperty("FACEBOOK_CLIENT_TOKEN") as String?)?.trim().takeUnless { it.isNullOrEmpty() }
        ?: ""
val defaultEnableLoraStylePass =
    (project.findProperty("ENABLE_LORA_STYLE_PASS") as String?)?.trim().takeUnless { it.isNullOrEmpty() }?.toBoolean()
        ?: false

fun parseRedirectPart(uri: String, part: String): String {
    if (uri.isBlank() || !uri.contains("://")) return when (part) {
        "scheme" -> "msauth"
        "host" -> "com.tararumpum.mobile"
        else -> "/"
    }
    val scheme = uri.substringBefore("://")
    val remainder = uri.substringAfter("://")
    val host = remainder.substringBefore("/")
    val path = "/" + remainder.substringAfter("/", "")
    return when (part) {
        "scheme" -> scheme
        "host" -> host
        else -> path
    }
}

val microsoftRedirectScheme = parseRedirectPart(defaultMicrosoftRedirectUri, "scheme")
val microsoftRedirectHost = parseRedirectPart(defaultMicrosoftRedirectUri, "host")
val microsoftRedirectPath = parseRedirectPart(defaultMicrosoftRedirectUri, "path")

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
        buildConfigField("String", "LOCAL_LORA_MODEL", "\"$defaultLoraModel\"")
        buildConfigField("String", "LOCAL_LLAMACPP_BIN", "\"$defaultLlamaCppBinPath\"")
        buildConfigField("int", "LOCAL_LLAMACPP_GPU_LAYERS", defaultLlamaCppGpuLayers.toString())
        buildConfigField("int", "LOCAL_LLAMACPP_THREADS", defaultLlamaCppThreads.toString())
        buildConfigField("int", "OLLAMA_NUM_CTX", defaultOllamaNumCtx.toString())
        buildConfigField("int", "OLLAMA_NUM_KEEP", defaultOllamaNumKeep.toString())
        buildConfigField("String", "ONDEVICE_MODEL_URL", "\"$defaultOnDeviceModelUrl\"")
        buildConfigField("String", "ONDEVICE_MODEL_FILE", "\"$defaultOnDeviceModelFile\"")
        buildConfigField("String", "FASTAPI_BASE_URL", "\"$defaultFastApiBaseUrl\"")
        buildConfigField("boolean", "IN_MEMORY_DB", defaultInMemoryDb.toString())
        buildConfigField("String", "APP_USER_AGENT", "\"TaraRumPumNative/2.0 (Android itinerary planner)\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$defaultGoogleWebClientId\"")
        buildConfigField("String", "MICROSOFT_CLIENT_ID", "\"$defaultMicrosoftClientId\"")
        buildConfigField("String", "MICROSOFT_AUTHORITY", "\"$defaultMicrosoftAuthority\"")
        buildConfigField("String", "MICROSOFT_REDIRECT_URI", "\"$defaultMicrosoftRedirectUri\"")
        buildConfigField("String", "FACEBOOK_APP_ID", "\"$defaultFacebookAppId\"")
        buildConfigField("String", "FACEBOOK_CLIENT_TOKEN", "\"$defaultFacebookClientToken\"")
        buildConfigField("boolean", "ENABLE_LORA_STYLE_PASS", defaultEnableLoraStylePass.toString())
        resValue("string", "facebook_app_id", defaultFacebookAppId)
        resValue("string", "facebook_client_token", defaultFacebookClientToken)
        resValue(
            "string",
            "fb_login_protocol_scheme",
            if (defaultFacebookAppId.isNotBlank()) "fb$defaultFacebookAppId" else "fb000000000000000",
        )
        manifestPlaceholders["msalRedirectScheme"] = microsoftRedirectScheme
        manifestPlaceholders["msalRedirectHost"] = microsoftRedirectHost
        manifestPlaceholders["msalRedirectPath"] = microsoftRedirectPath
        manifestPlaceholders["appAuthRedirectScheme"] = microsoftRedirectScheme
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
    testOptions {
        unitTests.isIncludeAndroidResources = true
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
    implementation("androidx.biometric:biometric:1.2.0-alpha05")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.squareup.moshi:moshi:1.15.1")
    implementation("com.squareup.moshi:moshi-kotlin:1.15.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("com.google.mediapipe:tasks-genai:0.10.27")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("net.openid:appauth:0.11.1")
    implementation("com.facebook.android:facebook-login:18.1.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("org.json:json:20240303")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
