import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

fun Project.lib(name: String) =
    extensions.getByType<VersionCatalogsExtension>().named("libs").findLibrary(name).get()

fun Project.ver(name: String): String =
    extensions.getByType<VersionCatalogsExtension>().named("libs").findVersion(name).get().requiredVersion

/** `:data:quicksync` becomes `app.notetaking.data.quicksync`. */
fun Project.moduleNamespace() = "app.notetaking" + path.replace(':', '.')
