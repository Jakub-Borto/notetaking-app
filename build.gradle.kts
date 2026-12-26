import org.gradle.api.artifacts.ProjectDependency

plugins {
    id("kmp-library") apply false
    alias(libs.plugins.sqldelight) apply false
}

val architecture = tasks.register<ArchitectureCheck>("checkArchitecture") {
    description = "Fails when a module depends on something it must not know about."
    group = "verification"
    domainSources.from(fileTree("core/domain/src/commonMain"))
    applicationSources.from(fileTree("core/application/src/commonMain"))
}

gradle.projectsEvaluated {
    val found = subprojects.filter { it.buildFile.exists() }.associate { p ->
        p.path to p.configurations
            .filter { c -> !c.name.contains("test", ignoreCase = true) && (c.name.endsWith("mplementation") || c.name.endsWith("Api") || c.name == "api") }
            .flatMap { c -> c.dependencies.filterIsInstance<ProjectDependency>().map { it.path } }
            .filter { it != p.path }.distinct().sorted()
    }
    architecture.configure { dependencies.set(found) }
}

subprojects {
    tasks.matching { it.name == "check" }.configureEach { dependsOn(architecture) }
}
