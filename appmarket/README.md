# AppMarket 预编译集成（system_ext 特权应用）

- 包名：`top.nkbe.appmarket`；安装位置：`/system_ext/priv-app/AppMarket/AppMarket.apk`
- 上游/源码：`HyperPlusQ/AppMarket-Material`（KMP + Compose M3E）
- 版本：**v2.6.1 正式版**（GitHub Release `v2.6.1-material`；versionName `2.6.1` / versionCode `305`；含 12-19 晚间的修复：音频焦点/通知/安装器/平行视窗等，见上游 CHANGELOG [2.6.1]）
- 来源：GitHub Actions 由上游仓库另一会话构建并发布（`v2.6.1-material` tag，2026-12-19）——使用统一发布密钥签名（与 302/2.6.0-a2a7000 同证书 `1446d153…`；352 等后续版本可同签名覆盖安装）
- 文件：`AppMarket-v2.6.1.305.apk`，5,079,546 B
- sha256：`4df99e9e2833ceb434956788c8853d76e64d693695c75cb5da9d0e5382864ede`
- 签名：`CN=HyperPlusQ AppMarket, OU=AppMarket-Material, O=HyperPlusQ, C=CN`（SHA-256 `1446d1539ad0c55e66fa02a2c35d002b7a512300691c4458b79bd0507981a64a`）——**统一发布密钥**（repo secrets `SIGNING_KEY`/`KEY_PASSWORD`/`ALIAS=appmarket`；keystore/密码在 `D:\Legion Y900\AppMarket-artifacts\signing\`，勿入库）。
- 本模块以 `presigned: true` 原样打包，不改签名（`appmarket/Android.bp`：`android_app_import`，`privileged: true`，`system_ext_specific: true`，`dex_preopt: { enabled: false }`）。
- 权限：
  - 白名单 `privapp-permissions-appmarket.xml`：`android.permission.INSTALL_PACKAGES`（signature|privileged，需 allowlist 才授予）
  - manifest 其余权限：`UPDATE_PACKAGES_WITHOUT_USER_ACTION`（normal，安装即授予）、`REQUEST_INSTALL_PACKAGES`、`REQUEST_DELETE_PACKAGES`、`QUERY_ALL_PACKAGES`、`POST_NOTIFICATIONS`、`POST_PROMOTED_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`INTERNET`、`ACCESS_NETWORK_STATE`、`WAKE_LOCK`、`READ/WRITE_EXTERNAL_STORAGE`(maxSdk 28)；可选/未知：`moe.shizuku.manager.permission.API_V23`（Shizuku）、`com.xiaomi.permission.ACCESS_SECURITY_DEVICE_CREDENTIAL`、`com.android.permission.GET_INSTALLED_APPS`（未定义权限，忽略）
- 应用内「系统特权」安装方式（`PrivilegedInstallerBackend` / `PrivilegedInstallationCapability`）要求：
  1. `ApplicationInfo.FLAG_SYSTEM`（system_ext priv-app 满足）
  2. `checkSelfPermission(INSTALL_PACKAGES) == GRANTED`（依赖本 allowlist）
  3. `checkSelfPermission(UPDATE_PACKAGES_WITHOUT_USER_ACTION) == GRANTED`（normal 权限自动授予）
  4. 会话 `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`；系统侧 `PackageInstallerSession`（`getUserActionRequirement`）判断调用方持有 `INSTALL_PACKAGES` 即返回 `USER_ACTION_NOT_NEEDED`（`isInstallPermissionGranted` 分支）→ 新装/更新均无需用户确认；`UPDATE_PACKAGES_WITHOUT_USER_ACTION` 用于「更新已有安装」分支。
- 升级/更新：后续 release 经统一密钥签名后：同签名可直接覆盖安装本系统内置 305（versionCode 更高），应用内检查更新（指向本仓库 `releases/latest`）也可下载安装；若需系统级替换 → 更新 `appmarket/AppMarket.apk` 后重编 `m systemextimage` 刷 system_ext。签名统一说明见 `D:\Legion Y900\AppMarket\RELEASE-SIGNING.md`。
