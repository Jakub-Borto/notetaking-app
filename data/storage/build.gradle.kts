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
        jvmTest.dependencies { implementation(project(":testkit")); implementation(project(":data:files")) }
    }
}

/** Large notes for measuring the speed of both apps. */
tasks.register<JavaExec>("sampleData") {
    val test = kotlin.jvm().compilations["test"]; dependsOn(test.compileTaskProvider); classpath(test.output.allOutputs, test.runtimeDependencyFiles)
    mainClass.set("app.notetaking.data.storage.SampleData"); args(layout.buildDirectory.dir("sample").get().asFile.path)
}
