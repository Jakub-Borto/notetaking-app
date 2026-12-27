plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(ver("jvm"))) } }
java { toolchain.languageVersion.set(null as JavaLanguageVersion?); sourceCompatibility = JavaVersion.toVersion(ver("jvm")); targetCompatibility = JavaVersion.toVersion(ver("jvm")) }

dependencies {
    implementation(project(":ui:screens"))
    implementation(project(":data:storage"))
    implementation(project(":data:files"))
    implementation(project(":data:pdf"))
    implementation(libs.compose.foundation)
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.swing)
}

/** Development builds have another name and data folder, so they never touch real notes (INST-8). */
val release = providers.gradleProperty("release").isPresent
val appVersion = providers.gradleProperty("appVersion").getOrElse("0.1.0")
val appBuild = providers.gradleProperty("appBuild").getOrElse("1")
val appName = if (release) "Notetaking App" else "Notetaking App (dev)"

compose.desktop {
    application {
        mainClass = "app.notetaking.desktop.MainKt"
        jvmArgs += listOf("-Xmx2g", "-XX:+UseZGC", "-Dfile.encoding=UTF-8", "-Dapp.version=$appVersion", "-Dapp.build=$appBuild", "-Dapp.release=$release")
        nativeDistributions {
            packageName = appName
            packageVersion = appVersion
            modules("java.sql", "java.naming", "jdk.unsupported", "java.management", "java.net.http", "jdk.crypto.ec", "jdk.httpserver", "java.desktop")
            windows { iconFile.set(project.file("icon.ico").takeIf { it.exists() }) }
        }
    }
}
