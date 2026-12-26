import org.gradle.api.Project

private const val DefaultVersionName = "0.1.0-beta.6"
private const val DefaultVersionCode = 105

fun Project.computeVersionName(): String = DefaultVersionName
fun Project.computeVersionCode(): Int = System.getenv("CI_BUILD_ID")?.toIntOrNull() ?: DefaultVersionCode
