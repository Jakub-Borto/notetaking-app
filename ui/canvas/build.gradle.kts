plugins { id("kmp-compose") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:application"))
            implementation(project(":ui:design"))
        }
        androidMain.dependencies {
            implementation(libs.graphics.core)
            implementation(libs.motion.prediction)
        }
    }
}
