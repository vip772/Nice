plugins { id("com.android.library") }
// API is supplied by the framework. Extract only official classes, not Android AAR metadata.
val xposedApi by configurations.creating {
    isCanBeResolved = true
    isCanBeConsumed = false
    isTransitive = false
}
val extractXposedApi by tasks.registering(Sync::class) {
    from(provider { zipTree(xposedApi.singleFile) })
    include("classes.jar")
    into(layout.buildDirectory.dir("api102"))
}
// Build-time opt-in works before either settings entry or the config provider is available.
val entryDiagnostics = providers.gradleProperty("niceEntryDiagnostics").orNull == "true"
android {
    namespace = "com.nice.mm.runtime"
    compileSdk = 36
    buildFeatures { buildConfig = true }
    defaultConfig {
        minSdk = 27
        buildConfigField("boolean", "NICE_ENTRY_DIAGNOSTICS", entryDiagnostics.toString())
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    implementation(project(":core"))
    implementation(project(":script-engine"))
    implementation("org.luckypray:dexkit:2.0.1")
    implementation("com.linkedin.dexmaker:dexmaker:2.28.3")
    xposedApi("io.github.libxposed:api:102.0.0@aar")
    compileOnly(files(extractXposedApi.map { it.destinationDir.resolve("classes.jar") }))
    compileOnly("androidx.annotation:annotation:1.9.1")
}
