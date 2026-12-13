plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.clashlocal.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.clashlocal.android"
        minSdk = 30
        targetSdk = 35
        versionCode = 11
        versionName = "0.5.0"
        ndk { abiFilters += listOf("arm64-v8a","x86_64") }
    }
    signingConfigs {
        getByName("debug") {
            System.getenv("CLASH_LOCAL_DEBUG_KEYSTORE")?.let {
                storeFile = file(it)
                storeType = "PKCS12"
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    testImplementation("junit:junit:4.13.2")
}
