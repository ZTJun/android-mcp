# Android MCP (on-device) v1 实现计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 构建一个跑在 Android 手机本地、实时优先、双通道（AccessibilityService + Shizuku）互备的 MCP server App，支持标准 MCP Streamable HTTP 远程调用。

**Architecture:** Kotlin 原生 APK（minSdk 31）。App 内包含：MCP Server（官方 kotlin-sdk 0.15.0 + Ktor 3.5.2 CIO 引擎，`/mcp` 端点 + Bearer token 鉴权）、AccessibilityService（实时元素注册表 + 事件流）、ShizukuController（shell 命令通道，uiautomator/input/screencap）、ChannelRouter（启动基准测试决定每操作首选通道，运行时失败自动 fallback，设置页 checkbox 功能矩阵控制启用范围）。UI 用 Compose Material 3，完整前端先行。

**Tech Stack:** Kotlin 2.0.21、AGP 8.7.3、Compose BOM 2024.12.01、Material3、DataStore、kotlinx-serialization、kotlinx-coroutines、io.modelcontextprotocol:kotlin-sdk-server 0.15.0、io.ktor:ktor-server-cio 3.5.2、dev.rikka.shizuku:api+provider 13.1.5、zxing-core（二维码）、JUnit4（纯 JVM 单测）。

**执行须知：**
- 所有 `./gradlew` 命令在项目根目录下运行
- 依赖版本在 M1 可再次核对最新版，但以本计划为准
- 纯逻辑（解析/路由/序列化）必须有 JUnit 单测；Android 框架相关（a11y/shizuku/Ktor 服务）在 M7 用 MCP Inspector + 真机验证
- 每任务结束必须提交（`git add` 只加本任务相关文件）

**包结构（最终形态）：**
```
app/src/main/java/io/androidmcp/
├── AndroidMcpApp.kt          # Application + AppContainer（ServiceLocator）
├── MainActivity.kt           # 入口，onboarding 分流
├── ui/
│   ├── theme/Theme.kt
│   ├── MainScreen.kt         # 5 Tab 主界面
│   ├── onboarding/OnboardingScreen.kt
│   ├── server/ServerScreen.kt
│   ├── device/DeviceScreen.kt
│   ├── features/FeaturesScreen.kt
│   ├── logs/LogsScreen.kt
│   └── about/AboutScreen.kt
├── core/
│   ├── di/AppContainer.kt
│   ├── model/UiModels.kt     # Bounds/UiNode/ScreenInfo/Snapshot
│   ├── settings/SettingsRepository.kt
│   ├── log/AppLogger.kt
│   ├── a11y/ElementRegistry.kt
│   ├── a11y/McpAccessibilityService.kt
│   ├── a11y/AccessibilityController.kt
│   ├── shizuku/ShizukuManager.kt
│   ├── shizuku/ShizukuController.kt
│   ├── shizuku/UiautomatorParser.kt
│   ├── router/Channel.kt     # Operation/Channel/矩阵编解码
│   ├── router/ChannelRouter.kt
│   ├── router/BenchmarkRunner.kt
│   ├── mcp/ToolDefinitions.kt
│   ├── mcp/McpToolController.kt
│   ├── mcp/McpHttpServer.kt
│   └── service/McpServerService.kt
```

---

## M1：工程脚手架

### Task 1: Gradle 工程骨架

**Files:**
- Create: `settings.gradle.kts`
- Create: `build.gradle.kts`
- Create: `gradle.properties`
- Create: `gradle/libs.versions.toml`
- Create: `.gitignore`

- [ ] **Step 1: 创建根工程文件**

`settings.gradle.kts`:
```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "android-mcp"
include(":app")
```

`build.gradle.kts`:
```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}
```

`gradle.properties`:
```properties
org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

`gradle/libs.versions.toml`:
```toml
[versions]
agp = "8.7.3"
kotlin = "2.4.0"
composeBom = "2024.12.01"
activityCompose = "1.9.3"
lifecycle = "2.8.7"
datastore = "1.1.1"
kotlinxSerialization = "1.7.3"
coroutines = "1.9.0"
ktor = "3.5.2"
mcpSdk = "0.15.0"
shizuku = "13.1.5"
zxing = "3.5.3"
junit = "4.13.2"

[libraries]
compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
compose-ui = { group = "androidx.compose.ui", name = "ui" }
compose-material3 = { group = "androidx.compose.material3", name = "material3" }
compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycle" }
datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastore" }
kotlinx-serialization-json = { group = "org.jetbrains.kotlinx", name = "kotlinx-serialization-json", version.ref = "kotlinxSerialization" }
kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }
ktor-server-core = { group = "io.ktor", name = "ktor-server-core", version.ref = "ktor" }
ktor-server-cio = { group = "io.ktor", name = "ktor-server-cio", version.ref = "ktor" }
ktor-server-cors = { group = "io.ktor", name = "ktor-server-cors", version.ref = "ktor" }
mcp-kotlin-sdk-server = { group = "io.modelcontextprotocol", name = "kotlin-sdk-server", version.ref = "mcpSdk" }
shizuku-api = { group = "dev.rikka.shizuku", name = "api", version.ref = "shizuku" }
shizuku-provider = { group = "dev.rikka.shizuku", name = "provider", version.ref = "shizuku" }
zxing-core = { group = "com.google.zxing", name = "core", version.ref = "zxing" }
junit = { group = "junit", name = "junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

`.gitignore`:
```gitignore
.gradle/
build/
local.properties
.idea/
.kotlin/
*.iml
.DS_Store
captures/
```

- [ ] **Step 2: 生成 gradle wrapper**

Run: `gradle wrapper --gradle-version 8.10.2`
若本机无 gradle：在 Android Studio 中打开项目，AS 会自动生成 wrapper。生成后确认存在 `gradlew`。

- [ ] **Step 3: 验证工程可解析**

Run: `./gradlew help`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle/libs.versions.toml .gitignore gradlew gradlew.bat gradle/wrapper
git commit -m "chore: scaffold gradle project"
```

### Task 2: app 模块构建配置

**Files:**
- Create: `app/build.gradle.kts`
- Create: `app/proguard-rules.pro`

- [ ] **Step 1: 创建 app/build.gradle.kts**

```kotlin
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
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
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
    implementation(libs.ktor.server.cors)
    implementation(libs.mcp.kotlin.sdk.server)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.zxing.core)
    testImplementation(libs.junit)
}
```

`app/proguard-rules.pro`（空文件，仅占位）。

- [ ] **Step 2: 验证配置可解析**

Run: `./gradlew :app:dependencies --configuration debugRuntimeClasspath | head -50`
Expected: 输出依赖树，无报错。

- [ ] **Step 3: Commit**

```bash
git add app/build.gradle.kts app/proguard-rules.pro
git commit -m "chore: add app module build config"
```

### Task 3: Manifest、资源与最小可运行 Activity

**前置修复（Kotlin 版本对齐，Task 2 代码审查发现）**：Ktor 3.5.2 / kotlin-sdk 传递依赖将 kotlin-stdlib 解析到 2.4.0，而 catalog 编译器为 2.0.21，首次编译可能报 metadata/IR 不兼容。处理：在 `gradle/libs.versions.toml` 将 `kotlin = "2.4.0"` 改为 `kotlin = "2.4.0"`（若插件仓库无 2.4.0 则退而用 `2.3.20`），`kotlin-compose` 插件版本随 alias 自动对齐。验证方式：`./gradlew :app:compileDebugKotlin` 必须成功。此改动计入 Task 3 的提交。

**Files:**
- Create: `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/res/values/strings.xml`
- Create: `app/src/main/res/values/themes.xml`
- Create: `app/src/main/res/xml/accessibility_service_config.xml`
- Create: `app/src/main/res/drawable/ic_launcher_fg.xml`
- Create: `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- Create: `app/src/main/res/values/ic_launcher_colors.xml`
- Create: `app/src/main/res/drawable/ic_stat_mcp.xml`
- Create: `app/src/main/java/io/androidmcp/MainActivity.kt`
- Create: `app/src/main/java/io/androidmcp/ui/theme/Theme.kt`
- Create: `app/src/main/java/io/androidmcp/AndroidMcpApp.kt`（空壳，Task 7 替换）
- Create: `app/src/main/java/io/androidmcp/core/a11y/McpAccessibilityService.kt`（空壳，Task 15 替换）
- Create: `app/src/main/java/io/androidmcp/core/service/McpServerService.kt`（空壳，Task 26 替换）

- [ ] **Step 1: AndroidManifest.xml**

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.CHANGE_NETWORK_STATE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

    <application
        android:name=".AndroidMcpApp"
        android:allowBackup="false"
        android:icon="@mipmap/ic_launcher"
        android:label="@string/app_name"
        android:supportsRtl="true"
        android:theme="@style/Theme.AndroidMcp">

        <activity
            android:name=".MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <service
            android:name=".core.a11y.McpAccessibilityService"
            android:exported="false"
            android:label="@string/app_name"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_service_config" />
        </service>

        <service
            android:name=".core.service.McpServerService"
            android:exported="false"
            android:foregroundServiceType="connectedDevice" />

        <provider
            android:name="rikka.shizuku.ShizukuProvider"
            android:authorities="${applicationId}.shizuku"
            android:enabled="true"
            android:exported="true"
            android:multiprocess="false"
            android:permission="android.permission.INTERACT_ACROSS_USERS_FULL" />
    </application>
</manifest>
```

- [ ] **Step 2: 资源文件**

`res/values/strings.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">Android MCP</string>
    <string name="a11y_service_description">为 MCP 提供实时 UI 树快照与手势注入能力</string>
</resources>
```

`res/values/themes.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.AndroidMcp" parent="android:Theme.Material.Light.NoActionBar" />
</resources>
```

`res/xml/accessibility_service_config.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowContentChanged|typeWindowsChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagDefault|flagReportViewIds|flagRetrieveInteractiveWindows"
    android:canPerformGestures="true"
    android:canRetrieveWindowContent="true"
    android:canTakeScreenshot="true"
    android:description="@string/a11y_service_description"
    android:notificationTimeout="100" />
```

`res/drawable/ic_launcher_fg.xml`（简单机器人矢量）:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M54,30a16,16 0 0 1 16,16v6h-32v-6a16,16 0 0 1 16,-16z" />
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M30,58h48a2,2 0 0 1 2,2v2a2,2 0 0 1 -2,2h-2v18a6,6 0 0 1 -12,0v-18h-8v18a6,6 0 0 1 -12,0v-18h-2a2,2 0 0 1 -2,-2v-2a2,2 0 0 1 2,-2z" />
</vector>
```

`res/values/ic_launcher_colors.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="ic_launcher_background">#1B1B1F</color>
</resources>
```

`res/mipmap-anydpi-v26/ic_launcher.xml`:
```xml
<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_fg" />
</adaptive-icon>
```

`res/drawable/ic_stat_mcp.xml`（通知小图标，同矢量）:
```xml
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M6,2h12a2,2 0 0 1 2,2v12a2,2 0 0 1 -2,2h-7l-4,4v-4h-1a2,2 0 0 1 -2,-2v-12a2,2 0 0 1 2,-2z" />
</vector>
```

- [ ] **Step 3: Theme.kt 与 MainActivity.kt**

`ui/theme/Theme.kt`:
```kotlin
package io.androidmcp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

@Composable
fun AndroidMcpTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme(),
        content = content,
    )
}
```

`MainActivity.kt`（暂为占位，M2 填完整导航）:
```kotlin
package io.androidmcp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.androidmcp.ui.theme.AndroidMcpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndroidMcpTheme {
                // TODO: M2 替换为 AppRoot（onboarding 分流）
            }
        }
    }
}
```

- [ ] **Step 4: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`。当前版本的通用 APK 为 `app/build/outputs/apk/debug/app-universal-debug.apk`。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/AndroidManifest.xml app/src/main/res app/src/main/java/io/androidmcp/MainActivity.kt app/src/main/java/io/androidmcp/ui/theme/Theme.kt
git commit -m "feat: minimal runnable app with manifest, resources and theme"
```

---

## M2：核心基础设施 + 完整前端 UI（mock 驱动）

