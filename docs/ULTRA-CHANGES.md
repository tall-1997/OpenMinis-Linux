# ultra 分支修改清单（基线：上游 OpenMinis 1.16，`91901db`）

> 本文件记录 ultra 分支相对上游 OpenMinis/OpenMinis `main`（基线 tag：**1.16**，提交 `91901db`）
> 的**全部修改**，用于后续跟随上游更新基线时快速定位冲突面与重新移植点。
> 每次基线变更（rebase 到新上游 tag）后请同步更新本文件。
>
> 历史：2026-12-19 已把 ultra 从 1.15（`1a71df0`）整体 rebase 到 1.16（`91901db`），
> 1.15 时代 21 个提交全部重新应用；详见第七节「1.16 rebase 合并记录」。

## 一、基线与版本方案

| 项 | 值 | 说明 |
|---|---|---|
| 基线 | 上游 `91901db`（tag `1.16`，versionCode 48） | `git merge-base ultra origin/main` 应等于或接近基线 |
| applicationId | `com.openminis.ultra` | 独立安装，与 `com.openminis.app` / `com.openminis.linux` 并存，数据不迁移 |
| namespace | `com.openminis.app`（不变） | 与上游一致，JNI/R 类/MainActivity 类名都不受影响 |
| versionCode | 上游vc×1000 + 提交数后缀 | `upstreamVersionCode(48) × 1000 + git rev-list --count 91901db..HEAD`，按提交自动递增（当前 `48025`，首发正式版 `1.16.025`） |
| versionName | 上游版本名 + 提交数后缀 | `1.16.` + 三位提交数（如 `1.16.025`） |
| 签名 | fork 仓库的 `src/android/release.keystore`（跟踪在 git） | `MINIS_UPLOAD_*` 环境变量 → `src/android/signing.properties` → `release.keystore` → debug；1.16 自有的 `MINIS_KEYSTORE_*`（`minis` 配置）保留为第二优先级，两者并存（见第三节） |

## 二、提交清单（按移植批次，rebase 后哈希）

| 提交 | 主题 | 关键文件 |
|---|---|---|
| `b5d4527` | 人格文件长度不再截断 | `agent/SoulStore.kt`（isOverLimit 恒 Ok）、`config/ConfigBuiltins.kt`（soul.body）、`ui/settings/SoulSettingsScreen.kt`、strings |
| `b5e61e9` | 自定义导入人格文件 | 新增 `agent/PersonaPromptLibrary.kt`、`agent/PersonaSessionOverride.kt`、`tools/AtomicFileWrite.kt`、`ui/settings/SoulPromptEditorScreen.kt` + 3 个单测；`SoulStore.identitySection` 改三参；`ChatViewModel.buildSystemPrompt` 接线 |
| `983f2bf` | 厂商图标资源 | `res/raw` 358 + `res/raw-night` 137 个 `ic_brand_*.svg`；coil-svg 依赖 + `MinisApp` SvgDecoder |
| `0fd02a9` | 图标核心层 | 新增 `ui/chat/ModelBrandIconMap/Resolver/Icon`、`BrandAccent`、`VendorMark`、`tools/BrandKeywordSources` + 契约测试 |
| `90f2e14` | 图标接线 | `ChatModelPickerSheet`（3 处）、`ProviderDetailScreen`、`UsageStatsScreen`、`ChatScreen` 顶栏；`SettingsRow` 增加 leading 槽位 |
| `42be673` | Root/su 首选提权 | 新增 `sandbox/offload/SuOffloadHandler.kt`、`offload/HostSuFallback.kt`、`HostSuManager.kt`、`sandbox/offload/OffloadDenial.kt`、`sandbox/BoundedOutputBuffer.kt`、`security/ShellArgv.kt`；`ShizukuManager.runProcess` lane 分派；`MinisApp` 注册 android-su/su |
| `0a17a8c` | Ubuntu 24.04 沙箱 | `scripts/prepare_android_sandbox.sh` 重写；`RootfsManager` ubuntu 化；新增 `PRootArgv`/`RootfsTar`/`RootfsStaging`/`GuestAptScript`/`CaBundle`/`OpenSslSubjectHash`/`SandboxResourceGate`；`PRootKernel` 三路合并；`assets/default_mount` 新增 apt/CA/mirror 资产组；gradle noCompress + tgz |
| `622cfea` | CI 流水线 | `.github/workflows/android-apk.yml`（ultra 版）、`native-deps.yml`、`sandbox-assets.yml`、`scripts/ci/ensure-build-tools.sh`、`scripts/build_libunwind_aarch64.sh` |
| `e2020a0` | 签名 keystore | `src/android/release.keystore`（fork 的公开上传证书） |
| `df502c1` `f55b041` | 云端编译修复 | PRootKernel/RootfsManager 合并区修复（详见各提交说明） |
| `697b29b` | 系统提示 Ubuntu 化 | SoulStore 身份模板、HelperRunner、AgentTools、ChatViewModel 系统提示；alpine-rootfs 路径残留修复 |
| `dee0803` | 特权后端 UI | `OffloadPermissionScreen` su_cli 卡片（挂在 1.16 的 Device control 分组内）、新增 `SuPermissionScreen`、`Routes.HOST_SU`、DeepLink、su 权限字符串（en/zh，其余 locale 回退英文） |
| `6e77c52` | 品牌切换 Minis Ultra | applicationId/version、53 个 launcher 图标、签名链、全部 locale 已有文案品牌化、包名依赖点 |
| `dbdda9b` | 修改清单文档 | 本文件（docs/ULTRA-CHANGES.md） |
| `be7ff25` | 顶层版本变量修复 | `build.gradle.kts` 顶层 `val`（曾误写在 defaultConfig 内导致 DSL 编译失败） |
| `03164a4` | 清单文档修正 | 补提交清单、版本号规则改为顶层 val |
| `57a7f97` | 版本后缀按提交自动递增 | `build.gradle.kts` 用 `git rev-list --count <baseline>..HEAD` 算后缀；workflow 的 Read app version 同步改为 git 计算（`ultraSuffix` 表达式体已去掉 return，合并了原 `92066e1` 修复） |
| `c4d244e` `3add5b6` | 清单文档补 1.16 对照 | 1.16 功能核查 + §五 修正（内容已并入本版） |
| `648d2de` | **1.16 rebase 收尾修复** | 详见第七节：build.gradle 重复变量、删除被 1.16 淘汰而 rebase「复活」的 `SystemPermissionsScreen.kt`、workflow 基线/包名、1.16 新测试断言按 ultra 行为与品牌对齐 |
| `7640246` | **全量单测适配** | 详见第七节：PRootArgv 恢复 1.16 `awaitListening` 门控、人格导入走 `safeLaunchPicker`、人格编辑页用 `DocumentEditorField`、A11y help 80 列折行；按新布局/品牌更新一批 1.16 测试 |
| `b327bc0` | **对抗审查修复** | 详见第七节：1.16 新增文案/语言补品牌化；WebView 407 REALM 还原为协议值；privacy/安全与 Ubuntu 移植遗漏（busybox→coreutils、ShellTempCleaner、FileProvider、Alpine 文案）；ndkVersion 固定 29；sandbox-assets 去掉旧名回退；su 详情页/入参加固；Restore Default 不覆盖编辑器保存；-c 多 token / 未知选项拒绝 |

