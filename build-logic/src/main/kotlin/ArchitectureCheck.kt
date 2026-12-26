import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.*

/** Fails when a module depends on something it must not know about, or when `domain` imports a platform. */
abstract class ArchitectureCheck : DefaultTask() {
    /** module path -> the project paths it depends on in production code */
    @get:Input abstract val dependencies: MapProperty<String, List<String>>
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val domainSources: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val applicationSources: ConfigurableFileCollection

    @TaskAction fun check() {
        val problems = dependencies.get().flatMap { (module, uses) -> uses.filterNot { allowed(module, it) }.map { "$module must not depend on $it" } } +
            badImports(domainSources, DOMAIN_FORBIDDEN) + badImports(applicationSources, APPLICATION_FORBIDDEN)
        if (problems.isNotEmpty()) throw GradleException("Architecture rules broken:\n" + problems.joinToString("\n"))
    }

    private fun badImports(files: ConfigurableFileCollection, forbidden: List<String>) = files.files.filter { it.extension == "kt" }.flatMap { f ->
        f.readLines().filter { l -> l.startsWith("import ") && forbidden.any { l.removePrefix("import ").startsWith(it) } }.map { "${f.name}: $it" }
    }

    companion object {
        val DOMAIN_FORBIDDEN = listOf("android", "androidx", "java.", "javax.", "org.jetbrains.compose", "app.cash", "io.ktor", "kotlinx.coroutines", "kotlinx.io", "okio")
        val APPLICATION_FORBIDDEN = listOf("android", "androidx", "java.io", "java.nio", "java.net", "java.sql", "org.jetbrains.compose", "app.cash", "io.ktor")

        /** Dependencies point inward: app -> ui, data -> application -> domain. */
        fun allowed(from: String, to: String): Boolean = when {
            from == ":core:domain" -> false
            from == ":core:application" -> to == ":core:domain"
            from.startsWith(":data:") -> to.startsWith(":core:")
            from == ":ui:design" -> to.startsWith(":core:")
            from == ":ui:canvas" -> to.startsWith(":core:") || to == ":ui:design"
            from == ":ui:screens" -> to.startsWith(":core:") || to == ":ui:design" || to == ":ui:canvas"
            from == ":testkit" -> to.startsWith(":core:") || to.startsWith(":data:")
            from.startsWith(":app:") -> !to.startsWith(":app:") && to != ":testkit"
            else -> false
        }
    }
}
