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
        versionName = "0.1.0"
    }
    signingConfigs {
        val ks = System.getenv("SIGNING_KEYSTORE")
        if (ks != null && File(ks).exists()) create("fixed") {
            storeFile = File(ks); storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "senofo"; keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }
    buildTypes {
        debug { signingConfigs.findByName("fixed")?.let { signingConfig = it } }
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
