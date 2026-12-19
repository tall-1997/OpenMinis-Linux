# Minis Ultra 1.16.025（Android 正式发行版）

> 基于上游 **OpenMinis 1.16 正式版**（tag `1.16`，提交 `91901db`）重新移植的 Minis Ultra 独立分支首版发行包。
>
> - 版本：**1.16.025**（versionCode **48025**）
> - 安装包：`minis-ultra-1.16.025-build48025-arm64-v8a.apk`
> - 平台：Android 8.0+（API 26+），**仅 arm64-v8a**
> - 签名：本 fork 的上传证书（`CN=OpenMinis, OU=Development, O=OpenMinis Organization`，SHA-256 `de463252f7e1267f7b8c1ce200743b467c41cc5afa9217b8bebb51652723e304`）

## ⚠️ 重要：这是全新应用，不覆盖原安装包，也不与原版同步

- 本包是 **Minis Ultra**，应用包名 **`com.openminis.ultra`**。它与原来的 Minis（包名 `com.openminis.app`）以及旧 fork 的 2.0.x 版本（包名 `com.openminis.linux`）是**三个不同的应用**。
- **不会覆盖安装**原版 Minis / 旧 fork 2.0.x，也不会替代或升级它们；本包是**全新安装**，可以与它们并存在同一台手机上，互不干扰。
- **不共享数据、不同步**：聊天记录、设置、API Key、模型供应商、人格文件、记忆、技能、挂载、沙箱里的文件等全部从零开始；原版里的数据不会自动迁移，两个应用之间的数据也不会互相同步。
- 因为是新应用，**所有权限都需要重新授予**（通知、无障碍、电池优化、悬浮窗/后台、Shizuku、su、文件访问等），模型供应商与登录也需要重新添加。
- 卸载本应用不会影响原版；卸载原版也不会影响本应用。
- 后续 ultra 的 1.16.0xx-ultra 发行版会在同一签名下**覆盖升级本应用**（保留本应用数据），仍然不会动原版 Minis。

## 本版包含什么

本版 = **上游 OpenMinis 1.16 正式版的全部 Android 更新** + **Minis Ultra 重新移植/新增在 1.16 上的功能与修复**。

### 一、上游 1.16 带来的更新（来自 OpenMinis 1.16，不是本 fork 修改）

- 聊天、Agent、子 Agent、定时任务、工具调用、浮动窗口、内置手册，以及界面/设置的大幅更新（合并自 1.16 beta 线；上游 1.16 正式版本号字面量仍为 `1.16-beta.10` / versionCode 48）。
- 阿拉伯语、乌尔都语、越南语等新语言，全部语言的 1.16 文案，以及更严格的本地化检查。
- 匿名用量统计（只有构建配置提供统计端点与密钥时才启用）、桌面小组件（最近会话、快捷操作、用量）。
- 供应商 / OAuth / 额度 / 用量 / 语音 / 模型列表更新（含 ChatGPT 登录方式下新增的 GPT-6.3 Astra 等模型，实际以模型列表为准）。
- 备份与恢复的改进（保留双份、覆盖命名环境变量、导出时对跨平台名称给出警告等）。
- 沙箱、proot、网络、终端、文件守卫、native offload 的上游更新（在这份 Ultra 包里，Alpine 沙箱已由我们替换为 Ubuntu 24.04，见下）。
- 其他 1.16 新增：Soul 用户资料（用户称呼、头像裁剪）、默认网络 DNS 刷新修复、根文件系统管理界面重做等。

### 二、Minis Ultra 相对上游 1.16 的修改（本 fork 的工作）

1. **独立身份与品牌 Minis Ultra**
   - 独立包名 `com.openminis.ultra`，应用名/启动器名称 **Minis Ultra**，全套新图标（浅色、深色、圆形、单色等，共 53 个图标资源）。
   - Android 所有语言的 1.16 文案统一品牌化为 Minis Ultra；启动器、小组件、分享、通知、无障碍服务、OAuth 返回页等全链路改名。
   - 独立签名链：使用本 fork 的上传证书签名；应用内更新指向 `tall-1997/OpenMinis-Linux` 的 Releases。
   - 版本号自动递增：`上游版本名.提交数`（本版 `1.16.025`），versionCode = `48 × 1000 + 25 = 48025`，与上游版本解耦。

