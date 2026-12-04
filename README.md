[简体中文](README.md) | [English](README.en.md) | [繁體中文](README.zh-TW.md)

<div align="center">

<img src="docs/assets/chesstars-icon.png" width="120" height="120" style="border-radius: 24px;" alt="ChesStars Icon" />

# ChesStars

**为荒野乱斗排位赛BP打造的即时预测与推荐功能APP**

[![GitHub Release](https://img.shields.io/github/v/release/Dhik0/ChesStars?style=flat-square&logo=github&color=black)](https://github.com/Dhik0/ChesStars/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#从源码构建)
[![Kotlin](https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#技术栈)
![Downloads](https://img.shields.io/github/downloads/Dhik0/ChesStars/total?color=brightgreen)

</div>


## 项目状态

| | |
| :--- | :--- |
| **ChesStars** —— 原生 Android（本仓库） | ✅ 已发布 · Android 9+ ·  点此下载-> [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |
| **[ChesStars-Web](https://github.com/Dhik0/ChesStars-Web)** | ✅ 稳定版 · 网页 iOS / PC |

## 为什么选择 ChesStars

排位 BP 每个 Ban 位、每个 Pick 位只有二十秒左右。ChesStars 就是为这二十秒而生，不再为了ban和pick抓瞎。

### 对称克制引擎

多数 BP 工具只按英雄热度排序。ChesStars 看的是**双方**：你每填入一个 Ban 或 Pick，推荐都会重新计算，既算你能克制谁，也算谁已经在克制你。候选英雄按**综合推荐得分**排序  使用综合结论，而不是单一的胜率。

### 快速  · 零追踪

整套推荐逻辑都在你的手机本地运行，数据采用非实时更新，每次点选都不需要联网往返。

- 不需要账号、不需要登录、不需要填玩家 Tag、不需要绑定 Supercell 账号。
- 没有统计埋点、没有广告、没有遥测，你选了什么不会离开这台手机。
- 它是独立的辅助工具，不接触你的游戏客户端和游戏账号。

唯一可选的联网动作是检查有没有更新的数据集或新版本；不检查，App 就完全离线。

### 快、顺手

一个界面，一只手。点格子填入，长按看详情，选错了直接撤回。没有新手引导，没有初始化流程，一分钟内就能开始 BP。

### 多语言

内置 **English**、**简体中文**、**繁體中文**，首次启动会跟随系统语言。

## 界面预览

> 以下截图取自 **ChesStars 2.1.0**（Android）。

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

> **用真实世界赛对局验证过。** 左侧面板复刻的是世锦赛决赛这一局的 BP 安全区域，蓝方末选。引擎给这一手的候选里就有潘妮。

## 下载与安装
点此下载-> [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |

## 社区与反馈

- **Discord**   [加入服务器](https://discord.gg/RXM7E5e4U)：排位 BP 建议、Bug 反馈、翻译协作。
- **QQ 交流群** （[点击一键加群](https://qm.qq.com/q/yJm7ocJ5fO)）：版本更新通知与问题排查。
- **翻译** —— 每条文案都是一个 `strings.xml` 条目。想让 App 支持你的语言？开个 Issue 认领即可。

## 开源协议

本项目以 **GNU GPLv3** 协议开源，欢迎issue与PR

荒野乱斗及相关素材、商标归 Supercell 所有。ChesStars 属于**非官方粉丝内容**，与 Supercell 无隶属关系，也未获其认可或赞助，依 [Supercell 粉丝内容政策](https://www.supercell.com/fan-content-policy) 使用。GPL 仅覆盖本项目自身的源代码，不覆盖 Supercell 的素材。
