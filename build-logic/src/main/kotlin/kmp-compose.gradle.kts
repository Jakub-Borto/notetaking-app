plugins {
    id("kmp-library")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    compilerOptions { optIn.addAll("androidx.compose.ui.test.ExperimentalTestApi", "androidx.compose.ui.ExperimentalComposeUiApi", "androidx.compose.foundation.ExperimentalFoundationApi") }
    sourceSets {
        commonMain.dependencies {
            implementation(lib("compose-runtime"))
            implementation(lib("compose-foundation"))
            implementation(lib("compose-ui"))
            implementation(lib("coroutines-core"))
        }
        commonTest.dependencies { implementation(lib("compose-ui-test")) }
        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(lib("coroutines-swing"))
        }
    }
}
