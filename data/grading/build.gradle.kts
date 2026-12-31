plugins { id("kmp-library") }

kotlin {
    sourceSets {
        commonMain.dependencies { api(project(":core:application")); implementation(libs.serialization.json); implementation(libs.ktor.client.core) }
        jvmTest.dependencies { implementation(libs.ktor.client.java); implementation(project(":testkit")) }
    }
}

/** A pretended Haiku for development builds: `-Pport=8788`. */
tasks.register<JavaExec>("fakeHaiku") {
    val test = kotlin.jvm().compilations["test"]; dependsOn(test.compileTaskProvider)
    classpath(test.output.allOutputs, test.runtimeDependencyFiles); mainClass.set("app.notetaking.data.grading.FakeHaikuMain")
    args(providers.gradleProperty("port").getOrElse("8788"))
}
