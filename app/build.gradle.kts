import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "app.readingclock"
    compileSdk = 37

    defaultConfig {
        applicationId = "app.readingclock"
        minSdk = 31
        targetSdk = 37
        versionCode = 31
        versionName = "2.0.2"
    }

    // Release signing comes from keystore.properties (never committed): storeFile, storePassword,
    // keyAlias, keyPassword. Without it, release builds are signed with the debug key so they still
    // install, and Gradle says so.
    val keystoreFile = rootProject.file("keystore.properties")
    val releaseKey = if (keystoreFile.exists()) {
        val p = Properties().apply { keystoreFile.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = rootProject.file(p.getProperty("storeFile"))
            storePassword = p.getProperty("storePassword")
            keyAlias = p.getProperty("keyAlias")
            keyPassword = p.getProperty("keyPassword")
        }
    } else {
        logger.warn("keystore.properties not found: the release build is signed with the debug key.")
        signingConfigs.getByName("debug")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = releaseKey
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.all {
            // Robolectric keeps its Android files in the home folder, and can't load them from a path with a space.
            if (' ' in System.getProperty("user.home")) {
                val home = File(System.getProperty("java.io.tmpdir"), "robolectric-home").apply { mkdirs() }
                it.systemProperty("user.home", home.path)
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.work.runtime)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.json) // Android's own org.json is an empty stub in local tests
    testImplementation(libs.sqlite.jdbc) // Runs the database migration
    testImplementation(libs.robolectric) // The clock, backup and database as on a phone
}