### Task 4: 数据模型 UiModels.kt

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/model/UiModels.kt`
- Test: `app/src/test/java/io/androidmcp/core/model/UiModelsTest.kt`

- [ ] **Step 1: 写失败测试（JSON 序列化往返 + bounds 计算）**

```kotlin
package io.androidmcp.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class UiModelsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `snapshot serializes and deserializes round-trip`() {
        val snap = Snapshot(
            packageName = "com.example",
            activity = "MainActivity",
            screen = ScreenInfo(1080, 2400, 3.0f),
            timestamp = 123L,
            root = UiNode(
                id = 1L,
                role = "Button",
                text = "发送",
                clickable = true,
                bounds = Bounds(280, 450, 720, 530),
                children = emptyList(),
            ),
        )
        val encoded = json.encodeToString(Snapshot.serializer(), snap)
        val decoded = json.decodeFromString(Snapshot.serializer(), encoded)
        assertEquals(snap, decoded)
    }

    @Test
    fun `bounds center and size`() {
        val b = Bounds(280, 450, 720, 530)
        assertEquals(440, b.width)
        assertEquals(80, b.height)
        assertEquals(500, b.centerX())
        assertEquals(490, b.centerY())
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.model.UiModelsTest"`
Expected: 编译失败（`Snapshot` 未定义）

- [ ] **Step 3: 实现 UiModels.kt**

```kotlin
package io.androidmcp.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Bounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    fun centerX(): Int = left + width / 2
    fun centerY(): Int = top + height / 2
}

@Serializable
data class UiNode(
    val id: Long,
    val role: String,
    val text: String? = null,
    val contentDesc: String? = null,
    val resourceId: String? = null,
    val clickable: Boolean = false,
    val focused: Boolean = false,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val bounds: Bounds,
    val children: List<UiNode> = emptyList(),
)

@Serializable
data class ScreenInfo(
    val width: Int,
    val height: Int,
    val density: Float,
)

@Serializable
data class Snapshot(
    val packageName: String? = null,
    val activity: String? = null,
    val screen: ScreenInfo,
    val timestamp: Long,
    val root: UiNode? = null,
)
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.model.UiModelsTest"`
Expected: PASS (2 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/model/UiModels.kt app/src/test/java/io/androidmcp/core/model/UiModelsTest.kt
git commit -m "feat: add UI snapshot data models with round-trip tests"
```

### Task 5: AppLogger（事件日志，供 Logs Tab 与通道切换记录共用）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/log/AppLogger.kt`
- Test: `app/src/test/java/io/androidmcp/core/log/AppLoggerTest.kt`

- [ ] **Step 1: 写失败测试**

```kotlin
package io.androidmcp.core.log

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLoggerTest {
    @Test
    fun `log appends and caps at 2000 entries`() {
        AppLogger.clearForTest()
        for (i in 1..2010) AppLogger.log("INFO", "Test", "entry $i")
        val entries = AppLogger.entries.value
        assertEquals(2000, entries.size)
        assertEquals("entry 11", entries.first().message)
        assertEquals("entry 2010", entries.last().message)
    }

    @Test
    fun `log entry carries level and tag`() {
        AppLogger.clearForTest()
        AppLogger.log("WARN", "Router", "fallback")
        val e = AppLogger.entries.value.single()
        assertEquals("WARN", e.level)
        assertEquals("Router", e.tag)
        assertEquals("fallback", e.message)
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.log.AppLoggerTest"`
Expected: FAIL（`AppLogger` 未定义）

- [ ] **Step 3: 实现 AppLogger.kt**

```kotlin
package io.androidmcp.core.log

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object AppLogger {
    data class Entry(
        val time: Long,
        val level: String,
        val tag: String,
        val message: String,
    )

    private const val MAX_ENTRIES = 2000

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()

    fun log(level: String, tag: String, message: String) {
        val entry = Entry(System.currentTimeMillis(), level, tag, message)
        _entries.update { (it + entry).takeLast(MAX_ENTRIES) }
    }

    fun clearForTest() {
        _entries.value = emptyList()
    }

    private fun MutableStateFlow<List<Entry>>.update(transform: (List<Entry>) -> List<Entry>) {
        value = transform(value)
    }
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.log.AppLoggerTest"`
Expected: PASS (2 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/log/AppLogger.kt app/src/test/java/io/androidmcp/core/log/AppLoggerTest.kt
git commit -m "feat: add in-app event logger with cap"
```

### Task 6: SettingsRepository（DataStore：token/绑定/矩阵/基准结果）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt`
- Test: `app/src/test/java/io/androidmcp/core/settings/MatrixCodecTest.kt`

- [ ] **Step 1: 写失败测试（矩阵编解码）**

```kotlin
package io.androidmcp.core.settings

import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.router.toCodec
import io.androidmcp.core.router.toMatrix
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class MatrixCodecTest {
    @Test
    fun `matrix encodes and decodes round-trip`() {
        val matrix = mapOf(
            Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU),
            Operation.TYPE_TEXT to setOf(Channel.ACCESSIBILITY),
        )
        val encoded = matrix.toCodec()
        val decoded = encoded.toMatrix()
        assertEquals(matrix, decoded)
    }

    @Test
    fun `empty channels decode to empty set`() {
        val matrix = mapOf(Operation.TAP to emptySet<Channel>())
        val decoded = matrix.toCodec().toMatrix()
        assertEquals(emptySet<Channel>(), decoded[Operation.TAP])
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.settings.MatrixCodecTest"`
Expected: FAIL（`toCodec` 未定义）

- [ ] **Step 3: 实现 Channel.kt 枚举 + 编解码**

`app/src/main/java/io/androidmcp/core/router/Channel.kt`:
```kotlin
package io.androidmcp.core.router

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class Operation {
    SNAPSHOT, TAP, SWIPE, LONG_PRESS, DOUBLE_TAP, TYPE_TEXT, PRESS_KEY, SCREENSHOT, LIST_APPS;

    companion object {
        fun fromName(name: String?): Operation? = entries.firstOrNull { it.name == name }
    }
}

enum class Channel {
    ACCESSIBILITY, SHIZUKU;

    companion object {
        fun fromName(name: String?): Channel? = entries.firstOrNull { it.name == name }
    }
}

@Serializable
private data class MatrixDto(val entries: List<OpEntryDto>)

@Serializable
private data class OpEntryDto(val op: String, val channels: List<String>)

@Serializable
private data class BenchmarkDto(val entries: List<BmEntryDto>)

@Serializable
private data class BmEntryDto(val op: String, val channel: String, val ms: Long)

private val codecJson = Json { ignoreUnknownKeys = true }

fun Map<Operation, Set<Channel>>.toCodec(): String {
    val dto = MatrixDto(entries.map { (op, channels) ->
        OpEntryDto(op.name, channels.map { it.name }.sorted())
    })
    return codecJson.encodeToString(MatrixDto.serializer(), dto)
}

fun String.toMatrix(): Map<Operation, Set<Channel>> {
    if (isBlank()) return emptyMap()
    val dto = codecJson.decodeFromString(MatrixDto.serializer(), this)
    return dto.entries.associate { entry ->
        Operation.fromName(entry.op) to entry.channels.mapNotNull { Channel.fromName(it) }.toSet()
    }.filterKeys { it != null }
        .mapKeys { it.key!! }
}

@kotlin.jvm.JvmName("toBenchmarkCodec")
fun Map<Operation, Map<Channel, Long>>.toCodec(): String {
    val dto = BenchmarkDto(flatMap { (op, byChannel) ->
        byChannel.entries.map { (ch, ms) -> BmEntryDto(op.name, ch.name, ms) }
    })
    return codecJson.encodeToString(BenchmarkDto.serializer(), dto)
}

fun String.toBenchmark(): Map<Operation, Map<Channel, Long>> {
    if (isBlank()) return emptyMap()
    val dto = codecJson.decodeFromString(BenchmarkDto.serializer(), this)
    return dto.entries
        .mapNotNull { e ->
            val op = Operation.fromName(e.op) ?: return@mapNotNull null
            val ch = Channel.fromName(e.channel) ?: return@mapNotNull null
            op to (ch to e.ms)
        }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, pairs) -> pairs.toMap() }
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.settings.MatrixCodecTest"`
Expected: PASS (2 tests)

- [ ] **Step 5: 实现 SettingsRepository.kt**

```kotlin
package io.androidmcp.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import io.androidmcp.core.router.toBenchmark
import io.androidmcp.core.router.toCodec
import io.androidmcp.core.router.toMatrix
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "android_mcp")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING = booleanPreferencesKey("onboarding_complete")
        val TOKEN = stringPreferencesKey("access_token")
        val BIND_HOST = stringPreferencesKey("bind_host")
        val PORT = intPreferencesKey("server_port")
        val MATRIX = stringPreferencesKey("feature_matrix")
        val BENCHMARK = stringPreferencesKey("benchmark_results")
    }

    val onboardingComplete: Flow<Boolean> =
        context.dataStore.data.map { it[Keys.ONBOARDING] ?: false }

    val accessToken: Flow<String> =
        context.dataStore.data.map { it[Keys.TOKEN] ?: "" }

    val bindHost: Flow<String> =
        context.dataStore.data.map { it[Keys.BIND_HOST] ?: "127.0.0.1" }

    val serverPort: Flow<Int> =
        context.dataStore.data.map { it[Keys.PORT] ?: 8080 }

    val featureMatrix: Flow<Map<Operation, Set<Channel>>> =
        context.dataStore.data.map { prefs ->
            val raw = prefs[Keys.MATRIX]
            if (raw.isNullOrBlank()) defaultMatrix() else raw.toMatrix().ifEmpty { defaultMatrix() }
        }

    val benchmarkResults: Flow<Map<Operation, Map<Channel, Long>>> =
        context.dataStore.data.map { prefs ->
            prefs[Keys.BENCHMARK]?.toBenchmark() ?: emptyMap()
        }

    suspend fun setOnboardingComplete() {
        context.dataStore.edit { it[Keys.ONBOARDING] = true }
    }

    suspend fun ensureToken(): String {
        val existing = context.dataStore.data.map { it[Keys.TOKEN] }.first()
        if (!existing.isNullOrBlank()) return existing
        val token = generateToken()
        context.dataStore.edit { it[Keys.TOKEN] = token }
        return token
    }

    suspend fun setAccessToken(token: String) {
        context.dataStore.edit { it[Keys.TOKEN] = token }
    }

    suspend fun setBindHost(host: String) {
        context.dataStore.edit { it[Keys.BIND_HOST] = host }
    }

    suspend fun setServerPort(port: Int) {
        context.dataStore.edit { it[Keys.PORT] = port }
    }

    suspend fun setEnabled(operation: Operation, channel: Channel, enabled: Boolean) {
        val current = featureMatrix.first()
        val channels = current[operation] ?: emptySet()
        val updated = if (enabled) channels + channel else channels - channel
        val matrix = current.toMutableMap().apply { this[operation] = updated }
        context.dataStore.edit { it[Keys.MATRIX] = matrix.toCodec() }
    }

    suspend fun setBenchmarkResults(results: Map<Operation, Map<Channel, Long>>) {
        context.dataStore.edit { it[Keys.BENCHMARK] = results.toCodec() }
    }

    suspend fun enabledChannels(operation: Operation): Set<Channel> =
        featureMatrix.first()[operation] ?: emptySet()

    suspend fun preferredChannel(operation: Operation): Channel? {
        val benchmark = benchmarkResults.first()[operation] ?: return null
        return benchmark.minByOrNull { it.value }?.key
    }

    suspend fun hasAnyChannel(operation: Operation): Boolean =
        enabledChannels(operation).isNotEmpty()

    fun defaultMatrix(): Map<Operation, Set<Channel>> =
        Operation.entries.associateWith { setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU) }

    fun generateToken(): String =
        buildString {
            val chars = "0123456789abcdef"
            repeat(32) { append(chars.random()) }
        }
}
```

- [ ] **Step 6: 编译验证**

Run: `./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/router/Channel.kt app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt app/src/test/java/io/androidmcp/core/settings/MatrixCodecTest.kt
git commit -m "feat: add settings repository and feature matrix codec"
```

### Task 7: AppContainer 与 Application 启动

**Files:**
- Create: `app/src/main/java/io/androidmcp/AndroidMcpApp.kt`
- Create: `app/src/main/java/io/androidmcp/core/di/AppContainer.kt`

- [ ] **Step 1: 实现 AppContainer.kt**

```kotlin
package io.androidmcp.core.di

import android.content.Context
import io.androidmcp.core.settings.SettingsRepository

class AppContainer(context: Context) {
    val settings = SettingsRepository(context.applicationContext)

    // M3+ 逐步填充：registry、shizuku、controllers、router、benchmark、mcp server
    // M5: val router = ChannelRouter(a11yController, shizukuController, settings)
    // M6: val toolController = McpToolController(router, settings, registry)
    // M6: val httpServer = McpHttpServer(toolController, settings)
}
```

- [ ] **Step 2: 实现 AndroidMcpApp.kt**

```kotlin
package io.androidmcp

import android.app.Application
import io.androidmcp.core.di.AppContainer

class AndroidMcpApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
```

- [ ] **Step 3: 编译验证**

Run: `./gradlew :app:compileDebugKotlin`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/io/androidmcp/AndroidMcpApp.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt
git commit -m "feat: add application container and startup"
```

### Task 8: MainScreen（5 Tab 骨架）+ 各占位页

**Files:**
- Create: `app/src/main/java/io/androidmcp/ui/MainScreen.kt`
- Create: `app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt`
- Create: `app/src/main/java/io/androidmcp/ui/device/DeviceScreen.kt`
- Create: `app/src/main/java/io/androidmcp/ui/features/FeaturesScreen.kt`
- Create: `app/src/main/java/io/androidmcp/ui/logs/LogsScreen.kt`
- Create: `app/src/main/java/io/androidmcp/ui/about/AboutScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/MainActivity.kt`

- [ ] **Step 1: 创建 MainScreen.kt（状态式 Tab 切换，不引入导航库）**

```kotlin
package io.androidmcp.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.androidmcp.core.di.AppContainer
import io.androidmcp.ui.about.AboutScreen
import io.androidmcp.ui.device.DeviceScreen
import io.androidmcp.ui.features.FeaturesScreen
import io.androidmcp.ui.logs.LogsScreen
import io.androidmcp.ui.server.ServerScreen

private data class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    Tab("Server", Icons.Filled.Storage),
    Tab("设备", Icons.Filled.Smartphone),
    Tab("功能", Icons.Filled.Settings),
    Tab("日志", Icons.Filled.List),
    Tab("关于", Icons.Filled.Info),
)

@Composable
fun MainScreen(app: AppContainer) {
    var selected by remember { mutableIntStateOf(0) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier.padding(innerPadding)
        when (selected) {
            0 -> ServerScreen(app, contentModifier)
            1 -> DeviceScreen(app, contentModifier)
            2 -> FeaturesScreen(app, contentModifier)
            3 -> LogsScreen(contentModifier)
            else -> AboutScreen(contentModifier)
        }
    }
}
```

- [ ] **Step 2: 创建五个占位页面（后续 Task 逐个填实）**

`ServerScreen.kt`:
```kotlin
package io.androidmcp.ui.server

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer

@Composable
fun ServerScreen(app: AppContainer, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Text("Server")
        Text("（M2 后续填实）")
    }
}
```

`DeviceScreen.kt`、`FeaturesScreen.kt`、`LogsScreen.kt`、`AboutScreen.kt` 同构（标题分别为 设备/功能/日志/关于），不再重复列出完整代码，模式与上相同：`@Composable fun XxxScreen(app: AppContainer, modifier: Modifier = Modifier)`（LogsScreen 不需要 app，签名 `LogsScreen(modifier: Modifier = Modifier)`）。

- [ ] **Step 3: 更新 MainActivity.kt（AppRoot + onboarding 分流占位）**

```kotlin
package io.androidmcp

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.ui.MainScreen
import io.androidmcp.ui.theme.AndroidMcpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AndroidMcpTheme {
                val app = (applicationContext as AndroidMcpApp).container
                val onboarding by app.settings.onboardingComplete.collectAsStateWithLifecycle(initialValue = false)
                if (onboarding) MainScreen(app) else {
                    TextPlaceholder("Onboarding（M2 后续实现）")
                }
            }
        }
    }
}