> 原 1.15 哈希对照：`0271667→b5d4527`、`5916f0d→b5e61e9`、`b5676d2→983f2bf`、`585903a→0fd02a9`、
> `1fabe8f→90f2e14`、`a5d65dd→42be673`、`5dca73d→0a17a8c`、`94e4f8e→622cfea`、`51f1374→e2020a0`、
> `8378891→df502c1`、`be2323e→f55b041`、`b6bdc6d→697b29b`、`fb0bade→dee0803`、`14286f6→6e77c52`、
> `06ce84c→dbdda9b`、`edcdefa→be7ff25`、`62db17a→03164a4`、`fc69aa3→57a7f97`（`92066e1` 已并入、rebase 时丢弃）、
> `3614562→c4d244e`、`be95c59→3add5b6`。

## 三、功能域 → 文件映射（rebase 时重点盯这些）

### 人格（不截断 + 导入）
- `agent/SoulStore.kt`：`isOverLimit` 恒 Ok（1.16 的 `SoulBodyLimitCheck.OverLimit(count, cap)` 结构保留但不再产生）；
  `identitySection(context, providerInstanceId, sessionId)` 三参；`IDENTITY_TEMPLATE` = Minis Ultra + Ubuntu24.04/arm64；
  `soulEditHint` 无上限文案；1.16 新增的 `SoulUserProfile` 用户称呼/头像与 `userAddressLine` 保留
- `agent/PersonaPromptLibrary.kt` / `PersonaSessionOverride.kt`：全新文件；`sessionPersonaFile` 用 `minis-sessions/<id>/`
- `ui/settings/SoulSettingsScreen.kt`：1.16 的用户资料段（称呼/头像裁剪）+ ultra 人格库段（导入/下拉/删除/编辑入口）并存；
  Save 只写身份字段，正文交给 `SoulPromptEditorScreen`；`isDirty` = metadata 变化 / pendingRestoreBody / userDirty；
  `soulBodyCountTextAndroid` 为 internal 纯 token 计数（无上限文案）
- `ui/settings/SoulPromptEditorScreen.kt`：全新文件
- `config/ConfigBuiltins.kt`：`registerSoul` 无上限 + `soul.body` 描述
- `ui/chat/ChatViewModel.kt`：`buildSystemPrompt` 里 `personaProviderInstanceId` / `personaSessionId` 解析
- 说明：1.16 新增的 `SoulBodyLimitTest` 已改为断言 ultra 的无上限行为；`PersonaScopePriorityTest` 中依赖
  1.15 `MemoryRepository.loadGlobalMemoryFragment(sessionScoped=…)` 的用例随 1.16 改回单一后台记忆语义一并移除

### 厂商图标
- 资源：`res/raw/ic_brand_*.svg` × 358、`res/raw-night/` × 137
- 代码：`ui/chat/ModelBrand*.kt`、`BrandAccent.kt`、`VendorMark.kt`、`tools/BrandKeywordSources.kt`
- 接线：`ChatModelPickerSheet.kt`、`ProviderDetailScreen.kt`、`UsageStatsScreen.kt`、`ChatScreen.kt`（topBarBrandSlug）、
  `SettingsComponents.kt`（`SettingsRow.leading`，1.16 新增的 `below` 参数保留）
- 构建：`build.gradle.kts` 的 `io.coil-kt:coil-svg`；`MinisApp.newImageLoader` 的 `SvgDecoder.Factory()`

### 提权（su 首选 → Shizuku 兜底）
- 执行层：`sandbox/offload/SuOffloadHandler.kt`（含顶层 `HOST_SU_MAX_TIMEOUT_MS`）、`offload/HostSuFallback.kt`、`offload/HostSuManager.kt`
- 分派点：`offload/ShizukuManager.kt` 的 `runProcess()` 三分派（所有 Shizuku 消费者自动继承 su 兜底）
- 注册：`MinisApp.kt` 注册 `android-su` / `su`；`OffloadPermissionManager` 的 `su_cli` = BYPASS + `isRegistered()`
- 安全边界：块设备/根删除硬拒绝（`SuOffloadHandler.hostRefusal`，依赖 `security/ShellArgv.kt`）
- UI：`OffloadPermissionScreen` 的 su 卡片挂在 1.16 重构后的 **Device control 分组**内（Shizuku 卡片之后，`sectionHeaderRes = null`
  共用分组标题；`PermissionsPage.Section.*` 结构、`focusDeviceControl` 保留）；`SuPermissionScreen` + `Routes.HOST_SU`
  + DeepLink `host-su|android-su|su|shizuku`；`SYSTEM_PERMISSIONS` 别名路由同样传 `onOpenHostSu`

