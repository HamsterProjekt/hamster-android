import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// OAuth registrations stay out of git: copy oauth.properties.example to oauth.properties.
val oauth = Properties().apply {
    val file = rootProject.file("oauth.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun oauthValue(key: String): String = oauth.getProperty(key, "").trim()

android {
    namespace = "io.github.hamsterprojekt.hamster"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.hamsterprojekt.hamster"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"

        val dropboxKey = oauthValue("dropbox.appKey")
        val msalClientId = oauthValue("microsoft.clientId")
        val msalSignatureHash = oauthValue("microsoft.signatureHash")
        buildConfigField("String", "DROPBOX_APP_KEY", "\"$dropboxKey\"")
        buildConfigField("String", "MSAL_CLIENT_ID", "\"$msalClientId\"")
        buildConfigField("String", "MSAL_SIGNATURE_HASH", "\"$msalSignatureHash\"")
        manifestPlaceholders["dropboxScheme"] = "db-" + dropboxKey.ifEmpty { "unconfigured" }
        manifestPlaceholders["msalSignatureHash"] = "/" + msalSignatureHash.ifEmpty { "unconfigured" }
    }

    // Release signing comes from the environment (the release workflow sets it
    // from the repository's secrets). Without it the release APK is unsigned.
    val releaseKeystore = System.getenv("HAMSTER_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
    signingConfigs {
        if (releaseKeystore != null) {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("HAMSTER_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("HAMSTER_KEY_ALIAS")
                keyPassword = System.getenv("HAMSTER_KEY_PASSWORD") ?: System.getenv("HAMSTER_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (releaseKeystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.documentfile)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.play.services.auth)
    implementation(libs.msal)
    implementation(libs.dropbox.android)
    implementation(libs.dropbox.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.serialization.json)
}
