[简体中文](README.md) | [English](README.en.md) | [繁體中文](README.zh-TW.md)

<div align="center">

<img src="docs/assets/chesstars-icon.png" width="120" height="120" style="border-radius: 24px;" alt="ChesStars Icon" />

# ChesStars

**為《荒野亂鬥》排位賽 BP 打造的即時預測與推薦功能 App**

[![GitHub Release](https://img.shields.io/github/v/release/Dhik0/ChesStars?style=flat-square&logo=github&color=black)](https://github.com/Dhik0/ChesStars/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#從原始碼建置)
[![Kotlin](https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#技術棧)
![Downloads](https://img.shields.io/github/downloads/Dhik0/ChesStars/total?color=brightgreen)

</div>


## 專案狀態

| | |
| :--- | :--- |
| **ChesStars** —— 原生 Android（本倉庫） | ✅ 已發布 · Android 9+ · 點此下載-> [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |
| **[ChesStars-Web](https://github.com/Dhik0/ChesStars-Web)** | ✅ 穩定版 · 網頁 iOS / PC |

## 為什麼選擇 ChesStars

排位 BP 每個 Ban 位、每個 Pick 位只有大約二十秒。ChesStars 就是為這二十秒而生，不再為了 ban 和 pick 瞎猜。

### 對稱剋制引擎

多數 BP 工具只按英雄熱度排序。ChesStars 看的是**雙方**：你每填入一個 Ban 或 Pick，推薦都會重新計算，既算你能剋制誰，也算誰已經在剋制你。候選英雄依**綜合推薦得分**排序——使用綜合結論，而不是單一勝率。

### 快速 · 零追蹤

整套推薦邏輯都在你的手機本機執行，資料採用非即時更新，每次點選都不需要連網往返。

- 不需要帳號、不需要登入、不需要填玩家 Tag、不需要綁定 Supercell 帳號。
- 沒有統計追蹤、沒有廣告、沒有遙測，你選了什麼不會離開這支手機。
- 它是獨立的輔助工具，不接觸你的遊戲客戶端與遊戲帳號。

唯一可選的連網動作是檢查有沒有更新的資料集或新版本；不檢查，App 就完全離線。

### 快、順手

一個介面，一隻手。點格子填入，長按看詳情，選錯了直接復原。沒有新手引導，沒有初始化流程，一分鐘內就能開始 BP。

### 多語言

內建 **English**、**简体中文**、**繁體中文**，首次啟動會跟隨系統語言。

## 介面預覽

> 以下截圖取自 **ChesStars 2.1.0**（Android）。

<table>
  <tr>
    <td align="center" rowspan="2" width="36%" valign="middle">
      <img src="docs/screenshots/draft-board-zh-TW.png" width="260" alt="Ban 與 Pick 面板" /><br />
      <sub>BP 面板</sub>
    </td>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-grand-final.jpg" width="480" alt="世錦賽決賽現場，安全區域，比分 3-3" /><br />
      <sub>世錦賽決賽現場，安全區域</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-penny-pick.jpg" width="480" alt="現場大螢幕公布最後一手佩妮" /><br />
      <sub>第 6 手現場公布佩妮</sub>
    </td>
  </tr>
</table>

> **用真實世界賽對局驗證過。** 左側面板復刻的是世錦賽決賽這一局的 BP 安全區域，藍方末選。引擎給這一手的候選裡就有佩妮。

## 下載與安裝
點此下載-> [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |

## 社群與回饋

- **Discord** —— [加入伺服器](https://discord.gg/RXM7E5e4U)：排位 BP 建議、Bug 回報、翻譯協作。
- **QQ 交流群**（[點擊一鍵加群](https://qm.qq.com/q/yJm7ocJ5fO)）：版本更新通知與問題排查。
- **翻譯** —— 每條文案都是一個 `strings.xml` 條目。想讓 App 支援你的語言？開個 Issue 認領即可。

## 開源協議

本專案以 **GNU GPLv3** 協議開源，歡迎 issue 與 PR。

荒野亂鬥及相關素材、商標歸 Supercell 所有。ChesStars 屬於**非官方粉絲內容**，與 Supercell 無隸屬關係，也未獲其認可或贊助，依 [Supercell 粉絲內容政策](https://www.supercell.com/fan-content-policy) 使用。GPL 僅覆蓋本專案自身的原始碼，不覆蓋 Supercell 的素材。
