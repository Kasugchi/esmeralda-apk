import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// Número de versión: en GitHub Actions es el número de ejecución del workflow
// (GITHUB_RUN_NUMBER); en local vale 1. versionName = "1.0.<n>".
val numeroVersion: Int = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1

// Firma de la versión release: solo si el workflow ha dejado el keystore y las
// contraseñas en variables de entorno (vienen de los secretos del repo).
val rutaKeystore: String? = System.getenv("ESM_KEYSTORE")?.takeIf { it.isNotBlank() }

// Firebase (avisos): solo si el workflow ha escrito app/google-services.json desde el secreto
// GOOGLE_SERVICES_JSON. Sin él, la librería va dentro pero no se inicia y la app funciona igual.
val hayFirebase: Boolean = file("google-services.json").exists()
if (hayFirebase) {
    apply(plugin = "com.google.gms.google-services")
}

val hayFirma: Boolean = rutaKeystore?.let { file(it).exists() } == true

android {
    namespace = "cc.crove.esmeralda"
    // 36 para compilar contra androidx.webkit 1.18; el comportamiento lo marca targetSdk (35).
    compileSdk = 36

    defaultConfig {
        applicationId = "cc.crove.esmeralda"
        minSdk = 28
        targetSdk = 35
        versionCode = numeroVersion
        versionName = "1.0.$numeroVersion"
        buildConfigField("boolean", "HAY_FIREBASE", hayFirebase.toString())
    }

    signingConfigs {
        if (hayFirma) {
            create("release") {
                storeFile = file(rutaKeystore!!)
                storePassword = System.getenv("ESM_KEYSTORE_PASS")
                keyAlias = System.getenv("ESM_KEY_ALIAS")
                keyPassword = System.getenv("ESM_KEY_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hayFirma) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.health.connect)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // Firebase arrastra un androidx.fragment viejo (< 1.3) y lint exige >= 1.3 para registerForActivityResult.
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.okhttp)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
}
