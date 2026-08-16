plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

// 覆盖 AGP 8.7.3 内置 R8（8.5）：其无法解析 Kotlin 2.4 metadata（1786 条警告 +
// 慢速路径，CI 上构建卡死）。R8 8.9 支持 Kotlin 2.4；与 AGP 8.7 兼容（社区通行组合）。
// 升级 AGP 时需同步移除本覆盖（版本表约束见 AGENTS.md）
buildscript {
    dependencies {
        classpath("com.android.tools:r8:9.4.14")
    }
}