### Ubuntu 24.04 沙箱
- 构建：`scripts/prepare_android_sandbox.sh`（ubuntu-base arm64 三档 URL + gzip 门禁）
- 核心：`sandbox/RootfsManager.kt`（`ubuntu-rootfs` 目录、`configureUbuntuGuest`、CA 注入、dpkg/pip world、minis-mirror、
  legacy alpine 清理）、`PRootArgv.kt`、`RootfsTar.kt`、`RootfsStaging.kt`、`GuestAptScript.kt`、`CaBundle.kt`、
  `OpenSslSubjectHash.kt`、`SandboxResourceGate.kt`（仅 aptMutex）
- 环境：`PRootKernel.kt`（TMPDIR/SSL_CERT_* 注入、boot 串行化、commonArgv 统一 argv）
- overlay：`assets/default_mount/etc/apt/*`、`etc/dpkg/*`、`etc/pip.conf`、`usr/local/bin/{apt,apt-get,dnf,yum,minis-apt-wrap,minis-ca-dedup,minis-mirror}`、`usr/local/lib/minis/{apt-lock.sh,offline.sh}`
- 1.16 保留特性：`ContainerDns` 自定义 DNS、`GIT_CONFIG core.createObject=rename`、`GitConfigMigration`、`SessionMounts`、`MirrorSpeedTestViewModel`
- **DNS（1.16 × ultra 合并）**：`refreshDns(linkProperties, noNetwork)`（1.16 的默认网络回调修复 + `@Synchronized` + `writeResolvConf` 未变不写 + `ShellTransparentNet.sync`）
  仍然使用；`autoResolvConf(domains, servers)` 改为 ultra 的组合规则：系统 DNS 保序在前、去重、始终补 `DNS_FALLBACK_SERVERS`
  （`223.5.5.5`, `8.8.8.8`）、最多 `MAX_NAMESERVERS=3`；`ensureResolvConfCurrent()` 在每个 `prootLoaderEnv()` 中节流 30s
  调 `refreshDns()` 兜底错过回调的 DNS 变化。`SandboxDnsDefaultNetworkTest` 的 fallback 期望已按此更新
- `minis.sh`：ultra 的 Ubuntu 环境段（TMPDIR/TLS/内存预算）与 1.16 新增的 PATH 引号清洗段合并保留

### 品牌（Minis Ultra）
- `build.gradle.kts`：applicationId `com.openminis.ultra`、动态版本（`upstreamVersionCode=48`、`upstreamVersionName="1.16"`、
  `ultraBaseline="91901db"`）、双签名链、`RELEASE_REPO = tall-1997/OpenMinis-Linux`、1.16 的 `statsBuildValue` 等保留
- **签名链合并**：`signingConfigs` 同时可有 1.16 的 `minis`（`MINIS_KEYSTORE_PATH/PASSWORD/KEY_ALIAS`）与 ultra 的 `releaseUpload`
  （`MINIS_UPLOAD_STORE_FILE`/`MINIS_UPLOAD_*` 环境变量 → `src/android/signing.properties` → 仓库内 `src/android/release.keystore`）；
  `releaseSigning` 优先 `releaseUpload`，其次 `minis`，最后 `debug`；`debug`/`perf` 的 `minisDebugSigning` 分支保留
- `AndroidManifest.xml`：`roundIcon`、`com.openminis.ultra.action.OPEN_WEBAPP`
- 包名依赖点：`res/xml/shortcuts.xml`（targetPackage）、`AppIconRepository.PACKAGE_NAME`、`MinisAccessibilityService.SERVICE_ID`、
  `DebugServer`/`DebugMethodRegistry`（run-as）、`security/ShellArgv.kt`（APP_DATA_ROOTS）、`ResourceWatermark(+Test)`、androidTest bind 路径
- 文案：全部 locale 的既有 `strings.xml`（23 个目录）+ Kotlin 内硬编码文案统一 `Minis Ultra`（规则 `\bMinis\b(?! Ultra)`）；
  ultra 新增的 key（人格库、su 权限）只维护 en(`values`)+zh(`values-zh`)，其它 locale 缺 key 时系统回退英文（与 1.15 ultra 相同）；
  1.16 新增的用户可见文案（OAuth 返回页、MCP 提示、Persona reminder 标记、导出页、X-Title、默认人格名等）也已品牌化，
  对应 1.16 测试断言同步更新（见 `648d2de`）
- 明确不改：namespace、私有 Intent action、JNI 符号、`minis://`、`minis-config` 等 CLI 名、`/var/minis`、SAF authority `com.openminis.minis.documents`
- 说明：未改 `src/ios`（iOS 源码保持上游 1.16），因此不改变任何 iOS 源码；iOS 对应的 Android 文案若上游有逐字 parity 测试，需按品牌更新测试（1.16 中涉及 OAuth/MCP 等的断言已更新）

### CI（Android APK）
- 触发：push `ultra`（构建 + 上传 Actions artifact）/ push tag `v*-ultra`（额外创建或更新 GitHub Release）/ PR to `main` / `workflow_dispatch`
- 发行 APK 文件名 = 更新协议：`minis-ultra-<versionName>-build<versionCode>-arm64-v8a.apk`（CI 的 Stage APK 步骤从 `build.gradle.kts` + git 计数动态算出）；
  symbols 仍为独立 artifact（`minis-ultra-symbols`）
- tag 发布：读取 `release-notes/github-release-<tag>.md` 为发行说明，Release 标题 `Minis Ultra <version>`，上传 `dist/` 顶层文件（APK、`libunwind.a` 等）
- 版本：workflow 的 `Compute ultra version suffix` 与 `Read app version` 均用 `git rev-list --count 91901db..HEAD`
  与 Gradle `ultraSuffix()` 同源；`upstreamVersionCode`/`upstreamVersionName` 从 `build.gradle.kts` 顶层读取
