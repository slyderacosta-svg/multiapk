plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.multiapk.local"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.multiapk.local"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "0.2-alpha"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources { excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") } }
}
dependencies {
    implementation("io.github.reandroid:ARSCLib:1.4.0")
    implementation("com.android.tools.build:apksig:8.7.3")
    implementation("androidx.core:core:1.13.1")
    testImplementation("junit:junit:4.13.2")
}
