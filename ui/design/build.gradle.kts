plugins { id("kmp-compose") }

compose.resources {
    publicResClass = true
    packageOfResClass = "app.notetaking.ui.design.res"
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:application"))
            api(libs.compose.resources)
        }
        androidMain.dependencies { implementation(libs.activity.compose) }
    }
}
