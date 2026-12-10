# AnsIt（改进版）

长按状态栏，让 AI 识屏答题，把答案直接画在屏幕上。

这是 [AntiOblivionis/AnsIt](https://github.com/AntiOblivionis/AnsIt) 的改进分支，保留原项目「不注入目标应用、不落盘截图、答案不入系统截图」的反检测设计，专注显示体验、稳定性与易用性。

## 改进特性

- 文字描边（可开关），白底截图也清晰
- 长答案可滚动、收起、复制，不再截断
- 统一错误分类与中文提示
- 图像编码可选（PNG / WebP 无损 / JPEG），2048px 降采样
- 答案历史（AES-GCM 加密、自动清理）、纯文本 / Markdown 导出
- 联网搜索：默认腾讯元宝搜索，可切换 DeepSeek
- 快捷答题模板、分区 UI、网络自动重试

## 环境要求

- Android 12+，已 Root，LSPosed 可用
- 支持图片输入的 OpenAI 兼容模型接口与 API Key

## 安装

1. 下载 [Beta 2.0 APK](https://github.com/LiuNian-6/AnsIt-improved/releases/tag/Beta2.0) 并安装。
2. 授予 Root 权限；在 LSPosed 中启用模块，作用域仅勾选「系统界面」。
3. 重启 SystemUI。在「模型配置」填写接口地址、API Key、模型名，检测并保存。
4. 点击「开始」，服务就绪后即可使用。

本分支使用独立签名，无法直接覆盖安装原版。

## 使用

- **长按状态栏电池附近**：开始 / 退出连续答题
- **单击电池**：收起 / 展开当前答案
- **双击电池**：下一题（默认保留上下文）
- **三击电池**：下一题并清空上下文（设置中可交换双击 / 三击的上下文行为）
- **URI**：`ansit://trigger`、`ansit://next`、`ansit://next-context`、`ansit://copy`、`ansit://toggle-expand`、`ansit://scroll-up`、`ansit://scroll-down`

URI 链接可附带本机令牌，形如 `ansit://trigger?token=<令牌>`。令牌在应用「历史记录与快捷操作」中查看。

默认不要求令牌，不带令牌的旧链接可继续使用；但这意味着**任何应用或网页都能触发截屏并消耗你的模型额度**。在该对话框打开「要求链接携带本机令牌」后，只有带令牌的链接会被执行，此前配置的旧链接需要补上令牌。令牌仅供本机自动化工具使用，泄露后任何持有者都能触发截屏。

## 说明

截图直接发往你填写的模型接口，本项目不中转；API Key 保存在应用私有目录。接口地址须为 HTTPS；本机回环地址（`localhost`、`127.0.0.1`、`[::1]`）可用 HTTP，例如本地自建服务 `http://127.0.0.1:8790/v1`。其余地址使用明文 HTTP 会被拒绝，因为截图与 API Key 会随之明文外发；局域网地址（如 `http://192.168.1.10:11434`）同样不受支持。启用搜索时，仅发送搜索关键词到所选搜索服务（腾讯元宝搜索或 DeepSeek），不上传截图。答案历史加密保存在应用私有目录，最多 100 条、保留 30 天，应用内不提供浏览或导出。AI 答案可能出错，重要结果请自行核对。实际表现取决于设备与 ROM，请实测。

## 致谢与协议

基于 [AntiOblivionis/AnsIt](https://github.com/AntiOblivionis/AnsIt)，采用 [MIT License](LICENSE)。
