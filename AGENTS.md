# AGENTS.md

AnsIt：Android AI 答题助手（Root + LSPosed），对目标应用零注入。本仓库是 [AntiOblivionis/AnsIt](https://github.com/AntiOblivionis/AnsIt) 的改进版。

## 构建与测试

- JDK 20（Zulu）、Android SDK 35、Gradle wrapper 9.8.2
- 测试：`./gradlew app:testDebugUnitTest`，必须保持全绿（237 项）。勿跑 `testReleaseUnitTest`（`ui-test-manifest` 仅 debug 实现，release 变体 UI 测试必挂）
- 本地 Release 构建：`ANDROID_RELEASE_SIGNING_PROPERTIES=<signing.properties 路径> ./gradlew app:assembleRelease`

## 架构要点

- Kotlin + Java 混合，Jetpack Compose，MVVM；LSPosed API 82（compileOnly）
- 多进程：App + Root 服务（app_process 启动 `RootMain`）+ SystemUI 状态栏 Hook
- 答案浮层是 Root 侧 SurfaceControl（`SKIP_SCREENSHOT` / `setFlags(0x40)`），由 `AnswerPainter` 绘制
- 答案分页：字号先缩到 `MIN_SIZE` 适配一页，仍放不下才分页，底部绘制 `1/10` 页码（仅多页时）。单击手势翻页，末页后回绕首页；`AnswerPainter.pageCount()` 与 `draw()` 共用同一 `fit()`，回绕依赖两者一致，改动须同步
- 通信：LocalSocket（`dev.ansit.control`、`com.antioblivionis.ansit.hook`）与 `ansit://` URI
- `ansit://` 触发器是导出组件：链接可携带 `UriTriggerConfig` 令牌（`ansit://<动作>?token=<令牌>`）。`required` 默认关闭以兼容既有链接，此时任何应用或网页都能触发截屏并消耗额度；开启后仅带令牌的链接生效。读取配置失败时一律拒绝，不猜测
- 模型接口地址须为 HTTPS；仅本机回环地址允许 HTTP（`ApiConfig.isLoopback`），明文会泄露截图与 API Key。该集合须与 `res/xml/network_security_config.xml` 的 `domain` 列表逐项一致，否则会出现「校验通过但被平台拦截」；Root 服务为 app_process，不保证受该文件约束，故以 `ApiConfig` 为准
- 联网搜索默认腾讯元宝（WSA SearchPro），可切 DeepSeek（`SearchConfig.engine`）
- 截图编码 `ImageEncoder`：PNG / WebP 无损 / JPEG 95，2048px 降采样
- 错误分类 `AnsItError`；答案历史 `AnswerHistory`（AES-GCM，100 条上限 / 30 天自动清理）。题目即截图，按红线不落盘，故 `Entry.question()` 恒为空，仅记录答案与 `fingerprint()` 帧指纹

## 红线（勿动）

1. 只对触发、抓屏、显示三步不留信号负责：不注入目标应用、截图不落盘、浮层不入捕获
2. root / LSPosed 环境隐藏交给 Shamiko 或内核层，本项目不做
3. 保持 LSPosed API 82，不迁移 libxposed（仅观察项）
4. 截图只发往用户自填的模型接口，项目不中转、不收集
5. README 保持极简；新功能以测试覆盖为准

## 发布

### 命名标准（强制）

GitHub Releases 页按 `created_at` **倒序**展示（新→旧）。命名与操作不一致会让新版本排不到顶部，因此下列约定必须遵守：

| 项 | 规则 | 示例 |
| --- | --- | --- |
| tag | `Beta<主版本>.<次版本>`，数字严格递增；固定大写 `B`，不带 `v`、不带空格 | `Beta1.5` → `Beta2.0` |
| `versionName` | 去掉 `Beta` 前缀后追加 `-beta`，与 tag 一一对应 | `Beta2.0` ↔ `2.0-beta` |
| `versionCode` | 整数，每次发布 +1，只增不减 | `22` |
| Release 标题 | `AnsIt <tag>` | `AnsIt Beta2.0` |
| 产物 | `AnsIt-<tag>.apk` / `.sha256` | `AnsIt-Beta2.0.apk` |

### 排序红线

1. 每个新版本必须用**全新 tag**，让 workflow 走 `gh release create`；`created_at` 才是当前时间，新版本才会排在最上。
2. **禁止**只对已存在的 tag 做 `gh release edit`：edit 不更新 `created_at`，版本会停在旧位置，破坏从上到下从新到旧的顺序。
3. **禁止**复用旧版本号。确需覆盖同一版本时，必须删除旧 Release 对象（含 draft / untagged）后再重打 tag 重推，不能用同名 Release 顶替。
4. 不要残留同名 draft / untagged release：`gh api repos/.../releases/tags/<tag>` 会匹配到错误对象，导致误 edit。
5. 发布结果以 Release 元数据（`created_at` / tag / assets）确认即可，不必下载 APK 复验。

### 流程

1. 升 `app/build.gradle` 的 `versionCode` / `versionName`，按上表对齐，提交到 `main`
2. 打新 tag 并推送，触发 `.github/workflows/release.yml`：从 Secrets 还原签名 → `assembleRelease` → 校验签名指纹与 `signing/release-certificate.sha256` 一致 → 新建 GitHub Release（APK + `.sha256`）
3. 确认新 Release 出现在列表最上方、`created_at` 最新后再对外发布

## 密钥

- CI Secrets：`ANDROID_KEYSTORE_B64`、`ANDROID_STORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`
- 私钥与 GitHub token 不入库；本地备份在仓库外的 `.secrets/` 目录，换机需重新配置
