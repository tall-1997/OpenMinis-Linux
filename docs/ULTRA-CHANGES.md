# ultra 分支修改清单（基线：上游 OpenMinis 1.15，`1a71df0`）

> 本文件记录 ultra 分支相对上游 OpenMinis/OpenMinis `main`（基线 tag：1.15，提交 `1a71df0`）
> 的**全部修改**，用于后续跟随上游更新基线时快速定位冲突面与重新移植点。
> 每次基线变更（rebase 到新上游 tag）后请同步更新本文件。

## 一、基线与版本方案

| 项 | 值 | 说明 |
|---|---|---|
| 基线 | 上游 `1a71df0`（1.15，versionCode 37） | `git merge-base ultra origin/main` 应始终等于或接近基线 |
| applicationId | `com.openminis.ultra` | 独立安装，与 `com.openminis.app` / `com.openminis.linux` 并存，数据不迁移 |
| namespace | `com.openminis.app`（不变） | 与上游一致，JNI/R 类/MainActivity 类名都不受影响 |
| versionCode | 上游vc×1000 + 提交数后缀 | 方案：`upstreamVersionCode(37) × 1000 + git rev-list --count 1a71df0..HEAD`，按提交自动递增（当前 ~37018） |
| versionName | 上游版本名 + 提交数后缀 | `1.15.` + 三位提交数（如 `1.15.018`）；上游升 1.16 时改 `upstreamVersionCode=38`、`upstreamVersionName="1.16"` 并把 `ultraBaseline` 换成新 tag的 commit |
| 签名 | fork 仓库的 `src/android/release.keystore`（跟踪在 git） | 密码从 `MINIS_UPLOAD_*` 环境变量或 `src/android/signing.properties` 读取；debug 兜底 |

## 二、提交清单（按移植批次）

| 提交 | 主题 | 关键文件 |
|---|---|---|
| `0271667` | 人格文件长度不再截断 | `agent/SoulStore.kt`（isOverLimit 恒 Ok）、`config/ConfigBuiltins.kt`（soul.body）、`ui/settings/SoulSettingsScreen.kt`、strings |
| `5916f0d` | 自定义导入人格文件 | 新增 `agent/PersonaPromptLibrary.kt`、`agent/PersonaSessionOverride.kt`、`tools/AtomicFileWrite.kt`、`ui/settings/SoulPromptEditorScreen.kt` + 3 个单测；`SoulStore.identitySection` 改三参；`ChatViewModel.buildSystemPrompt` 接线 |
| `b5676d2` | 厂商图标资源 | `res/raw` 358 + `res/raw-night` 137 个 `ic_brand_*.svg`；coil-svg 依赖 + `MinisApp` SvgDecoder |
| `585903a` | 图标核心层 | 新增 `ui/chat/ModelBrandIconMap/Resolver/Icon`、`BrandAccent`、`VendorMark`、`tools/BrandKeywordSources` + 契约测试 |
| `1fabe8f` | 图标接线 | `ChatModelPickerSheet`（3 处）、`ProviderDetailScreen`、`UsageStatsScreen`、`ChatScreen` 顶栏；`SettingsRow` 增加 leading 槽位 |
| `a5d65dd` | Root/su 首选提权 | 新增 `sandbox/offload/SuOffloadHandler.kt`、`offload/HostSuFallback.kt`、`HostSuManager.kt`、`sandbox/offload/OffloadDenial.kt`、`sandbox/BoundedOutputBuffer.kt`、`security/ShellArgv.kt`；`ShizukuManager.runProcess` lane 分派；`MinisApp` 注册 android-su/su |
| `5dca73d` | Ubuntu 24.04 沙箱 | `scripts/prepare_android_sandbox.sh` 重写；`RootfsManager` ubuntu 化；新增 `PRootArgv`/`RootfsTar`/`RootfsStaging`/`GuestAptScript`/`CaBundle`/`OpenSslSubjectHash`/`SandboxResourceGate`；`PRootKernel` 三路合并；`assets/default_mount` 新增 apt/CA/mirror 资产组；gradle noCompress + tgz |
| `94e4f8e` | CI 流水线 | `.github/workflows/android-apk.yml`（ultra 版）、`native-deps.yml`、`sandbox-assets.yml`、`scripts/ci/ensure-build-tools.sh`、`scripts/build_libunwind_aarch64.sh` |
| `51f1374` | 签名 keystore | `src/android/release.keystore`（fork 的公开上传证书） |
| `8378891` `be2323e` | 云端编译修复 | PRootKernel/RootfsManager 合并区修复（详见各提交说明） |
| `b6bdc6d` | 系统提示 Ubuntu 化 | SoulStore 身份模板、HelperRunner、AgentTools、ChatViewModel 系统提示；alpine-rootfs 路径残留修复 |
| `fb0bade` | 特权后端 UI | `OffloadPermissionScreen` su_cli 卡片、新增 `SuPermissionScreen`、`Routes.HOST_SU`、DeepLink、23 组字符串 |
| `14286f6` | 品牌切换 Minis Ultra | applicationId/version、53 个 launcher 图标、签名链、23 语言文案、包名依赖点 |
| `06ce84c` | 修改清单文档 |本文件（docs/ULTRA-CHANGES.md） |
| `edcdefa` | 顶层版本变量修复 | `build.gradle.kts` 顶层 `val minisBaseVersionName = "1.15.001"`、`val ultraVersionCode = 37001`（曾误写在 defaultConfig 内导致 DSL 编译失败） |
| `62db17a` | 清单文档修正 | 补提交清单、版本号规则改为顶层 val |
| `版本自动递增` | 版本后缀按提交自动递增 | `build.gradle.kts` 用 `git rev-list --count 1a71df0..HEAD` 算后缀（无需手动改）；workflow 的 Read app version 同步改为 git 计算 |

