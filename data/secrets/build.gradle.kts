plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")) }
        jvmMain.dependencies { implementation(libs.jna.platform) }
        androidMain.dependencies { implementation(libs.tink.android) }
    }
}
