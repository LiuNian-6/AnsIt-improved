# AGENTS.md

AnsIt：Android AI 答题助手（Root + LSPosed），对目标应用零注入。本仓库是 [AntiOblivionis/AnsIt](https://github.com/AntiOblivionis/AnsIt) 的改进版。

## 构建与测试

- JDK 20（Zulu）、Android SDK 35、Gradle wrapper 9.8.2
- 测试：`./gradlew app:testDebugUnitTest`，必须保持全绿（222 项）。勿跑 `testReleaseUnitTest`（`ui-test-manifest` 仅 debug 实现，release 变体 UI 测试必挂）
- 本地 Release 构建：`ANDROID_RELEASE_SIGNING_PROPERTIES=<signing.properties 路径> ./gradlew app:assembleRelease`

## 架构要点

- Kotlin + Java 混合，Jetpack Compose，MVVM；LSPosed API 82（compileOnly）
- 多进程：App + Root 服务（app_process 启动 `RootMain`）+ SystemUI 状态栏 Hook
- 答案浮层是 Root 侧 SurfaceControl（`SKIP_SCREENSHOT` / `setFlags(0x40)`），由 `AnswerPainter` 绘制
- 通信：LocalSocket（`dev.ansit.control`、`com.antioblivionis.ansit.hook`）与 `ansit://` URI
- 联网搜索默认腾讯元宝（WSA SearchPro），可切 DeepSeek（`SearchConfig.engine`）
- 截图编码 `ImageEncoder`：PNG / WebP 无损 / JPEG 95，2048px 降采样（考试截图场景 PNG 最优）
- 错误分类 `AnsItError`；答案历史 `AnswerHistory`（AES-GCM，100 条上限 / 30 天自动清理）

## 红线（勿动）

1. 只对触发、抓屏、显示三步不留信号负责：不注入目标应用、截图不落盘、浮层不入捕获
2. root / LSPosed 环境隐藏交给 Shamiko 或内核层，本项目不做
3. 保持 LSPosed API 82，不迁移 libxposed（仅观察项）
4. 截图只发往用户自填的模型接口，项目不中转、不收集
5. README 保持极简；新功能以测试覆盖为准

## 发布

1. 升 `app/build.gradle` 的 versionCode / versionName，提交到 `main`
2. 打 tag（`Beta*` 或 `v*`）并推送，即触发 `.github/workflows/release.yml`：
   从 Secrets 还原签名 → `assembleRelease` → 校验签名指纹与 `signing/release-certificate.sha256` 一致 → 发布 GitHub Release（APK + `.sha256`）
3. 覆盖同名版本：先删远端 tag，再在新提交重打重推（已存在的 tag 不会触发 workflow）；workflow 内按 tag 用 API 精确查询 Release
4. 发布结果以 Release 元数据确认即可，不必下载 APK 复验

## 密钥

- CI Secrets：`ANDROID_KEYSTORE_B64`、`ANDROID_STORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`
- 私钥与 GitHub token 不入库；本地备份在仓库外的 `.secrets/` 目录，换机需重新配置
