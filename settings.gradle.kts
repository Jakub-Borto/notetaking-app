pluginManagement {
    includeBuild("build-logic")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google(); mavenCentral()
        // Microsoft's own feed. MSAL for Android needs one small library that is only published here.
        maven("https://pkgs.dev.azure.com/MicrosoftDeviceSDK/DuoSDK-Public/_packaging/Duo-SDK-Feed/maven/v1") { content { includeGroup("com.microsoft.device.display") } }
    }
}
rootProject.name = "notetaking-app"

include(
    ":core:domain", ":core:application", ":data:files", ":ui:design", ":ui:canvas", ":app:pentest", ":testkit", ":data:storage", ":ui:screens", ":app:desktop", ":app:android", ":data:pdf", ":data:secrets", ":data:onedrive", ":data:update", ":data:recording",
)
/* later
include(
    ":core:domain", ":core:application",
    ":data:storage", ":data:files", ":data:onedrive", ":data:quicksync", ":data:pdf",
    ":data:recording", ":data:secrets", ":data:update",
    ":ui:design", ":ui:canvas", ":ui:screens",
    ":app:android", ":app:desktop", ":app:pentest",
    ":testkit",
)
*/
