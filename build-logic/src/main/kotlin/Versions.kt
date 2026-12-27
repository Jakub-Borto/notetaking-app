import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.getByType

fun Project.lib(name: String) =
    extensions.getByType<VersionCatalogsExtension>().named("libs").findLibrary(name).get()

fun Project.ver(name: String): String =
    extensions.getByType<VersionCatalogsExtension>().named("libs").findVersion(name).get().requiredVersion

/** `:data:quicksync` becomes `app.notetaking.data.quicksync`. */
fun Project.moduleNamespace() = "app.notetaking" + path.replace(':', '.')

/** The Releases page of the repository this is built from. The address is not written into the code. */
fun Project.releasesPage(): String {
    val repo = System.getenv("GITHUB_REPOSITORY") ?: providers.exec { commandLine("git", "remote", "get-url", "origin") }.standardOutput.asText.get().trim().removeSuffix(".git").substringAfter("github.com").trim('/', ':')
    return "https://github.com/$repo/releases"
}

/** 1.2.3 becomes 10203. It always goes up, on this computer and on GitHub alike. */
fun buildNumber(version: String) = version.split('.').map(String::toInt).let { v -> v[0] * 10_000 + v.getOrElse(1) { 0 } * 100 + v.getOrElse(2) { 0 } }
