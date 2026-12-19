plugins {
    alias(libs.plugins.android.application)
}

// Each update check needs two builds of the same app: `-Pupdate.version=1` and `-Pupdate.version=2`.
val updateVersion = (findProperty("update.version") as String? ?: "1").toInt()
// The manifest public key is generated locally (scripts/update-check.sh) and never committed.
val publicKeyFile = rootProject.file("update/out/keys/public.b64")
val manifestPublicKey = if (publicKeyFile.isFile) publicKeyFile.readText().trim() else ""

android {
    namespace = "org.t1dy.prototype.update"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "org.t1dy.prototype.update"
        minSdk = 34
        targetSdk = 37
        versionCode = updateVersion
        versionName = "0.0.$updateVersion"
        buildConfigField("int", "SCHEMA", if (updateVersion >= 2) "2" else "1")
        buildConfigField("String", "MANIFEST_PUBLIC_KEY", "\"$manifestPublicKey\"")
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
    implementation(project(":update:core"))
    implementation(project(":update:data"))
}
