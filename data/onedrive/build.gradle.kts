plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:application"))
            implementation(libs.serialization.json)
            implementation(libs.ktor.client.core)
        }
        jvmMain.dependencies { implementation(libs.ktor.client.java); implementation(libs.msal4j) }
        androidMain.dependencies { implementation(libs.ktor.client.okhttp); implementation(libs.msal.android) }
        jvmTest.dependencies {
            implementation(project(":testkit"))
            implementation(project(":data:storage"))
            implementation(project(":data:files"))
        }
    }
}

/** A pretended OneDrive for development builds: `-Pport=8787`. */
tasks.register<JavaExec>("fakeCloud") {
    val test = kotlin.jvm().compilations["test"]; dependsOn(test.compileTaskProvider)
    classpath(test.output.allOutputs, test.runtimeDependencyFiles); mainClass.set("app.notetaking.data.onedrive.FakeCloud")
    args(layout.buildDirectory.dir("fake-cloud").get().asFile.path, providers.gradleProperty("port").getOrElse("8787"))
}
