[简体中文](README.md) | [English](README.en.md) | [繁體中文](README.zh-TW.md)

<div align="center">

<img src="docs/assets/chesstars-icon.png" width="120" height="120" style="border-radius: 24px;" alt="ChesStars Icon" />

# ChesStars

**An app for real-time prediction and recommendations in Brawl Stars Ranked BP**

[![GitHub Release](https://img.shields.io/github/v/release/Dhik0/ChesStars?style=flat-square&logo=github&color=black)](https://github.com/Dhik0/ChesStars/releases)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/platform-Android%209%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#build-from-source)
[![Kotlin](https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](#tech-stack)
![Downloads](https://img.shields.io/github/downloads/Dhik0/ChesStars/total?color=brightgreen)

</div>


## Project status

| | |
| :--- | :--- |
| **ChesStars** — native Android (this repository) | ✅ Released · Android 9+ · Download here -> [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |
| **[ChesStars-Web](https://github.com/Dhik0/ChesStars-Web)** | ✅ Stable · Web / iOS / PC |

## Why ChesStars

Ranked BP gives you only about twenty seconds per ban and per pick. ChesStars is built for those twenty seconds — no more guessing on bans and picks.

### Symmetric Counter Engine

Most BP tools rank brawlers by popularity alone. ChesStars looks at **both** sides: every ban or pick you enter recalculates the recommendations, accounting both for who you counter and who is already countering you. Candidates are ranked by an **overall recommendation score** — a composite verdict, not a single win rate.

### Fast · Zero Tracking

All recommendation logic runs locally on your phone, using non-real-time data — every tap needs no network round trip.

- No account, no sign-in, no player tag, no Supercell account linking.
- No analytics, no ads, no telemetry — your picks never leave this phone.
- It is a standalone companion tool and never touches your game client or game account.

The only optional network action is checking for a newer dataset or a new version; skip it and the app is completely offline.

### Quick and Easy

One screen, one hand. Tap a slot to fill it, long-press for details, undo when you pick wrong. No tutorial, no setup — you are drafting within a minute.

### Multilingual

Built in with **English**, **简体中文** and **繁體中文**, and follows your system language on first launch.

## Screenshots

> Captured from **ChesStars 2.1.0** (Android).

<table>
  <tr>
    <td align="center" rowspan="2" width="36%" valign="middle">
      <img src="docs/screenshots/draft-board-en.png" width="260" alt="Ban and Pick board" /><br />
      <sub>BP board</sub>
    </td>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-grand-final.jpg" width="480" alt="World Finals Grand Final on stage, Safe Zone, score 3-3" /><br />
      <sub>The Grand Final on stage, Safe Zone</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="middle">
      <img src="docs/screenshots/worlds-penny-pick.jpg" width="480" alt="Penny announced on the big screen as the final pick" /><br />
      <sub>Penny called as the sixth pick</sub>
    </td>
  </tr>
</table>

> **Validated on a real World Finals draft.** The board on the left recreates the BP Safe Zone from the Grand Final — blue side, last pick. Penny was among the engine's candidates for that pick.

## Download & install
Download here -> [Releases](https://github.com/Dhik0/ChesStars/releases/latest) |

## Community & feedback

- **Discord** — [Join the server](https://discord.gg/RXM7E5e4U): ranked BP advice, bug reports and translation help.
- **QQ group** ([join](https://qm.qq.com/q/yJm7ocJ5fO)): release announcements and troubleshooting.
- **Translations** — every string is a `strings.xml` entry. Want the app in your language? Open an issue and claim it.

## License

This project is open source under the **GNU GPLv3** license — issues and PRs are welcome.

Brawl Stars and all related assets and trademarks belong to Supercell. ChesStars is **unofficial fan content**, not affiliated with, endorsed by, or sponsored by Supercell, and is used under the [Supercell Fan Content Policy](https://www.supercell.com/fan-content-policy). The GPL covers this project's own source code only, not Supercell's assets.
