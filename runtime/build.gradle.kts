plugins { id("com.android.library") }
android {
    namespace = "com.nice.mm.runtime"
    compileSdk = 37
    defaultConfig { minSdk = 27 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies { implementation(project(":core")); compileOnly("io.github.libxposed:api:102.0.0") }
