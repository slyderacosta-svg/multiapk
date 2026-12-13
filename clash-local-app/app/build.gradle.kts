plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.clashlocal.android"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.clashlocal.android"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "0.2"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("org.pytorch:pytorch_android_lite:2.1.0")
    testImplementation("junit:junit:4.13.2")
}
