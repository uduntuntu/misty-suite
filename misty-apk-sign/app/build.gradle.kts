plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "net.hopiavuori.mistyapksign"
    compileSdk = 35
    defaultConfig {
        applicationId = "net.hopiavuori.mistyapksign"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
        ndk { abiFilters.add("arm64-v8a") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation(fileTree("libs") { include("*.jar") }) }
