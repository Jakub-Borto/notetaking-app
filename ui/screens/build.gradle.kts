plugins { id("kmp-compose") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:application"))
            api(project(":ui:design"))
            api(project(":ui:canvas"))
            implementation(libs.markdown)
        }
        androidMain.dependencies { implementation(libs.activity.compose) }
        jvmTest.dependencies {
            implementation(project(":testkit"))
            implementation(project(":data:storage"))
            implementation(project(":data:files"))
            implementation(project(":data:pdf"))
            implementation(libs.pdfbox)
            implementation(libs.serialization.json)
        }
    }
}
