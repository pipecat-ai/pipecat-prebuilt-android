pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Pipecat Prebuilt"
include(":app")

// Builds the app against a local checkout of pipecat-client-android instead of the published
// ai.pipecat:client, transports included. Set in gradle.properties; remove it to use Maven.
providers.gradleProperty("pipecatClientPath").orNull?.let { path ->
    includeBuild(path) {
        dependencySubstitution {
            substitute(module("ai.pipecat:client")).using(project(":pipecat-client-android"))
        }
    }
}

// Builds the app against a local checkout of pipecat-client-android-transports instead of the
// published transports. Set in gradle.properties; remove it to use Maven.
providers.gradleProperty("pipecatTransportsPath").orNull?.let { path ->
    includeBuild(path) {
        dependencySubstitution {
            substitute(module("ai.pipecat:daily-transport"))
                .using(project(":pipecat-client-android-daily"))
            substitute(module("ai.pipecat:small-webrtc-transport"))
                .using(project(":pipecat-client-android-small-webrtc-transport"))
        }
    }
}
