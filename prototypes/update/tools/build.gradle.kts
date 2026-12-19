plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(project(":update:core"))
    implementation(libs.apksig)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly(libs.junit.platform.launcher)
}

application {
    mainClass.set("org.t1dy.prototype.update.tools.MainKt")
    applicationName = "update-tools"
}

tasks.test {
    useJUnitPlatform()
}
