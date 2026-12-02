[English](README.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md)

<div align="center">

# ChesStars

**一款輕量、離線優先的《荒野亂鬥》排位 BP 助手，以 3v3 迴歸與對稱剋制模型為核心——現以 Kotlin + Jetpack Compose 重寫為原生 Android 應用程式。**

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#從原始碼建置)
[![Kotlin](https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#技術棧)
[![Status](https://img.shields.io/badge/status-開發中-orange?style=flat-square)](#專案狀態)
![Downloads](https://img.shields.io/github/downloads/Dhik0/ChesStars/total?color=brightgreen)

</div>

> ### 🚧 原生版重構開發中
> 本倉庫是 ChesStars 的**原生 Android 重寫版**——Kotlin + Jetpack Compose，不含 WebView，也不打包瀏覽器核心。目前仍在開發階段：介面正在逐頁重建，**尚未釋出任何可安裝版本**。
>
> **現在就需要穩定可用的版本？請使用 [ChesStars-Web v2.1.0](https://github.com/Dhik0/ChesStars-Web)** —— 瀏覽器直接開啟 **[chesstars.pages.dev](https://chesstars.pages.dev)**，或下載 [v2.1.0 APK](https://github.com/Dhik0/ChesStars/releases/latest)。同一套引擎、同樣的功能，開箱即用。

## 專案狀態

| | |
| :--- | :--- |
| **原生 Android**（本倉庫） | 🚧 開發中 · 僅提供原始碼，無發行版本 |
| **[ChesStars-Web v2.1.0](https://github.com/Dhik0/ChesStars-Web)** | ✅ 穩定版 · 網頁 / PWA / iOS / Android / PC |

## 為什麼選 ChesStars

排位 BP 每個禁用位、每個選擇位只有大約二十秒。ChesStars 就是為這二十秒而做，不是賽後才翻資料的工具。

### 對稱剋制引擎

多數 BP 工具只按英雄熱度排序。ChesStars 看的是**雙方**：你每填入一個禁用或選擇，推薦就會重新計算，既算你能剋制誰，也算誰已經在剋制你。候選英雄依**綜合推薦得分**排序——一個「現在這個位置該不該拿」的單一結論，而不是勝率。

### 離線優先 · 零追蹤

整套推薦邏輯都在你的手機本機執行，資料隨安裝檔一併提供，每次點選都不需要連網往返。

- 不需要帳號、不需要登入、不需要填玩家 Tag、不需要綁定 Supercell 帳號。
- 沒有統計追蹤、沒有廣告、沒有遙測，你選了什麼不會離開這支手機。
- 它是獨立的輔助工具，不會接觸你的遊戲客戶端與遊戲帳號。

唯一可選的連網動作是檢查是否有更新的資料集或新版本；不檢查，App 就完全離線。

### 快、順手

一個介面，一隻手。點格子填入，長按看詳情，選錯了直接復原。沒有新手引導，沒有初始化流程，一分鐘內就能開始 BP。

### 多語言

內建 **English**、**简体中文**、**繁體中文**，首次啟動會跟隨系統語言。

## 介面預覽

> 以下截圖取自穩定版 **ChesStars-Web v2.1.0**。原生版介面正在重做，不會與這些截圖逐像素一致。

<table>
  <tr>
    <td align="center" rowspan="2" width="36%" valign="middle">
      <img src="docs/screenshots/draft-board-zh-TW.png" width="260" alt="禁用與選擇面板" /><br />
      <sub>BP 面板</sub>
    </td>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-grand-final.jpg" width="480" alt="世界大賽決賽現場，安全區域，比分 3-3" /><br />
      <sub>世界大賽決賽現場，安全區域</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-penny-pick.jpg" width="480" alt="現場大螢幕公布最後一手佩妮" /><br />
      <sub>第 6 手現場公布佩妮</sub>
    </td>
  </tr>
</table>

> **以真實世界賽對局驗證過。** 左側面板重現的是世界大賽決賽這一局的 BP——安全區域，藍方，第 6 手。引擎給這一手的候選裡就有佩妮，而現場第 6 手喊出的也正是佩妮。

## 技術棧

整個專案只用 Compose，倉庫裡沒有任何一個 XML 版面檔案，這是有意為之。

| 層 | 選型 |
| :--- | :--- |
| 語言 / UI | Kotlin 2.2 · Jetpack Compose · Material 3（Expressive 元件） |
| 主題 | [MaterialKolor](https://github.com/jordond/materialkolor) —— 基於 HCT 的動態取色，Tonal Spot / Expressive / Neutral 風格，支援純黑 AMOLED |
| 導覽 | `navigation-compose`，搭配預測性返回手勢 |
| 持久化 | 設定用 DataStore Preferences，戰績用本機 JSON |
| 資料 | `assets/` 內建 JSON 資料集——英雄、地圖、模式、Meta |
| 建置 | AGP 9.5 · Gradle 9.6（wrapper）· compileSdk 37 · minSdk 28 |

程式碼庫對自身有幾條硬性約束：

- 只用 `androidx.compose.material3` 官方元件，不手刻滑桿、開關或偽造底部彈窗。
- 功能圖示一律取自 `material-icons-extended`，不用點陣圖充當。
- 業務程式碼裡不出現硬編碼顏色，全部走生成的 Material 3 配色。
- 所有使用者可見文案都在 `strings.xml`，`values/`、`values-zh-rCN/`、`values-zh-rTW/` 三套同步。
- 預設 Edge-to-Edge，並保持預測性返回。

## 從原始碼建置

需要 **JDK 17+** 和安裝了 **API 37 的 Android SDK**。最低支援 Android 9（API 28）。Gradle 9.6 由 wrapper 自動下載。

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

Debug 封裝輸出在 `app/build/outputs/apk/debug/`。用 Android Studio 開啟專案也一樣，首次匯入會自動同步 wrapper 與版本目錄。

Release 建置輸出 unsigned APK，需另行簽名。金鑰路徑、lineage、簽名指令與復原方式見 [docs/signing.md](docs/signing.md)。

```powershell
.\gradlew.bat assembleRelease
.\scripts\sign-release.ps1 -ApkPath "app\build\outputs\apk\release\app-release-unsigned.apk"
```

## 專案結構

```
app/src/main/
├── java/com/brawldraft/assistant/
│   ├── data/
│   │   ├── engine/      BP 模型、計分、勝率矩陣、Meta 索引
│   │   ├── review/      賽後複盤引擎與評級
│   │   ├── meta/        遠端資料集拉取、快取、日期處理
│   │   ├── history/     戰績編解碼與倉庫
│   │   ├── backup/      設定與戰績的匯出 / 匯入
│   │   └── sfx/         複盤音效
│   └── ui/
│       ├── screens/     BP、戰績、設定（一般 / 音效 / 主題 / 資料 / 複盤）、關於
│       ├── components/  通用 Composable
│       ├── navigation/  一級頁面目的地
│       ├── image/       從 assets 載入英雄頭像
│       └── theme/       MaterialKolor 配色、字體、語意色與隊伍色
├── assets/              英雄、地圖、模式、Meta 的 JSON
└── res/                 文案（en / zh-rCN / zh-rTW）、圖示、音效
```

## 社群與回饋

- **Discord** —— [加入伺服器](https://discord.gg/RXM7E5e4U)：排位 BP 建議、問題回報、翻譯協作。
- **Issues** —— [提交 Issue](https://github.com/Dhik0/ChesStars/issues)：程式錯誤與功能建議。
- **翻譯** —— 每條文案都是一個 `strings.xml` 條目。想讓 App 支援你的語言？開個 Issue 認領即可，改動範圍很小。


## 授權

本專案以 **GNU GPLv3** 授權釋出，全文見 [LICENSE](LICENSE)。你可以自由使用、研究、分享與修改；若散佈修改後的版本，必須沿用同一授權並公開對應原始碼。

《荒野亂鬥》及相關素材、商標皆屬 Supercell 所有。ChesStars 為**非官方粉絲內容**，與 Supercell 並無隸屬關係，亦未獲其認可或贊助，依 [Supercell 粉絲內容政策](https://www.supercell.com/fan-content-policy) 使用。GPL 僅涵蓋本專案自身的原始碼，不涵蓋 Supercell 的素材。