## 三、功能域 → 文件映射（rebase 时重点盯这些）

### 人格（不截断 + 导入）
- `agent/SoulStore.kt`：`isOverLimit` 恒 Ok；`identitySection(context, providerInstanceId, sessionId)` 三参；
  `IDENTITY_TEMPLATE` = Minis Ultra + Ubuntu 24.04；`soulEditHint` 无上限文案
- `agent/PersonaPromptLibrary.kt` / `PersonaSessionOverride.kt`：全新文件；`sessionPersonaFile` 用 `minis-sessions/<id>/`（上游无 SessionWorkspace）
- `ui/settings/SoulSettingsScreen.kt`：人格库 UI（导入/下拉/删除/编辑入口），Save 只写身份字段
- `ui/settings/SoulPromptEditorScreen.kt`：全新文件
- `config/ConfigBuiltins.kt`：`registerSoul` 无上限 + `soul.body` 描述
- `ui/chat/ChatViewModel.kt`：`buildSystemPrompt` 里 `personaProviderInstanceId` / `personaSessionId` 解析

### 厂商图标
- 资源：`res/raw/ic_brand_*.svg` × 358、`res/raw-night/` × 137
- 代码：`ui/chat/ModelBrand*.kt`、`BrandAccent.kt`、`VendorMark.kt`、`tools/BrandKeywordSources.kt`
- 接线：`ChatModelPickerSheet.kt`、`ProviderDetailScreen.kt`、`UsageStatsScreen.kt`、`ChatScreen.kt`（topBarBrandSlug）、`SettingsComponents.kt`（SettingsRow.leading）
- 构建：`build.gradle.kts` 的 `io.coil-kt:coil-svg`；`MinisApp.newImageLoader` 的 `SvgDecoder.Factory()`（漏加 = 图标静默消失）

### 提权（su 首选 → Shizuku 兜底）
- 执行层：`sandbox/offload/SuOffloadHandler.kt`（含顶层 `HOST_SU_MAX_TIMEOUT_MS`）、`offload/HostSuFallback.kt`、`offload/HostSuManager.kt`
- 分派点：`offload/ShizukuManager.kt` 的 `runProcess()` 三分派（所有 Shizuku 消费者自动继承 su 兜底）
- 注册：`MinisApp.kt` 注册 `android-su` / `su`；`OffloadPermissionManager` 的 `su_cli` = BYPASS + `isRegistered()`
- 安全边界：块设备/根删除硬拒绝（`SuOffloadHandler.hostRefusal`，依赖 `security/ShellArgv.kt`）
- UI：`OffloadPermissionScreen` su 卡片 + `SuPermissionScreen` + `Routes.HOST_SU` + DeepLink `host-su|android-su|su|shizuku`

