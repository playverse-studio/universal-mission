pluginManagement {
	repositories {
		maven {
			name = "Fabric"
			url = uri("https://maven.fabricmc.net/")
		}
		mavenCentral()
		gradlePluginPortal()
	}

	plugins {
		id("fabric-loom") version providers.gradleProperty("loom_version")
	}
}

rootProject.name = "universal-mission"

if (gradle.parent == null) {
	listOf("universal-config", "universal-nickname", "universal-team", "universal-window", "ModernUI-MC")
		.filter { file("../$it/gradle.properties").exists() }
		.forEach { includeBuild("../$it") }
}
