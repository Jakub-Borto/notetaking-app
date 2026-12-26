import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvm { compilerOptions { jvmTarget.set(JvmTarget.fromTarget(ver("jvm"))) } }
    android {
        namespace = moduleNamespace()
        compileSdk { version = release(ver("compileSdk").toInt()) { minorApiLevel = ver("compileSdkMinor").toInt() } }
        minSdk = ver("minSdk").toInt()
        compilerOptions { jvmTarget.set(JvmTarget.fromTarget(ver("jvm"))) }
        androidResources { enable = true }
    }
    compilerOptions {
        freeCompilerArgs.addAll("-Xexpect-actual-classes", "-Xjdk-release=${ver("jvm")}")
        optIn.addAll(
            "kotlinx.serialization.ExperimentalSerializationApi",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlin.uuid.ExperimentalUuidApi",
        )
    }
    sourceSets {
        // Code that uses java.* and runs on both devices lives in src/jvmShared.
        val jvmShared = create("jvmShared") { dependsOn(commonMain.get()) }
        jvmMain { dependsOn(jvmShared) }
        androidMain { dependsOn(jvmShared) }
        commonTest.dependencies {
            implementation(lib("kotlin-test"))
            implementation(lib("coroutines-test"))
        }
        jvmTest.dependencies { implementation(lib("kotlin-test-junit")) }
    }
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "3g"
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    // -Pstress=10 runs the random tests ten times longer.
    systemProperty("stress", providers.gradleProperty("stress").getOrElse("1"))
    systemProperty("repo.root", rootDir.absolutePath)
}
