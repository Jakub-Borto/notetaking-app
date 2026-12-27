plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")); implementation(libs.serialization.protobuf); implementation(libs.serialization.json); implementation(libs.zxing) }
        // The same classes under two names, one for each system.
        named("jvmShared") { dependencies { compileOnly(libs.tink) } }
        jvmMain.dependencies { implementation(libs.tink) }
        androidMain.dependencies { implementation(libs.tink.android) }
        jvmTest.dependencies { implementation(project(":testkit")); implementation(project(":data:files")); implementation(project(":data:storage")) }
    }
}
