import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Marea Local: el mismo reproductor, pero con tus archivos (FLAC) en vez de TIDAL. No necesita cuenta ni internet.
// Cambiar versionName publica una Release nueva en GitHub (ver .github/workflows/release-local.yml).
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun local(key: String): String? = localProps.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }

android {
    namespace = "uy.gero.marealocal"
    compileSdk = 36

    defaultConfig {
        applicationId = "uy.gero.marealocal"
        minSdk = 29
        targetSdk = 36
        versionCode = 10
        versionName = "local-0.2.8"
    }

    val storePath = local("signing.storeFile")
    if (storePath != null) {
        signingConfigs {
            create("propia") {
                storeFile = rootProject.file(storePath)
                storePassword = local("signing.storePassword")
                keyAlias = local("signing.keyAlias")
                keyPassword = local("signing.keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (storePath != null) signingConfigs.getByName("propia") else signingConfigs.getByName("debug")
        }
        debug {
            if (storePath != null) signingConfig = signingConfigs.getByName("propia")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlinOptions {
        jvmTarget = "21"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.media3.common.util.UnstableApi",
        )
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isReturnDefaultValues = true }
    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module", "META-INF/INDEX.LIST", "META-INF/DEPENDENCIES")
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
    implementation("androidx.window:window:1.3.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.google.guava:guava:33.3.1-android")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// FLAC_TEST=/ruta/a/un.flac (24-bit/96 kHz con tapa y letra "Segunda" en 00:02.50) para probar el lector
tasks.withType<Test>().configureEach { System.getenv("FLAC_TEST")?.let { systemProperty("flac.test", it) } }
