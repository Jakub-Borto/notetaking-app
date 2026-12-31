plugins { id("android-app") }

val isRelease = providers.gradleProperty("release").isPresent
android {
    namespace = "app.notetaking.android"
    defaultConfig {
        // Can never change after the first real install.
        applicationId = "app.notetaking.personal"
        versionName = providers.gradleProperty("appVersion").get()
        versionCode = buildNumber(versionName!!)
        buildConfigField("String", "UPDATES", "\"${providers.gradleProperty("updates").getOrElse("")}\"")
        ndk { abiFilters += if (isRelease) listOf("arm64-v8a") else listOf("arm64-v8a", "x86_64") }
    }
    // The key is only on the owner's computer and in the secrets of the repository. Without it the release is not signed.
    val keys = System.getenv("RELEASE_KEYSTORE")?.let(::file) ?: rootProject.file("secrets/release.keystore")
    if (keys.exists()) signingConfigs.create("own") {
        storeFile = keys; keyAlias = "notetaking"; val word = System.getenv("RELEASE_PASSWORD") ?: rootProject.file("secrets/release.password").readText().trim(); storePassword = word; keyPassword = word
    }
    buildTypes {
        // Development builds have another ID and name, so they never touch real notes (INST-8).
        debug { applicationIdSuffix = ".dev"; manifestPlaceholders["cleartext"] = "true"; resValue("string", "app_name", "Notetaking App (dev)") }
        release {
            manifestPlaceholders["cleartext"] = "false"
            resValue("string", "app_name", "Notetaking App")
            buildConfigField("String", "UPDATES", "\"${releasesPage()}\"")
            signingConfig = signingConfigs.findByName("own")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
        }
        // As fast as the release, but with the ID of the development build, for measuring and trying.
        create("fast") { initWith(getByName("release")); buildConfigField("String", "UPDATES", "\"${providers.gradleProperty("updates").getOrElse("")}\""); matchingFallbacks += "release"; applicationIdSuffix = ".dev"; resValue("string", "app_name", "Notetaking App (dev)"); signingConfig = signingConfigs.getByName("debug"); isProfileable = true; manifestPlaceholders["cleartext"] = "true" }
    }
    buildFeatures { buildConfig = true; resValues = true }
}

dependencies {
    implementation(project(":ui:screens"))
    implementation(project(":data:storage"))
    implementation(project(":data:files"))
    implementation(project(":data:pdf"))
    implementation(project(":data:secrets"))
    implementation(project(":data:onedrive"))
    implementation(project(":data:update"))
    implementation(project(":data:recording"))
    implementation(project(":data:quicksync"))
    implementation(project(":data:grading"))
    implementation(libs.ktor.client.okhttp)
    implementation(libs.msal.android)
    implementation(libs.pdfbox.android)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
    implementation(libs.coroutines.android)
    implementation(libs.profileinstaller)
}

/** Prints the libraries inside this app, for scripts/gen-licenses.py. */
afterEvaluate {
    val libraries = configurations.named("releaseRuntimeClasspath").flatMap { it.incoming.resolutionResult.rootComponent }.map { root ->
        val seen = LinkedHashSet<String>(); fun go(c: org.gradle.api.artifacts.result.ResolvedComponentResult) { if (!seen.add(c.id.displayName)) return; c.dependencies.filterIsInstance<org.gradle.api.artifacts.result.ResolvedDependencyResult>().forEach { go(it.selected) } }
        go(root); seen.filter { !it.startsWith("project") && it.count { c -> c == ':' } == 2 }.sorted()
    }
    tasks.register("listLibraries") { val l = libraries; inputs.property("l", l); doLast { l.get().forEach { println("LIB $it") } } }
}