### Ubuntu 沙箱
- 构建：`scripts/prepare_android_sandbox.sh`（ubuntu-base arm64 三档 URL + gzip 门禁）
- 核心：`sandbox/RootfsManager.kt`（`ubuntu-rootfs` 目录、`configureUbuntuGuest`、CA 注入、dpkg/pip world、minis-mirror、legacy alpine 清理）、`PRootArgv.kt`、`RootfsTar.kt`、`RootfsStaging.kt`、`GuestAptScript.kt`、`CaBundle.kt`、`OpenSslSubjectHash.kt`、`SandboxResourceGate.kt`（仅 aptMutex）
- 环境：`PRootKernel.kt`（TMPDIR/SSL_CERT_* 注入、boot 串行化、commonArgv 统一 argv）
- overlay：`assets/default_mount/etc/apt/*`、`etc/dpkg/*`、`etc/pip.conf`、`usr/local/bin/{apt,apt-get,dnf,yum,minis-apt-wrap,minis-ca-dedup,minis-mirror}`、`usr/local/lib/minis/{apt-lock.sh,offline.sh}`
- 保留的上游特性：ContainerDns 自定义 DNS、GIT_CONFIG core.createObject=rename、GitConfigMigration、SessionMounts、MirrorSpeedTestViewModel

### 品牌（Minis Ultra）
- `build.gradle.kts`：applicationId `com.openminis.ultra`、versionCode 37001、`minisBaseVersionName = "1.15.001"`、签名链、RELEASE_REPO = tall-1997/OpenMinis-Linux
- `AndroidManifest.xml`：`roundIcon`、`com.openminis.ultra.action.OPEN_WEBAPP`
- 包名依赖点：`res/xml/shortcuts.xml`（targetPackage）、`AppIconRepository.PACKAGE_NAME`、`MinisAccessibilityService.SERVICE_ID`、`DebugServer`/`DebugMethodRegistry`（run-as）、`security/ShellArgv.kt`（APP_DATA_ROOTS）、`ResourceWatermark(+Test)`、androidTest bind 路径
- 文案：全部 `strings.xml`（23 locale）+ Kotlin 内硬编码文案统一 `Minis Ultra`（规则 `\bMinis\b(?! Ultra)`）
- 明确不改：namespace、私有 Intent action、JNI 符号、`minis://`、`minis-config` 等 CLI 名、`/var/minis`、SAF authority `com.openminis.minis.documents`

## 四、跟随上游更新的操作流程

```bash
cd D:\minis
git fetch origin                       # 上游 OpenMinis/OpenMinis
git rebase origin/main                 # 或 rebase 到指定 tag：git rebase <tag>
```

1. **预期冲突热点**（按历史经验排序）：
   `ui/chat/ChatViewModel.kt`（系统提示+buildSystemPrompt）、`sandbox/RootfsManager.kt`、
   `sandbox/PRootKernel.kt`、`config/ConfigBuiltins.kt`、`agent/SoulStore.kt`、
   `ui/settings/SoulSettingsScreen.kt`、`strings.xml`（上游加新键时）、`build.gradle.kts`（依赖行）
2. **冲突解决原则**：上游新特性优先保留；我们的功能块按本文件第三节的映射原样保留；
   系统提示区冲突时以上游新结构为骨架、把 Ubuntu/Minis Ultra 措辞重新套回去。
3. **版本号（按提交自动递增）**：后缀 = `git rev-list --count 1a71df0..HEAD`，
   每次提交构建自动 +1，无需手动改。rebase 到上游新 tag 时，把
   `build.gradle.kts` 顶层的 `upstreamVersionCode`、`upstreamVersionName`
   改成新上游的值，并把 `ultraBaseline` 换成新 tag 的 commit（提交数会继续
   从旧基线累加，所以 versionCode 仍单调递增）。
