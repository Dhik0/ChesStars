[English](README.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md)

<div align="center">

# ChesStars

**一款轻量、离线优先的荒野乱斗排位 BP 助手，基于 3v3 回归与对称克制建模——现以 Kotlin + Jetpack Compose 重写为原生 Android 应用。**

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#从源码构建)
[![Kotlin](https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#技术栈)
[![Status](https://img.shields.io/badge/status-已发布-brightgreen?style=flat-square)](#项目状态)
![Downloads](https://img.shields.io/github/downloads/Dhik0/ChesStars/total?color=brightgreen)

</div>

> ### ✅ ChesStars 2.5.1 已发布
> 原生 Android 应用，Kotlin + Jetpack Compose——不含 WebView，也不打包浏览器内核。**支持 Android 9（API 28）及以上。**
>
> **下载：**[GitHub Releases](https://github.com/Dhik0/ChesStars/releases/latest) · **QQ 群 `1056621315`**（[点击加群](https://qm.qq.com/q/yJm7ocJ5fO)）获取版本更新通知。

## 项目状态

| | |
| :--- | :--- |
| **ChesStars 2.5.1** —— 原生 Android（本仓库） | ✅ 已发布 · Android 9+ · 签名 APK 见 [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |
| **[ChesStars-Web v2.1.0](https://github.com/Dhik0/ChesStars-Web)** | ✅ 稳定版 · 网页 / PWA / iOS / Android / PC |

## 为什么选 ChesStars

排位 BP 每个 Ban 位、每个 Pick 位只有二十秒左右。ChesStars 就是为这二十秒做的，不是赛后再翻数据的工具。

### 对称克制引擎

多数 BP 工具只按英雄热度排序。ChesStars 看的是**双方**：你每填入一个 Ban 或 Pick，推荐都会重新计算，既算你能克制谁，也算谁已经在克制你。候选英雄按**综合推荐得分**排序——一个「现在这个位置该不该拿」的单一结论，而不是胜率。

### 离线优先 · 零追踪

整套推荐逻辑都在你的手机本地运行，数据随安装包一起下发，每次点选都不需要联网往返。

- 不需要账号、不需要登录、不需要填玩家 Tag、不需要绑定 Supercell 账号。
- 没有统计埋点、没有广告、没有遥测，你选了什么不会离开这台手机。
- 它是独立的辅助工具，不接触你的游戏客户端和游戏账号。

唯一可选的联网动作是检查有没有更新的数据集或新版本；不检查，App 就完全离线。

### 快、顺手

一个界面，一只手。点格子填入，长按看详情，选错了直接撤回。没有新手引导，没有初始化流程，一分钟内就能开始 BP。

### 多语言

内置 **English**、**简体中文**、**繁體中文**，首次启动会跟随系统语言。

## 界面预览

> 以下截图取自 **ChesStars 2.5.1**（Android）。

<table>
  <tr>
    <td align="center" rowspan="2" width="36%" valign="middle">
      <img src="docs/screenshots/draft-board-zh-CN.png" width="260" alt="Ban 与 Pick 面板" /><br />
      <sub>BP 面板</sub>
    </td>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-grand-final.jpg" width="480" alt="世锦赛决赛现场，安全区域，比分 3-3" /><br />
      <sub>世锦赛决赛现场，安全区域</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-penny-pick.jpg" width="480" alt="现场大屏公布最后一手潘妮" /><br />
      <sub>第 6 手现场公布潘妮</sub>
    </td>
  </tr>
</table>

> **用真实世界赛对局验证过。** 左侧面板复刻的是世锦赛决赛这一局的 BP——安全区域，蓝方，第 6 手。引擎给这一手的候选里就有潘妮，而现场第 6 手叫出的也正是潘妮。

## 技术栈

整个项目只用 Compose，仓库里没有任何一个 XML 布局文件，这是有意为之。

| 层 | 选型 |
| :--- | :--- |
| 语言 / UI | Kotlin 2.2 · Jetpack Compose · Material 3（Expressive 组件） |
| 主题 | [MaterialKolor](https://github.com/jordond/materialkolor) —— 基于 HCT 的动态取色，Tonal Spot / Expressive / Neutral 风格，支持纯黑 AMOLED |
| 导航 | `navigation-compose`，配合预测性返回手势 |
| 持久化 | 设置用 DataStore Preferences，战绩用本地 JSON |
| 数据 | `assets/` 内置 JSON 数据集——英雄、地图、模式、Meta |
| 构建 | AGP 9.5 · Gradle 9.6（wrapper）· compileSdk 37 · minSdk 28 |

代码库对自身有几条硬性约束：

- 只用 `androidx.compose.material3` 官方组件，不手搓滑块、开关或伪造底部弹窗。
- 功能图标一律取自 `material-icons-extended`，不用位图充当。
- 业务代码里不出现硬编码颜色，全部走生成的 Material 3 配色。
- 所有用户可见文案都在 `strings.xml`，`values/`、`values-zh-rCN/`、`values-zh-rTW/` 三套同步。
- 默认 Edge-to-Edge，并保持预测性返回。

## 下载与安装

签名 APK 以 `ChesStars-v2.5.1.apk` 形式发布在 [GitHub Releases 最新版](https://github.com/Dhik0/ChesStars/releases/latest)，同一版本也会在 **QQ 群 `1056621315`**（[点击加群](https://qm.qq.com/q/yJm7ocJ5fO)）同步通知。

- **支持 Android 9（API 28）及以上。**
- 下载后直接打开 APK，系统询问时允许浏览器或文件管理器安装即可。
- 从更早的签名版本升级可直接覆盖安装——正式包使用 v3 签名 lineage，无需先卸载。

## 从源码构建

需要 **JDK 17+** 和安装了 **API 37 的 Android SDK**。Gradle 9.6 由 wrapper 自动下载。

```bash
git clone https://github.com/Dhik0/ChesStars.git
cd ChesStars
```

```powershell
# Windows
.\gradlew.bat assembleDebug
```

```bash
# macOS / Linux
./gradlew assembleDebug
```

Debug 包输出在 `app/build/outputs/apk/debug/`。用 Android Studio 打开工程也一样，首次导入会自动同步 wrapper 与版本目录。

Release 构建输出 **unsigned** APK，正式包由 `scripts/sign-release.ps1` 对该 APK 签名：脚本先 zipalign，再用正式签名 lineage 签名（APK Signature Scheme v3，minSdk 28），最后校验结果。keystore 密码在交互提示中输入，不写入仓库、脚本或文档。

```powershell
.\gradlew.bat assembleRelease
.\scripts\sign-release.ps1 -ApkPath "app\build\outputs\apk\release\app-release-unsigned.apk"
```

签名产物输出到输入 APK 同目录，文件名 `app-release-unsigned-signed.apk`；校验报告写入 `build/signing-report.txt`。签名流程、证书 lineage 与回滚说明见 [docs/signing.md](docs/signing.md)。

## 项目结构

```
app/src/main/
├── java/com/brawldraft/assistant/
│   ├── data/
│   │   ├── engine/      BP 模型、算分、胜率矩阵、Meta 索引
│   │   ├── review/      局后复盘引擎与评级
│   │   ├── meta/        远端数据集拉取、缓存、日期处理
│   │   ├── history/     战绩编解码与仓库
│   │   ├── backup/      设置与战绩的导出 / 导入
│   │   └── sfx/         复盘音效
│   └── ui/
│       ├── screens/     BP、战绩、设置（通用 / 音效 / 主题 / 数据 / 复盘）、关于
│       ├── components/  通用 Composable
│       ├── navigation/  一级页面目的地
│       ├── image/       从 assets 加载英雄头像
│       └── theme/       MaterialKolor 配色、字体、语义色与队伍色
├── assets/              英雄、地图、模式、Meta 的 JSON
└── res/                 文案（en / zh-rCN / zh-rTW）、图标、音效
```

## 社区与反馈

- **Discord** —— [加入服务器](https://discord.gg/RXM7E5e4U)：排位 BP 建议、Bug 反馈、翻译协作。
- **QQ 交流群** —— `1056621315`（[点击一键加群](https://qm.qq.com/q/yJm7ocJ5fO)）：版本更新通知与问题排查。
- **Issues** —— [提交 Issue](https://github.com/Dhik0/ChesStars/issues)：Bug 与功能建议。
- **翻译** —— 每条文案都是一个 `strings.xml` 条目。想让 App 支持你的语言？开个 Issue 认领即可，改动范围很小。

## 开源协议

本项目以 **GNU GPLv3** 协议开源，全文见 [LICENSE](LICENSE)。你可以自由使用、研究、分享和修改；如果分发修改后的版本，需要继续使用同一协议并公开对应源码。

荒野乱斗及相关素材、商标归 Supercell 所有。ChesStars 属于**非官方粉丝内容**，与 Supercell 无隶属关系，也未获其认可或赞助，依 [Supercell 粉丝内容政策](https://www.supercell.com/fan-content-policy) 使用。GPL 仅覆盖本项目自身的源代码，不覆盖 Supercell 的素材。
