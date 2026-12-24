import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

/**
 * 本地私有配置：云端地址、签名口令都从这里读，local.properties 不入库。
 * 也支持环境变量（CLOUD_SERVER / KEYSTORE_FILE ...），方便 CI。
 */
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

fun secret(key: String, env: String, default: String = ""): String =
    localProps.getProperty(key)?.takeIf { it.isNotBlank() }
        ?: System.getenv(env)?.takeIf { it.isNotBlank() }
        ?: default

/** 转义成 Kotlin/Java 字符串字面量，避免地址里的特殊字符把 buildConfigField 打断 */
fun kotlinString(v: String): String =
    "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val cloudServer = secret("cloud.server", "CLOUD_SERVER")

android {
    namespace = "com.cheffoodie.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.cheffoodie.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 36
        versionName = "3.7"

        // 自己的云端厨房地址（含分享码），留空则安装后在设置里手填
        buildConfigField("String", "DEFAULT_SERVER", kotlinString(cloudServer))
    }

    val keystoreFile = rootProject.file(secret("keystore.file", "KEYSTORE_FILE", "keystore/release.jks"))
    val keystorePass = secret("keystore.storePassword", "KEYSTORE_STORE_PASSWORD")
    val keyAliasName = secret("keystore.keyAlias", "KEYSTORE_KEY_ALIAS", "cheffoodie")
    val keyPass = secret("keystore.keyPassword", "KEYSTORE_KEY_PASSWORD")

    signingConfigs {
        // 有签名库且有口令才建签名配置；开源仓库里不放密钥，别人 clone 下来也能直接 build
        if (keystoreFile.exists() && keystorePass.isNotBlank()) {
            create("release") {
                storeFile = keystoreFile
                storePassword = keystorePass
                keyAlias = keyAliasName
                keyPassword = keyPass.ifBlank { keystorePass }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 没有本地签名配置时输出未签名包，不阻塞编译
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // 仅单元测试用（引擎核心是纯 Kotlin，不依赖 Android），不进入 APK
    testImplementation("junit:junit:4.12")
}
