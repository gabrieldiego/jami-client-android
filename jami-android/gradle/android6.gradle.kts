// Both 1.7 lines require API 24. Keep transitive AndroidX modules in sync
// without changing upstream's version catalog or the normal build.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        when (requested.group) {
            "androidx.camera" -> useVersion("1.6.2")
            "androidx.emoji2" -> useVersion("1.6.0")
        }
    }
}
