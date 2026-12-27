plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}

// The full licence texts of what's inside the app travel with it.
subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
            sourceSets.getByName("main").assets.directories.add(rootDir.resolve("third-party").path)
        }
    }
}
