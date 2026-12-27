plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")); implementation(libs.serialization.json); implementation(libs.ktor.client.core) }
        jvmTest.dependencies { implementation(libs.ktor.client.java) }
        androidMain.dependencies { implementation(libs.androidx.core) }
    }
}
