plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val signingStoreFile = System.getenv("BWS_SIGNING_STORE_FILE").orEmpty()
val signingStorePassword = System.getenv("BWS_SIGNING_PASSWORD").orEmpty()
val signingKeyAlias = System.getenv("BWS_SIGNING_KEY_ALIAS").orEmpty()
val signingKeyPassword = System.getenv("BWS_SIGNING_KEY_PASSWORD").orEmpty()

android {
    namespace = "ph.barangaywatersystem"
    compileSdk = 35
    defaultConfig {
        applicationId = "ph.barangaywatersystem"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.1.0"
        buildConfigField("String", "BWS_API_BASE_URL", "\"${providers.gradleProperty("BWS_API_BASE_URL").orElse("").get()}\"")
        buildConfigField("String", "BWS_SUPABASE_URL", "\"${providers.gradleProperty("BWS_SUPABASE_URL").orElse("https://caidigwhqtiiedqixgcb.supabase.co/").get()}\"")
        buildConfigField("String", "BWS_SUPABASE_ANON_KEY", "\"${providers.gradleProperty("BWS_SUPABASE_ANON_KEY").orElse("sb_publishable_doUVz3gJfNYJpCXtx_TlKQ_ixCSJy1c").get()}\"")
    }
    signingConfigs {
        if (signingStoreFile.isNotBlank() && signingStorePassword.isNotBlank() && signingKeyAlias.isNotBlank() && signingKeyPassword.isNotBlank()) {
            create("release") {
                storeFile = file(signingStoreFile)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (signingStoreFile.isNotBlank() && signingStorePassword.isNotBlank() && signingKeyAlias.isNotBlank() && signingKeyPassword.isNotBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures { compose = true; buildConfig = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
}
