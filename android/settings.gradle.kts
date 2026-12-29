pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "adentro"
include(":app", ":core:ui", ":core:media", ":core:duplicates", ":feature:gallery", ":feature:duplicates", ":core:editor", ":feature:viewer", ":feature:editor")
