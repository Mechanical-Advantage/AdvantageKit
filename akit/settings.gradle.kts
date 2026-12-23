import java.util.Properties
import java.util.zip.ZipFile

pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            // These plugins have version entries in the WPILib catalog but no plugin aliases.
            if (requested.id.id == "org.wpilib.NativeUtils") {
                val versions = gradle.extensions.extraProperties["wpilibCatalogVersions"] as java.util.Properties
                useVersion(versions.getProperty("nativeUtils"))
            }
            if (requested.id.id == "org.wpilib.GradleVsCode") {
                val versions = gradle.extensions.extraProperties["wpilibCatalogVersions"] as java.util.Properties
                useVersion(versions.getProperty("gradleCppVscode"))
            }
        }
    }
}

// WPILib publishes its Gradle version catalog as a zip containing libs.versions.toml.
// Resolve it with the same version as the WPILib dependencies, extract it, and import it.
buildscript {
    val properties = java.util.Properties()
    file("$settingsDir/gradle.properties").inputStream().use { properties.load(it) }

    val projectProperties = gradle.startParameter.projectProperties
    val wpilibVersion = projectProperties["wpilibVersion"] ?: properties.getProperty("wpilibVersion")
    val repository = if (projectProperties.containsKey("developmentMode") || properties.containsKey("developmentMode")) "development" else "release"

    repositories {
        maven {
            url = uri("https://frcmaven.wpi.edu/artifactory/$repository/")
        }
    }
    dependencies {
        classpath("org.wpilib:wpilib-versions:$wpilibVersion@zip")
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

val catalogZip = buildscript.configurations.getByName("classpath").files.first { it.name.startsWith("wpilib-versions-") }
val catalogFile = file("$settingsDir/build/wpilib-versions/libs.versions.toml")
catalogFile.parentFile.mkdirs()
ZipFile(catalogZip).use { zip ->
    catalogFile.writeBytes(zip.getInputStream(zip.getEntry("libs.versions.toml")).readBytes())
}

// Read plugin versions from the catalog for plugins that have no catalog plugin alias.
val catalogVersions = Properties()
var inVersions = false
val versionRegex = Regex("""^([^=]+?)\s*=\s*"([^"]+)"\s*$""")
catalogFile.forEachLine { rawLine ->
    val line = rawLine.trim()
    when {
        line == "[versions]" -> inVersions = true
        line.startsWith("[") -> inVersions = false
        inVersions && line.isNotEmpty() && !line.startsWith("#") -> {
            versionRegex.matchEntire(line)?.let { match ->
                catalogVersions[match.groupValues[1].trim()] = match.groupValues[2]
            }
        }
    }
}
gradle.extensions.extraProperties["wpilibCatalogVersions"] = catalogVersions

dependencyResolutionManagement {
    versionCatalogs {
        create("wpilib") {
            from(files(catalogFile))
        }
    }
}

include("processor")
