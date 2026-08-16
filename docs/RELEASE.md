# 打包与发行规范

> 本文规定 Android MCP 的版本号、签名密钥与 GitHub Releases 发布流程。
> 面向维护者，中文。配合 `.github/workflows/` 下的 CI 与 Release 流水线使用。

## 1. 版本规范

- `versionName` 用语义化版本。预发布后缀：`-beta.N`（N 从 1 递增）。
  例如 `0.1.0-beta.1`、`0.1.0-beta.2`、稳定版 `0.1.0`。
- `versionCode` 每次发布（含预发布）递增 1。首个 Beta 从 1 开始。
- Git tag 格式 `vX.Y.Z` 或 `vX.Y.Z-beta.N`，与 `versionName` 完全一致。
  打 tag 会触发 Release 流水线。
- 版本号只允许在 `app/build.gradle.kts` 的 `defaultConfig` 中修改。
  发布前确认 `README` 与 App 内版本信息（如有）与之一致。

## 2. 签名密钥

### 2.1 密钥体系

| 阶段 | 密钥 | 用途 |
|---|---|---|
| Beta | Beta keystore（RSA-2048） | 预发布 APK 签名。升级安装要求签名一致 |
| 正式版 | 正式发布 keystore | 稳定渠道签名。发行前按 2.3 迁移 |

### 2.2 Beta 密钥管理

- 生成：`keytool -genkeypair -keystore <文件> -alias android-mcp-beta -keyalg RSA -keysize 2048 -validity 10950`
- 存储：
  - 密钥文件与密码只保存在本地 `.agents/keystore/` 与 `.agents/AGENTS.md`（均已 gitignore）；
  - GitHub Secrets 四个：`BETA_KEYSTORE_BASE64`（文件 base64）、`BETA_KEYSTORE_PASSWORD`、
    `BETA_KEY_ALIAS`、`BETA_KEY_PASSWORD`。
- 铁律：密钥文件、密码、base64 串**绝不进入任何 tracked 文件**。
- 丢失预案：密钥与密码本地备份是唯一恢复途径。若全部丢失，需换新密钥并
  重发（已装用户需卸载重装，新指纹重新信任）。

### 2.3 正式版迁移

- 生成正式 keystore（别名建议 `android-mcp-release`），按 2.2 同样方式保存。
- `app/build.gradle.kts` 的 `signingConfigs` 环境变量名换为正式版对应 Secrets。
- 换钥意味着签名变化：已装 Beta 的用户**无法覆盖升级**，需卸载重装。
  Release 说明中必须明示。
- 正式密钥一旦启用，**永不再更换**（除非走 Google Play 的换钥流程，本项目暂不适用）。

## 3. 发布流程

1. 修改 `versionName` 与 `versionCode`（1 中规则）。
2. 本地验证：`./gradlew :app:testDebugUnitTest`、`./gradlew :app:assembleDebug`。
   提交前必检清单逐项过（中性扫描、无密钥入 tracked 文件）。
3. 提交版本改动并 push（`main` 与 `dev/v1` 同步）。
4. 打 tag 并推送：`git tag v0.1.0-beta.1 && git push origin v0.1.0-beta.1`。
5. Release 流水线自动执行：单测、签名构建、校验和、创建 GitHub Release 并上传
   两个资产（APK 与 SHA-256 校验和文件）。Release 说明由 commit 历史自动生成。
6. 人工验收：Release 页面资产齐全；校验和与本地一致（`shasum -a 256`）；
   模拟器或真机安装冒烟（覆盖升级路径验证签名一致性）。
7. 验收通过后在 Release 页面编辑说明（补充已知限制与换钥提示，如有）。

## 4. 产物与校验

- Release 资产固定为四个：
  - `android-mcp-v<tag>-arm64.apk`（真机，仅 arm64-v8a）
  - `android-mcp-v<tag>-x86_64.apk`（模拟器，仅 x86_64）
  - `android-mcp-v<tag>-universal.apk`（全 ABI 一体包，兼容旧设备与特殊场景）
  - `android-mcp-v<tag>.sha256`（上述三个 APK 的汇总校验和文件）
- 校验命令：下载 APK 后执行 `shasum -a 256 android-mcp-v<tag>-<flavor>.apk`，
  与汇总 `.sha256` 文件对应行比对。校验和用于验证**下载完整性**，不是构建
  可复现性（签名 APK 含签名时间戳，两次构建的字节不同属正常）。
- 安装选择：真机默认 arm64 包；模拟器 x86_64 包；不确定 ABI 时用 universal。

## 5. 包体策略（R8 与 ABI 拆分）

- release 构建启用 R8（`isMinifyEnabled=true` + `isShrinkResources=true`），
  keep 规则在 `app/proguard-rules.pro`。**新增依赖时评估其反射面**：涉及反射或
  序列化的库（Netty/Ktor/Conscrypt/MCP SDK 等）必须在规则文件中补充 keep，
  否则裁剪后运行时崩溃。每次开启 R8 相关改动后必须做模拟器冒烟（plain MCP +
  TLS 握手 + 代表性工具）。
- ABI 拆分在 `app/build.gradle.kts` 的 `splits.abi`：独立包仅 arm64-v8a 与
  x86_64，另产出 universal 全 ABI 包。新增 native 依赖时确认其 so 的 ABI 面
  与 splits 配置一致。
- R8 构建时的 kotlin metadata 解析警告属已知无害现象（AGP 8.7 的 R8 版本低于
  Kotlin 2.4 发布时间），不影响产物。

## 6. 失败与回滚

- 流水线失败：进入 Actions 页查看日志。常见原因：SDK 组件缺失、Secrets 缺失、
  gradle 依赖下载超时。修复后重新推送 tag（先删除旧 tag：
  `git push origin :refs/tags/v0.1.0-beta.1`，本地 `git tag -d` 后重打）。
- 已发布但发现问题的版本：删除 GitHub Release 与 tag（同上），不修改已发布的
  APK。下一个修复版本号按规则递增。
- 紧急回滚不涉及代码：保留发布，在 Release 说明中标注问题即可。
