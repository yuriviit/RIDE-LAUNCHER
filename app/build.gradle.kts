import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}

fun signingProp(propKey: String, envKey: String): String? =
    localProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

android {
    namespace = "dev.ride.launcher"
    compileSdk = 34
    defaultConfig {
        applicationId = "dev.ride.launcher"
        minSdk = 26
        targetSdk = 34
        versionCode = 4
        versionName = "2.2"
    }

    signingConfigs {
        val storePath = signingProp("signing.storeFile", "SIGNING_STORE_FILE")
        val storePass = signingProp("signing.storePassword", "SIGNING_STORE_PASSWORD")
        val alias = signingProp("signing.keyAlias", "SIGNING_KEY_ALIAS")
        val keyPass = signingProp("signing.keyPassword", "SIGNING_KEY_PASSWORD")
        if (storePath != null && storePass != null && alias != null && keyPass != null && file(storePath).isFile) {
            create("release") {
                storeFile = file(storePath)
                storePassword = storePass
                keyAlias = alias
                keyPassword = keyPass
                enableV1Signing = true
                enableV2Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isDebuggable = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
