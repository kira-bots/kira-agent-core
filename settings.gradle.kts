pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven {
            name = "mavenCentralGoogleMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven {
            name = "mavenCentralGoogleMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
        fun kiraGitHubPackages(repo: String, group: String) {
            maven {
                name = "${repo.replace("-", "_")}GitHubPackages"
                url = uri("https://maven.pkg.github.com/kira-bots/$repo")
                credentials {
                    username = providers.environmentVariable("GITHUB_ACTOR")
                        .orElse(providers.gradleProperty("gpr.user"))
                        .orElse("kira-bots")
                        .get()
                    password = providers.environmentVariable("GITHUB_TOKEN")
                        .orElse(providers.gradleProperty("gpr.key"))
                        .orElse("")
                        .get()
                }
                content {
                    includeGroup(group)
                }
            }
        }
        kiraGitHubPackages("kira-security-kit", "dev.kira.security")
        kiraGitHubPackages("kira-llm-kit", "dev.kira.llm")
        kiraGitHubPackages("kira-browser-kit", "dev.kira.browser")
        kiraGitHubPackages("kira-mcp-kit", "dev.kira.mcp")
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "kira-agent-core"

include(":agent-tools")
include(":agent-memory")
include(":agent-conversations")
include(":agent-orchestrator")