@Composable
private fun TextPlaceholder(text: String) {
    androidx.compose.material3.Text(
        text,
        modifier = Modifier.padding(24.dp),
    )
}
```

说明：Android 13+ 的通知权限请求在 Task 11 引导页中一并处理。

- [ ] **Step 4: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`
（若 `androidx.compose.material.icons` 报错：在 `libs.versions.toml` 增加 `material-icons-extended`，Append: `compose-material-icons = { group = "androidx.compose.material", name = "material-icons-extended" }` 并在依赖加 `implementation(libs.compose.material-icons)`。Icons.Filled.Storage/Smartphone/Settings/List/Info 在 extended 包里。）

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/ui/MainActivity.kt 2>/dev/null; git add app/src/main/java/io/androidmcp/ui app/src/main/java/io/androidmcp/MainActivity.kt
git commit -m "feat: add 5-tab main screen skeleton"
```

### Task 9: Onboarding 引导页（完整实现）

**Files:**
- Create: `app/src/main/java/io/androidmcp/ui/onboarding/OnboardingScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/MainActivity.kt`

- [ ] **Step 1: 实现 OnboardingScreen.kt**

```kotlin
package io.androidmcp.ui.onboarding

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(app: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableIntStateOf(0) }
    val token by app.settings.accessToken.collectAsState()
    var tokenGenerated by remember { mutableStateOf(false) }

    // 仅 Android 13+ 请求通知权限（前台服务需要）
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val hasNotificationPermission = remember {
        android.os.Build.VERSION.SDK_INT < 33 ||
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun next() { if (step < 3) step++ }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (step) {
            0 -> {
                Text("Android MCP", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(12.dp))
                Text("让 AI 实时操控你的手机：UI 快照、点击、输入、截图，通过标准 MCP 协议对外提供。", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(24.dp))
                Button(onClick = ::next) { Text("开始设置") }
            }
            1 -> {
                Text("步骤 1/3：辅助功能权限", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("用于实时读取 UI 树（快照）与手势注入。", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text("去开启") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = ::next) { Text("已开启，下一步") }
            }
            2 -> {
                Text("步骤 2/3：Shizuku", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("提供 shell 级权限（uiautomator/input/screencap）。需安装 Shizuku 并用无线调试启动。", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    context.startActivity(
                        context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                            ?: Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://shizuku.rikka.app/download/")),
                    )
                }) { Text("打开 Shizuku") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = ::next) { Text("已启动，下一步") }
            }
            3 -> {
                Text("步骤 3/3：访问令牌", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                if (!tokenGenerated) {
                    Text("生成后任何 MCP 客户端需携带此令牌才能调用。", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = {
                        scope.launch {
                            app.settings.ensureToken()
                            tokenGenerated = true
                        }
                    }) { Text("生成令牌") }
                } else {
                    Text(
                        text = "Token: $token",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = {
                        if (!hasNotificationPermission) {
                            notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        scope.launch {
                            app.settings.setOnboardingComplete()
                            AppLogger.log("INFO", "Onboarding", "completed")
                        }
                    }) { Text("完成") }
                }
            }
        }
    }
}
```

- [ ] **Step 2: 更新 MainActivity.kt 接入 OnboardingScreen**

替换 `TextPlaceholder("Onboarding...")` 为 `io.androidmcp.ui.onboarding.OnboardingScreen(app)`，删除 `TextPlaceholder`。

- [ ] **Step 3: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`
（`collectAsState` 需要 `import androidx.compose.runtime.collectAsState`；`mutableStateOf` 同理。缺失 import 时补充。）

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/io/androidmcp/ui/onboarding/OnboardingScreen.kt app/src/main/java/io/androidmcp/MainActivity.kt
git commit -m "feat: add onboarding wizard (a11y/shizuku/token)"
```

### Task 10: ServerScreen（状态、开关、host/port/token、二维码）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt`
- Create: `app/src/main/java/io/androidmcp/ui/server/QrCode.kt`

- [ ] **Step 1: 实现 QrCode.kt（zxing 生成二维码 Bitmap）**

```kotlin
package io.androidmcp.ui.server

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

@Composable
fun QrCode(content: String, size: Int = 180) {
    val bitmap = remember(content) {
        runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size)
            Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565).apply {
                val pixels = IntArray(size * size)
                for (y in 0 until size) {
                    for (x in 0 until size) {
                        pixels[y * size + x] =
                            if (matrix[x, y]) Color.BLACK else Color.WHITE
                    }
                }
                setPixels(pixels, 0, size, 0, 0, size, size)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Canvas(Modifier.size(size.dp)) {
            drawImage(bitmap.asImageBitmap())
        }
    }
}
```

- [ ] **Step 2: 实现 ServerScreen.kt（完整）**

```kotlin
package io.androidmcp.ui.server

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.service.McpServerLauncher
import kotlinx.coroutines.flow.combine

@Composable
fun ServerScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val host by app.settings.bindHost.collectAsState()
    val port by app.settings.serverPort.collectAsState()
    val token by app.settings.accessToken.collectAsState()
    val running by app.httpServer.running.collectAsState()

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MCP Server", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Switch(
                        checked = running,
                        onCheckedChange = { want ->
                            if (want) {
                                McpServerLauncher.start(context)
                            } else {
                                McpServerLauncher.stop(context)
                            }
                        },
                    )
                }
                Text(
                    if (running) "运行中" else "已停止",
                    color = if (running) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("监听", style = MaterialTheme.typography.titleSmall)
                Text("http://$host:$port/mcp")
                Text("绑定: ${if (host == "127.0.0.1") "仅本机" else "局域网"}", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("访问令牌", style = MaterialTheme.typography.titleSmall)
                Text(token.ifBlank { "（未生成）" })
                OutlinedButton(onClick = {
                    context.startActivity(
                        android.content.Intent(context, io.androidmcp.MainActivity::class.java).apply {
                            // 轮换令牌在 M6 接入真实生成逻辑
                        },
                    )
                }) { Text("重新生成（M6 实现）") }
            }
        }

        if (host != "127.0.0.1" && token.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("局域网接入（扫码）", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    QrCode("http://$host:$port/mcp?token=$token")
                }
            }
        }
    }
}
```

- [ ] **Step 3: 创建 McpServerService 占位（M6 填实），使编译通过**

`app/src/main/java/io/androidmcp/core/service/McpServerService.kt`:
```kotlin
package io.androidmcp.core.service

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

object McpServerLauncher {
    fun start(context: Context) {
        ContextCompat.startForegroundService(
            context,
            Intent(context, McpServerService::class.java),
        )
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, McpServerService::class.java))
    }
}

class McpServerService : android.app.Service() {
    override fun onBind(intent: Intent?) = null
}
```

- [ ] **Step 4: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`
（`app.httpServer` 尚不存在 → **在 AppContainer 添加**：`val httpServer = McpServerPlaceholder()`，并新建 `core/mcp/McpHttpServer.kt` 占位：
```kotlin
package io.androidmcp.core.mcp
import kotlinx.coroutines.flow.MutableStateFlow
class McpHttpServer {
    val running = MutableStateFlow(false)
}
```
`AppContainer` 中实例化为 `val httpServer = McpHttpServer()`，M6 替换为完整实现。`running` 在 UI 里用 `collectAsState` 需 `import androidx.compose.runtime.collectAsState`。）

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/ui/server app/src/main/java/io/androidmcp/core/service app/src/main/java/io/androidmcp/core/mcp app/src/main/java/io/androidmcp/core/di/AppContainer.kt
git commit -m "feat: server screen with switch, host/port/token and QR"
```

### Task 11: DeviceScreen（设备信息 + 通道健康 + 前台应用）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/device/DeviceScreen.kt`

- [ ] **Step 1: 实现 DeviceScreen.kt**

```kotlin
package io.androidmcp.ui.device

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Snapshot
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun DeviceScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val latestSnapshot by app.registry.latest.collectAsStateWithLifecycle()
    val a11yConnected by app.a11yController.connected.collectAsStateWithLifecycle()
    val shizukuAlive by app.shizuku.binderAlive.collectAsStateWithLifecycle()
    val density = context.resources.displayMetrics.density

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("设备", style = MaterialTheme.typography.titleMedium)
                Text("${Build.MANUFACTURER} ${Build.MODEL}")
                Text("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                val dm = context.resources.displayMetrics
                Text("屏幕: ${dm.widthPixels} x ${dm.heightPixels} @ ${dm.densityDpi}dpi")
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("通道健康", style = MaterialTheme.typography.titleMedium)
                ChannelRow("AccessibilityService", a11yConnected)
                ChannelRow("Shizuku", shizukuAlive)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("当前前台", style = MaterialTheme.typography.titleMedium)
                Text(latestSnapshot.packageName ?: "未知")
                Text(latestSnapshot.activity ?: "", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ChannelRow(name: String, healthy: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, modifier = Modifier.weight(1f))
        Text(
            if (healthy) "可用" else "不可用",
            color = if (healthy) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
    }
}
```

说明：`app.registry`、`app.a11yController`、`app.shizuku` 为 M3/M4 产物。为使本任务可编译，先在 AppContainer 添加占位：

```kotlin
val registry = io.androidmcp.core.a11y.ElementRegistry()
val a11yController = io.androidmcp.core.a11y.AccessibilityController(registry)
val shizuku = io.androidmcp.core.shizuku.ShizukuManager(context.applicationContext)
```
其中 `ElementRegistry`、`AccessibilityController`、`ShizukuManager` 在 M3/M4 完整实现（本任务只建空壳保证编译：`ElementRegistry` 含 `val latest = MutableStateFlow<Snapshot>(Snapshot(screen = ScreenInfo(0,0,0f), timestamp = 0))`；`AccessibilityController` 含 `val connected = MutableStateFlow(false)`；`ShizukuManager` 含 `val binderAlive = MutableStateFlow(false)`）。M3/M4 会替换这些空壳。

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/io/androidmcp/ui/device app/src/main/java/io/androidmcp/core/di/AppContainer.kt app/src/main/java/io/androidmcp/core/a11y app/src/main/java/io/androidmcp/core/shizuku
git commit -m "feat: device screen with channel health and foreground info"
```

### Task 12: FeaturesScreen（功能矩阵 checkbox + 基准结果表 + 重新测试）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/features/FeaturesScreen.kt`

- [ ] **Step 1: 实现 FeaturesScreen.kt**

```kotlin
package io.androidmcp.ui.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.Operation
import kotlinx.coroutines.launch

private val operationLabels = mapOf(
    Operation.SNAPSHOT to "UI 快照",
    Operation.TAP to "点击",
    Operation.SWIPE to "滑动",
    Operation.LONG_PRESS to "长按",
    Operation.DOUBLE_TAP to "双击",
    Operation.TYPE_TEXT to "文本输入",
    Operation.PRESS_KEY to "按键",
    Operation.SCREENSHOT to "截屏",
    Operation.LIST_APPS to "应用列表",
)

@Composable
fun FeaturesScreen(app: AppContainer, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val matrix by app.settings.featureMatrix.collectAsStateWithLifecycle()
    val benchmark by app.settings.benchmarkResults.collectAsStateWithLifecycle()
    var benchmarking by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("功能矩阵", style = MaterialTheme.typography.titleMedium)
                    Text("勾选启用的通道实现；均不勾选则该功能不暴露为 MCP 工具。", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("功能", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("a11y", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.labelLarge)
                Text("shizuku", style = MaterialTheme.typography.labelLarge)
            }
        }
        items(Operation.entries) { op ->
            val enabled = matrix[op] ?: emptySet()
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        operationLabels[op] ?: op.name,
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Checkbox(
                        checked = Channel.ACCESSIBILITY in enabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                app.settings.setEnabled(op, Channel.ACCESSIBILITY, checked)
                                AppLogger.log("INFO", "Features", "${op.name} a11y=$checked")
                            }
                        },
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Checkbox(
                        checked = Channel.SHIZUKU in enabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                app.settings.setEnabled(op, Channel.SHIZUKU, checked)
                                AppLogger.log("INFO", "Features", "${op.name} shizuku=$checked")
                            }
                        },
                    )
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("通道延迟基准 (ms)", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Button(
                            enabled = !benchmarking,
                            onClick = {
                                scope.launch {
                                    benchmarking = true
                                    try {
                                        app.benchmark.run()
                                        AppLogger.log("INFO", "Benchmark", "benchmark completed")
                                    } catch (e: Exception) {
                                        AppLogger.log("ERROR", "Benchmark", e.message ?: "failed")
                                    } finally {
                                        benchmarking = false
                                    }
                                }
                            },
                        ) { Text(if (benchmarking) "测试中…" else "重新测试") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Operation.entries.forEach { op ->
                        val byChannel = benchmark[op] ?: return@forEach
                        if (byChannel.isEmpty()) return@forEach
                        Row(Modifier.fillMaxWidth()) {
                            Text(
                                operationLabels[op] ?: op.name,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                byChannel[Channel.ACCESSIBILITY]?.let { "${it}ms" } ?: "-",
                                Modifier.padding(horizontal = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                byChannel[Channel.SHIZUKU]?.let { "${it}ms" } ?: "-",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
```

- [ ] **Step 2: 添加 BenchmarkRunner 占位（M5 完整实现），保证编译**

`app/src/main/java/io/androidmcp/core/router/BenchmarkRunner.kt`:
```kotlin
package io.androidmcp.core.router

import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.flow.first

class BenchmarkRunner(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
) {
    suspend fun run(): Map<Operation, Map<Channel, Long>> {
        // M5 完整实现：逐操作并行压测
        val empty = emptyMap<Operation, Map<Channel, Long>>()
        settings.setBenchmarkResults(empty)
        return empty
    }
}
```
`AppContainer` 添加 `val router = ChannelRouter()` 与 `val benchmark = BenchmarkRunner(router, settings)`。

同时创建 ChannelRouter 占位（M5 完整实现）：

`app/src/main/java/io/androidmcp/core/router/ChannelRouter.kt`:
```kotlin
package io.androidmcp.core.router

class ChannelRouter {
    // M5 完整实现：双通道路由 + fallback
}
```

- [ ] **Step 3: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`
（缺 import：`androidx.compose.runtime.getValue/mutableStateOf/setValue/remember` 补上。）

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/io/androidmcp/ui/features app/src/main/java/io/androidmcp/core/router/BenchmarkRunner.kt app/src/main/java/io/androidmcp/core/router/ChannelRouter.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt
git commit -m "feat: feature matrix checkboxes and benchmark results screen"
```

### Task 13: LogsScreen + AboutScreen（完整实现）+ ChannelRouter 占位

**Files:**
- Modify: `app/src/main/java/io/androidmcp/ui/logs/LogsScreen.kt`
- Modify: `app/src/main/java/io/androidmcp/ui/about/AboutScreen.kt`
- Create: `app/src/main/java/io/androidmcp/core/router/ChannelRouter.kt`

- [ ] **Step 1: 实现 LogsScreen.kt**

```kotlin
package io.androidmcp.ui.logs

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.androidmcp.core.log.AppLogger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(modifier: Modifier = Modifier) {
    val entries by AppLogger.entries.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    LaunchedEffect(entries.size) {
        if (entries.isNotEmpty()) listState.scrollToItem(entries.size - 1)
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
    ) {
        items(entries, key = { it.time to it.message }) { entry ->
            val time = remember(entry.time) {
                SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(entry.time))
            }
            Text(
                text = "$time [${entry.level}] ${entry.tag}: ${entry.message}",
                style = if (entry.level == "ERROR") MaterialTheme.typography.bodySmall
                else if (entry.level == "WARN") MaterialTheme.typography.bodySmall
                else MaterialTheme.typography.bodySmall,
                color = when (entry.level) {
                    "ERROR" -> MaterialTheme.colorScheme.error
                    "WARN" -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}
```

- [ ] **Step 2: 实现 AboutScreen.kt**

```kotlin
package io.androidmcp.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.androidmcp.BuildConfig

@Composable
fun AboutScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Android MCP", style = MaterialTheme.typography.headlineSmall)
        Text("版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Text("实时双通道（Accessibility + Shizuku）手机 MCP server。", style = MaterialTheme.typography.bodyMedium)
        Text("Apache License 2.0", style = MaterialTheme.typography.bodySmall)
    }
}
```

- [ ] **Step 3: 确认 ChannelRouter 占位与 AppContainer 接线**

ChannelRouter 占位已在 Task 12 Step 2 创建并接线（`AppContainer` 含 `val router = ChannelRouter()`、`val benchmark = BenchmarkRunner(router, settings)`）。此处无需改动。

- [ ] **Step 4: 构建验证 + 单测回归**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: 全部通过。此时 UI 层全部完成（M2 里程碑完成）。

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/ui/logs app/src/main/java/io/androidmcp/ui/about
git commit -m "feat: complete v1 UI (logs, about) - milestone M2"
```

---

## M3：Accessibility 通道（实时核心）

### Task 14: ElementRegistry（实时元素注册表 + 稳定 ID）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/a11y/ElementRegistry.kt`
- Test: `app/src/test/java/io/androidmcp/core/a11y/ElementRegistryTest.kt`

- [ ] **Step 1: 写失败测试（ID 稳定性 + 查找 + live 流）**

```kotlin
package io.androidmcp.core.a11y

import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ElementRegistryTest {

    private fun button(id: Long, bounds: Bounds) = UiNode(
        id = id, role = "Button", bounds = bounds,
    )

    private fun tree(): UiNode {
        val root = UiNode(
            id = ElementRegistry.nodeId(0, "0"),
            role = "FrameLayout",
            bounds = Bounds(0, 0, 1080, 2400),
            children = listOf(
                button(ElementRegistry.nodeId(0, "0/0"), Bounds(280, 450, 720, 530)),
                button(ElementRegistry.nodeId(0, "0/1"), Bounds(280, 600, 720, 680)),
            ),
        )
        return root
    }

    @Test
    fun `nodeId is stable for same path and differs for different path`() {
        assertEquals(ElementRegistry.nodeId(0, "0/2/1"), ElementRegistry.nodeId(0, "0/2/1"))
        assertEquals(ElementRegistry.nodeId(7, "0/2"), ElementRegistry.nodeId(7, "0/2"))
        assert(ElementRegistry.nodeId(0, "0/1") != ElementRegistry.nodeId(0, "0/2"))
        assert(ElementRegistry.nodeId(0, "0/1") != ElementRegistry.nodeId(1, "0/1"))
    }

    @Test
    fun `findIn locates node by id`() {
        val target = ElementRegistry.nodeId(0, "0/0")
        val found = ElementRegistry.findIn(tree(), target)
        assertNotNull(found)
        assertEquals(Bounds(280, 450, 720, 530), found!!.bounds)
        assertNull(ElementRegistry.findIn(tree(), 99999L))
    }

    @Test
    fun `update publishes snapshot and bumps version`() {
        val registry = ElementRegistry()
        assertEquals(0L, registry.version.value)
        registry.publish(
            Snapshot(
                packageName = "com.x",
                activity = "A",
                screen = ScreenInfo(1080, 2400, 3f),
                timestamp = 1L,
                root = tree(),
            ),
        )
        assertEquals(1L, registry.version.value)
        assertEquals("com.x", registry.latest.value.packageName)
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.a11y.ElementRegistryTest"`
Expected: FAIL（类未定义）

- [ ] **Step 3: 实现 ElementRegistry.kt**

```kotlin
package io.androidmcp.core.a11y

import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 实时元素注册表：持有最近一次 UI 树快照，ID 按 (windowId, path) 哈希生成，同元素跨快照稳定。
 * 事件驱动：a11y 服务在 AccessibilityEvent 时调用 [publish]，客户端订阅 [live] 即可。
 */
class ElementRegistry {

    private val _latest = MutableStateFlow(
        Snapshot(
            screen = io.androidmcp.core.model.ScreenInfo(0, 0, 0f),
            timestamp = 0L,
        ),
    )
    val latest = _latest.asStateFlow()

    private val _version = MutableStateFlow(0L)
    val version = _version.asStateFlow()

    /** 每次 UI 更新推送一个新快照（事件流，供 wait_for_element 订阅） */
    val live: Flow<Snapshot> = _version.map { _latest.value }.distinctUntilChanged()

    fun publish(snapshot: Snapshot) {
        _latest.value = snapshot
        _version.value = _version.value + 1
    }

    fun findNodeById(id: Long): UiNode? =
        _latest.value.root?.let { findIn(it, id) }

    companion object {
        /** 稳定 ID：windowId 高 32 位，path 哈希低 32 位 */
        fun nodeId(windowId: Int, path: String): Long =
            (windowId.toLong() shl 32) or (path.hashCode().toLong() and 0xFFFFFFFFL)

        /** 在树中按 ID 查找节点 */
        fun findIn(node: UiNode?, id: Long): UiNode? {
            if (node == null) return null
            if (node.id == id) return node
            node.children.forEach { child ->
                findIn(child, id)?.let { return it }
            }
            return null
        }
    }
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.a11y.ElementRegistryTest"`
Expected: PASS (4 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/a11y/ElementRegistry.kt app/src/test/java/io/androidmcp/core/a11y/ElementRegistryTest.kt
git commit -m "feat: real-time element registry with stable ids"
```

### Task 15: McpAccessibilityService（树构建 + 事件发布）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/a11y/McpAccessibilityService.kt`（Task 11 已建空壳）
- Test: `app/src/test/java/io/androidmcp/core/a11y/TreeBuilderTest.kt`

- [ ] **Step 1: 写失败测试（AccessibilityNodeInfo → UiNode 的纯函数映射：用 SourceNode 中间模型）**

说明：`AccessibilityNodeInfo` 是 android 框架类，JVM 单测无法实例化。因此树构建的核心逻辑写成操作**中间模型** `SourceNode` 的纯函数 `TreeBuilder.build(root: SourceNode, windowId: Int)`，service 负责把 `AccessibilityNodeInfo` 映射为 `SourceNode`（薄层，真机验证）。

```kotlin
package io.androidmcp.core.a11y

import io.androidmcp.core.model.Bounds
import org.junit.Assert.assertEquals
import org.junit.Test

class TreeBuilderTest {
    @Test
    fun `build maps source tree with stable ids`() {
        val source = SourceNode(
            className = "android.widget.FrameLayout",
            text = null,
            contentDesc = null,
            resourceId = "content",
            clickable = false,
            focused = false,
            selected = false,
            enabled = true,
            visible = true,
            bounds = Bounds(0, 0, 1080, 2400),
            children = listOf(
                SourceNode(
                    className = "android.widget.Button",
                    text = "发送",
                    contentDesc = null,
                    resourceId = "com.x:id/btn",
                    clickable = true,
                    focused = false,
                    selected = false,
                    enabled = true,
                    visible = true,
                    bounds = Bounds(280, 450, 720, 530),
                    children = emptyList(),
                ),
            ),
        )
        val root = TreeBuilder.build(source, windowId = 0)
        assertEquals("FrameLayout", root.role)
        val btn = root.children.single()
        assertEquals("Button", btn.role)
        assertEquals("发送", btn.text)
        assertEquals("com.x:id/btn", btn.resourceId)
        assertEquals(ElementRegistry.nodeId(0, "0/0"), btn.id)
    }

    @Test
    fun `role strips package prefix`() {
        val src = SourceNode(
            className = "android.widget.TextView",
            text = null,
            contentDesc = null,
            resourceId = null,
            clickable = false,
            focused = false,
            selected = false,
            enabled = true,
            visible = true,
            bounds = Bounds(0, 0, 1, 1),
            children = emptyList(),
        )
        assertEquals("TextView", TreeBuilder.build(src, 0).role)
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.a11y.TreeBuilderTest"`
Expected: FAIL（`TreeBuilder`/`SourceNode` 未定义）

- [ ] **Step 3: 实现 TreeBuilder.kt（同文件放 SourceNode 模型）**

`app/src/main/java/io/androidmcp/core/a11y/TreeBuilder.kt`:
```kotlin
package io.androidmcp.core.a11y

import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.UiNode

/** AccessibilityNodeInfo 的纯模型映射（可 JVM 单测） */
data class SourceNode(
    val className: String,
    val text: String?,
    val contentDesc: String?,
    val resourceId: String?,
    val clickable: Boolean,
    val focused: Boolean,
    val selected: Boolean,
    val enabled: Boolean,
    val visible: Boolean,
    val bounds: Bounds,
    val children: List<SourceNode>,
)

object TreeBuilder {
    fun build(node: SourceNode, windowId: Int, path: String = "0"): UiNode {
        val role = node.className.substringAfterLast('.')
        return UiNode(
            id = ElementRegistry.nodeId(windowId, path),
            role = role,
            text = node.text?.takeIf { it.isNotBlank() },
            contentDesc = node.contentDesc?.takeIf { it.isNotBlank() },
            resourceId = node.resourceId?.takeIf { it.isNotBlank() },
            clickable = node.clickable,
            focused = node.focused,
            selected = node.selected,
            enabled = node.enabled,
            visible = node.visible,
            bounds = node.bounds,
            children = node.children.mapIndexed { index, child ->
                build(child, windowId, "$path/$index")
            },
        )
    }
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.a11y.TreeBuilderTest"`
Expected: PASS (2 tests)

- [ ] **Step 5: 实现 McpAccessibilityService.kt（完整）**

```kotlin
package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import kotlinx.coroutines.flow.MutableStateFlow

class McpAccessibilityService : AccessibilityService() {

    companion object {
        val current = MutableStateFlow<McpAccessibilityService?>(null)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        current.value = this
        AppLogger.log("INFO", "A11y", "accessibility service connected")
        publishTree()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            -> publishTree()
        }
    }

    private fun publishTree() {
        val app = application as AndroidMcpApp
        val registry = app.container.registry
        val root = rootInActiveWindow ?: run {
            registry.publish(
                io.androidmcp.core.model.Snapshot(
                    packageName = null,
                    activity = null,
                    screen = screenInfo(),
                    timestamp = System.currentTimeMillis(),
                    root = null,
                ),
            )
            return
        }
        val source = root.toSourceNode()
        val uiRoot = TreeBuilder.build(source, windowId = 0)
        registry.publish(
            io.androidmcp.core.model.Snapshot(
                packageName = root.packageName,
                activity = activityName(),
                screen = screenInfo(),
                timestamp = System.currentTimeMillis(),
                root = uiRoot,
            ),
        )
    }

    private fun activityName(): String? =
        rootInActiveWindow?.packageName?.let { pkg ->
            try {
                val am = getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager
                am.appTasks?.firstOrNull()?.taskInfo?.topActivity?.className
                    ?: pkg
            } catch (_: Exception) { pkg }
        }

    private fun screenInfo(): ScreenInfo {
        val dm = resources.displayMetrics
        return ScreenInfo(dm.widthPixels, dm.heightPixels, dm.density)
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        current.value = null
        AppLogger.log("WARN", "A11y", "accessibility service unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        current.value = null
        super.onDestroy()
    }

    private fun AccessibilityNodeInfo.toSourceNode(): SourceNode {
        val rect = Rect()
        getBoundsInScreen(rect)
        val visible = isVisibleToUser && isShown
        return SourceNode(
            className = className?.toString() ?: "Unknown",
            text = text?.toString(),
            contentDesc = contentDescription?.toString(),
            resourceId = viewIdResourceName,
            clickable = isClickable,
            focused = isFocused,
            selected = isSelected,
            enabled = isEnabled,
            visible = visible,
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            children = (0 until childCount).mapNotNull { index ->
                getChild(index)?.toSourceNode()
            },
        )
    }
}
```

- [ ] **Step 6: 构建验证**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: 全部通过

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/a11y/McpAccessibilityService.kt app/src/main/java/io/androidmcp/core/a11y/TreeBuilder.kt app/src/test/java/io/androidmcp/core/a11y/TreeBuilderTest.kt
git commit -m "feat: accessibility service with live tree publishing"
```

### Task 16: AccessibilityController（快照/手势/文本/按键/截图，DeviceController 实现）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/a11y/AccessibilityController.kt`（Task 11 空壳替换）
- Create: `app/src/main/java/io/androidmcp/core/router/DeviceController.kt`
- Test: `app/src/test/java/io/androidmcp/core/router/DeviceControllerTest.kt`

- [ ] **Step 1: 写失败测试（DeviceController 接口定义）**

```kotlin
package io.androidmcp.core.router

import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceControllerTest {
    @Test
    fun `interface defines core operations`() {
        // 编译期验证接口存在（实现由各 Controller 提供）
        val ops = listOf(
            "snapshot", "tap", "swipe", "longPress", "doubleTap", "typeText", "pressKey", "screenshot", "listInstalledApps",
        )
        val methods = DeviceController::class.java.methods.map { it.name }
        assertTrue(ops.all { it in methods })
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.router.DeviceControllerTest"`
Expected: FAIL（`DeviceController` 未定义）

- [ ] **Step 3: 实现 DeviceController.kt**

```kotlin
package io.androidmcp.core.router

import io.androidmcp.core.model.Snapshot

interface DeviceController {
    suspend fun snapshot(): Snapshot
    suspend fun tap(x: Int, y: Int)
    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long)
    suspend fun longPress(x: Int, y: Int, durationMs: Long)
    suspend fun doubleTap(x: Int, y: Int)
    suspend fun typeText(text: String, targetElementId: Long? = null)
    /** 返回 false 表示该通道不支持该按键（触发 router fallback） */
    suspend fun pressKey(keycode: Int): Boolean
    suspend fun screenshot(): ByteArray
    /** 默认不支持（a11y 通道无法列应用），由 Shizuku 通道实现 */
    suspend fun listInstalledApps(): List<String> =
        throw UnsupportedOperationException("当前通道不支持应用列表")
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.router.DeviceControllerTest"`
Expected: PASS

- [ ] **Step 5: 实现 AccessibilityController.kt（完整）**

```kotlin
package io.androidmcp.core.a11y

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityManager
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.router.DeviceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AccessibilityController(
    private val registry: ElementRegistry,
) : DeviceController {

    private val _connected = MutableStateFlow(false)
    val connected = _connected.asStateFlow()

    /** 由 McpAccessibilityService.onServiceConnected 调用 */
    fun markConnected(connected: Boolean) {
        _connected.value = connected
    }

    private fun requireService(): McpAccessibilityService =
        McpAccessibilityService.current.value
            ?: throw IllegalStateException("AccessibilityService 未连接，请在系统设置中开启本应用的辅助功能")

    private suspend fun <T> withService(block: (AccessibilityService) -> T): T =
        withContext(Dispatchers.Main.immediate) { block(requireService()) }

    override suspend fun snapshot(): Snapshot = registry.latest.value

    override suspend fun tap(x: Int, y: Int): Unit = withService { service ->
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        check(service.dispatchGesture(gesture, null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Unit = withService { service ->
        val path = Path().apply {
            moveTo(x1.toFloat(), y1.toFloat())
            lineTo(x2.toFloat(), y2.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        check(service.dispatchGesture(gesture, null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun longPress(x: Int, y: Int, durationMs: Long): Unit = withService { service ->
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        check(service.dispatchGesture(gesture, null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun doubleTap(x: Int, y: Int): Unit = withService { service ->
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val builder = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .addStroke(GestureDescription.StrokeDescription(path, 80, 50))
        check(service.dispatchGesture(builder.build(), null, null)) { "a11y dispatchGesture 失败" }
    }

    override suspend fun typeText(text: String, targetElementId: Long?): Unit = withService { service ->
        val root = service.rootInActiveWindow
        val target: AccessibilityNodeInfo? = when {
            targetElementId != null -> root?.findByStableId(targetElementId)
            else -> root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        }
        val node = target
            ?: throw IllegalStateException("未找到可输入目标（请先点击输入框聚焦，或指定 elementId）")
        val bundle = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        check(node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, bundle)) {
            "a11y ACTION_SET_TEXT 失败"
        }
    }

    override suspend fun pressKey(keycode: Int): Boolean = withService { service ->
        val action = when (keycode) {
            KeyEvent.KEYCODE_BACK -> AccessibilityService.GLOBAL_ACTION_BACK
            KeyEvent.KEYCODE_HOME -> AccessibilityService.GLOBAL_ACTION_HOME
            KeyEvent.KEYCODE_APP_SWITCH -> AccessibilityService.GLOBAL_ACTION_RECENTS
            KeyEvent.KEYCODE_NOTIFICATION -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            else -> null
        }
        if (action == null) {
            false
        } else {
            service.performGlobalAction(action)
        }
    }

    override suspend fun screenshot(): ByteArray = withService { service ->
        val latch = CountDownLatch(1)
        var bitmap: Bitmap? = null
        var failure: Throwable? = null
        service.takeScreenshot(
            android.view.Display.DEFAULT_DISPLAY,
            java.util.concurrent.Executors.newSingleThreadExecutor(),
            object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    bitmap = screenshot.bitmap
                    latch.countDown()
                }

                override fun onFailure(errorCode: Int) {
                    failure = IllegalStateException("takeScreenshot 失败 code=$errorCode")
                    latch.countDown()
                }
            },
        )
        check(latch.await(5, TimeUnit.SECONDS)) { "takeScreenshot 超时" }
        failure?.let { throw it }
        val bmp = bitmap ?: throw IllegalStateException("takeScreenshot 返回空")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }

    /** 在实时树中按稳定 ID 查找节点（返回真机 AccessibilityNodeInfo） */
    private fun AccessibilityNodeInfo.findByStableId(id: Long): AccessibilityNodeInfo? {
        if (ElementRegistry.nodeId(0, livePath()) == id) return this
        for (i in 0 until childCount) {
            getChild(i)?.findByStableId(id)?.let { return it }
        }
        return null
    }

    /** 从根到当前节点的索引路径（与 TreeBuilder 的 path 规则一致） */
    private fun AccessibilityNodeInfo.livePath(): String {
        val path = mutableListOf<Int>()
        var node: AccessibilityNodeInfo? = this
        while (node != null) {
            val parent = node.parent
            if (parent == null) {
                path.add(0, 0)
                break
            }
            var index = 0
            var found = false
            for (i in 0 until parent.childCount) {
                if (parent.getChild(i) === node) {
                    index = i
                    found = true
                    break
                }
            }
            if (!found) return "0"
            path.add(0, index)
            node = parent
        }
        return path.joinToString("/")
    }
}
```

说明：`livePath()` 的父节点查找在部分系统上可能返回 null，找不到时兜底 `"0"`（仅影响 elementId 定位精确度，不影响快照）。真机验证时如命中兜底，可改用快照内坐标定位。

- [ ] **Step 6: 构建验证 + 单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: 全部通过

- [ ] **Step 7: 更新 AppContainer 接线**

```kotlin
val registry = ElementRegistry()
val a11yController = AccessibilityController(registry)
```
并让 `McpAccessibilityService.onServiceConnected`/`onUnbind` 调用 `app.container.a11yController.markConnected(true/false)`（替换 companion current 的赋值逻辑：保留 current，同时调用 markConnected）。

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/router/DeviceController.kt app/src/main/java/io/androidmcp/core/a11y/AccessibilityController.kt app/src/test/java/io/androidmcp/core/router/DeviceControllerTest.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt app/src/main/java/io/androidmcp/core/a11y/McpAccessibilityService.kt
git commit -m "feat: accessibility controller with gestures, text, keys, screenshot"
```

---

## M4：Shizuku 通道

### Task 17: ShizukuManager（绑定/权限/shell 进程）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/shizuku/ShizukuManager.kt`（Task 11 空壳替换）

- [ ] **Step 1: 实现 ShizukuManager.kt**

```kotlin
package io.androidmcp.core.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku

class ShizukuManager(private val context: Context) {

    companion object {
        const val REQUEST_CODE = 10086
    }

    private val _binderAlive = MutableStateFlow(false)
    val binderAlive = _binderAlive.asStateFlow()

    private val _permissionGranted = MutableStateFlow(false)
    val permissionGranted = _permissionGranted.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _binderAlive.value = false
        _permissionGranted.value = false
    }
    private val requestPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        _permissionGranted.value = grantResult == PackageManager.PERMISSION_GRANTED
    }

    init {
        if (Shizuku.pingBinder()) {
            refreshState()
        }
        Shizuku.addBinderReceivedListener(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(requestPermissionListener)
    }

    private fun refreshState() {
        _binderAlive.value = Shizuku.pingBinder()
        _permissionGranted.value =
            if (Shizuku.isPreV11()) false
            else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }

    fun pingBinder(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun isPermissionGranted(): Boolean = _permissionGranted.value

    fun requestPermission() {
        if (Shizuku.isPreV11()) return
        if (_permissionGranted.value) return
        Shizuku.requestPermission(REQUEST_CODE)
    }

    /**
     * 以 shell (uid 2000) 身份执行命令，返回输出。
     * 进程在 timeoutMs 内未退出则销毁并抛异常。
     */
    fun runShell(command: String, timeoutMs: Long = 30_000): ShellResult {
        if (!pingBinder()) throw IllegalStateException("Shizuku 未运行，请在 Shizuku 中启动服务")
        if (!isPermissionGranted()) throw IllegalStateException("Shizuku 权限未授予")
        val process = Shizuku.newProcess(
            arrayOf("sh", "-c", command),
            null,
            null,
        )
        val outFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.inputStream.bufferedReader().use { it.readText() }
        }
        val errFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.errorStream.bufferedReader().use { it.readText() }
        }
        val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroy()
            throw IllegalStateException("命令执行超时: $command")
        }
        return ShellResult(
            output = outFuture.get(5, java.util.concurrent.TimeUnit.SECONDS),
            error = errFuture.get(5, java.util.concurrent.TimeUnit.SECONDS),
            exitCode = process.exitValue(),
        )
    }

    fun runShellBytes(command: String, timeoutMs: Long = 30_000): ByteArray {
        if (!pingBinder()) throw IllegalStateException("Shizuku 未运行，请在 Shizuku 中启动服务")
        if (!isPermissionGranted()) throw IllegalStateException("Shizuku 权限未授予")
        val process = Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
        val bytesFuture = java.util.concurrent.CompletableFuture.supplyAsync {
            process.inputStream.use { it.readBytes() }
        }
        val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroy()
            throw IllegalStateException("命令执行超时: $command")
        }
        return bytesFuture.get(5, java.util.concurrent.TimeUnit.SECONDS)
    }
}

data class ShellResult(
    val output: String,
    val error: String,
    val exitCode: Int,
)
```

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/shizuku/ShizukuManager.kt
git commit -m "feat: shizuku manager with binder, permission and shell runner"
```

### Task 18: UiautomatorParser（XML → UiNode，纯 JVM 可测）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/shizuku/UiautomatorParser.kt`
- Test: `app/src/test/java/io/androidmcp/core/shizuku/UiautomatorParserTest.kt`

- [ ] **Step 1: 写失败测试（真实 uiautomator 片段）**

```kotlin
package io.androidmcp.core.shizuku

import io.androidmcp.core.model.Bounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class UiautomatorParserTest {

    private val fixture = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
<node index="0" text="" resource-id="" class="android.widget.FrameLayout" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="false" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[0,0][1080,2400]">
  <node index="0" text="设置" resource-id="android:id/content" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="false" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[36,80][180,200]"/>
  <node index="1" text="Wi-Fi" resource-id="com.android.settings:id/title" class="android.widget.TextView" package="com.android.settings" content-desc="" checkable="false" checked="false" clickable="true" enabled="true" focusable="false" focused="false" scrollable="false" long-clickable="false" password="false" selected="false" bounds="[180,300][420,380]"/>
</node>
</hierarchy>"""

    @Test
    fun `parse extracts nodes with attributes and bounds`() {
        val root = UiautomatorParser.parse(fixture)
        assertNotNull(root)
        assertEquals("FrameLayout", root!!.role)
        assertEquals(2, root.children.size)
        val wifi = root.children[1]
        assertEquals("Wi-Fi", wifi.text)
        assertEquals("com.android.settings:id/title", wifi.resourceId)
        assertEquals(true, wifi.clickable)
        assertEquals(Bounds(180, 300, 420, 380), wifi.bounds)
    }

    @Test
    fun `parse assigns stable path-based ids`() {
        val root = UiautomatorParser.parse(fixture)!!
        assertEquals(
            io.androidmcp.core.a11y.ElementRegistry.nodeId(0, "0/1"),
            root.children[1].id,
        )
    }

    @Test
    fun `parse handles empty and malformed input`() {
        assertNull(UiautomatorParser.parse(""))
        assertNull(UiautomatorParser.parse("<hierarchy></hierarchy>"))
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.shizuku.UiautomatorParserTest"`
Expected: FAIL（`UiautomatorParser` 未定义）

- [ ] **Step 3: 实现 UiautomatorParser.kt**

```kotlin
package io.androidmcp.core.shizuku

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.UiNode

/**
 * 解析 `uiautomator dump` 输出的固定格式 XML。
 * 格式稳定（class 属性集合 + 自闭合节点），用手写扫描器避免 Android XmlPullParser 在 JVM 单测不可用的问题。
 */
object UiautomatorParser {

    private val boundsRegex = Regex("""\[(\d+),(\d+)\]\[(\d+),(\d+)\]""")
    private val attrRegex = Regex("""(?:^|\s)(text|resource-id|class|content-desc|clickable|focused|selected|enabled|index|bounds)="([^"]*)"""")

    fun parse(xml: String, windowId: Int = 0): UiNode? {
        if (xml.isBlank()) return null
        val start = xml.indexOf("<node")
        if (start < 0) return null
        return parseNodeAt(xml, start, windowId, "0").first
    }

    private fun parseNodeAt(xml: String, start: Int, windowId: Int, path: String): Pair<UiNode, Int> {
        val tagEnd = xml.indexOf('>', start)
        require(tagEnd > 0) { "malformed node tag" }
        val tag = xml.substring(start + 5, tagEnd)
        val attrs = parseAttrs(tag)
        val selfClosing = xml[tagEnd - 1] == '/'
        val bounds = parseBounds(attrs["bounds"])

        val children = mutableListOf<UiNode>()
        var cursor = tagEnd + 1
        if (!selfClosing) {
            var childIndex = 0
            while (true) {
                val nextChild = xml.indexOf("<node", cursor)
                val closeIdx = xml.indexOf("</node>", cursor)
                if (nextChild < 0 || (closeIdx in 0 until nextChild)) break
                val (child, after) = parseNodeAt(xml, nextChild, windowId, "$path/$childIndex")
                children.add(child)
                childIndex++
                cursor = after
            }
        }

        val node = UiNode(
            id = ElementRegistry.nodeId(windowId, path),
            role = (attrs["class"] ?: "Unknown").substringAfterLast('.'),
            text = attrs["text"]?.takeIf { it.isNotBlank() && it != "null" },
            contentDesc = attrs["content-desc"]?.takeIf { it.isNotBlank() && it != "null" },
            resourceId = attrs["resource-id"]?.takeIf { it.isNotBlank() && it != "null" },
            clickable = attrs["clickable"] == "true",
            focused = attrs["focused"] == "true",
            selected = attrs["selected"] == "true",
            enabled = attrs["enabled"] != "false",
            visible = true,
            bounds = bounds ?: Bounds(0, 0, 0, 0),
            children = children,
        )
        return node to cursor
    }

    private fun parseAttrs(tag: String): Map<String, String> =
        attrRegex.findAll(tag).associate { m -> m.groupValues[1] to decode(m.groupValues[2]) }

    private fun parseBounds(raw: String?): Bounds? {
        if (raw == null) return null
        val m = boundsRegex.find(raw) ?: return null
        return Bounds(
            m.groupValues[1].toInt(),
            m.groupValues[2].toInt(),
            m.groupValues[3].toInt(),
            m.groupValues[4].toInt(),
        )
    }

    private fun decode(value: String): String =
        value
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.shizuku.UiautomatorParserTest"`
Expected: PASS (3 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/shizuku/UiautomatorParser.kt app/src/test/java/io/androidmcp/core/shizuku/UiautomatorParserTest.kt
git commit -m "feat: uiautomator xml parser with stable ids"
```

### Task 19: ShizukuController（DeviceController 实现）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/shizuku/ShizukuController.kt`

- [ ] **Step 1: 实现 ShizukuController.kt**

```kotlin
package io.androidmcp.core.shizuku

import android.view.KeyEvent
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.router.DeviceController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ShizukuController(
    private val shizuku: ShizukuManager,
) : DeviceController {

    override suspend fun snapshot(): Snapshot = withContext(Dispatchers.IO) {
        val dump = shizuku.runShell("uiautomator dump /data/local/tmp/android_mcp_ui.xml && cat /data/local/tmp/android_mcp_ui.xml")
        if (dump.exitCode != 0) {
            throw IllegalStateException("uiautomator dump 失败: ${dump.error.ifBlank { dump.output }}")
        }
        val xml = dump.output
        val root = UiautomatorParser.parse(xml)
            ?: throw IllegalStateException("uiautomator dump 输出无法解析")
        val dm = android.content.res.Resources.getSystem().displayMetrics
        Snapshot(
            packageName = packageFromXml(xml),
            activity = null,
            screen = ScreenInfo(dm.widthPixels, dm.heightPixels, dm.density),
            timestamp = System.currentTimeMillis(),
            root = root,
        )
    }

    private fun packageFromXml(xml: String): String? {
        val m = Regex("""package="([^"]+)"""").find(xml)
        return m?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    }

    override suspend fun tap(x: Int, y: Int): Unit = withContext(Dispatchers.IO) {
        runChecked("input tap $x $y")
    }

    override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long): Unit = withContext(Dispatchers.IO) {
        runChecked("input swipe $x1 $y1 $x2 $y2 $durationMs")
    }

    override suspend fun longPress(x: Int, y: Int, durationMs: Long): Unit = withContext(Dispatchers.IO) {
        runChecked("input swipe $x $y $x $y $durationMs")
    }

    override suspend fun doubleTap(x: Int, y: Int): Unit = withContext(Dispatchers.IO) {
        runChecked("input tap $x $y && input tap $x $y")
    }

    override suspend fun typeText(text: String, targetElementId: Long?): Unit = withContext(Dispatchers.IO) {
        if (text.any { it.code > 127 }) {
            throw IllegalStateException("input text 仅支持 ASCII；中文请使用 a11y 通道（channel=accessibility）")
        }
        runChecked("input text '${text.replace("'", "'\\''")}'")
    }

    override suspend fun pressKey(keycode: Int): Boolean = withContext(Dispatchers.IO) {
        runChecked("input keyevent $keycode")
        true
    }

    override suspend fun screenshot(): ByteArray = withContext(Dispatchers.IO) {
        runChecked("screencap -p /data/local/tmp/android_mcp_s.png")
        shizuku.runShellBytes("cat /data/local/tmp/android_mcp_s.png")
    }

    /** 用户安装的已启用应用列表（pm list packages -3 -e） */
    suspend fun listInstalledApps(): List<String> = withContext(Dispatchers.IO) {
        val result = shizuku.runShell("pm list packages -3 -e")
        if (result.exitCode != 0) {
            throw IllegalStateException("pm list packages 失败: ${result.error}")
        }
        result.output.lineSequence()
            .mapNotNull { line -> line.removePrefix("package:").trim().takeIf { it.isNotBlank() } }
            .toList()
    }

    private fun runChecked(command: String) {
        val result = shizuku.runShell(command)
        if (result.exitCode != 0) {
            throw IllegalStateException("命令失败(${result.exitCode}): $command\n${result.error}")
        }
    }


}
```

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: 更新 AppContainer（替换空壳接线）**

```kotlin
val shizuku = ShizukuManager(context.applicationContext)
val shizukuController = ShizukuController(shizuku)
```

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/shizuku/ShizukuController.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt
git commit -m "feat: shizuku controller (uiautomator/input/screencap)"
```

---

## M5：ChannelRouter + BenchmarkRunner

### Task 20: ChannelRouter 完整实现（路由 + fallback + 错误类型）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/router/ChannelRouter.kt`（Task 13 占位替换）
- Test: `app/src/test/java/io/androidmcp/core/router/ChannelRouterTest.kt`

- [ ] **Step 1: 写失败测试（fakes 注入）**

```kotlin
package io.androidmcp.core.router

import io.androidmcp.core.model.Bounds
import io.androidmcp.core.model.ScreenInfo
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelRouterTest {

    private val screen = ScreenInfo(1080, 2400, 3f)
    private val snap = Snapshot(screen = screen, timestamp = 1L)

    private class FakeA11y(var healthy: Boolean = true) : DeviceController {
        val calls = mutableListOf<String>()
        override suspend fun snapshot(): Snapshot {
            calls += "snapshot"
            if (!healthy) throw IllegalStateException("a11y down")
            return snap
        }
        override suspend fun tap(x: Int, y: Int) { if (!healthy) throw IllegalStateException("a11y down") }
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {}
        override suspend fun longPress(x: Int, y: Int, durationMs: Long) {}
        override suspend fun doubleTap(x: Int, y: Int) {}
        override suspend fun typeText(text: String, targetElementId: Long?) {}
        override suspend fun pressKey(keycode: Int): Boolean = true
        override suspend fun screenshot(): ByteArray = byteArrayOf(1)
    }

    private class FakeShizuku(var healthy: Boolean = true) : DeviceController {
        override suspend fun snapshot(): Snapshot = snap
        override suspend fun tap(x: Int, y: Int) { if (!healthy) throw IllegalStateException("shizuku down") }
        override suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long) {}
        override suspend fun longPress(x: Int, y: Int, durationMs: Long) {}
        override suspend fun doubleTap(x: Int, y: Int) {}
        override suspend fun typeText(text: String, targetElementId: Long?) {}
        override suspend fun pressKey(keycode: Int): Boolean = true
        override suspend fun screenshot(): ByteArray = byteArrayOf(2)
    }

    private class FakeSettings(
        matrix: Map<Operation, Set<Channel>>,
        benchmark: Map<Operation, Map<Channel, Long>> = emptyMap(),
    ) : SettingsRepositoryDelegate {
        override suspend fun enabledChannels(operation: Operation): Set<Channel> =
            matrix[operation] ?: emptySet()
        override suspend fun preferredChannel(operation: Operation): Channel? =
            benchmark[operation]?.minByOrNull { it.value }?.key
    }

    @Test
    fun `uses preferred channel from benchmark`() = runBlocking {
        val a11y = FakeA11y()
        val router = ChannelRouter(a11y, FakeShizuku(), FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
            mapOf(Operation.SNAPSHOT to mapOf(Channel.ACCESSIBILITY to 10L, Channel.SHIZUKU to 2000L)),
        ))
        val result = router.snapshot()
        assertEquals(snap, result)
        assertEquals(listOf("snapshot"), a11y.calls)
    }

    @Test
    fun `falls back when preferred channel fails`() = runBlocking {
        val a11y = FakeA11y(healthy = false)
        val shizuku = FakeShizuku()
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
            mapOf(Operation.SNAPSHOT to mapOf(Channel.ACCESSIBILITY to 10L, Channel.SHIZUKU to 2000L)),
        ))
        val result = router.snapshot()
        assertEquals(snap, result)
    }

    @Test
    fun `forced channel bypasses benchmark`() = runBlocking {
        val a11y = FakeA11y()
        val shizuku = FakeShizuku(healthy = false)
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.SNAPSHOT to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
        ))
        assertThrows(ChannelFailureException::class.java) {
            runBlocking { router.snapshot(forced = Channel.SHIZUKU) }
        }
    }

    @Test
    fun `feature disabled when no channels enabled`() = runBlocking {
        val router = ChannelRouter(FakeA11y(), FakeShizuku(), FakeSettings(
            mapOf(Operation.SNAPSHOT to emptySet()),
        ))
        assertThrows(FeatureDisabledException::class.java) {
            runBlocking { router.snapshot() }
        }
    }

    @Test
    fun `pressKey falls back when a11y returns false`() = runBlocking {
        val a11y = object : FakeA11y() {
            override suspend fun pressKey(keycode: Int): Boolean = false
        }
        val shizuku = object : FakeShizuku() {
            var called = false
            override suspend fun pressKey(keycode: Int): Boolean {
                called = true
                return true
            }
        }
        val router = ChannelRouter(a11y, shizuku, FakeSettings(
            mapOf(Operation.PRESS_KEY to setOf(Channel.ACCESSIBILITY, Channel.SHIZUKU)),
            mapOf(Operation.PRESS_KEY to mapOf(Channel.ACCESSIBILITY to 5L, Channel.SHIZUKU to 1000L)),
        ))
        assertTrue(router.pressKey(android.view.KeyEvent.KEYCODE_ENTER))
        assertTrue(shizuku.called)
    }
}

/** 让单测注入假设置的轻量接口（真实 SettingsRepository 实现它；定义在 ChannelRouter.kt 主源码中） */
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.router.ChannelRouterTest"`
Expected: FAIL（`ChannelRouter` 无 snapshot 方法等）

- [ ] **Step 3: 实现 ChannelRouter.kt（完整）**

```kotlin
package io.androidmcp.core.router

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.settings.SettingsRepository

class ChannelFailureException(
    val operation: Operation,
    cause: Throwable?,
) : Exception("所有通道均失败: ${operation.name} (${cause?.message})", cause)

class FeatureDisabledException(
    val operation: Operation,
) : Exception("功能未启用: ${operation.name}（请在设置中至少勾选一个通道实现）")

/** 供 ChannelRouter 单测注入假设置；SettingsRepository 实现本接口 */
interface SettingsRepositoryDelegate {
    suspend fun enabledChannels(operation: Operation): Set<Channel>
    suspend fun preferredChannel(operation: Operation): Channel?
}

class ChannelRouter(
    private val a11y: DeviceController,
    private val shizuku: DeviceController,
    private val settings: SettingsRepositoryDelegate,
) {

    suspend fun snapshot(forced: Channel? = null): Snapshot =
        execute(Operation.SNAPSHOT, forced, { a11y.snapshot() }, { shizuku.snapshot() })

    suspend fun tap(x: Int, y: Int, forced: Channel? = null): Unit =
        execute(Operation.TAP, forced, { a11y.tap(x, y) }, { shizuku.tap(x, y) })

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long, forced: Channel? = null): Unit =
        execute(Operation.SWIPE, forced, { a11y.swipe(x1, y1, x2, y2, durationMs) }, { shizuku.swipe(x1, y1, x2, y2, durationMs) })

    suspend fun longPress(x: Int, y: Int, durationMs: Long, forced: Channel? = null): Unit =
        execute(Operation.LONG_PRESS, forced, { a11y.longPress(x, y, durationMs) }, { shizuku.longPress(x, y, durationMs) })

    suspend fun doubleTap(x: Int, y: Int, forced: Channel? = null): Unit =
        execute(Operation.DOUBLE_TAP, forced, { a11y.doubleTap(x, y) }, { shizuku.doubleTap(x, y) })

    suspend fun typeText(text: String, targetElementId: Long? = null, forced: Channel? = null): Unit =
        execute(Operation.TYPE_TEXT, forced, { a11y.typeText(text, targetElementId) }, { shizuku.typeText(text, targetElementId) })

    suspend fun pressKey(keycode: Int, forced: Channel? = null): Boolean =
        execute(Operation.PRESS_KEY, forced, { a11y.pressKey(keycode) }, { shizuku.pressKey(keycode) }, isSuccess = { it })

    suspend fun screenshot(forced: Channel? = null): ByteArray =
        execute(Operation.SCREENSHOT, forced, { a11y.screenshot() }, { shizuku.screenshot() })

    /** 应用列表为 Shizuku 专属操作；a11y 无实现，仅校验矩阵是否启用 SHIZUKU */
    suspend fun listInstalledApps(): List<String> {
        if (Channel.SHIZUKU !in settings.enabledChannels(Operation.LIST_APPS)) {
            throw FeatureDisabledException(Operation.LIST_APPS)
        }
        return shizuku.listInstalledApps()
    }

    private suspend fun <T> execute(
        operation: Operation,
        forced: Channel?,
        a11yImpl: suspend () -> T,
        shizukuImpl: suspend () -> T,
        isSuccess: (T) -> Boolean = { true },
    ): T {
        val enabled = settings.enabledChannels(operation)
        if (enabled.isEmpty()) throw FeatureDisabledException(operation)

        val benchmarkPreferred = settings.preferredChannel(operation)
        val preferred = when {
            forced != null -> forced
            benchmarkPreferred != null && benchmarkPreferred in enabled -> benchmarkPreferred
            else -> enabled.first()
        }
        val order = buildList {
            add(preferred)
            enabled.filter { it != preferred }.forEach { add(it) }
        }

        var lastError: Throwable? = null
        for (channel in order) {
            try {
                val value = when (channel) {
                    Channel.ACCESSIBILITY -> a11yImpl()
                    Channel.SHIZUKU -> shizukuImpl()
                }
                if (!isSuccess(value)) {
                    throw IllegalStateException("${channel.name} 通道返回失败结果")
                }
                AppLogger.log("INFO", "Router", "${operation.name} -> ${channel.name} ok")
                return value
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                AppLogger.log("WARN", "Router", "${operation.name} -> ${channel.name} failed: ${e.message}")
            }
        }
        throw ChannelFailureException(operation, lastError)
    }
}
```

- [ ] **Step 4: 让 SettingsRepository 实现 SettingsRepositoryDelegate**

在 `SettingsRepository` 声明加 `: SettingsRepositoryDelegate`，并给 `enabledChannels`、`preferredChannel` 补 `override` 关键字。delegate 接口定义在 `ChannelRouter.kt` 同文件（与测试共享）。

- [ ] **Step 5: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.router.ChannelRouterTest"`
Expected: PASS (5 tests)

- [ ] **Step 6: 构建验证 + 全量单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: 全部通过

- [ ] **Step 7: 更新 AppContainer 接线**

```kotlin
val router = ChannelRouter(a11yController, shizukuController, settings)
val benchmark = BenchmarkRunner(router, settings)
```

- [ ] **Step 8: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/router/ChannelRouter.kt app/src/main/java/io/androidmcp/core/settings/SettingsRepository.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt app/src/test/java/io/androidmcp/core/router/ChannelRouterTest.kt
git commit -m "feat: channel router with benchmark preference and fallback"
```

### Task 21: BenchmarkRunner 完整实现

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/router/BenchmarkRunner.kt`（Task 12 占位替换）

- [ ] **Step 1: 实现 BenchmarkRunner.kt（完整）**

```kotlin
package io.androidmcp.core.router

import android.os.SystemClock
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * 对启用的通道逐操作并行压测，N=5 取中位数（ms），结果持久化。
 * 基准点位：屏幕顶部状态栏中央 (w/2, 5)——通常为惰性区域，仅用于延迟对比。
 */
class BenchmarkRunner(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
) {

    private val rounds = 5

    suspend fun run(): Map<Operation, Map<Channel, Long>> {
        val results = withContext(Dispatchers.IO) {
            coroutineScope {
                Operation.entries.map { op ->
                    async { op to benchmarkOperation(op) }
                }.awaitAll().toMap()
            }
        }
        settings.setBenchmarkResults(results)
        val summary = results.mapNotNull { (op, byCh) ->
            byCh.entries.joinToString { (ch, ms) -> "${ch.name}=${ms}ms" }
                .takeIf { it.isNotBlank() }?.let { "${op.name}: $it" }
        }
        AppLogger.log("INFO", "Benchmark", "completed: ${summary.joinToString("; ")}")
        return results
    }

    private suspend fun benchmarkOperation(op: Operation): Map<Channel, Long> {
        val enabled = settings.enabledChannels(op)
        return enabled.mapNotNull { channel ->
            measureMedian(op, channel)?.let { channel to it }
        }.toMap()
    }

    private suspend fun measureMedian(op: Operation, channel: Channel): Long? {
        val times = mutableListOf<Long>()
        repeat(rounds) {
            try {
                val t0 = SystemClock.elapsedRealtime()
                runBenchOp(op, channel)
                times += SystemClock.elapsedRealtime() - t0
            } catch (e: Exception) {
                AppLogger.log("WARN", "Benchmark", "${op.name}/${channel.name} 失败: ${e.message}")
                return null
            }
        }
        times.sort()
        return times[times.size / 2]
    }

    private suspend fun runBenchOp(op: Operation, channel: Channel) {
        val screen = router.snapshot(forced = channel).screen
        val w = if (screen.width > 0) screen.width else 1080
        when (op) {
            Operation.SNAPSHOT -> router.snapshot(forced = channel)
            Operation.SCREENSHOT -> router.screenshot(forced = channel)
            Operation.TAP -> router.tap(w / 2, 5, forced = channel)
            Operation.DOUBLE_TAP -> router.doubleTap(w / 2, 5, forced = channel)
            Operation.LONG_PRESS -> router.longPress(w / 2, 5, 300, forced = channel)
            Operation.SWIPE -> router.swipe(w / 2, 5, w / 2, 30, 100, forced = channel)
            Operation.TYPE_TEXT -> router.typeText("bench", forced = channel)
            Operation.PRESS_KEY -> router.pressKey(android.view.KeyEvent.KEYCODE_VOLUME_UP, forced = channel)
            Operation.LIST_APPS -> router.listInstalledApps()
        }
    }
}
```

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/router/BenchmarkRunner.kt
git commit -m "feat: parallel channel benchmark runner with median latency"
```

---

## M6：MCP Server

### Task 22: ToolDefinitions（工具 schema 与处理器）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt`
- Test: `app/src/test/java/io/androidmcp/core/mcp/ToolArgsTest.kt`

- [ ] **Step 1: 写失败测试（参数解析助手）**

```kotlin
package io.androidmcp.core.mcp

import io.androidmcp.core.router.Channel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolArgsTest {
    private val args: JsonObject = buildJsonObject {
        put("x", 100)
        put("y", 200)
        put("text", "hello")
        put("flag", true)
        put("channel", "shizuku")
        put("elementId", 123456789012L)
    }

    @Test
    fun `typed getters parse json values`() {
        assertEquals(100, ToolArgs.int(args, "x"))
        assertEquals(200, ToolArgs.int(args, "y"))
        assertEquals("hello", ToolArgs.str(args, "text"))
        assertEquals(true, ToolArgs.bool(args, "flag"))
        assertEquals(123456789012L, ToolArgs.long(args, "elementId"))
    }

    @Test
    fun `channel parses name and defaults to null`() {
        assertEquals(Channel.SHIZUKU, ToolArgs.channel(args))
        assertNull(ToolArgs.channel(buildJsonObject { }))
        assertNull(ToolArgs.channel(buildJsonObject { put("channel", "bogus") }))
    }

    @Test
    fun `missing keys return null`() {
        assertNull(ToolArgs.int(args, "missing"))
        assertNull(ToolArgs.str(args, "missing"))
        assertNull(ToolArgs.bool(args, "missing"))
    }

    @Test
    fun `json text round-trips`() {
        val encoded = ToolArgs.toJsonText(mapOf("a" to 1))
        val parsed = Json.parseToJsonElement(encoded).jsonObject
        assertEquals(1, parsed["a"]?.let { it.jsonPrimitive.int })
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.mcp.ToolArgsTest"`
Expected: FAIL（`ToolArgs` 未定义）

- [ ] **Step 3: 实现 ToolDefinitions.kt**

```kotlin
package io.androidmcp.core.mcp

import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.Channel
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.router.Operation
import io.modelcontextprotocol.kotlin.sdk.server.ClientConnection
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

object ToolArgs {
    fun str(args: JsonObject?, key: String): String? =
        args?.get(key)?.jsonPrimitive?.contentOrNull

    fun int(args: JsonObject?, key: String): Int? =
        args?.get(key)?.jsonPrimitive?.content?.toIntOrNull()

    fun long(args: JsonObject?, key: String): Long? =
        args?.get(key)?.jsonPrimitive?.longOrNull
            ?: args?.get(key)?.jsonPrimitive?.content?.toLongOrNull()

    fun bool(args: JsonObject?, key: String): Boolean? =
        args?.get(key)?.jsonPrimitive?.content?.toBooleanStrictOrNull()

    fun channel(args: JsonObject?): Channel? = when (str(args, "channel")) {
        "accessibility" -> Channel.ACCESSIBILITY
        "shizuku" -> Channel.SHIZUKU
        else -> null
    }

    fun toJsonText(value: Map<String, Any?>): String =
        buildJsonObject {
            value.forEach { (k, v) ->
                when (v) {
                    null -> {}
                    is Int -> put(k, v)
                    is Long -> put(k, v)
                    is Boolean -> put(k, v)
                    is String -> put(k, v)
                    else -> put(k, v.toString())
                }
            }
        }.toString()
}

/** 每个工具的定义：名称/描述/schema/操作类型/执行逻辑 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val operation: Operation,
    val schema: ToolSchema,
    val execute: suspend (ChannelRouter, JsonObject?) -> CallToolResult,
)

object ToolDefinitions {

    private val json = Json { prettyPrint = false }

    fun strProp(description: String) = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    fun intProp(description: String) = buildJsonObject {
        put("type", "integer")
        put("description", description)
    }

    fun boolProp(description: String) = buildJsonObject {
        put("type", "boolean")
        put("description", description)
    }

    private val channelProp = buildJsonObject {
        put("type", "string")
        put("description", "通道: auto/accessibility/shizuku")
        put("enum", buildJsonArray { add("auto"); add("accessibility"); add("shizuku") })
    }

    private fun coordsSchema(xDesc: String, yDesc: String, extra: JsonObject = buildJsonObject { }): JsonObject =
        buildJsonObject {
            put("x", intProp(xDesc))
            put("y", intProp(yDesc))
            put("elementId", intProp("元素 ID（来自 take_snapshot），与 x/y 二选一"))
            put("channel", channelProp)
            extra.forEach { (k, v) -> put(k, v) }
        }

    private fun schemaOf(properties: JsonObject, required: List<String>): ToolSchema =
        ToolSchema(properties = properties, required = required.ifEmpty { null })

    fun all(): List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "take_snapshot",
            description = "获取当前 UI 嵌套树快照（JSON），节点含 id/text/bounds/children，id 可用于后续点击",
            operation = Operation.SNAPSHOT,
            schema = schemaOf(buildJsonObject { put("channel", channelProp) }, emptyList()),
        ) { router, args ->
            val snap = router.snapshot(forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(text(json.encodeToString(Snapshot.serializer(), snap))))
        },

        ToolDefinition(
            name = "take_screenshot",
            description = "截取当前屏幕 PNG；annotated=true 时在元素上绘制边框与编号，需先取快照",
            operation = Operation.SCREENSHOT,
            schema = schemaOf(
                buildJsonObject {
                    put("channel", channelProp)
                    put("annotated", boolProp("是否在元素上绘制编号边框（默认 false）"))
                    put("scale", intProp("缩放百分比 1-100（默认 100）"))
                },
                emptyList(),
            ),
        ) { router, args ->
            val png = router.screenshot(forced = ToolArgs.channel(args))
            val scale = (ToolArgs.int(args, "scale") ?: 100).coerceIn(1, 100)
            val annotated = ToolArgs.bool(args, "annotated") ?: false
            val snapshot = runCatching { router.snapshot(forced = ToolArgs.channel(args)) }.getOrNull()
            val finalPng = ScreenshotProcessor.process(png, snapshot, annotated, scale)
            val base64 = android.util.Base64.encodeToString(finalPng, android.util.Base64.NO_WRAP)
            val meta = buildJsonObject {
                put("format", "png")
                put("width", ScreenshotProcessor.lastSize?.first ?: 0)
                put("height", ScreenshotProcessor.lastSize?.second ?: 0)
                put("annotated", annotated)
            }.toString()
            CallToolResult(content = listOf(
                text(meta),
                image(base64),
            ))
        },

        ToolDefinition(
            name = "wait_for_element",
            description = "等待满足条件的元素出现/消失（事件驱动，无轮询延迟），返回元素信息；超时返回 found=false",
            operation = Operation.SNAPSHOT,
            schema = schemaOf(
                buildJsonObject {
                    put("text", strProp("节点 text 精确匹配"))
                    put("contentDesc", strProp("节点 contentDesc 精确匹配"))
                    put("resourceId", strProp("节点 resourceId 精确匹配"))
                    put("appear", boolProp("等待出现（默认 true）或消失（false）"))
                    put("timeoutMs", intProp("超时毫秒（默认 10000）"))
                    put("channel", channelProp)
                },
                emptyList(),
            ),
        ) { router, args ->
            val text = ToolArgs.str(args, "text")
            val desc = ToolArgs.str(args, "contentDesc")
            val resId = ToolArgs.str(args, "resourceId")
            val appear = ToolArgs.bool(args, "appear") ?: true
            val timeoutMs = (ToolArgs.int(args, "timeoutMs") ?: 10_000).coerceIn(1, 300_000)
            val registry = (android.app.ActivityThread.currentApplication() as AndroidMcpApp).container.registry
            val found = WaitForElement.wait(router, registry, text, desc, resId, appear, timeoutMs)
            val body = buildJsonObject {
                put("found", found.first)
                found.second?.let {
                    put("element", Json.parseToJsonElement(json.encodeToString(UiNode.serializer(), it)))
                }
            }.toString()
            CallToolResult(content = listOf(text(body)))
        },

        ToolDefinition(
            name = "tap",
            description = "点击坐标或元素（elementId 优先于 x/y）",
            operation = Operation.TAP,
            schema = schemaOf(coordsSchema("x 坐标", "y 坐标"), emptyList()),
        ) { router, args ->
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = elementCenter(router, elementId)
                router.tap(center.first, center.second, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.tap(x, y, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "swipe",
            description = "从 (x1,y1) 滑动到 (x2,y2)，durationMs 为时长",
            operation = Operation.SWIPE,
            schema = schemaOf(
                buildJsonObject {
                    put("x1", intProp("起点 x"))
                    put("y1", intProp("起点 y"))
                    put("x2", intProp("终点 x"))
                    put("y2", intProp("终点 y"))
                    put("durationMs", intProp("时长（默认 300）"))
                    put("channel", channelProp)
                },
                listOf("x1", "y1", "x2", "y2"),
            ),
        ) { router, args ->
            router.swipe(
                ToolArgs.int(args, "x1")!!,
                ToolArgs.int(args, "y1")!!,
                ToolArgs.int(args, "x2")!!,
                ToolArgs.int(args, "y2")!!,
                (ToolArgs.int(args, "durationMs") ?: 300).toLong(),
                forced = ToolArgs.channel(args),
            )
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "long_press",
            description = "长按坐标或元素",
            operation = Operation.LONG_PRESS,
            schema = schemaOf(coordsSchema("x 坐标", "y 坐标", buildJsonObject {
                put("durationMs", intProp("长按时长（默认 800）"))
            }), emptyList()),
        ) { router, args ->
            val duration = (ToolArgs.int(args, "durationMs") ?: 800).toLong()
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = elementCenter(router, elementId)
                router.longPress(center.first, center.second, duration, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.longPress(x, y, duration, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "double_tap",
            description = "双击坐标或元素",
            operation = Operation.DOUBLE_TAP,
            schema = schemaOf(coordsSchema("x 坐标", "y 坐标"), emptyList()),
        ) { router, args ->
            val elementId = ToolArgs.long(args, "elementId")
            if (elementId != null) {
                val center = elementCenter(router, elementId)
                router.doubleTap(center.first, center.second, forced = ToolArgs.channel(args))
            } else {
                val x = ToolArgs.int(args, "x") ?: throw IllegalArgumentException("缺少 x 或 elementId")
                val y = ToolArgs.int(args, "y") ?: throw IllegalArgumentException("缺少 y")
                router.doubleTap(x, y, forced = ToolArgs.channel(args))
            }
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "type_text",
            description = "输入文本（a11y 通道支持中文；shizuku 通道仅 ASCII）。未指定 elementId 时输入到当前聚焦输入框",
            operation = Operation.TYPE_TEXT,
            schema = schemaOf(
                buildJsonObject {
                    put("text", strProp("要输入的文本"))
                    put("elementId", intProp("目标元素 ID（可选，默认聚焦输入框）"))
                    put("channel", channelProp)
                },
                listOf("text"),
            ),
        ) { router, args ->
            val text = ToolArgs.str(args, "text") ?: throw IllegalArgumentException("缺少 text")
            router.typeText(text, ToolArgs.long(args, "elementId"), forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(text("""{"ok":true}""")))
        },

        ToolDefinition(
            name = "press_key",
            description = "按键（home/back/enter/tab/menu/recents/app_switch/delete/volume_up/volume_down/power/space/dpad_up/dpad_down/dpad_left/dpad_right）",
            operation = Operation.PRESS_KEY,
            schema = schemaOf(
                buildJsonObject {
                    put("key", strProp("按键名"))
                    put("channel", channelProp)
                },
                listOf("key"),
            ),
        ) { router, args ->
            val keyName = ToolArgs.str(args, "key") ?: throw IllegalArgumentException("缺少 key")
            val keycode = KeyCodes.map[keyName]
                ?: throw IllegalArgumentException("未知按键: $keyName，可选: ${KeyCodes.map.keys.sorted()}")
            val ok = router.pressKey(keycode, forced = ToolArgs.channel(args))
            CallToolResult(content = listOf(text("""{"ok":$ok}""")))
        },

        ToolDefinition(
            name = "get_device_state",
            description = "获取设备状态：机型、系统版本、屏幕、前台应用、通道健康",
            operation = Operation.SNAPSHOT,
            schema = schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            val snap = runCatching { router.snapshot(forced = null) }.getOrNull()
            val body = DeviceStateBuilder.build(snap)
            CallToolResult(content = listOf(text(body)))
        },

        ToolDefinition(
            name = "list_installed_apps",
            description = "列出用户安装的已启用应用包名（Shizuku 专属）",
            operation = Operation.LIST_APPS,
            schema = schemaOf(buildJsonObject { }, emptyList()),
        ) { router, args ->
            val packages = router.listInstalledApps()
            val body = buildJsonObject {
                put("apps", buildJsonArray { packages.forEach { add(it) } })
                put("count", packages.size)
            }.toString()
            CallToolResult(content = listOf(text(body)))
        },
    )

    private fun text(content: String) =
        io.modelcontextprotocol.kotlin.sdk.types.TextContent(text = content)

    private fun image(base64: String) =
        io.modelcontextprotocol.kotlin.sdk.types.ImageContent(
            data = base64,
            mimeType = "image/png",
        )

    private suspend fun elementCenter(router: ChannelRouter, elementId: Long): Pair<Int, Int> {
        val snap = router.snapshot(forced = null)
        val node = snap.root?.let { io.androidmcp.core.a11y.ElementRegistry.findIn(it, elementId) }
            ?: throw IllegalArgumentException("元素 $elementId 不存在（请先 take_snapshot）")
        return node.bounds.centerX() to node.bounds.centerY()
    }
}

object KeyCodes {
    val map: Map<String, Int> = mapOf(
        "home" to android.view.KeyEvent.KEYCODE_HOME,
        "back" to android.view.KeyEvent.KEYCODE_BACK,
        "enter" to android.view.KeyEvent.KEYCODE_ENTER,
        "tab" to android.view.KeyEvent.KEYCODE_TAB,
        "menu" to android.view.KeyEvent.KEYCODE_MENU,
        "recents" to android.view.KeyEvent.KEYCODE_APP_SWITCH,
        "app_switch" to android.view.KeyEvent.KEYCODE_APP_SWITCH,
        "delete" to android.view.KeyEvent.KEYCODE_DEL,
        "volume_up" to android.view.KeyEvent.KEYCODE_VOLUME_UP,
        "volume_down" to android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
        "power" to android.view.KeyEvent.KEYCODE_POWER,
        "space" to android.view.KeyEvent.KEYCODE_SPACE,
        "escape" to android.view.KeyEvent.KEYCODE_ESCAPE,
        "dpad_up" to android.view.KeyEvent.KEYCODE_DPAD_UP,
        "dpad_down" to android.view.KeyEvent.KEYCODE_DPAD_DOWN,
        "dpad_left" to android.view.KeyEvent.KEYCODE_DPAD_LEFT,
        "dpad_right" to android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
    )
}
```

说明：`ToolDefinitions` 引用了 `ScreenshotProcessor`、`WaitForElement`、`DeviceStateBuilder` 三个辅助对象，在 Task 23 中实现。

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.mcp.ToolArgsTest"`
Expected: PASS (4 tests)

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt app/src/test/java/io/androidmcp/core/mcp/ToolArgsTest.kt
git commit -m "feat: MCP tool definitions with schemas and handlers"
```

### Task 23: 辅助处理器（ScreenshotProcessor / WaitForElement / DeviceStateBuilder）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/mcp/ScreenshotProcessor.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/WaitForElement.kt`
- Create: `app/src/main/java/io/androidmcp/core/mcp/DeviceStateBuilder.kt`

- [ ] **Step 1: 实现 ScreenshotProcessor.kt（缩放 + 编号标注）**

```kotlin
package io.androidmcp.core.mcp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.Snapshot
import io.androidmcp.core.model.UiNode
import java.io.ByteArrayOutputStream

object ScreenshotProcessor {

    var lastSize: Pair<Int, Int>? = null
        private set

    fun process(png: ByteArray, snapshot: Snapshot?, annotated: Boolean, scale: Int): ByteArray {
        val source = BitmapFactory.decodeByteArray(png, 0, png.size)
            ?: throw IllegalStateException("截图解码失败")
        val targetW = source.width * scale / 100
        val targetH = source.height * scale / 100
        val bitmap = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        val canvas = Canvas(bitmap)
        if (annotated && snapshot?.root != null) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.RED
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.RED
                textSize = 18f * targetW / source.width
                typeface = Typeface.DEFAULT_BOLD
            }
            val ratio = scale / 100f
            val nodes = mutableListOf<UiNode>()
            collectNodes(snapshot.root!!, nodes)
            nodes.filter { it.clickable || it.text != null || it.contentDesc != null }
                .take(30)
                .forEachIndexed { index, node ->
                    val r = Rect(
                        (node.bounds.left * ratio).toInt(),
                        (node.bounds.top * ratio).toInt(),
                        (node.bounds.right * ratio).toInt(),
                        (node.bounds.bottom * ratio).toInt(),
                    )
                    canvas.drawRect(r, paint)
                    canvas.drawText(index.toString(), r.left.toFloat() + 4, r.top.toFloat() + 24, textPaint)
                }
        }
        lastSize = targetW to targetH
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun collectNodes(root: UiNode, out: MutableList<UiNode>) {
        out.add(root)
        root.children.forEach { collectNodes(it, out) }
    }
}
```

- [ ] **Step 2: 实现 WaitForElement.kt（事件驱动等待）**

```kotlin
package io.androidmcp.core.mcp

import io.androidmcp.core.a11y.ElementRegistry
import io.androidmcp.core.model.UiNode
import io.androidmcp.core.router.ChannelRouter
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

object WaitForElement {

    fun matches(node: UiNode, text: String?, desc: String?, resId: String?): Boolean {
        if (text != null && node.text != text) return false
        if (desc != null && node.contentDesc != desc) return false
        if (resId != null && node.resourceId != resId) return false
        return true
    }

    fun anyMatch(root: UiNode?, text: String?, desc: String?, resId: String?): UiNode? {
        if (root == null) return null
        if (matches(root, text, desc, resId)) return root
        root.children.forEach { child ->
            anyMatch(child, text, desc, resId)?.let { return it }
        }
        return null
    }

    /**
     * 订阅 a11y 事件流等待条件成立。若 a11y 通道不可用（事件流无更新），
     * 退化为轮询 snapshot（500ms 间隔）。
     */
    suspend fun wait(
        router: ChannelRouter,
        registry: ElementRegistry,
        text: String?,
        desc: String?,
        resId: String?,
        appear: Boolean,
        timeoutMs: Long,
    ): Pair<Boolean, UiNode?> {
        val matchesSnapshot: (UiNode?) -> UiNode? = { root ->
            val node = anyMatch(root, text, desc, resId)
            if (appear) node else if (node == null) MARKER else null
        }

        val eventDriven = withTimeoutOrNull(timeoutMs) {
            registry.live
                .filter { it.timestamp > 0 }
                .map { matchesSnapshot(it.root) }
                .filter { it != null }
                .first()
        }
        if (eventDriven != null) {
            return if (appear) true to eventDriven else true to null
        }

        // 事件流超时未命中 → 轮询兜底（双通道均启用时仍有快照变化）
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val snap = runCatching { router.snapshot(forced = null) }.getOrNull()
            val node = snap?.root?.let { matchesSnapshot(it) }
            if (node != null) return if (appear) true to node else true to null
            kotlinx.coroutines.delay(500)
        }
        return false to null
    }
}

/** 内部占位：消失条件命中时表示"元素已消失" */
private val MARKER = io.androidmcp.core.model.UiNode(
    id = Long.MIN_VALUE,
    role = "MARKER",
    bounds = io.androidmcp.core.model.Bounds(0, 0, 0, 0),
)

- [ ] **Step 3: 实现 DeviceStateBuilder.kt**

```kotlin
package io.androidmcp.core.mcp

import android.os.Build
import io.androidmcp.AndroidMcpApp
import io.androidmcp.core.model.Snapshot

object DeviceStateBuilder {
    fun build(snapshot: Snapshot?): String {
        val app = android.app.ActivityThread.currentApplication() as? AndroidMcpApp
        val a11yConnected = app?.container?.a11yController?.connected?.value == true
        val shizukuAlive = app?.container?.shizuku?.pingBinder() == true
        val dm = android.content.res.Resources.getSystem().displayMetrics
        return buildJson {
            put("device", buildJson {
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("brand", Build.BRAND)
                put("androidVersion", Build.VERSION.RELEASE)
                put("sdkInt", Build.VERSION.SDK_INT)
            })
            put("screen", buildJson {
                put("width", dm.widthPixels)
                put("height", dm.heightPixels)
                put("density", dm.density.toDouble())
            })
            put("foreground", buildJson {
                put("package", snapshot?.packageName)
                put("activity", snapshot?.activity)
            })
            put("channels", buildJson {
                put("accessibility", a11yConnected)
                put("shizuku", shizukuAlive)
            })
        }
    }
}

private fun buildJson(block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): String =
    kotlinx.serialization.json.buildJsonObject(block).toString()
```

- [ ] **Step 4: 构建验证 + 全量单测**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: 全部通过
（若 `buildJson` 顶层函数与 ToolDefinitions 内同名 helper 冲突，将 DeviceStateBuilder 的 helper 重命名为 `buildJsonObjectText`。）
（`WaitForElement.wait` 的 registry 参数已在 Task 22 的 wait_for_element handler 中传入，无需再改 ToolDefinitions。）

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/mcp/ScreenshotProcessor.kt app/src/main/java/io/androidmcp/core/mcp/WaitForElement.kt app/src/main/java/io/androidmcp/core/mcp/DeviceStateBuilder.kt app/src/main/java/io/androidmcp/core/mcp/ToolDefinitions.kt
git commit -m "feat: screenshot annotation, event-driven wait, device state builder"
```

### Task 24: McpToolController（动态工具注册 + server 实例）

**Files:**
- Create: `app/src/main/java/io/androidmcp/core/mcp/McpToolController.kt`

- [ ] **Step 1: 实现 McpToolController.kt**

```kotlin
package io.androidmcp.core.mcp

import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.router.ChannelRouter
import io.androidmcp.core.settings.SettingsRepository
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 持有 MCP Server 实例，根据功能矩阵动态注册/注销工具。
 * 矩阵变化时调用 [syncTools]；已注册工具集合由内部 [registeredNames] 跟踪
 * （不依赖 SDK 查询已注册列表的 API）。
 */
class McpToolController(
    private val router: ChannelRouter,
    private val settings: SettingsRepository,
) {

    private val definitions = ToolDefinitions.all()

    val server = Server(
        serverInfo = Implementation(name = "android-mcp", version = "0.1.0"),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = true),
            ),
        ),
    )

    private val registeredNames = mutableSetOf<String>()

    /** 按当前矩阵同步工具列表；幂等 */
    suspend fun syncTools() {
        val desired = definitions.filter { settings.hasAnyChannel(it.operation) }
        val desiredNames = desired.map { it.name }.toSet()

        registeredNames.removeAll { name -> name !in desiredNames }
        val removed = registeredNames.toSet()
        removed.forEach { server.removeTool(it) }
        registeredNames.clear()
        removed.forEach { AppLogger.log("INFO", "Mcp", "tool removed: $it") }

        desired.forEach { def ->
            server.addTool(
                name = def.name,
                description = def.description,
                inputSchema = def.schema,
            ) { request ->
                handle(def, request.arguments)
            }
            registeredNames.add(def.name)
            AppLogger.log("INFO", "Mcp", "tool registered: ${def.name}")
        }
        AppLogger.log("INFO", "Mcp", "tool sync done: ${registeredNames.size} tools")
    }

    private suspend fun handle(def: ToolDefinition, args: JsonObject?): CallToolResult {
        val start = System.currentTimeMillis()
        return try {
            val result = def.execute(router, args)
            AppLogger.log(
                "INFO", "Mcp",
                "${def.name} ok (${System.currentTimeMillis() - start}ms)",
            )
            result
        } catch (e: Exception) {
            AppLogger.log("ERROR", "Mcp", "${def.name} failed: ${e.message}")
            CallToolResult(
                content = listOf(
                    TextContent(
                        text = buildJsonObject {
                            put("error", JsonPrimitive(e.message ?: "unknown"))
                        }.toString(),
                    ),
                ),
                isError = true,
            )
        }
    }
}
```

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 3: 更新 AppContainer（仅添加 toolController；httpServer 在 Task 25 接线）**

```kotlin
val toolController = McpToolController(router, settings)
```

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/mcp/McpToolController.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt
git commit -m "feat: dynamic MCP tool registration from feature matrix"
```

### Task 25: McpHttpServer（Ktor CIO + 鉴权 + CORS + /mcp 端点）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/mcp/McpHttpServer.kt`（Task 10 占位替换）
- Test: `app/src/test/java/io/androidmcp/core/mcp/AuthTest.kt`

- [ ] **Step 1: 写失败测试（鉴权判断纯函数）**

```kotlin
package io.androidmcp.core.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthTest {
    @Test
    fun `authorized accepts matching bearer token`() {
        assertTrue(McpHttpServer.authorized("Bearer abc123", "abc123"))
    }

    @Test
    fun `authorized rejects wrong or missing header`() {
        assertFalse(McpHttpServer.authorized("Bearer wrong", "abc123"))
        assertFalse(McpHttpServer.authorized(null, "abc123"))
        assertFalse(McpHttpServer.authorized("abc123", "abc123"))
    }

    @Test
    fun `authorized rejects empty token config`() {
        assertFalse(McpHttpServer.authorized("Bearer x", ""))
    }
}
```

- [ ] **Step 2: 运行确认失败**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.mcp.AuthTest"`
Expected: FAIL（`McpHttpServer` 未定义）

- [ ] **Step 3: 实现 McpHttpServer.kt（完整）**

```kotlin
package io.androidmcp.core.mcp

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.finish
import io.ktor.server.response.respond
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.androidmcp.core.log.AppLogger
import io.androidmcp.core.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

class McpHttpServer(
    private val toolController: McpToolController,
    private val settings: SettingsRepository,
) {

    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()

    private var engine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    suspend fun start() {
        stop()
        val host = settings.bindHost.first()
        val port = settings.serverPort.first()
        val token = settings.ensureToken()

        toolController.syncTools()

        engine = embeddedServer(CIO, host = host, port = port) {
            intercept(ApplicationCallPipeline.Setup) {
                if (request.path() == "/mcp" &&
                    request.httpMethod != HttpMethod.Options &&
                    !authorized(request.header(HttpHeaders.Authorization), token)
                ) {
                    respond(HttpStatusCode.Unauthorized, """{"error":"unauthorized"}""")
                    finish()
                }
            }
            install(CORS) {
                anyHost()
                allowMethod(HttpMethod.Options)
                allowMethod(HttpMethod.Get)
                allowMethod(HttpMethod.Post)
                allowMethod(HttpMethod.Delete)
                allowNonSimpleContentTypes = true
                allowHeader("Mcp-Session-Id")
                allowHeader("Mcp-Protocol-Version")
                allowHeader(HttpHeaders.Authorization)
                exposeHeader("Mcp-Session-Id")
                exposeHeader("Mcp-Protocol-Version")
            }
            mcpStreamableHttp(
                path = "/mcp",
                enableDnsRebindingProtection = host == "127.0.0.1",
            ) {
                toolController.server
            }
        }
        engine?.start(wait = false)
        _running.value = true
        AppLogger.log("INFO", "Http", "MCP server listening on $host:$port")
    }

    suspend fun stop() {
        engine?.stop(100, 500)
        engine = null
        if (_running.value) {
            _running.value = false
            AppLogger.log("INFO", "Http", "MCP server stopped")
        }
    }

    companion object {
        /** 纯函数便于单测 */
        fun authorized(header: String?, token: String): Boolean =
            token.isNotBlank() && header == "Bearer $token"
    }
}
```

- [ ] **Step 4: 运行确认通过**

Run: `./gradlew :app:testDebugUnitTest --tests "io.androidmcp.core.mcp.AuthTest"`
Expected: PASS (3 tests)

- [ ] **Step 5: 构建验证 + 更新 AppContainer 接线**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

`AppContainer` 用真实实现替换 Task 10 的占位：
```kotlin
val httpServer = McpHttpServer(toolController, settings)
```

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/mcp/McpHttpServer.kt app/src/test/java/io/androidmcp/core/mcp/AuthTest.kt app/src/main/java/io/androidmcp/core/di/AppContainer.kt
git commit -m "feat: ktor CIO MCP HTTP server with bearer auth and CORS"
```

### Task 26: McpServerService（前台服务，生命周期管理）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/core/service/McpServerService.kt`（Task 10 占位替换）

- [ ] **Step 1: 实现 McpServerService.kt（完整）**

```kotlin
package io.androidmcp.core.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import io.androidmcp.AndroidMcpApp
import io.androidmcp.MainActivity
import io.androidmcp.R
import io.androidmcp.core.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

object McpServerLauncher {
    fun start(context: Context) {
        ContextCompat.startForegroundService(
            context,
            Intent(context, McpServerService::class.java),
        )
    }

    fun stop(context: Context) {
        context.stopService(Intent(context, McpServerService::class.java))
    }
}

class McpServerService : Service() {

    companion object {
        private const val CHANNEL_ID = "mcp_server"
        private const val NOTIF_ID = 1
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as AndroidMcpApp
        val server = app.container.httpServer
        val settings = app.container.settings

        scope.launch {
            server.start()
        }

        // 配置变化（host/port/token）→ 自动重启 server
        scope.launch {
            combine(
                settings.bindHost,
                settings.serverPort,
                settings.accessToken,
            ) { host, port, token -> Triple(host, port, token) }
                .collect {
                    if (server.running.value) {
                        AppLogger.log("INFO", "Service", "settings changed, restarting server")
                        server.stop()
                        server.start()
                    }
                }
        }

        // 功能矩阵变化 → 重同步工具列表
        scope.launch {
            settings.featureMatrix.collect {
                if (server.running.value) {
                    AppLogger.log("INFO", "Service", "feature matrix changed, syncing tools")
                    app.container.toolController.syncTools()
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        val app = application as AndroidMcpApp
        scope.launch { app.container.httpServer.stop() }
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildNotification(): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_mcp)
            .setContentTitle("Android MCP")
            .setContentText("MCP server 运行中")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "MCP Server",
            NotificationManager.IMPORTANCE_LOW,
        )
        manager.createNotificationChannel(channel)
    }
}
```

- [ ] **Step 2: 更新 ServerScreen 的"重新生成"按钮为真实逻辑**

在 `ServerScreen` 中，把"重新生成（M6 实现）"按钮的 onClick 改为：
```kotlin
onClick = {
    scope.launch {
        app.settings.setAccessToken(app.settings.generateToken())
        AppLogger.log("INFO", "Server", "token rotated")
    }
}
```
（需要 `rememberCoroutineScope` 与 `AppLogger` import。）

- [ ] **Step 3: 构建验证**

Run: `./gradlew :app:assembleDebug`
Expected: `BUILD SUCCESSFUL`

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/io/androidmcp/core/service/McpServerService.kt app/src/main/java/io/androidmcp/ui/server/ServerScreen.kt
git commit -m "feat: foreground MCP server service with config auto-restart"
```

---

## M7：集成与验证

### Task 27: 启动流程接线（启动基准测试 + token 确保 + 引导完成态）

**Files:**
- Modify: `app/src/main/java/io/androidmcp/AndroidMcpApp.kt`
- Modify: `app/src/main/java/io/androidmcp/core/di/AppContainer.kt`

- [ ] **Step 1: 实现 AndroidMcpApp 启动协程**

```kotlin
package io.androidmcp

import android.app.Application
import io.androidmcp.core.di.AppContainer
import io.androidmcp.core.log.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AndroidMcpApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            try {
                container.settings.ensureToken()
            } catch (e: Exception) {
                AppLogger.log("WARN", "Startup", "ensureToken failed: ${e.message}")
            }
            // 等待双通道就绪（最长 30s），若尚未测过基准则自动测试
            val bothReady = withTimeoutOrNull(30_000) {
                while (!(container.a11yController.connected.value && container.shizuku.pingBinder())) {
                    delay(500)
                }
                true
            }
            if (bothReady == true && container.settings.benchmarkResults.first().isEmpty()) {
                AppLogger.log("INFO", "Startup", "running initial benchmark")
                container.benchmark.run()
            } else if (bothReady != true) {
                AppLogger.log("INFO", "Startup", "channels not ready, skip auto benchmark")
            }
        }
    }
}
```

- [ ] **Step 2: 构建验证**

Run: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
Expected: 全部通过

- [ ] **Step 3: Commit**

```bash
git add app/src/main/java/io/androidmcp/AndroidMcpApp.kt
git commit -m "feat: startup auto-benchmark when both channels ready"
```

### Task 28: 真机/模拟器端到端验证（MCP Inspector + 手工清单）

**Files:** 无代码改动（验证任务）。若发现问题回到对应 Task 修复。

- [ ] **Step 1: 安装与授权**

1. 连接真机（Android 12+），运行 `./gradlew :app:installDebug`
2. 打开 App → 完成引导（开启辅助功能、启动 Shizuku、生成 token）
3. 确认 Device Tab 中两个通道均显示"可用"

- [ ] **Step 2: 启动 MCP Server 并用 Inspector 验证**

1. Server Tab 打开开关，确认"运行中"
2. 电脑与手机同网段（或 `adb reverse tcp:8080 tcp:8080`），浏览器访问 `http://127.0.0.1:8080/mcp`
3. 使用 MCP Inspector（`npx @modelcontextprotocol/inspector`，选择 Remote / Streamable HTTP，URL 填 `http://127.0.0.1:8080/mcp`，在自定义 header 中加 `Authorization: Bearer <token>`）
4. 验证清单（每项记录结果与延迟；注意共 11 个工具）：
   - [ ] `tools/list` 返回 11 个工具
   - [ ] `take_snapshot` 返回嵌套 JSON 树
   - [ ] `take_screenshot` 返回图片 + 元数据
   - [ ] `take_screenshot annotated=true` 出现红色编号框
   - [ ] `tap elementId=<快照中的 id>` 触发目标按钮
   - [ ] `type_text text="hello"` 输入成功
   - [ ] `type_text text="中文"`（channel=accessibility）输入成功
   - [ ] `press_key key=home` 回到桌面
   - [ ] `wait_for_element text=设置` 在打开设置应用后立即返回
   - [ ] `get_device_state` 返回设备信息
   - [ ] `list_installed_apps` 返回用户应用包名列表
   - [ ] 未带 token 调用返回 401
   - [ ] 功能矩阵取消勾选 TAP 两列后，`tools/list` 不再包含 tap

- [ ] **Step 3: 双通道 fallback 验证**

1. 系统设置中关闭辅助功能 → `take_snapshot` 自动走 shizuku（uiautomator），仍返回结果
2. Shizuku 停止 → `take_snapshot` 走 a11y，仍返回结果
3. 两通道都不可用时返回明确错误信息
4. 观察 Logs Tab 中的通道切换记录（WARN level）

- [ ] **Step 4: 基准测试验证**

1. Features Tab 点"重新测试"，确认延迟表刷新
2. 重启 App，确认自动基准在双通道就绪后运行，`preferredChannel` 生效（快照通常 a11y 快于 uiautomator）

- [ ] **Step 5: 中文输入与 Compose/WebView 场景**

1. 在搜索框用 a11y 通道输入中文，确认成功
2. 在 Compose 应用（如系统设置）与 WebView 页面分别取快照，确认至少一个通道可读

- [ ] **Step 6: 问题修复**

每发现一个 bug：写失败单测（如可测）→ 修复 → 全量回归 → 提交。全部完成后 Commit 一个"verification pass"记录（无代码变更则跳过提交）。

---

## 风险与注意（执行时遇到问题先查这里）

1. **material-icons-extended 依赖**：Task 8 若图标缺失，添加 `compose-material-icons` 库并替换对应 import。
2. **kotlin-sdk 版本 API 漂移**：以本计划（0.15.0）为准；若依赖解析失败，去 Maven Central 查最新版本并同步更新 `libs.versions.toml` 与代码中的 `Server`/`mcpStreamableHttp` 调用。
3. **`Server.listTools()` 不存在**：Task 24 已用内部 `registeredNames` 跟踪，不依赖该 API。
4. **uiautomator dump 在 Android 15+ 权限收紧**：真机验证时若失败，检查错误输出；必要时在 `runShell` 命令前加 `export PATH=/system/bin:$PATH`。
5. **CIO 引擎在部分机型线程池问题**：`embeddedServer(CIO)` 默认工作线程数=CPU 核数，若异常可加 `configure = { workerGroupSize = 4 }`。
6. **a11y `takeScreenshot` 回调线程**：回调在专用 executor，已用 `CountDownLatch` 同步。
7. **后台启动限制**：`McpServerService.start()` 必须由前台 Activity（用户点击开关）触发，否则 Android 12+ 会抛 `ForegroundServiceStartNotAllowedException`。
8. **POST_NOTIFICATIONS**：Android 13+ 未授权时通知不显示，不影响 server 功能。
