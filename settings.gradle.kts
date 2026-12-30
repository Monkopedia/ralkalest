pluginManagement { repositories { mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories {
        google { mavenContent { includeGroupAndSubgroups("androidx"); includeGroupAndSubgroups("com.android") } }
        mavenCentral()
    }
}
rootProject.name = "ralkalest"
include(":core", ":agent", ":repack")
