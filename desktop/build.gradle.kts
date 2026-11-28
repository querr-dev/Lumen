import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

group = "app.querr.lumix"
version = "1.0.0"

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
}

compose.desktop {
    application {
        mainClass = "app.querr.lumix.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Exe, TargetFormat.Msi)
            packageName = "Lumix"
            packageVersion = "1.0.0"
            description = "Lumix VPN Client for Windows"
            vendor = "Querr"
            copyright = "© 2026 Querr"

            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))

            modules(
                "java.instrument",
                "java.logging",
                "java.naming",
                "java.net.http",
                "java.sql",
                "jdk.unsupported",
                "jdk.crypto.ec",
            )

            windows {
                iconFile.set(project.file("src/main/resources/lumix.ico"))
                menuGroup = "Querr\\Lumix"
                shortcut = true
            }
        }
    }
}
