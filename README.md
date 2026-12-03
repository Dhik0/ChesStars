[English](README.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md)

<div align="center">

# ChesStars

**A lightweight, offline-first Brawl Stars Ranked Draft assistant powered by 3v3 regression and symmetric counter-matchup modeling — rebuilt as a native Android app in Kotlin and Jetpack Compose.**

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#build-from-source)
[![Kotlin](https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#tech-stack)
[![Status](https://img.shields.io/badge/status-released-brightgreen?style=flat-square)](#project-status)
![Downloads](https://img.shields.io/github/downloads/Dhik0/ChesStars/total?color=brightgreen)

</div>

> ### ✅ ChesStars 2.5.2 is out
> Native Android app in Kotlin + Jetpack Compose — no WebView, no bundled browser engine. **Requires Android 9 (API 28) or newer.**
>
> **Download:** [GitHub Releases](https://github.com/Dhik0/ChesStars/releases/latest) · **QQ group `1056621315`** ([join](https://qm.qq.com/q/yJm7ocJ5fO)) for update notifications.

## Project status

| | |
| :--- | :--- |
| **ChesStars 2.5.2** — native Android, this repository | ✅ Released · Android 9+ · signed APK on [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |
| **[ChesStars-Web v2.1.0](https://github.com/Dhik0/ChesStars-Web)** | ✅ Stable · Web / PWA / iOS / Android / PC |

## Why ChesStars?

Ranked gives you roughly twenty seconds per ban and per pick. ChesStars is built for that clock, not for reading stats after the match is over.

### Symmetric Counter-Matchup Engine

Most draft tools rank brawlers by popularity alone. ChesStars looks at **both** sides of the board: every ban and every pick you enter re-weights the recommendation, so it accounts for who you are countering and who is already countering you. Suggestions are ordered by an **Overall Draft Score** — one composite number for "how good is this pick right now", never presented as a win rate.

### Offline-First · Zero Tracking

The whole draft engine runs on your device from a bundled dataset — no network round trip per tap.

- No account, no sign-in, no player tag, no Supercell login.
- No analytics, no ads, no telemetry — your picks never leave the phone.
- It is a standalone companion app and never touches your game client or account.

The single optional network request is the check for a newer meta dataset or a newer release. Skip it and the app is completely offline.

### Fast & Intuitive

One screen, one thumb. Tap a slot to fill it, long-press for details, undo when you change your mind. No onboarding, no setup wizard — you are drafting within a minute.

### Multilingual

Ships in **English**, **简体中文** and **繁體中文**, and follows your system language on first launch.

## Screenshots

> Captured from **ChesStars 2.5.2** on Android.

<table>
  <tr>
    <td align="center" rowspan="2" width="36%" valign="middle">
      <img src="docs/screenshots/draft-board-en.png" width="260" alt="Draft board with ban and pick slots" /><br />
      <sub>Draft board</sub>
    </td>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-grand-final.jpg" width="480" alt="World Finals Grand Final on stage, Safe Zone, score 3-3" /><br />
      <sub>The Grand Final, Safe Zone</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-penny-pick.jpg" width="480" alt="Penny announced on the stage screens as the final pick" /><br />
      <sub>Penny called as the sixth pick</sub>
    </td>
  </tr>
</table>

> **Validated on a real World Finals draft.** The board on the left recreates the Grand Final draft — Safe Zone, blue side, sixth pick. Penny was on the engine's shortlist for that slot, and Penny was the sixth pick called on stage.

## Tech stack

Everything is Compose. There is not a single XML layout file in this repository, and that is deliberate.

| Layer | Choice |
| :--- | :--- |
| Language / UI | Kotlin 2.2 · Jetpack Compose · Material 3 (Expressive components) |
| Theming | [MaterialKolor](https://github.com/jordond/materialkolor) — HCT-based dynamic color, tonal spot / expressive / neutral schemes, AMOLED black |
| Navigation | `navigation-compose`, predictive back |
| Persistence | DataStore Preferences for settings, on-disk JSON for match history |
| Data | Bundled JSON dataset in `assets/` — brawlers, maps, modes, meta |
| Build | AGP 9.5 · Gradle 9.6 (wrapper) · compileSdk 37 · minSdk 28 |

A few rules the codebase holds itself to:

- Official `androidx.compose.material3` components only — no hand-rolled sliders, switches or fake bottom sheets.
- Icons come from `material-icons-extended`; no bitmap stand-ins for functional icons.
- No hard-coded colors in feature code — everything resolves through the generated Material 3 scheme.
- Every user-visible string lives in `strings.xml`, mirrored across `values/`, `values-zh-rCN/` and `values-zh-rTW/`.
- Edge-to-edge by default, with predictive back enabled.

## Download & install

The signed APK ships as `ChesStars-v2.5.2.apk` on the [latest GitHub Release](https://github.com/Dhik0/ChesStars/releases/latest). The same build is announced in **QQ group `1056621315`** ([join](https://qm.qq.com/q/yJm7ocJ5fO)).

- **Requires Android 9 (API 28) or newer.**
- Open the downloaded APK and allow installs from your browser or file manager if Android asks.
- Upgrades from earlier signed builds install in place — the release uses a v3 signature lineage, so there is no uninstall step.

## Build from source

You need **JDK 17+** and the **Android SDK with API 37** installed. The Gradle wrapper fetches Gradle 9.6 for you.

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

The debug APK lands in `app/build/outputs/apk/debug/`. Opening the project in Android Studio works the same way — it syncs the wrapper and the version catalog on first import.

Release builds produce an **unsigned** APK. The published package is that APK signed with `scripts/sign-release.ps1`: the script zipaligns it, signs it with the release key lineage (APK Signature Scheme v3, minSdk 28) and verifies the result. The keystore password is typed at an interactive prompt — it is never stored in the repository, the scripts or the docs.

```powershell
.\gradlew.bat assembleRelease
.\scripts\sign-release.ps1 -ApkPath "app\build\outputs\apk\release\app-release-unsigned.apk"
```

The signed file is written next to the input as `app-release-unsigned-signed.apk`, and the verification report goes to `build/signing-report.txt`. Procedure, certificate lineage and rollback notes: [docs/signing.md](docs/signing.md).

## Project layout

```
app/src/main/
├── java/com/brawldraft/assistant/
│   ├── data/
│   │   ├── engine/      draft model, scoring, win-rate matrix, meta index
│   │   ├── review/      post-match review engine and grading
│   │   ├── meta/        remote dataset fetching, caching, date handling
│   │   ├── history/     match record codec and repository
│   │   ├── backup/      settings and history export / import
│   │   └── sfx/         review sound effects
│   └── ui/
│       ├── screens/     draft, history, settings (general / sound / theme / data / review), about
│       ├── components/  shared composables
│       ├── navigation/  top-level destinations
│       ├── image/       brawler avatars loaded from assets
│       └── theme/       MaterialKolor scheme, typography, semantic + team colors
├── assets/              brawlers, maps, modes, meta JSON
└── res/                 strings (en / zh-rCN / zh-rTW), icons, raw sound effects
```

## Community & Contributing

- **Discord** — [Join the server](https://discord.gg/RXM7E5e4U) for draft feedback, bug reports and translation help.
- **QQ group** — `1056621315` ([join](https://qm.qq.com/q/yJm7ocJ5fO)) for release announcements and troubleshooting.
- **Issues** — [Open an issue](https://github.com/Dhik0/ChesStars/issues) for bugs and feature requests.
- **Translations** — every string is a plain `strings.xml` entry. Want your language in the app? Open an issue and claim it; adding one is a small, self-contained change.


## License

ChesStars is released under the **GNU General Public License v3.0** — see [LICENSE](LICENSE). You are free to use, study, share and modify it. If you distribute a modified version, it must stay under the same license with its source available.

Brawl Stars and all related assets and trademarks belong to Supercell. ChesStars is **unofficial fan content**, not affiliated with, endorsed by, or sponsored by Supercell, and is used under the [Supercell Fan Content Policy](https://www.supercell.com/fan-content-policy). The GPL covers this project's own source code only, not Supercell's assets.
