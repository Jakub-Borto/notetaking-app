plugins { id("kmp-library") }

// JavaFX plays sound on the laptop. Its native part is different for every system.
val system = System.getProperty("os.name").lowercase().let { if ("win" in it) "win" else if ("mac" in it) "mac" else "linux" }
kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")) }
        jvmMain.dependencies { for (l in listOf(libs.javafx.base, libs.javafx.graphics, libs.javafx.media)) { val m = l.get(); implementation("${m.module}:${m.version}:$system") } }
        androidMain.dependencies { implementation(libs.androidx.core); implementation(libs.serialization.json) }
    }
}
