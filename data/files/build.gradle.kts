plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:application"))
            implementation(libs.serialization.json)
        }
    }
}
