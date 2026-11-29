<div align="center">

# ChatSum

**把 DeepSeek 对话备份，变成可携带、可续聊的中文总结。**

无需解压 ZIP，勾选需要的对话，即可通过 OpenAI 兼容接口生成总结、提取说话风格与关键信息，并按对话导出 TXT。

[下载 APK](https://github.com/zako11451477/ChatSum/releases/latest) · [视频教程](#视频教程) · [使用说明](#快速上手) · [构建源码](#从源码构建) · [问题反馈](https://github.com/zako11451477/ChatSum/issues)

[![Release](https://img.shields.io/github/v/release/zako11451477/ChatSum?display_name=tag)](https://github.com/zako11451477/ChatSum/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/zako11451477/ChatSum/releases/latest)
[![License](https://img.shields.io/github/license/zako11451477/ChatSum)](LICENSE)

</div>

## 为什么选择 ChatSum？

DeepSeek 的数据导出包含完整消息树、修改分支和思维链，直接阅读或迁移并不方便。ChatSum 在本地解析备份，只把需要总结的内容发送给你配置的模型服务，并生成适合保存或带入新对话的 TXT 文件。

- **面向真实备份**：适配 DeepSeek 导出的 ZIP 与 JSON 消息结构，新旧两版导出格式都能读。
- **忠于当前对话**：默认沿 `current_message_id` 与 `parent_id` 回溯最终生效分支。
- **适合长对话**：支持自动分段、逐段总结和最终合并。
- **不止生成摘要**：可额外提取 AI 说话风格、用户明确提到的信息与计划。

## 功能

- 直接导入 DeepSeek 数据导出 ZIP，无需手动解压。
- 自动过滤 `manifest.json`、`user.json` 和索引文件。
- 对话列表支持滚动、勾选和全选。
- 提取 `REQUEST` / `RESPONSE` 正文，跳过 `THINK` 思维链。
- 兼容旧版导出（`conversations.json` / `mapping` 消息树），两年前的备份也能打开。
- 默认只总结最终分支；可选纳入已废弃的修改历史，并明确标注。
- 自动获取供应商模型列表，也支持手动填写模型。
- 可设置总结段数、每段字数、合并总结及总字数。
- 可提取 AI 说话风格，生成供新对话使用的模仿指令。
- 可整理用户明确提供的个人信息、设备、偏好、行程与计划。
- 支持 AI 分析 ZIP 结构，辅助识别对话与标题。
- 每个对话导出为独立 TXT 文件。
- Material You 风格界面，支持深色模式与 Android 12+ 动态取色。
- 五种配色主题与两张内置壁纸，可随时切换（浅色/深色各自独立）。

## 下载与安装

1. 打开 [Releases](https://github.com/zako11451477/ChatSum/releases/latest)。
2. 下载最新版本的 `ChatSum-vX.Y.apk`。
3. 在 Android 设备上允许安装未知来源应用，然后安装 APK。

**系统要求：** Android 7.0（API 24）及以上，目标平台为 Android 16（API 36）。

当前发布的是使用 **debug 签名**的测试构建，适合个人试用与功能验证。后续若切换为正式签名，可能需要先卸载旧测试版。

## 视频教程

视频不随源码或 APK 分发，托管在 Releases 中：[`ChatSum-tutorial-720p.mp4`](https://github.com/zako11451477/ChatSum/releases/latest)。

> 视频未经剪辑、一镜到底，中途有较多闲聊与口误，仅作娱乐性参考。实际操作请以 App 内界面和本文档为准。

## 快速上手

### 1. 配置模型服务

进入“高级设置”，选择供应商或填写自定义 OpenAI 兼容接口：

- Base URL
- API Key
- 模型名称

也可以点击“自动获取模型列表”，从供应商返回的模型中选择。余额查询目前适用于 DeepSeek 与 Kimi 的对应接口。

### 2. 导入对话备份

在 DeepSeek 网页版的数据管理中导出全部历史对话，获得 `deepseek_data-日期.zip`。回到 ChatSum，点击“上传 ZIP”，选择该文件。

### 3. 生成并导出总结

勾选需要的对话，点击“开始总结对话”。完成后在导出区域设置文件名前缀并选择保存文件夹，每个对话会生成一个独立 TXT。

分段、合并、历史版本、风格提取和信息迁移均可在高级设置中独立调整。

## 隐私说明

- ZIP 解析、消息树回溯和列表筛选均在设备本地完成。
- 只有当你主动开始总结或分析时，相关对话内容才会发送给你配置的模型供应商。
- API Key 与设置仅保存在本机应用配置中，不会随源码或 APK 上传。
- 应用不包含账号体系、广告或统计服务，也不需要存储权限；文件读写通过 Android 系统文件选择器完成。
- 总结 TXT 可能包含个人信息，请妥善保存，不要直接公开分享。

ChatSum 不是 DeepSeek 官方产品。DeepSeek、OpenAI、Kimi 等名称与商标归各自权利人所有。

## 从源码构建

### 环境要求

- JDK 17
- Android SDK Platform 36
- Android SDK Build-Tools 36.0.0

项目使用纯 Java 与 Android 系统原生组件，无第三方运行时依赖。

### 构建 Debug APK

```bash
git clone https://github.com/zako11451477/ChatSum.git
cd ChatSum
ANDROID_HOME=/path/to/android-sdk ./gradlew assembleDebug
```

Windows 可使用：

```bat
gradlew.bat assembleDebug
```

构建产物位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 项目结构

```text
app/src/main/java/com/workbuddy/chatsum/
├── MainActivity.java       # 主界面、总结流程与导出
├── SettingsActivity.java   # API、提示词、分段与迁移设置
├── ZipParser.java          # ZIP 解析、消息树回溯与正文提取
├── Summarizer.java         # OpenAI 兼容 API 与标签化请求
├── Prefs.java              # 本地设置与默认提示词
├── Theme.java              # 主题配色与壁纸
├── SummaryKeepAliveService.java  # 总结期间的前台保活服务
└── Ui.java                 # Material You 风格原生 UI 组件
```

## 后续计划

- 补充界面截图与更完整的使用文档。
- 根据实际使用反馈继续改进总结准确性与导出体验。

## 参与贡献

欢迎通过 [Issues](https://github.com/zako11451477/ChatSum/issues) 提交问题、格式样例和功能建议，也欢迎发起 Pull Request。提交涉及个人对话的样例前，请先脱敏。

## 许可证

本项目基于 [MIT License](LICENSE) 开源。