- `native-deps` 提供 `libproot.so`、`proot-aarch64`、`rclone.aar`；`sandbox-assets` 提供 `ubuntu-base.tar.gz`；
  `releaseUpload` 需要 `MINIS_UPLOAD_KEYSTORE_BASE64` 或 `MINIS_UPLOAD_STORE_PASSWORD` secrets（见 workflow「Upload keystore」步骤）

## 四、跟随上游更新的操作流程

```bash
cd D:\minis
git fetch origin                       # 上游 OpenMinis/OpenMinis
git rebase origin/main                 # 或 rebase 到指定 tag：git rebase <tag>
```

1. **预期冲突热点**（按 1.16 rebase 经验排序）：
   `ui/chat/ChatViewModel.kt`、`sandbox/RootfsManager.kt`、`sandbox/PRootKernel.kt`、`ui/settings/SoulSettingsScreen.kt`、
   `ui/settings/OffloadPermissionScreen.kt`、`ui/navigation/AppNavigation.kt`、`ui/settings/StorageUsageViewModel.kt`、
   `MinisApp.kt`、`config/ConfigBuiltins.kt`、`agent/SoulStore.kt`、`build.gradle.kts`、`strings.xml`（23 locale）
2. **冲突解决原则**：上游新特性优先保留（1.16 的 `SoulUserProfile`、`SoulIconCrop`、默认网络 DNS 回调、签名 `minis`、
   `PermissionsDeviceControl` 重构、`SettingsRow.below`、`statsBuildValue`、`statsChannel` 等）；我们的功能块按第三节原样保留；
   系统提示区冲突以上游新结构为骨架、把 Ubuntu/Minis Ultra 措辞套回去；被上游删除的文件（如 `SystemPermissionsScreen.kt`）不要因 rebase 复活
3. **版本号（按提交自动递增）**：后缀 = `git rev-list --count <baseline>..HEAD`，每次提交自动 +1。
   rebase 到新上游 tag 时，把 `build.gradle.kts` 顶层的 `upstreamVersionCode`、`upstreamVersionName` 改成新上游的值，
   把 `ultraBaseline` 换成新 tag commit；同时把 workflow 中两处 `git rev-list --count <baseline>..HEAD` 的基线改成同一个 sha
   （`91901db`）。不要保留静态的 `minisBaseVersionName`/`ultraVersionCode` 同名 val（会与动态计算重复定义）
4. **CI 版本读取**：workflow 的 "Compute ultra version suffix" / "Read app version" 与 Gradle `ultraSuffix()` 算同一个数
   （CI 用 `fetch-depth: 0` 保证全量历史），不要改回静态字面量。`sandbox-assets` 缓存键基于 `prepare_android_sandbox.sh` hash
5. **验证**：本地可用的 Gradle（AGP 8.7.3 + Gradle 8.14.3）先跑 `:app:compileGithubReleaseKotlin`（需先把 `deps/build/rclone/rclone.aar`
   放到 `src/android/app/libs/rclone.aar`）与 `:app:testGithubReleaseUnitTest`；推送后看 Actions 的 APK 构建；绿色后再真机冒烟（第六节）

## 五、已知未移植 / 有意不移植 / 已知限制

- fork 的 `sandbox/kernel`（预算/Guardian）、`sandbox/jobs`、`config` 重构（PrefsHandle/Registry）、
  `di.AppGraph`、CI 门禁体系、dev-suite 脚本组、MCP、iOS、Termux PTY 重构、SessionWorkspace 布局、jieba 词典 gz 压缩
- 上游 v1.14/v1.15/v1.16 的提交已全部包含在 ultra 基线 `91901db` 里；旧 fork 分支 `main` 上"未回移提交"是 fork 线的事，与 ultra 无关
- 旧 1.15 时代的"清单文档"提交在 rebase 后重写为 `dbdda9b` 等；`92066e1` 的修复已并入 `57a7f97`，无独立提交
- 本地 Windows 单测：上游 1.16 有若干「读源码/比 iOS/按 POSIX 权限位/依赖 POSIX 路径」的测试在 Windows 上天然失败（Linux CI 才可全绿）；
  另外 1.16 自带的地域缺口（如 `values-vi` 缺 66 个 key、20 个 locale 缺 200+ key）令 `VietnameseLocaleTest` 的两个 key/格式测试失败，非 ultra 引入
- 1.16 的 `MessageRepository.loadGlobalMemoryFragment(sessionScoped=…)` 被上游改回单一「后台上下文」语义，ultra 不再保留 1.15 的 standing-contract 版本

## 六、真机冒烟清单

- [ ] 启动器名称/图标为 Minis Ultra（浅色/深色/圆形）
- [ ] 设置 → 权限：Device control 分组出现「宿主 su」卡片（有 root 显示 FOUND，无 root 显示 NOT FOUND），点进详情可「执行 su -c id」；System permissions 别名路由也显示 su 卡片
- [ ] 设置 → 权限：1.16 的 Device control（无障碍 + Shizuku）、Privacy & data（含 Voice correction）、Agent self-configuration 分组正常
- [ ] 设置 → Soul：1.16 用户资料（称呼/头像裁剪）可编辑保存；ultra 人格文件行 + 下拉 + 「+」导入 .md/.txt；编辑页可保存；按供应商绑定
- [ ] 人格正文超长不再被拒/截断；计数为纯数字；保存身份字段不会覆盖磁盘上的正文
- [ ] 模型选择器/供应商详情/用量页/顶栏显示厂商 logo
- [ ] 首启装 Ubuntu rootfs：guest 内 `cat /etc/os-release` = Ubuntu 24.04；`apt-get update` 走 ports.ubuntu.com；`which bash` 为 GNU bash
- [ ] 模型回答中自述环境为 Ubuntu 24.04 + apt（不再出现 Alpine/apk）
- [ ] DNS：Auto 模式下 `/etc/resolv.conf` 为系统 DNS 在前 + `223.5.5.5`/`8.8.8.8`（最多 3 个）；自定义 DNS 模式按用户值写入；切换 Wi-Fi/蜂窝后自动刷新
- [ ] About 页版本显示 1.16.0xx；仓库链接指向 tall-1997/OpenMinis-Linux
- [ ] 签名：CI 发布的 APK 使用上传证书（可覆盖安装旧 ultra），非 debug 签名

