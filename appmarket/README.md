# AppMarket 预编译集成（system_ext 特权应用）

- 包名：`top.nkbe.appmarket`；安装位置：`/system_ext/priv-app/AppMarket/AppMarket.apk`
- 上游/源码：`HyperPlusQ/AppMarket-Material`（KMP + Compose M3E）
- 版本：**v2.6.0 新版构建**（`main@a2a7000`；versionName `2.6.0-a2a7000` / versionCode `302`）
- 来源：GitHub Actions run #3（2026-12-19 07:45 UTC，workflow_dispatch on `main@a2a7000`，含 `fix(today)` 头条修复；非 tag 构建名后缀 `-a2a7000`）+ 统一发布密钥重签
- 文件：`AppMarket-v2.6.0-a2a7000(302).apk`，5,079,558 B
- sha256：`06566019cc6e8f114b75a1ba9356d8990ad17f8e4b6d7fa0015a44b33d1a73a9`
- 签名：`CN=HyperPlusQ AppMarket, OU=AppMarket-Material, O=HyperPlusQ, C=CN`（SHA-256 `1446d1539ad0c55e66fa02a2c35d002b7a512300691c4458b79bd0507981a64a`）——**统一发布密钥**（repo secrets `SIGNING_KEY`/`KEY_PASSWORD`/`ALIAS=appmarket`；keystore/密码在 `D:\Legion Y900\AppMarket-artifacts\signing\`，勿入库）。CI 自本 run 起所有构建（main/tag）同签名；此前 301 release 为临时 debug 签名（`f76fa61f…`），不可与 302 互相覆盖。
- 本模块以 `presigned: true` 原样打包，不改签名（`appmarket/Android.bp`：`android_app_import`，`privileged: true`，`system_ext_specific: true`，`dex_preopt: { enabled: false }`）。
- 权限：
  - 白名单 `privapp-permissions-appmarket.xml`：`android.permission.INSTALL_PACKAGES`（signature|privileged，需 allowlist 才授予）
  - manifest 其余权限：`UPDATE_PACKAGES_WITHOUT_USER_ACTION`（normal，安装即授予）、`REQUEST_INSTALL_PACKAGES`、`REQUEST_DELETE_PACKAGES`、`QUERY_ALL_PACKAGES`、`POST_NOTIFICATIONS`、`POST_PROMOTED_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`INTERNET`、`ACCESS_NETWORK_STATE`、`WAKE_LOCK`、`READ/WRITE_EXTERNAL_STORAGE`(maxSdk 28)；可选/未知：`moe.shizuku.manager.permission.API_V23`（Shizuku）、`com.xiaomi.permission.ACCESS_SECURITY_DEVICE_CREDENTIAL`、`com.android.permission.GET_INSTALLED_APPS`（未定义权限，忽略）
- 应用内「系统特权」安装方式（`PrivilegedInstallerBackend` / `PrivilegedInstallationCapability`）要求：
  1. `ApplicationInfo.FLAG_SYSTEM`（system_ext priv-app 满足）
  2. `checkSelfPermission(INSTALL_PACKAGES) == GRANTED`（依赖本 allowlist）
  3. `checkSelfPermission(UPDATE_PACKAGES_WITHOUT_USER_ACTION) == GRANTED`（normal 权限自动授予）
  4. 会话 `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`；系统侧 `PackageInstallerSession`（`getUserActionRequirement`）判断调用方持有 `INSTALL_PACKAGES` 即返回 `USER_ACTION_NOT_NEEDED`（`isInstallPermissionGranted` 分支）→ 新装/更新均无需用户确认；`UPDATE_PACKAGES_WITHOUT_USER_ACTION` 用于「更新已有安装」分支。
- 升级/更新：后续 release（如 v2.6.1+）经统一密钥签名后：同签名可直接覆盖安装本系统内置 302（versionCode 更高），应用内检查更新（指向本仓库 `releases/latest`）也可下载安装；若需系统级替换 → 更新 `appmarket/AppMarket.apk` 后重编 `m systemextimage` 刷 system_ext。签名统一说明见 `D:\Legion Y900\AppMarket\RELEASE-SIGNING.md`。
