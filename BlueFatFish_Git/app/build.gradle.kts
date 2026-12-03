import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// ===== 版本号管理：每次 release 构建后自动 +1 =====
val versionPropsFile = rootProject.file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) versionPropsFile.inputStream().use { load(it) }
}
val buildVersionCode = (versionProps.getProperty("versionCode") ?: "2").toInt()

// 对外版本名（与 GitHub Release 的 tag 保持一致）；未配置时退回 1.0.<versionCode>
val marketingVersion = versionProps.getProperty("versionName") ?: "1.0.$buildVersionCode"

// 产物文件名带「日期-时间（精确到秒）」，便于确认下载到的是不是刚构建的那一版
val buildStamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

// ===== 签名信息（在项目根目录 keystore.properties 中填写）=====
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) keystorePropsFile.inputStream().use { load(it) }
}
/** 本地有完整签名配置时才创建 release 签名，否则用 debug 签名构建（开源仓库没有 keystore.properties） */
val keystorePropsHasRelease = keystorePropsFile.exists() &&
    !keystoreProps.getProperty("storeFile").orEmpty().isNullOrBlank() &&
    !keystoreProps.getProperty("keyAlias").orEmpty().isNullOrBlank()

android {
    namespace = "com.bigfatfish.release"
    compileSdk {
        version = release(37)
    }

    // keystore.properties 只在本地存在；开源仓库里没有它，此时回退到 debug 签名，保证能构建
    signingConfigs {
        if (keystorePropsHasRelease) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "com.bigfatfish.release"
        minSdk = 24
        targetSdk = 37
        versionCode = buildVersionCode
        versionName = marketingVersion

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            signingConfig = if (keystorePropsHasRelease) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            optimization {
                enable = true

            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

// ===== 复制并重命名正式 APK 到指定目录 =====
tasks.register<Copy>("copyReleaseApk") {
    from(layout.buildDirectory.dir("outputs/apk/release"))
    include("*.apk")
    rename { "BlueFatFish_$buildStamp.apk" }
    into(layout.buildDirectory.dir("release-apk"))
}

// ===== 构建成功后版本号 +1 =====
tasks.register("incrementVersion") {
    doLast {
        val next = buildVersionCode + 1
        versionProps["versionCode"] = next.toString()
        versionPropsFile.outputStream().use { versionProps.store(it, null) }
    }
}

afterEvaluate {
    tasks.named("assembleRelease") {
        finalizedBy("copyReleaseApk", "incrementVersion")
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