## 七、1.16 rebase 合并记录（2026-12-19）

基线：`1.15`（`1a71df0`）→ `1.16`（`91901db`，2026-12-12）。rebase 采用 `git rebase 1.16`，21 个旧提交逐一重放；
20 个成功、1 个（`92066e1`）因修复已并入 `57a7f97` 被丢弃；随后 `648d2de` 做收尾修复。

### 1.16 的新实现与我们功能的对照（rebase 前核查，rebase 后仍成立）

| 清单项 | 1.16 实现？ | 1.16 情况 | ultra 处理 |
|---|---|---|---|
| 人格不截断 | ❌ 仍硬上限 | `SoulStore.kt` `BODY_TOKEN_LIMIT=3000`、`OverLimit(count, cap)`；`SoulSettingsScreen` 仍显示上限 | `isOverLimit` 仍恒 Ok；计数纯显示；`SoulBodyLimitCheck` 新结构保留 |
| 自定义人格库 | ❌ 无 | 新增 `SoulUserProfile`、`SoulIconCrop`（用户称呼/头像，不是人格库）；`identitySection(context)` 单参 | 全套保留并按新结构接线（`SoulSettingsScreen` 两段并存、Save 不覆盖正文） |
| 厂商图标 | ❌ 无 | `res/` 下 SVG=0；无 ModelBrand/VendorMark/BrandAccent；无 coil-svg | 全保留；`SettingsRow` 同时保留 `leading`（我们）与 `below`（1.16） |
| su 首选 / Shizuku 兜底 | ❌ 无 | `ShizukuManager.runProcess` 仅 binder；无 `su_cli` | 全保留；`OffloadPermissionManager.isRegistered()` 重新加回 |
| su 权限 UI | ❌ 无 | `OffloadPermissionScreen` 重构为 `PermissionsPage.Section` + `AccessibilityDeviceCard` + `IntegrationSection(agentPolicyRow/sectionHeaderRes)` | su 卡片插入 Device control 分组（Shizuku 卡片之后）；`SuPermissionScreen`/`HOST_SU` 路由/DeepLink 保留；`SYSTEM_PERMISSIONS` 别名路由补传 `onOpenHostSu` |
| Ubuntu 沙箱 | ❌ 仍 Alpine | `prepare_android_sandbox.sh` Alpine 3.21；`RootfsManager.rootfsDir=alpine-rootfs` | 全保留；`RootfsManagementScreen` 采用 1.16 重写版（不再含 Alpine 文案）；`StorageUsageViewModel` 用 1.16 `measureShell`，路径改 `ubuntu-rootfs` |
| 系统提示 Ubuntu+apt | ❌ 仍 Alpine/apk | `IDENTITY_TEMPLATE` 仍 Alpine；`ChatViewModel` 大改（4163 行）仍 apk | 重贴到 1.16 新提示文本；`HelperRunner`/`AgentTools` Ubuntu 化保留 |
| 品牌 Minis Ultra | ❌ 否 | `app_name=Minis`、applicationId `com.openminis.app`、旧图标；新增 `minis` 签名配置（`MINIS_KEYSTORE_*`） | 全保留；签名两套链共存，release 优先 `releaseUpload`；1.16 新文案同步品牌化，更新相应测试 |
| 版本自动递增 | ❌ 否 | `versionCode=48`、`versionName="1.16-beta.10"` 字面量 | 改为 `upstreamVersionCode=48`、`upstreamVersionName="1.16"`、`ultraBaseline="91901db"` |
| CI 流水线 | ❌ 无 workflows | 1.16 无 `.github/workflows` | ultra 三条 workflow 保留；基线改 `91901db`；APK 名/正文包名改 `com.openminis.ultra` |
| alpine-rootfs 残留 | n/a | 1.16 仍 Alpine，其自身 `alpine-rootfs` 正确 | ultra 改 Ubuntu 后相关路径/文案均为 `ubuntu-rootfs` |

### 关键冲突处理决定（rebase 时）

- `SoulSettingsScreen.kt`：1.16 用户资料段（states/保存时 `SoulUserProfile.applySettingsEdits`/脏检查 `userDirty`/头像裁剪对话框）
  与 ultra 人格库段并存；保存合并：读磁盘 user → `applySettingsEdits` → 身份-only 保存保留磁盘正文（`snapshot.body == body && pendingRestoreBody == null` 时重新读盘）；
  `soulBodyCountTextAndroid` 改 internal（`SoulPromptEditorScreen` 引用）
- `SoulStore.kt`：`BODY_TOKEN_LIMIT`/`tokenCount` 保留，`isOverLimit` 恒 Ok；`identitySection(context, providerInstanceId, sessionId)` 三参 +
  `persona-unlimited` 文案；1.16 的 `userAddressLine` 保留
- `ConfigBuiltins.kt`：`registerSoul` 保留；writer 的超限拒绝分支不再触发（注释标明不可达）
- `RootfsManager.kt`：`refreshDns(linkProperties, noNetwork)` 取 1.16 结构（默认网络回调参数 + `@Synchronized` + `writeResolvConf` 未变不写 + `ShellTransparentNet.sync`）；
  `autoResolvConf` 用 ultra 的 fallback 组合规则（见第三节）；`ensureResolvConfCurrent` 节流后直接 `refreshDns()`（`writeResolvConf` 自会比较未变跳过）；
  `ContainerDns` 自定义模式仍经 `writeResolvConf`；`minis.sh` 合并 Ubuntu 环境段 + 1.16 PATH 引号清洗
