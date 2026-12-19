# AppMarket 预编译集成（system_ext 特权应用）

- 包名：`top.nkbe.appmarket`；安装位置：`/system_ext/priv-app/AppMarket/AppMarket.apk`
- 上游/源码：`HyperPlusQ/AppMarket-Material`（KMP + Compose M3E）
- 版本：v2.6.0（versionName `2.6.0` / versionCode `301`）
- 发布：GitHub release `v2.6.0-material`（CI 2026-12-19 04:23 UTC 构建）；asset `AppMarket-v2.6.0.301.apk`，5,079,542 B
- sha256：`D0324EED980F936BF8E982C019743F519691E0A2D7A0680B15D9D56ACA019B0C`
- 签名：`C=US, O=Android, CN=Android Debug`（SHA-256 `f76fa61f9c13fd3d8ff824d572a52de54e0478622cccd224285c0534489aadce`）；CI 的签名 secrets 未配置时 workflow 回退 debug 签名；本模块以 `presigned: true` 原样打包，不改签名。
- 权限：
  - 白名单 `privapp-permissions-appmarket.xml`：`android.permission.INSTALL_PACKAGES`（signature|privileged，需要 allowlist 才授予）
  - manifest 其余权限：`UPDATE_PACKAGES_WITHOUT_USER_ACTION`（normal，安装即授予）、`REQUEST_INSTALL_PACKAGES`、`REQUEST_DELETE_PACKAGES`、`QUERY_ALL_PACKAGES`、`POST_NOTIFICATIONS`、`POST_PROMOTED_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`INTERNET`、`ACCESS_NETWORK_STATE`、`WAKE_LOCK`、`READ/WRITE_EXTERNAL_STORAGE`(maxSdk 28)；可选/未知：`moe.shizuku.manager.permission.API_V23`（Shizuku）、`com.xiaomi.permission.ACCESS_SECURITY_DEVICE_CREDENTIAL`、`com.android.permission.GET_INSTALLED_APPS`（未定义权限，忽略）
- 应用内「系统特权」安装方式（`PrivilegedInstallerBackend` / `PrivilegedInstallationCapability`）要求：
  1. `ApplicationInfo.FLAG_SYSTEM`（system_ext priv-app 满足）
  2. `checkSelfPermission(INSTALL_PACKAGES) == GRANTED`（依赖本 allowlist）
  3. `checkSelfPermission(UPDATE_PACKAGES_WITHOUT_USER_ACTION) == GRANTED`（normal 权限自动授予）
  4. 会话 `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`；系统侧 `PackageInstallerSession`（`getUserActionRequirement`）判断调用方持有 `INSTALL_PACKAGES` 即返回 `USER_ACTION_NOT_NEEDED`（`isInstallPermissionGranted` 分支）→ 新装/更新均无需用户确认；`UPDATE_PACKAGES_WITHOUT_USER_ACTION` 用于「更新已有安装」分支。
- 更新方式：替换 `AppMarket.apk` 后重编 `m systemextimage` 并刷 system_ext；同包名/同签名（debug key）覆盖升级。若将来改用正式 release keystore 签名，需同步替换。
