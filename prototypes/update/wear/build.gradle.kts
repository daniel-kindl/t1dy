plugins {
    alias(libs.plugins.android.application)
}

// Two builds for the watch check: `-Pupdate.version=1` and `-Pupdate.version=2`.
val updateVersion = (findProperty("update.version") as String? ?: "1").toInt()

android {
    namespace = "org.t1dy.prototype.update.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "org.t1dy.prototype.update.wear"
        minSdk = 34
        targetSdk = 37
        versionCode = updateVersion
        versionName = "0.0.$updateVersion"
        buildConfigField("int", "SCHEMA", if (updateVersion >= 2) "2" else "1")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":update:data"))
}
