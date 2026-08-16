import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.androidmcp"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.androidmcp.app"
        minSdk = 31
        targetSdk = 35
        versionCode = 2
        versionName = "0.1.0-beta.2"
    }

    // Beta 签名：仅当 CI 提供环境变量时启用（本地 release 构建保持未签名，开发只用 debug）
    signingConfigs {
        val keystorePath = System.getenv("BETA_KEYSTORE_PATH")
        val keystorePassword = System.getenv("BETA_KEYSTORE_PASSWORD")
        if (keystorePath != null && keystorePassword != null) {
            create("beta") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = System.getenv("BETA_KEY_ALIAS") ?: "android-mcp-beta"
                keyPassword = System.getenv("BETA_KEY_PASSWORD") ?: keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("beta")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            // netty 各模块均携带 INDEX.LIST 与版本属性文件（Android 上无用），去重防 merge 冲突；
            // BC 三件套（bcprov/bcpkix/bcutil）各带 META-INF/versions/9/module-info.class（multi-release 元数据，
            // Android 打包无用，D8 直接从 jar 消费版本化类，不受影响）
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/versions/**",
            )
        }
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    lint {
        // AGP 8.7 lint 与 Kotlin 2.4 UAST 存在 IncompatibleClassChangeError（lintVitalAnalyzeRelease
        // 内部崩溃，工具链 bug）。版本锁定约束下禁用 release 构建的 lintVital，debug lint 不受影响
        checkReleaseBuilds = false
        // TODO(临时): Compose runtime 检测器与 Kotlin 2.4 analysis API 不兼容（IncompatibleClassChangeError），
        // 只跑 NewApi 检查，分析完还原
        disable += listOf(
            "FrequentlyChangingValue",
            "RememberInComposition",
            "NullSafeMutableLiveData",
            "AutoboxingStateCreation",
        )
    }

    splits {
        abi {
            // Release 三包：arm64-v8a（真机）、x86_64（模拟器）、universal（全 ABI 一体包）。
            // 独立包仅含对应 ABI 的 native so；universal 含全部 ABI
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.cors)
    implementation(libs.mcp.kotlin.sdk.server)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.zxing.core)
    implementation(libs.bcprov)
    implementation(libs.bcpkix)
    implementation(libs.conscrypt.android)
    testImplementation(libs.junit)
}
