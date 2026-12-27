# 打包与发行规范

本文面向维护者，说明 Android MCP 的版本号、签名密钥和 GitHub 发布流程。

发布前运行 `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`，确认没有解析失败的依赖。按实际版本更新 [NOTICE](../NOTICE)。另行核对传递依赖、原生库和上游署名要求，检查分发的 APK 是否随附所需许可文本。将根目录下的 `LICENSE`、`LICENSE-APACHE-2.0` 和 `NOTICE` 同步到 `app/src/main/assets/licenses/`，核对 APK 中的副本，并按 NCRL 第 2 节提供对应源码。
流水线配置见 [`.github/workflows/release.yml`](../.github/workflows/release.yml)。
版本变更见[版本记录](../CHANGELOG.md)。

## 1. 版本规范

- `versionName` 使用语义化版本。Beta 版使用 `-beta.N` 后缀，`N` 从 1 递增。
  例如 `0.1.0-beta.2`。稳定版示例为 `0.1.0`。
- 每次发布将 `versionCode` 递增 1，包括预发布。首个 Beta 版的 `versionCode` 为 1。
- Git 标签为 `v` 加完整的 `versionName`，例如 `v0.1.0-beta.2`。
  推送匹配 `v*` 的标签会触发发布流水线。
- 只在 `app/build.gradle.kts` 的 `defaultConfig` 中修改版本号。

## 2. 签名密钥

### 2.1 密钥体系

| 阶段 | 密钥库 | 用途 |
|---|---|---|
| Beta | Beta 密钥库（RSA-2048） | 为预发布 APK 签名。同一升级路径使用同一签名密钥 |
| 正式版 | 正式发布密钥库 | 为稳定版 APK 签名。首次发布稳定版前按第 2.3 节迁移 |

### 2.2 Beta 密钥管理

在仓库跟踪区之外保管密钥库文件和密码，并保留安全备份。
在 GitHub Secrets 中配置下列四项：

- `BETA_KEYSTORE_BASE64`：经 Base64 编码的密钥库文件。
- `BETA_KEYSTORE_PASSWORD`：密钥库密码。
- `BETA_KEY_ALIAS`：密钥别名。
- `BETA_KEY_PASSWORD`：密钥密码。

> ⚠️ 警告：不要将密钥库文件、密码或密钥库的 Base64 编码值写入受 Git 跟踪的文件或日志。泄露的签名密钥可被用于签署冒充原应用的 APK。

流水线将密钥库文件解码到构建环境，并通过 `BETA_KEYSTORE_PATH` 等环境变量配置签名。
本地构建缺少密钥库路径或密码时，发布版构建不会使用 Beta 密钥签名。
不要用调试包验证 Beta 版的覆盖升级。

如果签名密钥无法恢复，不要用新密钥替换已发布的 APK。按第 2.3 节说明换钥影响。

### 2.3 正式版迁移

当前流水线对所有匹配 `v*` 的标签使用 Beta 密钥。去掉 `-beta.N` 不会切换签名密钥。

1. 创建正式发布密钥库。按第 2.2 节的要求保管文件、密码和备份。
2. 同步调整发布流水线的 GitHub Secrets 和 `app/build.gradle.kts` 的签名配置。
3. 在发布说明中注明签名变化和升级限制。

> ⚠️ 警告：用不同密钥签名的正式版不能覆盖安装到已有 Beta 版。用户须先卸载 Beta 版，卸载会清除应用数据。重装后，客户端须核对并重新信任设备自签证书的指纹。

首次正式发布后，为后续稳定版保留同一签名密钥。

## 3. 发布流程

1. 按第 1 节修改 `versionName` 和 `versionCode`。在 `CHANGELOG.md` 记录本次变更。
   如果 README 或应用界面显示版本号，核对其值。
2. 运行 `./gradlew :app:testDebugUnitTest` 和 `./gradlew :app:assembleDebug`。
   提交前检查改动，确认没有密钥或本机专属信息。
3. 提交改动并推送。确认待发布提交无误。
4. 在该提交上创建并推送标签。使用与本次版本对应且未使用的标签。以下为命令示例：

   ```sh
   tag=v0.1.0-beta.3
   git tag "$tag" && git push origin "$tag"
   ```