4. **CI 版本读取**：workflow 的 "Compute ultra version suffix" / "Read app version"
   步骤用 `git rev-list --count 1a71df0..HEAD` 与 Gradle 内的 `ultraSuffix()`
   计算同一个数（CI 用 `fetch-depth: 0` 保证全量历史），别改回静态字面量。
   `sandbox-assets` 的缓存键基于 `prepare_android_sandbox.sh` 的 hash，改脚本会自动重建 rootfs。
5. **验证**：推送后看 Actions 的 APK 构建；绿色后再真机冒烟（见第六节）。

## 五、已知未移植 / 有意不移植

- fork 的 `sandbox/kernel`（预算/Guardian）、`sandbox/jobs`、`config` 重构（PrefsHandle/Registry）、
  `di.AppGraph`、CI 门禁体系、dev-suite 脚本组、MCP、iOS、Termux PTY 重构、
  SessionWorkspace 布局、jieba 词典 gz 压缩
- 上游 v1.14/v1.15 的提交已全部包含在 ultra 基线 `1a71df0` 里（含 Tailscale 出口节点修复
  `ee718c66`）；旧 fork 分支 `main` 上"36 个未回移提交"是 fork 线的事，与 ultra 无关。
- 上游 v1.16（`91901db`，基线之后 22 个提交）尚未合入，逐项对照见第七节

## 六、真机冒烟清单

- [ ] 启动器名称/图标为 Minis Ultra（浅色/深色/圆形）
- [ ] 设置 → 权限：出现「宿主 su」卡片（有 root 显示 FOUND，无 root 显示 NOT FOUND），点进详情可「执行 su -c id」
- [ ] 设置 → Soul：人格文件行 + 下拉 + 「+」导入 .md/.txt；编辑页可保存；按供应商绑定
- [ ] 人格正文超长不再被拒/截断；计数为纯数字
- [ ] 模型选择器/供应商详情/用量页/顶栏显示厂商 logo
- [ ] 首启装 Ubuntu rootfs：guest 内 `cat /etc/os-release` = Ubuntu 24.04；`apt-get update` 走 ports.ubuntu.com；`which bash` 为 GNU bash
- [ ] 模型回答中自述环境为 Ubuntu 24.04 + apt（不再出现 Alpine/apk）
- [ ] About 页版本显示 1.15.001；仓库链接指向 tall-1997/OpenMinis-Linux

## 七、上游 1.16 对照（2026-12-18 按代码核查）

> 核查对象：上游 tag `1.16`（`91901db`，2026-12-12，Android 1.16 正式版；`versionName` 字面量仍是 `1.16-beta.10`、`versionCode 48`）。
> 自 ultra 基线 `1a71df0` 起：**22 个提交、2762 个文件、+555,850 / -40,426**。
> **结论：清单里的功能，上游 1.16 一项都没有真正实现。** 唯一接近的两处是
> ①人格长度上限从「1600 字 / 1000 词」放宽为「3000 tokens」但**仍是硬上限**；
> ②上游自己新增了签名配置（`MINIS_KEYSTORE_*` 环境变量），**不是** fork 的签名 keystore 链。
> 因此本次不需要因为"上游实现了"而删除任何 ultra 功能；rebase 时按下面各行处理。

