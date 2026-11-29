<div align="center">

# ChatSum

**上下文聊满了？把这段对话压成一份总结，换个新对话接着聊。**

读出 DeepSeek 导出的对话，勾选你要续上的那一段，用你自己的模型接口压成一份能贴进新对话开头的 TXT。

不是聊天记录归档工具，是给长对话续命用的。

[下载 APK](https://github.com/zako11451477/ChatSum/releases/latest) · [完整教程](docs/使用教程.md) · [视频教程](#视频教程) · [使用说明](#快速上手) · [构建源码](#从源码构建) · [问题反馈](https://github.com/zako11451477/ChatSum/issues)

[![Release](https://img.shields.io/github/v/release/zako11451477/ChatSum?display_name=tag)](https://github.com/zako11451477/ChatSum/releases/latest)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](https://github.com/zako11451477/ChatSum/releases/latest)
[![License](https://img.shields.io/github/license/zako11451477/ChatSum)](LICENSE)
[![Built with WorkBuddy](https://img.shields.io/badge/Built%20with-WorkBuddy-6247E8)](https://www.workbuddy.cn)

</div>

## 为什么做这个

起因很具体，不是想整理聊天记录。

用 DeepSeek 网页版聊到上下文上限，前面的内容被挤出去，开个新对话它又什么都不记得，只能把来龙去脉从头再讲一遍——讲完发现又占掉一大截。

所以这里只解决一件事：**在上下文撑不住之前，把这段对话压成一份能带走的总结，然后换个新对话接着说。**

按对话导出 TXT、提取说话风格、整理你提过的信息，都是围绕这件事顺手长出来的能力，不是目的本身。

## 它怎么工作

DeepSeek 的导出文件里是一整棵消息树，带着修改分支和思维链，直接翻读不下去，更没法塞进新对话。ChatSum 在本地把它拆开，只把你选中的那段发给你配置的模型服务，压成一份短到能贴进新对话开头的 TXT。

- **首次启动三步向导**：选服务商 → 粘 Key → 测试连接，不用懂 Base URL 也能配好。
- **总结精细度可调**：粗略 / 较为细致 / 精确三档，决定行程、参数、金额这类细节保留到什么程度；开关默认关闭，不开就是原有总结。
- **面向真实备份**：适配 DeepSeek 导出的 ZIP 与 JSON 消息结构，新旧两版导出格式都能读。
- **忠于当前对话**：默认沿 `current_message_id` 与 `parent_id` 回溯最终生效分支。
- **适合超长对话**：撞上上下文上限也不怕，自动分段、逐段总结再合并，整段记忆不会丢。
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
- 五种配色主题，浅色/深色各自独立，切换立即生效。
- 壁纸不内置：可从相册选图，或导入 ZIP 壁纸包（一次多张、随时切换）。
- 界面支持 **简体中文 / 繁體中文 / English / 日本語 / Русский**，可跟随系统或手动指定。

## 多语言

界面文案内置五套：简体中文、繁體中文、English、日本語、Русский。

- **切换位置**：设置 → 语言 → 界面语言，改完立即生效，不用重启。
- **跟随系统**：读取系统语言；`zh-TW / zh-HK / zh-MO` 用繁体，其余中文用简体，`ja` 用日语，`ru` 用俄语，其它语言回退到英文。
- **只影响界面**：发给模型的提示词、导出的 TXT 结构保持原有中文逻辑，不随界面语言变化——否则总结行为会跟着变。
- **未翻译的文案**会原样显示中文，不会出现空白或 `null`。

如果某处翻译不通顺或漏翻，欢迎在 Issues 里指出具体界面和语言。

## 关于壁纸与内容提示

**APK 本身不包含任何图片**，安装后是纯色背景。壁纸有两个来源，都由你自己提供：

| 方式 | 说明 |
| --- | --- |
| 自定义 | 从相册选一张，复制到应用私有目录 |
| 壁纸包 | 下载 `ChatSum-wallpapers.zip`，在「设置 → 外观 → 导入壁纸包」里导入，可一次装多张并随时切换 |

> **关于官方壁纸包**：Releases 里的 `ChatSum-wallpapers.zip` 含两张**成人向（NSFW）插画**，不适合未成年人，也不适合在公共场合、办公环境或他人可见的屏幕上使用。
>
> 它**不是必装项**，不下载、不导入就不会出现在你的设备上。下载即表示你已年满 18 周岁，且所在地法律允许你查看此类内容；之后如何使用由你自己负责。

应用内的处理方式：

- 导入的图片只存在应用私有目录（`/data/data/com.workbuddy.chatsum/files/wall/`），不联网、不上传。
- 导入后可以预览缩略图再决定用哪张——内容是你自己放进去的，应用只负责显示。
- 状态行右侧的「关闭壁纸」可以一步回到纯色背景，并删除当前壁纸副本。
- 代码、文档、功能本身不含任何成人向素材；除这个可选的壁纸包外，仓库里也没有。

## 下载与安装

1. 打开 [Releases](https://github.com/zako11451477/ChatSum/releases/latest)。
2. 下载最新版本的 `ChatSum-vX.Y.apk`。
3. 在 Android 设备上允许安装未知来源应用，然后安装 APK。
4. 可选：需要壁纸的话，再下载同一页的 `ChatSum-wallpapers.zip`（含成人向内容，见上方说明），导入方式见教程。

**系统要求：** Android 7.0（API 24）及以上，目标平台为 Android 16（API 36）。

当前发布的是使用 **debug 签名**的测试构建，适合个人试用与功能验证。后续若切换为正式签名，可能需要先卸载旧测试版。

## 视频教程

视频不随源码或 APK 分发，托管在 Releases 中：[`ChatSum-tutorial-720p.mp4`](https://github.com/zako11451477/ChatSum/releases/latest)。

> 视频未经剪辑、一镜到底，中途有较多闲聊与口误，仅作娱乐性参考。实际操作请以 App 内界面和本文档为准。

## 快速上手

> 每一步的细节、每个设置项的含义、常见报错怎么处理，都写在 **[完整教程](docs/使用教程.md)** 里。下面是速览版。

### 1. 导出对话

DeepSeek 网页版 → 头像 → 设置 → 数据管理 → 导出数据 → 邮件里下载 `deepseek_data-日期.zip`。

### 2. 安装并配置

安装 APK 后首次启动会进入 **三步向导**：选服务商 → 粘贴 API Key → 测试连接。测试通过即配置完成，全程不需要填 Base URL。

也可以稍后在「高级设置 → 接入 API 设置」里手动配置或重新运行向导。

### 3. 上传与选择

主页点击「上传 ZIP 文件」，解析完成后列表里会出现所有对话。勾选需要的（可先只选一个短对话试水），右上角支持全选。

### 4. 开始总结

点「点击开始总结对话」。长对话会自动分段，遇到网络波动会自动重试，切后台不会中断（建议同时开启后台保活）。

### 5. 导出 TXT

在底部填写文件名前缀，点「保存到」选择文件夹。一个对话一个文件，命名形如 `对话总结 - 标题.txt`。

### 6. 拿到之后

把 TXT 内容粘到新对话开头当背景，然后接着说——这就是整个工具存在的理由。

分段、合并、历史版本、风格提取、个人信息提取、字数与主题壁纸都在高级设置里，逐项说明见 [完整教程](docs/使用教程.md)。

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
├── Theme.java              # 主题配色与壁纸解码
├── WallpaperZip.java       # 壁纸包解压与切换（不在包内放图）
├── SummaryKeepAliveService.java  # 总结期间的前台保活服务
└── Ui.java                 # Material You 风格原生 UI 组件
```

## 后续计划

- 补充界面截图与更完整的使用文档。
- 根据实际使用反馈继续改进总结准确性与导出体验。

## 参与贡献

欢迎通过 [Issues](https://github.com/zako11451477/ChatSum/issues) 提交问题、格式样例和功能建议，也欢迎发起 Pull Request。提交涉及个人对话的样例前，请先脱敏。

## 开发说明

本项目的**全部代码、文档与构建发布**均由 AI Agent [WorkBuddy](https://www.workbuddy.cn) 完成；产品思路、界面草图和每一次功能取舍由仓库作者提出与决定，期间通过真实导出包、真机截图和报错日志反复调试。

这不是“一键生成”的产物：解析逻辑、分段合并、断网重试、断点续传、主题体系都是按实际使用中暴露的问题逐项改出来的。列出这一点，是希望你能据此判断它可信到什么程度——**代码是 AI 写的，取舍和验收是人做的**，请按这个前提使用和审查。

## 许可证

本项目基于 [MIT License](LICENSE) 开源。
