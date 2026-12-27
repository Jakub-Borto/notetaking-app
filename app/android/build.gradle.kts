plugins { id("android-app") }

val isRelease = providers.gradleProperty("release").isPresent
android {
    namespace = "app.notetaking.android"
    defaultConfig {
        // Can never change after the first real install.
        applicationId = "app.notetaking.personal"
        versionCode = providers.gradleProperty("appBuild").getOrElse("1").toInt()
        versionName = providers.gradleProperty("appVersion").getOrElse("0.1.0")
        ndk { abiFilters += if (isRelease) listOf("arm64-v8a") else listOf("arm64-v8a", "x86_64") }
    }
    buildTypes {
        // Development builds have another ID and name, so they never touch real notes (INST-8).
        debug { applicationIdSuffix = ".dev"; manifestPlaceholders["cleartext"] = "true"; resValue("string", "app_name", "Notetaking App (dev)") }
        release {
            manifestPlaceholders["cleartext"] = "false"
            resValue("string", "app_name", "Notetaking App")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "rules.pro")
        }
        // As fast as the release, but with the ID of the development build, for measuring and trying.
        create("fast") { initWith(getByName("release")); matchingFallbacks += "release"; applicationIdSuffix = ".dev"; resValue("string", "app_name", "Notetaking App (dev)"); signingConfig = signingConfigs.getByName("debug"); isProfileable = true; manifestPlaceholders["cleartext"] = "true" }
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
