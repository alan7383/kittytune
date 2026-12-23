    pluginManagement {
        repositories {
            google()
            mavenCentral()
            gradlePluginPortal()
            maven { url = uri("https://jitpack.io") }
        }
    }
    plugins {
        id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    }
    
    dependencyResolutionManagement {
        repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
        repositories {
            google()
            mavenCentral()
            maven { url = uri("https://jitpack.io") }
        }
    }
    
    rootProject.name = "KittyTune"
    include(":app")
    include(":kizzy")
    include(":shazamkit")
    include(":innertube")
    include(":lrclib")
    include(":kugou")
    include(":wear-common")
    include(":wear")
include(":ios")
include(":ios-processor")
include(":ios-framework")
project(":ios-framework").projectDir = file("ios/framework")
project(":ios-processor").projectDir = file("tools/ios/processor")
