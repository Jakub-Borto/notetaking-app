plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:domain"))
            api(libs.coroutines.core)
            implementation(libs.serialization.json)
        }
    }
}
