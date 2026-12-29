plugins { id("com.android.application"); id("org.jetbrains.kotlin.android"); id("org.jetbrains.kotlin.plugin.compose"); id("com.google.gms.google-services") }
val ksPath: String? = System.getenv("KEYSTORE_FILE")
val appVer: String = rootProject.file("version.txt").takeIf { it.exists() }?.readText()?.trim() ?: "1.0"
android {
    namespace = "com.example.secmon"; compileSdk = 35
    defaultConfig { applicationId = "com.example.secmon"; minSdk = 29; targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "100").toInt(); versionName = appVer
        buildConfigField("String", "CORE_VERSION", "\"" + appVer + "\"") }
    signingConfigs { getByName("debug") { storeFile = rootProject.file("debug.keystore"); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }; create("release") { if (ksPath != null) { storeFile = file(ksPath); storePassword = System.getenv("KEYSTORE_PASSWORD"); keyAlias = System.getenv("KEY_ALIAS"); keyPassword = System.getenv("KEY_PASSWORD") } } }
    buildTypes { release { isMinifyEnabled = true; isShrinkResources = true
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        signingConfig = if (ksPath != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug") } }
    lint { abortOnError = true; checkReleaseBuilds = true; baseline = file("lint-baseline.xml") }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.4")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
}
