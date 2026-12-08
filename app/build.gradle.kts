plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.gptniang"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "io.github.gptniang"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    val releaseKeystore = providers.environmentVariable("GPT_NIANG_KEYSTORE").orNull
    if (releaseKeystore != null) {
        signingConfigs {
            create("published") {
                storeFile = file(releaseKeystore)
                storePassword = providers.environmentVariable("GPT_NIANG_STORE_PASSWORD").get()
                keyAlias = "gpt-niang"
                keyPassword = providers.environmentVariable("GPT_NIANG_KEY_PASSWORD").get()
            }
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("published")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
