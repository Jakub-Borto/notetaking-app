plugins {
    id("kmp-library")
    alias(libs.plugins.sqldelight)
}

sqldelight {
    databases {
        create("NotesDb") {
            packageName.set("app.notetaking.data.storage.db")
            // Every schema version is kept as a file, so that migrations are checked at build time.
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
            verifyMigrations.set(true)
        }
    }
}

kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")) }
        jvmMain.dependencies {
            implementation(libs.sqldelight.jdbc)
            implementation(libs.sqlite.jdbc)
        }
        androidMain.dependencies { implementation(libs.sqldelight.android) }
        jvmTest.dependencies { implementation(project(":testkit")) }
    }
}
