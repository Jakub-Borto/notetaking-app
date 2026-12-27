plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")) }
        jvmMain.dependencies { implementation(libs.pdfbox) }
        androidMain.dependencies { implementation(libs.pdfbox.android) }
        jvmTest.dependencies { implementation(project(":testkit")) }
    }
}