5. 在 GitHub Actions 中检查发布任务。流水线运行单元测试和签名构建，生成 SHA-256
   校验和文件，然后创建 GitHub 发布并上传第 4 节列出的四个资产。
   流水线自动生成发布说明，将含 `beta` 的标签标为预发布。
6. 从发布页面下载资产。按第 4 节检查文件和签名。
   在真机或模拟器上验证安装、启动和代表性操作。对于承诺支持的升级路径，
   先安装上一版签名 APK，再覆盖安装本版。
7. 在发布说明中补充已知限制和换钥影响（如适用）。

## 4. 产物与校验

### 4.1 资产清单

下列文件名中的 `<tag>` 是包含 `v` 前缀的完整 Git 标签。GitHub 自动提供的源代码压缩包
不计入流水线上传的资产。

| 版本 | 上传资产 |
|---|---|
| `v0.1.0-beta.1`（历史格式，2 个） | `android-mcp-<tag>.apk`、`android-mcp-<tag>.apk.sha256` |
| 自 `v0.1.0-beta.2` 起（当前格式，4 个） | `android-mcp-<tag>-arm64.apk`、`android-mcp-<tag>-x86_64.apk`、`android-mcp-<tag>-universal.apk`、`android-mcp-<tag>.sha256` |

按设备的 ABI 选择 APK。`arm64` 包适用于 `arm64-v8a` 设备。`x86_64` 包适用于
`x86_64` 设备和模拟器。`universal` 包包含构建所打包的 ABI，不改变最低 Android 版本要求。

### 4.2 校验和与签名

在同一目录中保留从同一个发布页面下载的 APK 和对应的校验和文件。下载了文件中列出的
全部 APK 时，运行对应的校验命令。以下示例分别适用于历史格式和当前格式：

```sh
shasum -a 256 -c android-mcp-v0.1.0-beta.1.apk.sha256
shasum -a 256 -c android-mcp-v0.1.0-beta.2.sha256
```

如果只下载了一个拆分 APK，计算该文件的校验和，再与汇总文件中同名条目比对。例如：

```sh
shasum -a 256 android-mcp-v0.1.0-beta.2-arm64.apk
```

校验和用于检查下载的文件是否与发布的校验和一致，不证明构建可复现，也不能代替签名校验。

用 Android SDK Build Tools 中的 `apksigner` 验证每个 APK 的签名并查看签名证书。例如：

```sh
apksigner verify --print-certs android-mcp-v0.1.0-beta.2-arm64.apk
```

对同一版本的每个 APK，核对签名证书的 SHA-256 指纹是否与可信的预期值一致。
验证 Beta 版覆盖升级时，与可信的上一版 Beta APK 的签名证书指纹比对。
APK 签名证书指纹不是应用为局域网服务显示的自签证书指纹。

## 5. 包体策略（R8 与 ABI 拆分）

- 发布版构建启用 R8：配置 `isMinifyEnabled = true` 和 `isShrinkResources = true`。
  为依赖反射或序列化的代码在 `app/proguard-rules.pro` 中补充必要的保留规则。
  修改 R8 配置后，在模拟器上验证明文 MCP 连接、TLS 握手和代表性工具。
- `app/build.gradle.kts` 的 `splits.abi` 配置为 `arm64-v8a` 和 `x86_64` 生成独立包，
  并生成 `universal` 包。新增原生依赖时，核对 `.so` 文件是否覆盖目标 ABI。
- 根目录的 `build.gradle.kts` 将 R8 覆盖为 `9.4.14`，以解析 Kotlin 2.4 元数据。
  升级 Android Gradle Plugin 时，先核对其内置 R8 版本。版本锁定原因见
  [项目说明](../AGENTS.md)。

## 6. 失败与回滚

- 流水线失败时，打开 GitHub Actions 日志，检查 SDK 组件、GitHub Secrets 和
  Gradle 依赖下载错误。如果标签对应的提交不变，修复环境后重新运行失败的任务。
- 如果已发布版本存在问题，在发布说明中注明问题和受影响的版本。不要替换同一标签下
  已发布的 APK。修复后按第 1 节递增版本号，使用新标签发布。
