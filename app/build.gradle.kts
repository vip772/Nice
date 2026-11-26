plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.nice.mm"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.nice.mm"
        minSdk = 27
        targetSdk = 35
        versionCode = 131
        versionName = "1.0.122"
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
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.core:core-ktx:1.16.0")
    // Exact source renderer dependencies; AndroidX Compose is selected by the BOM above.
    implementation("top.yukonga.miuix.kmp:miuix-blur-android:0.9.4-rc01") {
        exclude(group = "org.jetbrains.compose.foundation")
        exclude(group = "org.jetbrains.compose.animation")
        exclude(group = "org.jetbrains.compose.ui")
        exclude(group = "org.jetbrains.compose.runtime")
    }
    implementation("com.composables:icons-material-symbols-outlined-cmp:2.2.1") {
        exclude(group = "org.jetbrains.compose.foundation")
    }
    implementation("com.composables:icons-material-symbols-outlined-filled-cmp:2.2.1") {
        exclude(group = "org.jetbrains.compose.foundation")
    }
}
