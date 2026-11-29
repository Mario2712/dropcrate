import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.room)
}

// Werte kommen aus Umgebungsvariablen (GitHub Actions) oder lokal aus keystore.properties (nicht im Repo).
val localSecrets = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun secret(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() } ?: localSecrets.getProperty(name)?.takeIf { it.isNotBlank() }

val releaseKeystore = secret("RELEASE_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
// Debug: fester, bewusst öffentlicher Schlüssel im Repo (app/debug.keystore), damit Debug-Builds
// sich ohne Secrets gegenseitig aktualisieren lassen. Optional per DEBUG_KEYSTORE_FILE überschreibbar.
val debugKeystore = (secret("DEBUG_KEYSTORE_FILE")?.let { file(it) } ?: file("debug.keystore")).takeIf { it.exists() }

android {
    namespace = "io.github.mario2712.dropcrate"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.mario2712.dropcrate"
        minSdk = 34
        targetSdk = 37
        versionCode = secret("VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = secret("VERSION_NAME") ?: "0.1.0-dev"
    }

    signingConfigs {
        getByName("debug") {
            // Fester Debug-Schlüssel, damit Debug-Builds aus CI sich gegenseitig aktualisieren können.
            if (debugKeystore != null) {
                storeFile = debugKeystore
                storePassword = secret("DEBUG_KEYSTORE_PASSWORD") ?: "android"
                keyAlias = secret("DEBUG_KEY_ALIAS") ?: "dropcrate-debug"
                keyPassword = secret("DEBUG_KEYSTORE_PASSWORD") ?: "android"
            }
        }
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = secret("RELEASE_KEYSTORE_PASSWORD")
                keyAlias = secret("RELEASE_KEY_ALIAS")
                keyPassword = secret("RELEASE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // Nicht „debuggable“: Compose läuft sonst deutlich langsamer (ART deoptimiert debuggable Apps).
            // Die Test-App soll sich wie die Release-App anfühlen; ein Debugger wird nicht benutzt (Builds nur per CI).
            isDebuggable = false
            buildConfigField("boolean", "IS_DEBUG_VARIANT", "true")
            buildConfigField("String", "DEFAULT_LOCAL_ROOT", "\"/storage/emulated/0/MusikDebug\"")
            buildConfigField("String", "DEFAULT_DROPBOX_ROOT", "\"/Medien/MusikDebug\"")
            buildConfigField("String", "DROPBOX_APP_KEY", "\"${secret("DROPBOX_APP_KEY_DEBUG") ?: ""}\"")
            manifestPlaceholders["dropboxKey"] = secret("DROPBOX_APP_KEY_DEBUG") ?: "notconfigured"
        }
        release {
            buildConfigField("boolean", "IS_DEBUG_VARIANT", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("String", "DEFAULT_LOCAL_ROOT", "\"/storage/emulated/0/Musik\"")
            buildConfigField("String", "DEFAULT_DROPBOX_ROOT", "\"/Medien/Musik\"")
            buildConfigField("String", "DROPBOX_APP_KEY", "\"${secret("DROPBOX_APP_KEY_RELEASE") ?: ""}\"")
            manifestPlaceholders["dropboxKey"] = secret("DROPBOX_APP_KEY_RELEASE") ?: "notconfigured"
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
        // Alle Befunde direkt im CI-Log ausgeben
        textReport = true
        textOutput = file("stdout")
    }

    testOptions {
        unitTests.all {
            it.testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.SHORT
            }
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // Installiert die mitgelieferten Baseline-Profile (Compose u. a.) → schnellerer Start und flüssigeres Scrollen
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.dropbox.core)
    implementation(libs.dropbox.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.reorderable)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.work.runtime)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
