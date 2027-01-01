plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.fromTarget(ver("jvm"))) } }
java { toolchain.languageVersion.set(null as JavaLanguageVersion?); sourceCompatibility = JavaVersion.toVersion(ver("jvm")); targetCompatibility = JavaVersion.toVersion(ver("jvm")) }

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
    testImplementation(kotlin("test"))
    implementation(libs.ktor.client.java)
    implementation(libs.compose.foundation)
    implementation(compose.desktop.currentOs)
    implementation(libs.coroutines.swing)
    implementation(libs.jna.platform)
}

// The library that draws formulas would write its native part into the user's profile. The app brings it along under
// another name and puts it into its own folder (INST-1, see Folders.kt).
val formulaLibrary = configurations.create("formulaLibrary") { isTransitive = false }
dependencies { formulaLibrary(libs.ratex.native.windows) }
val formulaResources = tasks.register<Sync>("formulaResources") { from({ formulaLibrary.map { zipTree(it) } }) { include("**/ratex_ffi.dll") }; eachFile { path = "native/$name" }; includeEmptyDirs = false; into(layout.buildDirectory.dir("formula-library")) }
sourceSets["main"].resources.srcDir(formulaResources)

/** Development builds have another name and data folder, so they never touch real notes (INST-8). */
val release = providers.gradleProperty("release").isPresent
val appVersion = providers.gradleProperty("appVersion").get()
val appBuild = buildNumber(appVersion).toString()
/** The public releases page. Development builds have no updates unless a page is given, for trying it out. */
val updates = providers.gradleProperty("updates").getOrElse(if (release) releasesPage() else "")
val appName = if (release) "Notetaking App" else "Notetaking App (dev)"

compose.desktop {
    application {
        mainClass = "app.notetaking.desktop.MainKt"
        jvmArgs += listOf("-Xmx2g", "-XX:+UseZGC", "-XX:-UsePerfData", "-Dfile.encoding=UTF-8", "-Dapp.version=$appVersion", "-Dapp.build=$appBuild", "-Dapp.release=$release", "-Dapp.updates=$updates")
        nativeDistributions {
            packageName = appName
            packageVersion = appVersion
            modules("java.sql", "java.naming", "jdk.unsupported", "java.management", "java.net.http", "jdk.crypto.ec", "jdk.httpserver", "java.desktop")
            windows { iconFile.set(project.file("icon.ico").takeIf { it.exists() }) }
        }
    }
}

/** The real app with a driver for trying it out: `-Pfake=http://127.0.0.1:8787` uses a pretended OneDrive. */
tasks.register<JavaExec>("drive") {
    dependsOn("testClasses"); classpath(sourceSets["test"].runtimeClasspath); mainClass.set("app.notetaking.desktop.Driver"); args("8790")
    jvmArgs("--add-opens=java.desktop/java.awt.dnd=ALL-UNNAMED", "--add-exports=java.desktop/java.awt.dnd.peer=ALL-UNNAMED")
    jvmArgs("-Xmx2g", "-Dfile.encoding=UTF-8", "-Dapp.version=$appVersion", "-Dapp.data=${layout.buildDirectory.dir("drive-data").get().asFile.path}")
    providers.gradleProperty("fake").orNull?.let { environment("NOTES_FAKE_CLOUD", it) }
    providers.gradleProperty("haiku").orNull?.let { environment("NOTES_FAKE_HAIKU", it) }
}

/**
 * The finished folder (INST-1): the .exe, a small file that says which version it starts, and that version.
 * See `Versions` in data/update for how an update uses this.
 */
val portable = tasks.register<Sync>("portable") {
    dependsOn("createDistributable")
    val image = layout.buildDirectory.dir("compose/binaries/main/app/$appName"); val to = layout.buildDirectory.dir("portable/$appName"); val home = "versions/$appVersion"
    from(image) { include("*.exe") }
    from(image) { include("app/.jpackage.xml") }
    from(image) { include("app/**", "runtime/**"); exclude("app/*.cfg", "app/.jpackage.xml"); into(home) }
    into(to); preserve { include("data/**") }
    val name = appName; val v = appVersion; val build = appBuild
    // The format of the database: one more than there are changes of it.
    val schema = rootProject.file("data/storage/src/commonMain/sqldelight").walk().count { it.extension == "sqm" } + 1; inputs.property("schema", schema)
    doLast {
        val old = image.get().file("app/$name.cfg").asFile.readText().replace("\r\n", "\n")
        val cfg = old.replace("\$APPDIR", "\$ROOTDIR\\versions\\$v\\app").replace("[Application]\n", "[Application]\napp.runtime=\$ROOTDIR\\versions\\$v\\runtime\n")
            // The app starts from its stored classes, when they are there. See QuickStart.kt.
            .trimEnd() + "\njava-options=-XX:SharedArchiveFile=\$ROOTDIR\\data\\start-$v.jsa\n"
        val out = to.get().asFile; File(out, "app/$name.cfg").writeText(cfg); File(out, "$home/launch.cfg").writeText(cfg)
        // Java's own classes, prepared for a quick start. The build tool leaves java.exe out; QuickStart.kt needs it too.
        val lent = File(out, "$home/runtime/bin/java.exe"); File(System.getProperty("java.home"), "bin/java.exe").takeIf { it.exists() }?.let { java ->
            java.copyTo(lent, true)
            for (mode in listOf("-XX:+UseCompressedOops", "-XX:-UseCompressedOops")) { val p = ProcessBuilder(lent.path, "-Xshare:dump", mode).redirectErrorStream(true).start(); val text = p.inputStream.bufferedReader().readText(); check(p.waitFor() == 0) { "The class archive could not be made:\n$text" } }
            // Java protects these files against writing, and Windows would not let an update delete them later.
            File(out, "$home/runtime/bin/server").listFiles()!!.forEach { it.setWritable(true) }
        }
        File(out, "$home/info.json").writeText("""{"version":"$v","build":$build,"schema":$schema}""")
    }
}
tasks.register<Zip>("portableZip") { dependsOn(portable); from(layout.buildDirectory.dir("portable")) { include("$appName/**"); exclude("$appName/data/**") }; archiveFileName.set("notetaking-app-windows-$appVersion.zip"); destinationDirectory.set(layout.buildDirectory.dir("release")) }

/** Prints the libraries inside this app, for scripts/gen-licenses.py. */
val libraries = configurations.named("runtimeClasspath").flatMap { it.incoming.artifacts.resolvedArtifacts }.map { l -> l.map { it.id.componentIdentifier.displayName }.filter { ':' in it && !it.startsWith("project") }.sorted().distinct() }
tasks.register("listLibraries") { val l = libraries; inputs.property("l", l); doLast { l.get().forEach { println("LIB $it") } } }

