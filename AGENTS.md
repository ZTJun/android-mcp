# Android MCP 协作指南

Android MCP 是在 Android 设备上运行的 MCP 服务。项目使用 Kotlin、Jetpack Compose、Ktor 和官方 MCP Kotlin SDK。应用最低支持 Android 12（API 31）。

## 工作入口

- 构建、验证和提交要求见[贡献指南](CONTRIBUTING.md)。安装和客户端接入见[中文 README](README.zh-CN.md)。
- 改动前阅读对应的[架构说明](docs/ARCHITECTURE.md)、[权限说明](docs/PERMISSIONS.md)和[工具文档](docs/tools/)。历史设计和计划不代表当前行为。
- 修改界面前读 [UI 规范](docs/UI-GUIDELINES.md)。写文档前读[写作规范](docs/WRITING-GUIDELINES.md)，使用第 5 节术语表。简体中文为准，先改中文再同步英文 README，保留英文版顶部说明和中文链接。委派文档任务时附上第 8 节要求。
- 发布前读[发行规范](docs/RELEASE.md)。只在 `app/build.gradle.kts` 修改版本号。不要提交密钥、令牌、本机配置、设备数据或构建产物。安全问题按[安全报告](SECURITY.md)处理。

## 构建与验证

使用 JDK 17、Android SDK Platform 35 和仓库中的 Gradle Wrapper。修改构建配置或 `gradle/libs.versions.toml` 后，先执行 `./gradlew clean`。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

- 纯逻辑测试放在 `app/src/test/`，使用 JUnit 断言，不用可能被禁用的 Kotlin `assert()`。
- Android 框架交互用模拟器或真机验证，不引入 Robolectric。设备操作优先通过 MCP 客户端验证。记录系统版本、通道、授权状态及结果，不记录敏感内容。
- 调试版和发行版均生成两个按 ABI 拆分的 APK 和一个通用 APK。不要用调试版覆盖已签名的发行版。
- 发布版启用 R8。新增反射依赖时检查 `app/proguard-rules.pro`，验证压缩后的 APK。lint 兼容性豁免和恢复条件见 `app/build.gradle.kts`。

## 请求链路与技术约定

`AndroidMcpApp` 持有 `AppContainer`。`McpServerService` 管理前台服务。`McpHttpServer` 接收请求，`McpToolController` 调用工具定义。需要设备通道的操作由 `ChannelRouter` 分派给无障碍服务或 Shizuku。

### 路由与设备操作

- 基准首选通道必须已在功能矩阵启用。显式指定已启用的通道时，失败直接返回。`pressKey` 返回 `false` 也算失败。自动基准只执行只读操作，串行测量。
- 捕获通用异常前重新抛出 `CancellationException`。等待操作共享一个截止时间，不能在事件等待后再消耗一整段轮询超时。
- 无障碍事件回调只做常数时间的记账。通过 `EventGate`、`BuildDebouncer` 和后台单线程构建快照。保留快照树龄检查。节点 ID 和查找路径必须与 `ElementRegistry`、`TreeBuilder` 一致，不比较节点对象身份。
- 保留无障碍截图节流。硬件位图先复制为软件位图，再压缩或绘制。位图处理不占用主线程。
- `ShizukuManager` 复用持久 shell，通过标记协议和锁串行执行。逐条创建进程会累积 Binder 引用。远程进程等待用独立线程和超时，不用 `Process.waitFor(timeout, unit)`。
- 文件路径规范化后必须仍在 `/sdcard/`、`/storage/emulated/0/` 或 `/data/local/tmp/` 内。复用 `PathGuard` 和既有 shell 参数校验、转义逻辑。不要将用户输入直接拼入命令。
- Android 行为以 AOSP、官方文档和设备实测为准。区分命令可用与实际有数据，注明验证的系统版本。

### 服务、会话与隐私

- 令牌使用 `SecureRandom` 生成。默认仅在本机监听，调试模式默认关闭。只有调试模式和对应端点选项同时启用时才允许免令牌。向用户说明扩大监听范围的风险。
- `Authorization` 头适用于两种引擎，查询参数令牌只允许用于 TLS。Ktor 通过提交响应结束未授权请求，验证拒绝请求不会触发工具。
- 局域网 TLS 使用打包的 Conscrypt、软件私钥和受随机口令保护的 PKCS12。不要全局注册 Bouncy Castle。配置 `sslConnector` 前清除默认明文连接器。兼容性背景见 [TLS 调试记录](docs/android-tls-debugging-journey.md)。
- 令牌变化热更新。引擎或进程重启会使旧会话失效。客户端收到 `Session not found` 后重新初始化，兼容 SSE 和 JSON 响应。只对超限的新会话返回 HTTP 429，连接断开后释放计数。
- 通知内容、应用名和回复文本不得写入日志。通知监听服务与 Shizuku 查询结果按键合并，通知交互要求通知使用权。日志文件使用追加模式。
- 前台服务只注册一次配置收集器，避免首值触发重复启动。销毁服务时用独立作用域停止引擎。主进程通过 Intent 传递日志服务配置，运行中的 `:log` 进程不能用陈旧的 DataStore 快照覆盖配置。

### Compose 与状态

- DataStore 派生流在缓存前去重。`StateFlow` 使用 `collectAsState()` 或 `collectAsStateWithLifecycle()` 读取当前值。普通 `Flow` 才需要显式初值。
- 图标统一经 `McpIcons` 引用。长列表使用唯一稳定键。适合合并的列表项使用 `semantics(mergeDescendants = true)`，避免无障碍查询反复触发布局。
- 周期刷新使用 `UiTicker`，页面不可见时注销订阅。`WatchDog` 只评估活跃订阅者，排除自身。自动重启默认关闭。

## 版本约束

以 `gradle/libs.versions.toml`、构建脚本和 Wrapper 配置为准。升级时先验证以下约束：

| 组件 | 约束 |
|---|---|
| Kotlin、Ktor、MCP SDK | Kotlin 编译器须兼容 Ktor 引入的标准库。验证 `mcpStreamableHttp` 和动态工具注册接口。 |
| Shizuku API 13.1.0 | 持久 shell 依赖 `newProcess`，后续版本已移除。区分客户端 API 和设备端服务版本。 |
| AGP、Gradle、R8 | AGP 8.7.3 配套 Gradle 8.10.2。根脚本覆盖 R8 以解析 Kotlin 2.4 元数据。升级 AGP 时先验证内置 R8 是否可替代覆盖版本。 |
| Conscrypt、Bouncy Castle | 验证 Android 上的 Netty TLS 握手和证书生成，不能只验证桌面 JVM。 |
| Compose、Material 3 | 版本基线及组件替代规则见 UI 规范。检查列表滚动、无障碍和页面重入时的状态。 |