| 清单项（§二/§三） | 1.16 实现？ | 1.16 代码证据 | 对 ultra 的含义 |
|---|---|---|---|
| 人格文件长度不再截断（`0271667`） | ❌ 未实现（**部分放宽**） | `SoulStore.kt:288` `BODY_TOKEN_LIMIT = 3000`；`:319` `isOverLimit()` 仍返回 `OverLimit(count, cap)`；`:716-718` 超限仍回退 identity-only；`ConfigBuiltins.kt:1884-1891` writer 仍抛 `InvalidValue("Over limit…")`；`SoulSettingsScreen.kt:832` 仍显示 `soul_count_tokens` 上限 | 不能删。且 1.16 把 `SoulBodyLimitCheck` 改成 `OverLimit(count, cap)`（原 `OverLimitChinese/English` 没了）、字符串改成 token 版 → 我们的 `isOverLimit` 恒 Ok、计数纯显示 patch 需按新结构重做 |
| 自定义导入人格文件（`5916f0d`） | ❌ 未实现 | 无 `PersonaPromptLibrary` / `PersonaSessionOverride` / `SoulPromptEditorScreen`；`SoulStore.identitySection(context)` 仍是单参（`:661`），无 provider/session 概念；`SoulSettingsScreen` 没有 persona 文件选择器（只有头像 `PickVisualMedia`） | 整套保留。1.16 新增的 `SoulUserProfile.kt`（用户称呼/头像）和 `SoulIconCrop.kt`（头像裁剪）不是人格库，别混淆；`SoulSettingsScreen`/`SoulStore`/`ChatViewModel` 需重新接线 |
| 358 厂商图标（`b5676d2`/`585903a`/`1fabe8f`） | ❌ 未实现 | 1.16 `res/` 下 SVG 数为 0，无 `ic_brand_*`；无 `ModelBrand*`/`VendorMark`/`BrandAccent` 文件；无 coil-svg / SvgDecoder；`widget/WidgetProviderIcons.kt:16` 注释直言 "The app ships no vendor logos and this adds none"（用的是系统 material 图标） | 资源、核心层、四处接线全部保留。1.16 的 `WidgetProviderIcons` 是小组件用的 provider 类型图标，不是厂商 logo |
| Root/su 首选、Shizuku 次选（`a5d65dd`） | ❌ 未实现 | 无 `SuOffloadHandler`/`HostSuFallback`/`HostSuManager`/`SuPermissionScreen`；`ShizukuManager.kt:116` `runProcess()` 仍只走 binder（not ready → 126）；`OffloadPermissionManager.toolRegistry` 只有 `a11y_cli`/`shizuku_cli`，无 `su_cli` | 整套保留。1.16 无 `OffloadPermissionManager.isRegistered()`（这是我们 patch 加的），重做 su handler 时别丢 |
| 特权后端 UI 显示 su（`fb0bade`） | ❌ 未实现 | `OffloadPermissionScreen` 只有 a11y 与 shizuku 两张 `IntegrationSection`；1.16 把 `IntegrationSection` 重构成 `agentPolicyRow` lambda + `sectionHeaderRes: Int?` | 保留，并按 1.16 新签名重新插 su 卡片 |
| Ubuntu 24.04 沙箱（`5dca73d`） | ❌ 未实现 | `scripts/prepare_android_sandbox.sh:21-27` 仍是 `ALPINE_VERSION=3.21` / `alpine-minirootfs-3.21.3-aarch64.tar.gz`；`RootfsManager.kt:42` `rootfsDir = …/"alpine-rootfs"`、`:771-772` `ROOTFS_ASSET = "alpine-minirootfs.tar.gz"`；java/scripts 中无 ubuntu 字样 | 整套保留。1.16 对 `RootfsManager.kt`（89 行）、`PRootKernel.kt`（12 行）有改动 → 需重新三路合并 |
| 系统提示 Ubuntu+apt（`b6bdc6d`） | ❌ 未实现 | `SoulStore.kt:633` `IDENTITY_TEMPLATE` 仍 "(Alpine Linux via PRoot, aarch64)"；`ChatViewModel.kt:18289` 起仍 `apk add`、`apk search py3-`、`apk add openjdk21-jdk`、`BusyBox ash`；`HelperRunner.kt:370` 仍 "app called Minis … (Alpine Linux, aarch64)"；`AgentTools.kt:121` 仍 "Alpine Linux via PRoot" | 保留并重贴到 1.16 的新提示文本上（`ChatViewModel.kt` 1.16 改了 4163 行） |
| 品牌 Minis Ultra / 包名 / 图标 / 签名（`14286f6`） | ❌ 未实现（签名有自有方案） | `app_name` 仍 `Minis`；`applicationId = "com.openminis.app"`；无 `com.openminis.ultra` / "Minis Ultra" 字符串；launcher 图标与 1.15 相同（未换）。签名：1.16 **新增** `signingConfigs { create("minis") }`，读 `MINIS_KEYSTORE_PATH` / `MINIS_KEYSTORE_PASSWORD` / `MINIS_KEY_ALIAS`，无 tracked keystore、无 `signing.properties`、无 `release.keystore` | 保留。`build.gradle.kts` 会冲突：需保留我们的 `MINIS_UPLOAD_*` → `signing.properties` → `release.keystore` 链，同时不丢 1.16 新增的 `minis` 签名配置（可并存，release 用我们的） |
| 版本号按提交自动递增（`fc69aa3`/`92066e1`） | ❌ 未实现 | `build.gradle.kts` 仍是硬编码 `versionCode = 48`、`versionName = "1.16-beta.10"`；无 `git rev-list` 计算；无 workflows | 保留。rebase 到 1.16 后把顶层 `upstreamVersionCode=48`、`upstreamVersionName="1.16"`、`ultraBaseline` 换成 1.16 的 commit（`91901db`） |
| CI 流水线（`94e4f8e`） | ❌ 未实现 | 1.16 `.github/` 只有 `ISSUE_TEMPLATE/bug_report.md` 和 `pull_request_template.md`，**没有 workflows** | 我们的 ultra 版 workflow 继续保留；`prepare_android_sandbox.sh` 改过 → sandbox-assets 缓存键变化会自动重建 rootfs |
| alpine-rootfs 残留路径修复（`b6bdc6d` 附带） | n/a | 1.16 沙箱仍是 Alpine，`alpine-rootfs` 对它是正确路径 | 无需对照；我们切 Ubuntu 后仍需这些路径为 `ubuntu-rootfs` |

