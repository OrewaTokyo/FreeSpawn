plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.orewatokyo.lootlantern"
    compileSdk = 35
    defaultConfig { minSdk = 26; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    val key = System.getenv("KEY_FILE")
    if (!key.isNullOrBlank()) signingConfigs.getByName("debug") {
        storeFile = file(key); storePassword = System.getenv("KEY_PASS")
        keyAlias = "key"; keyPassword = System.getenv("KEY_PASS")
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.work:work-runtime-ktx:2.9.1") }
