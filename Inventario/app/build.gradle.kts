plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.dagger.hilt.android")
    kotlin("kapt")
}

// Direccion publica de PRODUCCION (la que te da Tailscale Funnel, p. ej. https://tu-equipo.tu-red.ts.net/).
// No esta escrita en el codigo ni en el repositorio: se pasa al compilar,
//   .\gradlew assembleRelease -PINVENTARIO_BASE_URL=https://tu-equipo.tu-red.ts.net/
// o se guarda una vez en %USERPROFILE%\.gradle\gradle.properties (INVENTARIO_BASE_URL=...).
// Si se omite, la app de release arranca sin servidor y pide la direccion en "Configurar servidor".
val baseUrlProduccion: String = (findProperty("INVENTARIO_BASE_URL") as String?)?.trim().orEmpty()
if (baseUrlProduccion.isNotEmpty()) {
    require(baseUrlProduccion.startsWith("https://")) {
        "INVENTARIO_BASE_URL debe empezar con https:// (produccion no admite HTTP sin cifrar)"
    }
}
val baseUrlProduccionNormalizada =
    if (baseUrlProduccion.isEmpty() || baseUrlProduccion.endsWith("/")) baseUrlProduccion else "$baseUrlProduccion/"

android {
    namespace = "com.example.inventariostock"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.inventariostock"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        debug {
            // Solo desarrollo: el emulador de Android Studio ve el equipo anfitrion en 10.0.2.2.
            // Con un telefono fisico se cambia en la pantalla de acceso ("Configurar servidor").
            buildConfigField("String", "BASE_URL", "\"http://10.0.2.2:8080/\"")
        }
        release {
            isMinifyEnabled = false
            buildConfigField("String", "BASE_URL", "\"$baseUrlProduccionNormalizada\"")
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
}

kapt {
    correctErrorTypes = true
}

dependencies {

    // Tu proyecto actual
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("com.google.android.material:material:1.12.0")

    // QR Scanner
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.1")

    // Compose
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))

    implementation("androidx.activity:activity-compose:1.9.1")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.compose.material3:material3")

    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("com.google.dagger:hilt-android:2.50")
    kapt("com.google.dagger:hilt-compiler:2.50")

    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.activity:activity-ktx:1.9.1")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // Tokens de sesion cifrados con una clave del Android Keystore
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Pruebas unitarias (JVM): reglas de dominio y repositorio
    testImplementation("junit:junit:4.13.2")
}
