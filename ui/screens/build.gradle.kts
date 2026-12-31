plugins { id("kmp-compose") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:application"))
            api(project(":ui:design"))
            api(project(":ui:canvas"))
            implementation(libs.markdown)
            implementation(libs.ratex)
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

// The drawing of formulas needs a native library. With the one from its own package, it would write into the user's
// profile (INST-1). So it is unpacked here for the tests, and by the app into its data folder.
val formulaLibrary = configurations.create("formulaLibrary") { isTransitive = false }
dependencies { formulaLibrary(if (System.getProperty("os.name").startsWith("Windows")) libs.ratex.native.windows else libs.ratex.native.linux) }
val unpackFormulaLibrary = tasks.register<Sync>("unpackFormulaLibrary") { from({ formulaLibrary.map { zipTree(it) } }) { include("**/*ratex_ffi.*") }; eachFile { path = name }; includeEmptyDirs = false; into(layout.buildDirectory.dir("formula-library")) }
tasks.named<Test>("jvmTest") { dependsOn(unpackFormulaLibrary); systemProperty("jna.library.path", layout.buildDirectory.dir("formula-library").get().asFile.path) }

// Many test classes with a screen each: several at the same time, but never more than Gradle may use.
tasks.withType<Test>().configureEach { maxParallelForks = 3 }
