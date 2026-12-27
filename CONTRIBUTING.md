# 贡献指南

## 反馈问题或建议功能

1. 在 [GitHub Issues](https://github.com/ZTJun/android-mcp/issues) 搜索是否已有相同反馈。
2. 报告问题时，选择「报告问题」。填写应用版本、设备型号和 Android 版本。列出复现步骤、预期结果和实际结果。
3. 建议功能时，选择「建议功能」。说明使用场景、当前限制和期望的行为。

> ⚠️ 警告：不要在公开问题或提交的改动中披露安全漏洞或敏感内容。公开后，其他人可能复制这些信息。请按 [安全政策](SECURITY.md) 报告安全漏洞。分享日志、快照或截图前，删除令牌、密码、私钥和个人信息。

## 构建与验证

使用 JDK 17 和 Android SDK Platform 35。在仓库根目录运行：

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

在设备或模拟器上安装通用调试 APK：

```bash
adb install app/build/outputs/apk/debug/app-universal-debug.apk
```

新增纯逻辑时，补充 JVM 单元测试。改动设备交互行为时，在模拟器或真机上验证。项目约定见 [AGENTS.md](AGENTS.md)。

## 提交改动

提交信息使用 `类型: 简述` 格式，例如 `docs: 更新安装说明`。在 GitHub 的 `Pull requests` 页面提交改动。说明改动原因、验证环境和结果。若有相关问题，请附链接。

## 贡献许可

请在提交贡献时明确确认：你有权将本次原创贡献按 [NCRL-1.0](LICENSE) 授权给所有接收者。第三方材料请单独列明来源和许可。
