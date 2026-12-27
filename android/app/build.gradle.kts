import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val props = Properties()
val settings = rootProject.file("release.properties")
if (settings.isFile) settings.inputStream().use { props.load(it) }
val mapKey = props.getProperty("amapAndroidKey", "").trim()
val baiduKey = props.getProperty("baiduAndroidKey", "").trim()
val embedded = mapKey.isNotEmpty()
val waydroid = providers.gradleProperty("waydroid").isPresent
require(mapKey.isEmpty() || mapKey.matches(Regex("[A-Za-z0-9]{32}"))) { "Invalid Android Key format" }
require(baiduKey.isEmpty() || baiduKey.length in 20..40) { "Invalid Baidu Android Key format" }

android {
    namespace = "com.powerbank.finder"
    compileSdk = 34
    ndkVersion = "26.3.11579264"

    defaultConfig {
        applicationId = "com.powerbank.finder.charge"
        minSdk = 24
        targetSdk = 34
        versionCode = 33
        versionName = "2.0"
        manifestPlaceholders["amapKey"] = mapKey
        manifestPlaceholders["baiduKey"] = baiduKey
        buildConfigField("boolean", "NATIVE_MAP", (embedded && !waydroid).toString())
        buildConfigField("boolean", "MAP_ENABLED", mapKey.isNotBlank().toString())
        buildConfigField("boolean", "BAIDU_ENABLED", baiduKey.isNotEmpty().toString())
    }

    sourceSets.getByName("main").java.srcDir(
        if (embedded) "src/embedded/java" else "src/external/java"
    )

    if (embedded) {
        for (variant in listOf("debug", "release")) {
            sourceSets.getByName(variant).manifest.srcFile("src/embedded/AndroidManifest.xml")
        }
    }

    if (waydroid) {
        packaging.jniLibs.excludes += "**/*.so"
    }

    signingConfigs {
        create("production") {
            storeFile = rootProject.file("signing/chargebuddy.p12")
            val secret = rootProject.file("signing/password")
            if (secret.isFile) {
                storePassword = secret.readText().trim()
                keyAlias = "chargebuddy"
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("production")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")

    if (embedded) implementation("com.amap.api:3dmap-location-search:11.3.100_loc11.3.101_sea9.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