- `PRootKernel.kt`：1.16 新结构（`GLOBAL_SUBDIRS` 建目录、并发 map 等，来自 1.16 与后续提交）保留；ultra 的 Ubuntu boot 逻辑在后续提交（`f55b041` 等）中已重贴
- `build.gradle.kts`：版本动态变量 + `statsBuildValue` + `statsChannel` 保留；双签名链见第三节；删除 `edcdefa` 遗留的静态同名变量
- `StorageUsageViewModel.kt`：取 1.16 `measureShell()`（shellSize+shellTempSize），把内部 `alpine-rootfs` 改 `ubuntu-rootfs`
- `AppNavigation.kt`：1.16 的 `SYSTEM_PERMISSIONS` 别名路由 + ultra `HOST_SU` 路由；`PERMISSIONS` 与 `SYSTEM_PERMISSIONS` 两处 `OffloadPermissionScreen` 调用均补 `onOpenHostSu`
- `OffloadPermissionScreen.kt`：采用 1.16 重构版（`PermissionsPage`/`AccessibilityDeviceCard`/`VoiceCorrectionRows`），把 su 卡片插入 Device control 分组；不再有旧版 `AccessibilityDeviceCard`/独立 `SystemPermissionsScreen`
- `MinisApp.kt`：1.16 的 Accessibility 启动 + ultra su handler 注册并存
- `SettingsScreen.kt`：取 1.16 的 `FeedbackEnvironment.current(context).mailBody()` 版本，主题品牌化为 `Minis Ultra Feedback`
- `AccessibilityOffloadHandler` / `NotificationOffloadHandler` / `ShizukuOffloadHandler` / `CrashFileReporter` / `ExitInfoCollector` / `AgentForegroundService` / `AnthropicProvider` / `ChatViewModel` 系统提示：取 1.16 新逻辑并在文案处套 `Minis Ultra` / Ubuntu
- **删除** `src/android/app/src/main/java/com/openminis/app/ui/settings/SystemPermissionsScreen.kt`：1.16 已删除该文件（由 `PermissionsDeviceControl.kt` 取代，
  1.16 `PermissionsPageLayoutTest` 断言它不存在）；品牌改名提交让它被 rebase 复活；已从历史中移除
- `minis.sh`：see above

### 收尾修复（`648d2de`）

- `build.gradle.kts` 重复变量导致的 DSL 编译失败（Overload resolution ambiguity）
- `SystemPermissionsScreen.kt` 复活导致的重名 `openAccessibilitySettings` 与缺失字符串 `system_permissions_a11y_restricted_manual_sub`
- `android-apk.yml` 基线 `1a71df0→91901db`、APK 文件名与发布正文包名 `com.openminis.linux→com.openminis.ultra`
- 测试断言更新（ultra 行为/品牌）：`SoulBodyLimitTest`、`SoulIconConfigEdgeTest`、`RestoreSoulOntoNewInstallTest`、`SoulUserConfigTest`、
  `McpCollectionTest`、`OAuthForegroundExchangeTest`、`OAuthReturnToAppTest`、`OAuthCallbackServerTest`、
  `PersonaReminderPlacementTest`、`ChatShareWiringTest`、`OpenRouterVoiceRoutingTest`、`SandboxDnsDefaultNetworkTest`（fallback）
- 测试环境：`PersonaProviderSwitchIntegrationTest` 改 `RuntimeEnvironment.getApplication()`；`PersonaScopePriorityTest` 去掉已不存在的 `sessionScoped` 用例

### 全量单测适配（`7640246`）

跑全量 `testGithubReleaseUnitTest` 后（逐项对照原始 1.16 同环境结果排除 Windows/POSIX 噪声），补的合并适配：

- **native-offload 门控**：`PRootKernel.buildProotCommand` 改用 `PRootArgv.commonArgv` 后，门控一度写成 `isListening`；恢复 1.16 原语义
  `if (handlers.isNotEmpty() && NativeOffloadServer.awaitListening())`（启动窗口内不丢 offload；`RootfsManager` 的 helper 传 `includeNativeOffload = false`）
- **人格导入 picker**：`importLauncher.safeLaunchPicker(...)`（1.16 的 `SafePickerLaunchGuardTest` 要求所有 SAF picker 经该 helper，避免无 DocumentsUI 设备崩溃）
- **人格正文编辑**：`SoulPromptEditorScreen` 改用 1.16 `DocumentEditorField(outlined = true)`——光标保持在键盘上方、编辑器内部滚动；
  它是 `scrollable = false` 的全屏页（`DocumentEditorFieldTest` 的 persona 用户改指该页）
- **A11y help**：品牌化后 `First-run: enable "Minis Ultra" ...` 超出 80 列，重新折行
- 测试对齐（生产行为正确，改断言）：
  `ProotFlagParityTest`、`NativeOffloadBindTest`、`FileBrowserDeleteSymlinkTest`（PRoot 公共 argv 前缀现在 `PRootArgv.commonArgv`）；
  `ModelBrandResolverTest`（1.16 退役 `GroupChat.vendorKey`、`ChatTopBarSection.kt` 折回 `ChatScreen.kt`；`providerDotColor` 只允许 provider-entry 行）；
  `SafePickerLaunchGuardTest`（SoulSettings 的第二个 picker `importLauncher`）；
  `SystemPromptJavaLineTest`（Ubuntu/apt 的 Java 行与改动后的 Python 行）；
  `BatchReadAfterWriteTest`（“readable Minis Ultra path”）、`KimiCodeQuotaTest`（`Minis Ultra/` UA）、`RootfsCustomDnsTest`（fallback 常量）
- 仍保留的 Windows 本机噪声（1.16 原始代码在本机同样失败，Linux CI / 真机不受影响）：CRLF/路径分隔符/符号链接/文件 mode/FIFO/
  Robolectric native graphics/内存等；上游 1.16 自带的地域 key 缺失与个别 iOS 逐字样例在本机也失败

### 对抗审查修复（`b327bc0`，对应 2026-12-19 三位独立审查员）

**已修的问题（源码/测试）**

