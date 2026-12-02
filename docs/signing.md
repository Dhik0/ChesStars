# ChesStars 签名迁移说明

适用于 `2.5.1`（versionCode 18）。本次迁移只改签名与构建配置，不改业务逻辑、主题和 UI。

## 结论

- 最低系统版本提高到 Android 9 / API 28（`minSdk = 28`）。
- release 构建输出 unsigned APK，再由签名脚本离线签名。
- 只启用 APK Signature Scheme v3；v1、v2 关闭。
- 通过 lineage 携带旧证书到新证书的 Proof-of-Rotation，Android 9+ 可覆盖安装旧签名版本。
- 旧 key 只用于生成一次 lineage，不再参与后续签名。

## 密钥材料

| 用途 | 路径 | alias | 证书 SHA-256 |
| --- | --- | --- | --- |
| 旧签名（仅生成 lineage） | `D:\ChesStars-signing\old\chesstars.keystore` | `123456` | `76:BA:B7:18:11:63:3A:69:58:25:24:1C:91:FB:08:73:5F:BE:81:BE:E3:C8:16:E1:AE:29:FB:B9:3A:15:5E:36` |
| 新 release 签名 | `D:\ChesStars-signing\new\chesstars-release.jks` | `chesstars-release` | `BD:30:6B:EE:7F:3D:42:8D:5A:74:F8:E2:FF:03:7C:C0:FD:DE:ED:76:47:59:64:58:7B:19:82:8D:4B:C0:09` |

新证书：RSA 4096，有效期到 2056-11-24。密码不记录在任何文件、脚本或文档中。

工作区根目录的 `chesstars.keystore` 已从 Git 索引移除，但本地文件保留；`.gitignore` 已忽略 `*.keystore`、`*.jks`、`keystore.properties`。不重写 Git 历史，因此历史提交中已有的密钥材料需按内部安全流程另行处理。

## Lineage

文件：`app/chesstars.lineage`。

生成命令（密码由 apksigner 交互输入，不使用明文参数，不写入文件）：

```powershell
& "D:\Android\Sdk\build-tools\36.0.0\apksigner.bat" rotate --out "D:\ChesStars\app\chesstars.lineage" --old-signer --ks "D:\ChesStars-signing\old\chesstars.keystore" --ks-key-alias 123456 --new-signer --ks "D:\ChesStars-signing\new\chesstars-release.jks" --ks-key-alias chesstars-release
```

实际执行时请选择 `<sdk>\build-tools` 下版本号最大的目录。

校验：

```powershell
& "D:\Android\Sdk\build-tools\36.0.0\apksigner.bat" lineage --in "D:\ChesStars\app\chesstars.lineage" --print-certs
```

输出应包含两个节点：`76:BA...5E:36`（旧）和 `BD:30...C0:09`（新）。

## 构建与签名

```powershell
.\gradlew.bat assembleRelease
.\scripts\sign-release.ps1 -ApkPath "app\build\outputs\apk\release\app-release-unsigned.apk"
```

脚本行为：

1. 从 `local.properties`、`ANDROID_HOME`、`ANDROID_SDK_ROOT` 定位 SDK，并选择最高版本 build-tools。
2. 读取新 keystore 密码到进程内环境变量 `NEW_STORE_PASS`，不写文件、不回显。
3. `zipalign -p -f 4` 对齐 unsigned APK。
4. `apksigner sign` 使用 lineage，仅启用 v3，`--min-sdk-version 28`，并显式指定 `--rotation-min-sdk-version 28`。该参数不可省略：默认值是 33，会让 API 33 以下仍要求用旧 key 生成 v3 块，从而报 `do not cover the SDK range for V3 support`；指定为 28 后由新 key 覆盖全部支持范围，旧 key 无需参与签名。
5. `apksigner verify --print-certs -v --min-sdk-version 28`，报告写入 `build/signing-report.txt`。
6. 输出同目录的 `*-signed.apk`。

手工校验命令：

```powershell
& "D:\Android\Sdk\build-tools\36.0.0\apksigner.bat" verify --print-certs -v --min-sdk-version 28 "D:\ChesStars\app\build\outputs\apk\release\app-release-unsigned-signed.apk"
```

预期：`v1 scheme: false`、`v2 scheme: false`、`v3 scheme: true`；signer 证书指纹为 `BD:30...C0:09`。

## 升级基线

`D:\ChesStars-signing\baseline\ChesStars-v2.5.0-beta.apk`，由旧 key 签名（v2），仅用于覆盖升级测试和应急回退，不要覆盖。

## 旧 key 封存

- `D:\ChesStars-signing\old\chesstars.keystore` 保持只读封存，限制访问，不加入日常构建。
- 不再用旧 key 签署任何 2.5.1 或后续版本。
- 迁移完成后只依靠 lineage 证明证书连续性。

## 应急回滚

- v3-only 在 API 28 上覆盖失败时：停止发布并报告，不要擅自改回旧 key 签新包。
- 用户回退：导出备份 → 卸载 → 安装 baseline 的 2.5.0-beta → 导入备份。
- 如需临时发布改签名策略的修复版，必须另行决策并重新规划 lineage，不在本次 P0 范围内。
