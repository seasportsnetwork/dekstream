import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("org.jetbrains.compose") version "1.7.3"
    kotlin("plugin.serialization") version "2.1.0"
}

// CI passes -PappVersion=1.0.N; MSI needs MAJOR.MINOR.BUILD.
val appVersion = (findProperty("appVersion") as String?) ?: "1.0.0"

kotlin { jvmToolchain(17) }

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    implementation("uk.co.caprica:vlcj:4.8.3")
}

compose.desktop {
    application {
        mainClass = "com.dekstream.desktop.MainKt"
        jvmArgs += listOf("-Xmx1536m", "-Dsun.java2d.d3d=true")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "DekTV"
            packageVersion = appVersion
            description = "DekTV for Windows"
            vendor = "DekTV"
            // VLC (libvlc + plugins) is copied here by CI so playback works without installing VLC.
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            modules("java.instrument", "java.management", "java.naming", "java.net.http", "java.sql", "jdk.unsupported", "java.xml")
            windows {
                menu = true
                menuGroup = "DekTV"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "6c1f3e2a-9d4b-4b8e-a1f7-3e5d2c9b7a10"
                iconFile.set(project.file("icon.ico"))
            }
        }
    }
}