- **品牌回归（1.16 新增内容）**：1.16 新增的 `strings*.xml` 文案与 33 个 Kotlin 文件里的 73 处用户/模型可见 `Minis` 统一补成 `Minis Ultra`
  （资源 132 文件 1,440 处；覆盖新 locale `values-ar`/`values-ug`/`values-vi`）；`soul_personality_footer` 其余 24 locale 原来仍带
  `%1$d` 上限文案（未传参会显示字面量），全部改为与 en 一致的无上限文案；`rootfs_about_description` / `settings_storage_subtitle`
  的所有 locale `Alpine Linux` → `Ubuntu 24.04`。**有意保留的协议值**：`X-Minis-Ts/Nonce/Sig/Ver/Platform`（StatsEngine/StatsCrypto）、
  `StatsClient` 的统计 UA `Minis/<ver> (android)`、`WebViewNetworkProxy.REALM`（见下）、`/var/minis`、`minis://`、`minis-*` CLI 名；`MinisManual.PROMPT_LINE`/`readOnlyError` 与 iOS/Windows 逐字一致，保持上游措辞。
- **WebView 代理 407 失效（品牌误伤协议）**：`WebViewNetworkProxy.REALM` 曾被改成 `Minis Ultra`，但 Go 入口
  `deps/rclone-mobile/nethub/httpentry.go` 仍发 `Proxy-Authenticate: Basic realm="Minis"`，`answerAuth` 精确比较永不成立；
  已还原 `REALM = "Minis"` 并写明这是协议值，勿改。
- **Ubuntu 移植遗漏（busybox）**：1.16 的 bash 包装器清理（`ChatViewModel.wrapForBash`）与 `PRootKernel` 的 `top` 包装、只读挂载写守卫
  依赖 `/bin/busybox`，但 Ubuntu 24.04 rootfs 没有它（旧 1.15 ultra 只改了部分）。改为 Ubuntu 绝对路径/系统工具：
  `/usr/bin/rm`（bash 包装，仍不查 PATH）、`/usr/bin/<tool>`（写守卫）、`ps -o …`（top 模拟）；同步 `BashWrapperCleanupTest`。
- **`ShellTempCleaner.tmpDir` 仍指 `alpine-rootfs/tmp`**：1.16 存储页“临时文件”计量/清理因此恒为 0；改 `ubuntu-rootfs/tmp`。
- **`FileProvider` rootfs 路径仍 `alpine-rootfs/`**：预览 rootfs 文件“用其他应用打开/分享”找不到根；改 `ubuntu-rootfs/`。
- **`ndkVersion` 未声明**：AGP 8.7 默认用 NDK 27，而 workflow/native-deps 安装并按 r29 构建/拷贝 `libunwind.a`；`android {}` 增加
  `ndkVersion = "29.0.14206865"` 与 workflow 对齐。
- **sandbox-assets 旧名回退**：`LEGACY_NAME: ubuntu-base.tar.gz` 分支在脚本 hash 变化后仍命中老资产 → `restored=true` → 跳过重建和
  prune，旧 rootfs 永久复用；删掉旧名回退（hash miss 即重建并替换）。
- **su 权限详情页**：`HostSuManager.refresh()` 改为 `suspend` + `Dispatchers.IO`；`SuPermissionScreen` 的 Test 按钮改用已探测到的 su 路径、
  在 IO 上执行并 try/catch/finally 复位 `testing`（无 root 时不再抛 `IOException`/阻塞主线程）。`SU_CANDIDATES` 去掉不是 `su` 的
  `magisk`/`ksu`/`ksud` 可执行文件（只留 su 包装器）；`-c/--command` 后多个 token 会引用并拼接（不再静默丢参）；未知 `-x` 选项返回
  `INVALID`（1.16 `PAR-261101-11`）。相关 `SuCommandTest` 更新。
- **Soul 编辑/恢复默认顺序**：`Restore Default` 未保存时若进入 `SoulPromptEditorScreen` 保存了正文，回 Soul 页点 Save 会用旧的
  pending restore 正文覆盖刚保存的编辑。现在进入编辑页会清掉 pending restore；Save 仅在磁盘正文仍等于本页加载的 `baseline.body` 时
  写 restore 默认正文，否则保留磁盘正文。
- **人格导入重复解析**：`previewImport` 已 `extractImportedBody`，`commitPrepared` 又解析一次，纯 Markdown 以 `---` 开头会被当
  frontmatter 截断；现在 `commitPrepared` 不再二次解析，`extractImportedBody` 仅当前导 `---` 块含 SOUL 字段时才剥离。
- **DNS 日志/注释**：`RootfsManager` 的 fallback 说明/日志由旧 `8.8.4.4` 改为实际 `223.5.5.5, 8.8.8.8`。
- **构建文档**：`BUILDING.md` 增补 “Release 签名（Minis Ultra fork）” 说明；`UpdateChecker.RELEASES_URL` 指向 fork 仓库。

**仍存在/有意保留（审查员列出的其它项；不阻塞本次 rebase）**

- `su_cli` 权限在 `OffloadPermissionManager` 里为 `BYPASS`（1.15 ultra 的既有设计：su 通道由宿主 Magisk/KernelSU 自己弹授权；与 1.16
  `a11y_cli`/`shizuku_cli` 默认 `NOT_ALLOWED` 的姿态不同）——如要收紧应作为产品决定另行改 `NOT_ALLOWED`/`ASK_ONCE`。
- `SuOffloadHandler.hostRefusal` 对块设备写入的拒绝只覆盖 `mkfs*`/`>`/`of=`/`rm /` 等模式，`wipefs`/`blkdiscard`/`shred`/`fdisk` 等
  不在拒绝列表（旧 1.15 设计）；`resolveHostPath` 的 KDoc 声称防 `..` 越界但实现未做规范化校验（旧 1.15 设计）。
- `PRootKernel` 的 `GIT_CONFIG` 旧 `putIfAbsent(COUNT="1")` 段在新 `COUNT="2"` 之后不可达（旧 1.15 残留，`GitConfigCreateObjectTest` 仍断言它）。
- 人格库的 `PersonaSessionOverride.write` / `applyHistorySteering` / `resolvedFileFingerprint` / `importFromUri` 只有测试调用，
  App 内暂没有 session 级覆写/历史 steering 的 UI 入口（1.15 即如此，本次未扩功能）；`AtomicFileWrite` 的 256 锁表淘汰有潜在竞态
  （当前只写固定 3 个 persona 文件，不触发）。
