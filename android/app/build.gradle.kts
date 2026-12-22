plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "de.senofo.transkript"
    compileSdk = 34
    defaultConfig {
        applicationId = "de.senofo.transkript"
        minSdk = 26
        targetSdk = 34
        versionCode = (project.findProperty("verCode") as String?)?.toInt() ?: 1
        versionName = "0.7.0"
    }
    signingConfigs {
        // Fester Debug-Schlüssel (liegt bewusst im Repo, nur für Sideload-Updates; per Env überschreibbar)
        create("fixed") {
            val ks = System.getenv("SIGNING_KEYSTORE")
            storeFile = if (ks != null && File(ks).exists()) File(ks) else rootProject.file("senofo-debug.jks")
            storePassword = System.getenv("SIGNING_PASSWORD") ?: "senofo-debug"
            keyAlias = "senofo"; keyPassword = System.getenv("SIGNING_PASSWORD") ?: "senofo-debug"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs.getByName("fixed") }
        release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false; abortOnError = false }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
}
