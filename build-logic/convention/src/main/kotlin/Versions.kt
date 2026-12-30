import org.gradle.api.Project

private const val DefaultVersionName = "0.1.0-beta.11"
private const val DefaultVersionCode = 110

fun Project.computeVersionName(): String = DefaultVersionName
fun Project.computeVersionCode(): Int = System.getenv("CI_BUILD_ID")?.toIntOrNull() ?: DefaultVersionCode
