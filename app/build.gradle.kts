import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

android {
    namespace = "com.minimaltv.launcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.minimaltv.launcher"
        // Compatible desde Android TV 9 (API 28) hasta Google TV Android 12/14+.
        minSdk = 28
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"

        // Proxy o clave TMDB opcionales inyectados en tiempo de compilación (env vars o local.properties).
        // Nunca se muestran claves en claro en la interfaz ni se suben al repositorio.
        val tmdbProxyUrl = System.getenv("TMDB_PROXY_URL")
            ?: (project.findProperty("TMDB_PROXY_URL") as? String)
            ?: localProps.getProperty("TMDB_PROXY_URL")
            ?: ""
        val tmdbKey = System.getenv("TMDB_API_KEY")
            ?: (project.findProperty("TMDB_API_KEY") as? String)
            ?: localProps.getProperty("TMDB_API_KEY")
            ?: ""
        buildConfigField("String", "DEFAULT_TMDB_PROXY_URL", "\"$tmdbProxyUrl\"")
        buildConfigField("String", "DEFAULT_TMDB_API_KEY", "\"$tmdbKey\"")
    }

    signingConfigs {
        create("release") {
            val ksPath = System.getenv("FONSE_KEYSTORE_PATH")
                ?: keystoreProps.getProperty("storeFile")
            val ksPass = System.getenv("FONSE_KEYSTORE_PASSWORD")
                ?: keystoreProps.getProperty("storePassword")
            val alias = System.getenv("FONSE_KEY_ALIAS")
                ?: keystoreProps.getProperty("keyAlias")
            val keyPass = System.getenv("FONSE_KEY_PASSWORD")
                ?: keystoreProps.getProperty("keyPassword")

            if (!ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && !alias.isNullOrBlank() && !keyPass.isNullOrBlank()) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = alias
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val releaseSigning = signingConfigs.getByName("release")
            if (releaseSigning.storeFile?.exists() == true) {
                signingConfig = releaseSigning
            }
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
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")

    // Jetpack Compose for TV (Material 3 estable)
    implementation("androidx.tv:tv-material:1.0.0")

    // Canales nativos y "Seguir viendo" de Android TV
    implementation("androidx.tvprovider:tvprovider:1.0.0")

    // Preferencias persistentes (región, clave TMDB, apps fijadas y ocultas)
    implementation("androidx.datastore:datastore-preferences:1.1.2")

    // Imágenes (pósteres TMDB y Drawables de apps locales)
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Cliente HTTP ligero + JSON para TMDB
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
}
