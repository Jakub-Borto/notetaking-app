pluginManagement {
    includeBuild("build-logic")
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories { google(); mavenCentral() }
}
rootProject.name = "notetaking-app"

include(
    ":core:domain", ":core:application", ":data:files", ":ui:design", ":ui:canvas", ":app:pentest", ":testkit", ":data:storage", ":ui:screens", ":app:desktop", ":app:android", ":data:pdf",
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
