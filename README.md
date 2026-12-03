<div align="center">

<img src="images/icon.jpg?v=20261203" alt="蓝色大肥鱼" width="120" />

# 🐟 蓝色大肥鱼 (BlueFatFish)

**自带 API Key 的 DeepSeek Android 客户端 · BYOK**

[![Android](https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/Hjnandlizhiyan/BlueFatFish/releases)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=for-the-badge&logo=apache&logoColor=white)](LICENSE)
[![Release](https://img.shields.io/github/v/release/Hjnandlizhiyan/BlueFatFish?style=for-the-badge&logo=github&logoColor=white)](https://github.com/Hjnandlizhiyan/BlueFatFish/releases)

</div>

---

一个跑在自己手机上的 **DeepSeek API 调用工具**。

不用注册任何账号，不经过第三方中转，Key 只保存在本机；对话、思考、联网、看图、读文档、查余额，都在一个应用里完成。

> 🔒 **Key 只在本机**：API Key 用 Android Keystore 加密后存进本地数据库，请求直连 `api.deepseek.com`，本项目没有任何自建服务端。

---

## ✨ 功能亮点

| 功能 | 说明 |
|------|------|
| 💬 **AI 聊天** | 流式输出，可选 `deepseek-flash` / `deepseek-v4-pro`；深度思考过程可折叠查看，回答可重新生成并在多个版本间切换 |
| 🌐 **联网搜索** | 调用官方内置联网工具，回答附带来源链接与引用出处 |
| 🖼 **看图与读文档** | 图片可直接提问；PDF / Office 文档走官方 Files API，支持文字识别与版面识别两种模式 |
| 💰 **余额查询** | 账户余额、按币种明细与历史趋势，余额低于阈值时本地通知 |
| 🧭 **价格一览** | 自动抓取官网价格规则，判断当前是高峰还是空闲计费时段；官网改版或离线时回退内置数据 |
| 🔑 **多 Key 管理** | 多个 API Key 加密存储，首页一键切换当前 Key |
| 🔍 **会话搜索** | 历史对话按标题与消息正文搜索，可重命名、删除 |
| 📤 **回答导出** | 一键导出 `.md` / `.txt` / `.docx` 并分享到其它应用（Word 由客户端生成，无需联网） |
| 🔤 **阅读体验** | 轻量 Markdown 渲染（标题 / 列表 / 引用 / 代码 / 表格），公式灰底显示，正文四档字号，代码块一键复制 |
| 🔄 **应用内更新** | 检查新版本后下载安装包，校验 SHA-256 与签名指纹再交给系统安装器 |
| 🗄 **存储清理** | 一键清理导出缓存与本地会话，占用情况一目了然 |
| 🌗 **主题切换** | 浅色 / 深色主题自由切换 |

### 模型能力对照

| 模型 | 对话 | 深度思考 | 图片 / 文档 | 联网搜索 |
|------|:---:|:---:|:---:|:---:|
| `deepseek-flash` | ✅ | ✅ | ✅ | ✅ |
| `deepseek-v4-pro` | ✅ | ✅ | — | — |

选择不支持某项能力的模型时，对应按钮会自动禁用，避免请求被服务端拒绝。

---

## 📸 应用截图

### 💰 余额管理

<div align="center">
  <img src="images/show_01.jpg?v=20261203" alt="余额查询" width="30%" />
  <img src="images/show_02.jpg?v=20261203" alt="历史趋势" width="30%" />
  <img src="images/show_03.jpg?v=20261203" alt="余额详情" width="30%" />
</div>

### 🔔 低余额通知

<div align="center">
  <img src="images/show_04.jpg?v=20261203" alt="低余额提醒" width="30%" />
</div>

### 🧭 价格一览

<div align="center">
  <img src="images/show_08.jpg?v=20261203" alt="价格一览 · 高峰/空闲时段判定" width="30%" />
  <img src="images/show_09.jpg?v=20261203" alt="价格一览 · 模型价格参考" width="30%" />
</div>

> 🔄 **规则自动更新**：收费时段规则、模型名称与价格从 DeepSeek 官网抓取后缓存到本地，实时判断当前处于高峰还是空闲计费时段；无网络或官网改版时自动回退内置数据，离线同样可用。

### 💬 AI 聊天

<div align="center">
  <img src="images/show_06.jpg?v=20261203" alt="聊天页面" width="30%" />
  <img src="images/show_07.jpg?v=20261203" alt="历史聊天" width="30%" />
</div>

### 🌙 深色模式

<div align="center">
  <img src="images/show_05.jpg?v=20261203" alt="深色模式" width="30%" />
</div>

---

## 🗂️ 项目结构

> 技术栈：Kotlin + Jetpack Compose (Material 3) + Navigation + DataStore + OkHttp + kotlinx.serialization，单模块 `app`。

```text
BlueFatFish_Git
├── app/
│   ├── build.gradle.kts            # app 模块构建脚本
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── keepRules/                   # 混淆保留规则
│       │   ├── java/com/bigfatfish/release/
│       │   │   ├── MainActivity.kt          # 应用入口
│       │   │   ├── data/
│       │   │   │   ├── local/               # DataStore 本地持久化
│       │   │   │   ├── model/               # 数据模型（消息 / 内容块 / 流式事件）
│       │   │   │   ├── notification/        # 低余额通知
│       │   │   │   └── remote/              # 网络层（聊天 / Files / Fetch / 价格抓取）
│       │   │   ├── export/                  # 回答导出：md / txt / docx（手写 OOXML）
│       │   │   ├── markdown/                # 轻量 Markdown 解析（纯 Kotlin，可单测）
│       │   │   ├── navigation/              # 页面路由与导航事件
│       │   │   ├── ui/                      # 界面层（按页面分包）
│       │   │   └── update/                  # 应用内更新：清单校验 / 下载 / 签名验证 / 安装
│       │   ├── keepRules/
│       │   └── res/                         # 图标、主题、字符串等资源
│       ├── test/                            # 单元测试（含真实接口抓包样本）
│       └── androidTest/                     # 仪器测试
├── gradle/wrapper/                 # Gradle Wrapper
├── build.gradle.kts                # 根构建脚本
├── settings.gradle.kts
├── gradle.properties
├── version.properties              # 版本号配置
├── gradlew / gradlew.bat
└── .gitignore
```

### 核心模块说明

| 模块 | 职责 |
|------|------|
| `data/local` | DataStore 持久化：API Key 加密存储、余额历史、会话记录、设置、价格规则缓存 |
| `data/model` | 模型定义：消息与内容块（文本 / 图片 / 文件）、流式事件、计费用量 |
| `data/remote` | 网络层：Chat Completions（含 SSE）、Files API、Fetch API、官网价格页解析 |
| `export` | 导出：Markdown 原样保存、纯文本去标记、`.docx` 按 Markdown 结构生成 OOXML |
| `markdown` | Markdown → 块 / 行内标记的解析器，渲染与导出共用 |
| `update` | 版本清单拉取、安装包下载与 SHA-256 校验、签名比对、拉起系统安装器 |
| `ui/chat` | 聊天页：流式渲染、附件（图片 / 文档）、思考过程、导出、版本切换 |
| `ui/home` | 首页仪表盘：余额卡片、多 Key 快速切换、各功能入口 |
| `ui/history` | 历史会话：搜索、重命名、删除 |
| `ui/files` | 已上传文件管理：详情、批量删除 |
| `ui/price`、`ui/balance` | 价格规则与余额趋势 |
| `ui/settings` | 设置：主题、阈值、更新与存储清理 |

---

## 🛠️ 构建

环境：JDK 17+（开发时使用 JDK 25）、Android SDK 37、Gradle Wrapper 自带。

```bash
./gradlew assembleDebug        # 调试包
./gradlew assembleRelease      # 正式包（发布时版本号自动 +1）
./gradlew testDebugUnitTest    # 单元测试
```

**签名说明**：仓库不含签名文件。本地新建 `keystore.properties` 后即可产出签名包：

```properties
storeFile=/path/to/your.jks
storePassword=******
keyAlias=your-alias
keyPassword=******
```

没有这个文件时，`assembleRelease` 会自动回退到 debug 签名，方便直接编译体验。

---

## 📥 下载

- **GitHub Releases**：<https://github.com/Hjnandlizhiyan/BlueFatFish/releases>
- **自建站点**：<https://www.deepseeklover.com/app.html>（同一份构建，SHA-256 与 GitHub 一致）

应用内置更新检查：设置 → 版本与更新，或首页横幅提示。

> ⚠️ 请只从上述两个渠道下载，其它来源的安装包不保证与本项目一致。

---

## 📖 关于发布渠道

依据中国相关法规，不具备人工智能生成服务资质的个人，不得在国内应用商城发布含 AI 生成内容的软件。因此本应用**不上架应用商店**，仅通过 GitHub Releases 与自建站点分发。

同一个版本会同时出现在两个渠道，安装包字节一致，可在 Release 页面或站点详情页核对 SHA-256。

---

## 🧪 测试

```bash
./gradlew testDebugUnitTest
```

覆盖：Markdown 解析与渲染降级、流式 SSE 解析、计费用量字段、价格规则解析（HTML / Markdown 两种真实抓包）、多版本回答切换、`.docx` OOXML 结构、纯文本导出。

---

## 📞 联系

| 渠道 | 信息 |
|------|------|
| 🐧 **官方 QQ 群** | **305402575** |

---

## 📄 许可

[Apache License 2.0](LICENSE)

---

<div align="center">

### ⭐ 如果这个项目对你有帮助，欢迎点亮 Star！

</div>
