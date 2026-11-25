plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.nice.mm"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.nice.mm"
        minSdk = 27
        targetSdk = 35
        versionCode = 123
        versionName = "1.0.114"
    }
    signingConfigs {
        create("fixedRelease") {
            val path = System.getenv("ANDROID_KEYSTORE_PATH")
            if (!path.isNullOrBlank()) {
                storeFile = file(path)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            if (!System.getenv("ANDROID_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("fixedRelease")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // JNI is loaded from the framework-supplied module APK path inside the host process.
    packaging { jniLibs { useLegacyPackaging = false } }
    buildFeatures { compose = true; buildConfig = true }
}
dependencies {
    implementation(project(":core"))
    implementation(project(":runtime"))
    // R8 needs framework API definitions too; compileOnly is intentionally not transitive.
    compileOnly(files(rootProject.layout.projectDirectory.file("runtime/build/api102/classes.jar"))
        .builtBy(":runtime:extractXposedApi"))
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.core:core-ktx:1.16.0")
}
