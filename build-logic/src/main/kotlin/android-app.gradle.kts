import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    compileSdk { version = release(ver("compileSdk").toInt()) { minorApiLevel = ver("compileSdkMinor").toInt() } }
    defaultConfig {
        minSdk = ver("minSdk").toInt()
        targetSdk = ver("targetSdk").toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions { sourceCompatibility = JavaVersion.toVersion(ver("jvm")); targetCompatibility = JavaVersion.toVersion(ver("jvm")) }
    packaging { resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    lint { checkReleaseBuilds = false }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.fromTarget(ver("jvm"))) } }