### 1.16 里对我们有影响的上游变化（rebase 前必读）

- **`SoulBodyLimitCheck` 结构变了**：1.16 把 `OverLimitChinese/OverLimitEnglish` 合并为 `OverLimit(count, cap)`，
  `SoulStore.isOverLimit` 改为 token 计数（`BODY_TOKEN_LIMIT = 3000`），`ConfigBuiltins.soul.body` 描述/校验同步改写。
  我们的 `0271667`（`isOverLimit` 恒 Ok）与 `5916f0d`（`identitySection` 三参 + 人格库）都要在这个新结构上重做。
- **`ChatViewModel.kt` 大改（4163 行）**：系统提示块（`18289` 起）行号/措辞结构变了但内容仍是 Alpine；重贴 Ubuntu 措辞。
- **`OffloadPermissionScreen` 重构成 `IntegrationSection(agentPolicyRow = …)`**，`sectionHeaderRes` 可空 → su 卡片插入点要重找。
- **`SettingsRow` 1.16 新增 `below` 参数（没有 `leading`）**：我们的 `leading` 槽位（图标接线用）仍需保留。
- **`build.gradle.kts` 新增 `signingConfigs("minis")` 与 `minisSigning` 等**：与我们的签名链冲突，需要合并两套。
- **冲突面**：`git merge-tree --write-tree 1.16 ultra` 报 **26 个内容冲突文件**（121 个文件双方都改过）：
  `build.gradle.kts`、`minis.sh`、`MinisApp.kt`、`SoulStore.kt`、`ConfigBuiltins.kt`、`CrashFileReporter.kt`、
  `ExitInfoCollector.kt`、`AnthropicProvider.kt`、`PRootKernel.kt`、`RootfsManager.kt`、
  `AccessibilityOffloadHandler.kt`、`NotificationOffloadHandler.kt`、`ShizukuOffloadHandler.kt`、
  `AgentForegroundService.kt`、`ChatViewModel.kt`、`AppNavigation.kt`、`RootfsManagementScreen.kt`、
  `OffloadPermissionScreen.kt`、`SettingsScreen.kt`、`SoulSettingsScreen.kt`、`StorageUsageViewModel.kt`、
  `SystemPermissionsScreen.kt`、`values/strings.xml`、`values-zh/strings.xml`、`values-zh-rTW/strings.xml`、`values-ru/strings.xml`。
