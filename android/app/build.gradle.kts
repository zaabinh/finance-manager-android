import java.util.Properties
plugins {
    alias(libs.plugins.android.application)
}

// Public app & Firebase settings from Gradle properties or local.properties.
// Server service-account credentials and release keystores never belong in an APK or Git.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun localSetting(key: String, defaultValue: String = ""): String =
    providers.gradleProperty(key).orNull
        ?: localProperties.getProperty(key, defaultValue)
fun firebaseSetting(flavor: String, key: String): String =
    localSetting("firebase.$flavor.$key")
fun apiBaseUrl(flavor: String, defaultUrl: String): String {
    val raw = localSetting("api.$flavor.baseUrl", defaultUrl).trim()
    val url = raw.ifEmpty { defaultUrl }
    return if (url.endsWith("/")) url else "$url/"
}
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.example.fintrack"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.fintrack"

        minSdk = 24
        targetSdk = 36

        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner =
            "androidx.test.runner.AndroidJUnitRunner"
    }

    // Các môi trường của ứng dụng
    flavorDimensions += "environment"

    productFlavors {
        create("mock") {
            dimension = "environment"
            applicationIdSuffix = ".mock"

            buildConfigField(
                "boolean",
                "USE_MOCK",
                "true"
            )
            buildConfigField(
                "String",
                "BASE_URL",
                quoted(apiBaseUrl("mock", "http://10.0.2.2:8080/"))
            )
        }

        create("dev") {
            dimension = "environment"
            applicationIdSuffix = ".dev"

            buildConfigField(
                "boolean",
                "USE_MOCK",
                "false"
            )
            buildConfigField(
                "String",
                "BASE_URL",
                quoted(apiBaseUrl("dev", "http://10.0.2.2:8080/"))
            )
        }

        create("staging") {
            dimension = "environment"
            applicationIdSuffix = ".staging"

            buildConfigField(
                "boolean",
                "USE_MOCK",
                "false"
            )
            buildConfigField(
                "String",
                "BASE_URL",
                quoted(apiBaseUrl("staging", "https://api-staging.example.com/"))
            )
        }

        create("prod") {
            // Không thêm applicationIdSuffix để giữ ID phát hành
            buildConfigField(
                "boolean",
                "USE_MOCK",
                "false"
            )
            buildConfigField(
                "String",
                "BASE_URL",
                quoted(apiBaseUrl("prod", "https://api.example.com/"))
            )
        }
    }

    productFlavors.configureEach {
        val appId = firebaseSetting(name, "applicationId")
        val apiKey = firebaseSetting(name, "apiKey")
        val senderId = firebaseSetting(name, "senderId")
        val projectId = firebaseSetting(name, "projectId")
        val enabled = name != "mock" && firebaseSetting(name, "enabled").equals("true", true)
            && listOf(appId, apiKey, senderId, projectId).all { it.isNotBlank() }
        buildConfigField("boolean", "PUSH_ENABLED", enabled.toString())
        buildConfigField("String", "FIREBASE_APP_ID", quoted(appId))
        buildConfigField("String", "FIREBASE_API_KEY", quoted(apiKey))
        buildConfigField("String", "FIREBASE_SENDER_ID", quoted(senderId))
        buildConfigField("String", "FIREBASE_PROJECT_ID", quoted(projectId))
        manifestPlaceholders["pushEnabled"] = enabled.toString()
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        debug {
            // Giữ cấu hình debug mặc định
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true

            proguardFiles(
                getDefaultProguardFile(
                    "proguard-android-optimize.txt"
                ),
                "proguard-rules.pro"
            )
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(platform("com.google.firebase:firebase-bom:35.2.0"))
    implementation("com.google.firebase:firebase-messaging")
    // Android UI
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.core.splashscreen)
    implementation(libs.material)

    // CameraX
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)

    // Networking
    implementation(libs.gson)
    implementation(libs.retrofit)
    implementation(libs.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.logging.interceptor)

    // Security: giữ nếu dự án đang sử dụng
    implementation(libs.security.crypto)

    // Unit testing
    testImplementation(libs.junit)

    // Android instrumentation testing
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}