- `MirrorSettingsScreen` 仍是 Alpine APK 分类（写 `etc/apk/repositories`，Ubuntu 下无效）；`SettingsRtl` 的 `MIRRORED_ROUTES` 未含
  `HostSu` 路由；`SuPermissionScreen` 测试输出用 `SettingsRow.title` 最多 2 行会被省略；`SOUL.md` 同名冲突对话框确认文案与实际
  “另存为副本”不符。
- 更新检查/发布：`UpdatePolicy` 按上游 release 命名过滤（fork 现有 `2.0.98-linux` 等旧包不在 Ultra 的应用内更新协议内）；
  rolling pre-release 的 `if: github.ref == 'refs/heads/main'` 与 `push: branches: [ultra]` 不匹配，**有意不自动发布**（只上传 Actions artifact）；
  版本 tag 发布需要手动打 tag（`push.tags` 未触发）。
- `SoulBodyLimitTest` 类头 KDoc 仍留 “TEMPORARY 3000 cap” 旧描述（注释级）；`LogcatEchoFilterTest` 的 tag 前缀 `Minis.` 未随
  `AppLogger` tag 改为 `Minis Ultra.`（测试通过，但过滤范围不再覆盖新 tag）。

### 正式发行版与更新器适配（v1.16.025-ultra，2026-12-20）

- **发布方式**：给 `ultra` 上的发行提交（本提交）打 tag `v1.16.025-ultra` 并推送；workflow 新增 `push.tags: v*-ultra` 触发，
  `Select versioned release notes` 读取 `release-notes/github-release-v1.16.025-ultra.md`，`Publish versioned release` 用 `gh` 创建非 draft 的
  最新正式 Release（标题 `Minis Ultra 1.16.025`），上传 `minis-ultra-1.16.025-build48025-arm64-v8a.apk` 等顶层资产并校验文件名在非 draft release 中。
  发行说明写明：基于上游 1.16 正式版；列出上游 1.16 更新与 Ultra 额外修改；置顶声明这是全新独立应用（com.openminis.ultra），
  **不覆盖原版 Minis（com.openminis.app）与旧 fork 2.0.x（com.openminis.linux），不迁移、不同步数据，权限需重新授予**；并列出已知限制。

- **应用内更新器适配**（`data/UpdatePolicy.kt`、`data/UpdateChecker.kt`）：
  - `parseApkName` 增加 fork 协议 `^minis-ultra-(.+)-build(\d+)-([\w-]+)\.apk$`，与上游 `MinisApp-…` 同样解析 version / build / ABI。
  - 新增 `hasApkFor(release, packageName)`；`UpdateChecker.decide` 只保留带有本包 APK 的 release。修复此前的必现误推：
    fork 历史 `2.0.98-linux` 等（非 prerelease、包名 `com.openminis.linux`、资产 `minis-ultra-com.openminis.linux.apk`）版本名远大于 `1.16.0xx`，
    原会被 stable 通道选中，下载后又在 `archiveRefusal` 因包名不符被拒；`sandbox-assets` 空间 release、上游 `MinisApp-*` 发布也被过滤。
  - 新 ultra 资产按协议命名后，稳定/Beta 两通道按 build 号比较并可显示徽标；当前版（build 48025）不会被当作比自己新的更新；
    后续 `v1.16.0xx-ultra` + `minis-ultra-<版本>-build<构建号>-arm64-v8a.apk` 才会被识别为更新。
  - 测试：`UpdatePolicyTest` 新增 2 项（fork 命名解析；按包过滤并选择后续 1.16.026 构建、旧 2.0.98 不入选），`LegacyUpdateCompatTest` 保持 5/5 通过。

### 验证状态（2026-12-19，本地 Windows + 对照实验）

- `:app:compileGithubReleaseKotlin`：**BUILD SUCCESSFUL**（Gradle 8.14.3 / JDK 17 / Android SDK 36；`rclone.aar` 由 `deps/build_rclone_android.sh` 本地构建）
- `:app:externalNativeBuildGithubRelease`：**BUILD SUCCESSFUL**；生成的 `CMakeCache.txt` 确认 `CMAKE_ANDROID_NDK = D:\Android\Sdk\ndk\29.0.14206865`（ndkVersion 生效）
- `:app:testGithubReleaseUnitTest`：**9392 tests completed, 99 failed, 27 skipped**（Linux CI 不跑单测；本机为 Windows LF 工作树）。
  原始 1.16（`91901db`，同机同依赖）对照：93 个失败完全一致（Windows/POSIX 权限位、符号链接/FIFO、路径分隔符、
  Robolectric native graphics、上游自带的地域 key 缺失/个别 iOS 源文样例等；另有 1 个对照失败是已被我们改写/跳过的旧 busybox 资产断言）。
  99 个里只有 6 个不在对照集合：其中 3 个是 OOM 抖动（`CtxFixJWireShaTest[C24]`、`CtxScenarioTest[C24]`、`RoboGraphicsProbeLegacyTest` 单独复跑通过），
  另 3 个是 brand 断言（`MinisManualPromptParityTest`、`MinisManualTest` 的 global-mount 用例、`TrashOffloadHandlerTest`）——
  后三者与 `FileGuardRulesTest`/`SuCommandTest`/`PersonaPromptLibraryTest` 等相关定向复跑均通过。
  （此前 run3 还见过 `FileToolParallelEditTest` 2 个线程时序用例失败，run4 未再出现，对照运行中也偶发通过。）
  即：**没有 ultra 独有的确定性失败**；Linux CI 上这些 Windows 噪声/地域缺口应不存在或不同（CI 也不跑单测）。
- `:app:signRelease` / 完整 `assembleRelease`：需上传 keystore 凭据（CI 注入），本地未签名验证；Linux CI 编译/签名以 GitHub Actions 结果为准