2. **人格功能增强**
   - **人格长度不再截断/拒绝**：取消上游 1.16 的 3000 token 硬上限（保留 token 计数显示），超长 SOUL 正文原样注入。
   - **自定义人格库**：导入 `.md` / `.txt`（带或不带 frontmatter 均可，纯 Markdown 以 `---` 开头也不会丢正文）、下拉切换、删除、恢复默认、同名冲突处理；独立全屏编辑页，带光标避让键盘支持。
   - **按供应商绑定人格**：每个模型供应商实例可指定自己的人格文件或跟随全局；运行时按 `供应商 → 全局 → 内置 SOUL.md` 解析（会话级覆盖底层支持，界面入口见「已知限制」）。
   - 与上游 1.16 新增的「用户称呼 / 头像裁剪」并存；只保存身份字段时不会覆盖刚编辑过的人格正文；修复了「恢复默认」请求误覆盖编辑页保存正文的问题。

3. **模型厂商图标**
   - 内置 358 个厂商/模型品牌 SVG 图标（含 137 个夜间主题变体）。
   - 模型选择器、供应商详情、用量统计、聊天顶栏显示厂商 logo（替代上游的供应商色点/首字母）。

4. **宿主 su 优先 + Shizuku 兜底提权**
   - `android-su` / `su` 命令优先走宿主机的 Magisk / KernelSU `su -c`；无 su、被拒绝或超时时自动回退到 Shizuku。
   - 「设置 → 权限」的 Device control 分组新增「宿主 su」卡片（显示已找到/未找到与路径），可进入详情页执行 `su -c id` 测试并查看 Shizuku 兜底状态。
   - 相关安全边界与默认权限策略见「已知限制」。

5. **Ubuntu 24.04 沙箱（替换上游的 Alpine）**
   - 根文件系统改为 Ubuntu 24.04（noble）arm64 + apt，并预装常用组件（python3/pip/httpx、curl/wget、ca-certificates 等）；保留 DPKG/PIP world 记录、CA 证书注入、`minis-mirror` Ubuntu 镜像、旧 Alpine rootfs 清理。
   - 系统提示词与 Agent 环境描述改为 **Ubuntu 24.04 + apt + GNU bash**，不再出现 Alpine/apk。
   - DNS：保留 1.16 默认网络回调刷新；系统 DNS 后始终追加公共 fallback（`223.5.5.5`、`8.8.8.8`，去重、最多 3 个 nameserver），并带 30 秒节流的兜底检查；保留自定义 DNS 模式。
   - 只读挂载写保护、bash 包装器清理、`top` 模拟等改用 Ubuntu 自带的 coreutils/procps（`/usr/bin/rm`、`/usr/bin/<tool>`、`ps`），不再依赖 `/bin/busybox`。
   - 「清理临时文件」与 FileProvider 分享路径修正为 `ubuntu-rootfs`。

6. **本版同时修复的移植/遗留问题**
   - 修复 1.16 新文案/新语言漏品牌化的问题；品牌化时保留协议值不误改（如 WebView 代理 407 认证 realm、统计请求头 `X-Minis-*`、统计 UA、跨平台逐字一致的 Minis 手册提示行）。
   - 恢复 1.16 native offload 的 `awaitListening()` 门控语义；Gradle 固定 NDK 版本 r29（`29.0.14206865`）与工作流一致。
   - CI 的 rootfs 资产不再错误复用旧版本（脚本哈希变化后真正重建并替换资产）。
   - 应用内更新检查只接受本应用（`com.openminis.ultra`）自己的发行包，旧的 `2.0.x-linux`、`sandbox-assets` 资产 release、上游 `MinisApp-*` 包都不再被误推；本版起使用可解析版本/构建号/ABI 的发行文件名。

### 三、安装与首次使用

1. 下载本 Release 的 `minis-ultra-1.16.025-build48025-arm64-v8a.apk`。可对照本页末尾的 SHA-256 校验值。
2. 在文件管理器/浏览器中允许「安装未知应用」，点击 APK 安装。系统若提示这是新应用属正常；它不会覆盖你已装的 Minis。
3. 首次启动会解压初始化内嵌的 Ubuntu 24.04 rootfs 并准备运行环境，需要一点时间与存储空间；随后按提示授予所需权限（无障碍、通知、后台保活、su/Shizuku 等）。
4. 重新添加模型供应商 / API Key，或按需登录 OAuth；在「设置 → Soul」导入或编辑人格；在「设置 → 权限」查看宿主 su 与 Shizuku 状态。
5. 后续升级：在应用内「检查更新」或本仓库 Releases 下载新的 `v1.16.0xx-ultra` 安装包，直接覆盖安装本应用即可（保留本应用数据，不碰原版）。

### 四、已知限制与注意事项

- **su 默认放行**：`su_cli` 在权限表中是默认 `BYPASS`（1.15 Ultra 的既有设计）：设备已 Root 且 Magisk/KernelSU 已授权（或 Shizuku 已就绪）时，Agent 发起的 `android-su` 会直接在宿主执行，不再额外在应用内二次确认。请在信任 Agent 的设备上使用，或在 Root 管理器侧撤销授权。无 root 设备不受影响。
- **su 安全护栏范围有限**：当前对宿主块设备写入/越界路径的硬拒绝只覆盖部分模式（如 `mkfs*`、直接重定向到 `/dev/...`、`rm /` 等）；`wipefs`、`blkdiscard`、`shred` 等未全部拦截，路径解析也未做完整的 `..` 规范化校验。它是防误操作的护栏，不是强安全沙箱。
- **会话级人格覆盖**：底层支持按会话覆盖，但当前版本的 UI 还没有会话级覆盖入口；界面可用的是「全局选择 + 按供应商绑定」。
- **镜像设置页**：既有「镜像」页里仍保留 Alpine APK 镜像分类（历史遗留）；**Ubuntu 的 apt 镜像由自动镜像逻辑管理，在该页选 Alpine 镜像不会改变 apt 源**，属显示与历史功能遗留。
- **应用内更新**：仅稳定通道与本 fork 的 `v*-ultra` 发行命名配套；后续 ultra 版本必须使用相同 `v*-ultra` tag 与 `minis-ultra-<版本>-build<构建号>-arm64-v8a.apk` 资产命名才能被正确识别。本版是 `com.openminis.ultra` 的首次公开发行版，无法覆盖任何旧版应用，请全新安装。
- **数据迁移**：不提供从原版 Minis 或旧 2.0.x 自动迁移/同步；本应用使用完全独立的数据目录，原版数据仍在原版中，二者互不影响。
- **平台**：仅 arm64-v8a 真机、Android 8.0（API 26）及以上；不适用于 32 位设备或 x86 模拟器。
- **其他小瑕疵**：宿主 su 详情页在 RTL 语言（阿拉伯语/波斯语等）下未镜像；su 测试输出在设置行中最多显示两行，更长内容会被省略；导入与内置 `SOUL.md` 同名且内容不同时，对话框按钮写着“Overwrite”，实际行为是另存为副本。

### 五、构建与验证

- 由本仓库 GitHub Actions「Android APK」完整云端构建并签名：native-deps（rclone 等原生依赖）→ sandbox-assets（Ubuntu rootfs）→ release APK（含 R8 混淆、符号、签名）→ 版本化发布。
- CI 在 `push ultra` 时上传 Actions artifact；在推送 `v*-ultra` tag 时自动创建/更新本 Release 并上传 APK 等资产。
- 本页末尾的校验值于发布后补写。

---

*Minis Ultra 是独立分支，不是 OpenMinis 上游官方版本。上游 1.16 的更新与修复归 OpenMinis 项目所有；本包中的变动与上游无隶属关系，遇到问题请附上本版本号 `1.16.025` 与来源说明。*
