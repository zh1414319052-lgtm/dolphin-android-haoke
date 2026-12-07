# 海豚模拟器（Dolphin Emulator）Android 浩科优化版

> **正式版下载与详情页 / Official Download Page**：[https://www.haoke.org/software/bb2c161d7f24a99c](https://www.haoke.org/software/bb2c161d7f24a99c)  
> **上游项目 / Upstream**：[Dolphin Emulator](https://github.com/dolphin-emu/dolphin)（基于上游 `2609b` / `3a5b3743b18da3e8f04cbc44f20dc50fbd3a9ef3`）  
> **许可证 / License**：`GPL-2.0-or-later`（合并分发兼容 `GPL-3.0`，内嵌商免字体 **Noto Sans SC** 采用 `SIL OFL 1.1`，Ed25519 验签库 `org.bouncycastle:bcprov-jdk18on:1.86` 采用 `MIT`）

本仓库为 **海豚模拟器（Dolphin Emulator）Android 浩科优化版 `2609b-Haoke.7`** 的对应公开源码。基于上游 Dolphin `2609b` 保留完整上游历史与版权归属；联机 Git 修订哈希保持兼容，核心模拟器逻辑未做破坏性篡改。

---

## 当前正式版本（`2609b-Haoke.7`）

- **版本号 / Version**：`2609b-Haoke.7`（`versionCode = 4313407`）
- **独立共存包名 / Package ID**：`org.dolphinemu.dolphinemu.haoke`（与官方版 `org.dolphinemu.dolphinemu` 独立共存，互不覆盖数据）
- **支持平台与架构 / Requirements**：Android 7.0+（`minSdk 24`，`targetSdk 37`）、`arm64-v8a` / `x86_64`、OpenGL ES 3.0+
- **正式安装包文件大小 / APK Size**：`33,638,200` 字节（约 32.08 MB）
- **正式安装包 SHA-256**：`fd10ef8224dcf432947cfa2e37d1c673a365a9c09754c685ee704eec5f46502f`
- **APK 签名证书 SHA-256**（RSA-3072，`CN=Haoke Tools Dolphin Emulator`）：`00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc`
- **隐私与权限**：零新增权限（与上游 `2609b` 完全一致）、零遥测、零广告、零后台常驻服务；仅保留对 `haoke.org` 的只读 Ed25519 签名版本检查（可在关于页 / 更多菜单手动触发，不自动下载或静默安装）。

---

## 本版更新内容（`2609b-Haoke.7`）

1. **修复屏幕虚拟「存 / 读」默认不显示 & 游戏内左侧菜单无即时存档/读档项**：
   - 将 Android 端 `EnableSaveStates`（状态存档）默认值由关闭改为默认开启（C++ `MainSettings.cpp` 与 Android `BooleanSetting.kt` 同步），安装即在游戏内左侧菜单显示「快速保存 / 快速加载 / 保存状态 / 加载状态」，屏幕顶部同步显示「存 / 读」悬浮键，退出自动存档同步生效；
   - 在「快捷键与屏幕悬浮键」弹窗或「屏幕按键」菜单中开启屏幕「存 / 读」时，若检测到旧配置中关闭了状态存档，会自动开启并保存。
2. **修复横屏平板与手机下左侧菜单显示不全 & 快捷键弹窗底部拥挤**：
   - 收紧 `InGameMenuOption` 行高至 `40dp` 并优化内边距与底部留白，平板（`sw600dp`）左侧抽屉加宽至 `300dp`；
   - 为游戏内左侧菜单与「快捷键与屏幕悬浮键」弹窗启用纵向渐隐边缘（`requiresFadingEdge`）与常显滚动条，并紧凑化卡片间距，底部选项清晰可见、滑动提示直观。
3. **新增游戏内屏幕虚拟「加速」悬浮按键 + 可选多档倍速**：
   - 新增独立可开关、可拖拽（纳入「编辑布局」与「重置布局」）、带冰青高亮激活态的「加速 / FF」虚拟悬浮键，默认横屏置于左上偏下（`x=0.02, y=0.24`）、竖屏置于底行正中（`x=0.50, y=0.96`），与原生 FPS/OSD 及「存 / 读」键零重叠；
   - 新增 **加速倍率选择器**，支持 `1.5x / 2x / 3x / MAX（不限速）` 四档倍率，屏幕加速键、游戏内快捷栏与实体快捷键共用。
4. **彻底重构 Wii 摇晃快捷键，修复《超级马力欧银河》摇晃无效**：
   - 打通 Dolphin 原生 `InputOverrider` → `WiimoteEmu::m_shake` 与 `Nunchuk::m_shake` 的 200Hz `EmulateShake()` 往复正弦震荡引擎（X/Y/Z 轴双端同步注入，彻底摆脱手机真实传感器 200Hz 采样覆盖问题）；
   - 屏幕悬浮摇晃键升级为 **按下 0 延迟触发、按住持续摇晃、轻点保底 300ms 脉冲**；同步在实体快捷键中新增第 6 项 **「Wii 摇晃（马里奥银河旋转）」**，外接手柄自动隐藏触屏时仍保持 `InputOverrider` 有效。
5. **全链路修复 Wii `.iso` 读取问题**：
   - 修复文件扩展名校验区分大小写的 Bug（现完整支持大写 `.ISO` / `.WBFS` / `.RVZ` / `.GCM`）；
   - 将 Android 端 `RecursiveISOPaths`（在子文件夹中搜索游戏文件）默认开启，按游戏分目录存放的 Wii ISO 无需手动配置即可扫出；
   - 将「打开文件」与「更换光盘」从 `GetContent` 升级为 `OpenDocument()`，改善国产系统下读取 >4GB 大型 Wii ISO 的随机 seek 兼容性；
   - 首页顶部平台标签栏显示各平台游戏数量（如 `Wii (3)`），并在当前平台页为空而其他平台已扫出游戏时自动切换过去。
6. **加固天马G（Pegasus Frontend）外部前端调用**：
   - `StartupHandler` 兼容 `AutoStartFile` / `AutoStartFiles` / `SelectedGame` / `SelectedGames` / `data` / `clipData`，`MainActivity` 覆写 `onNewIntent` 支持后台重复唤起，`EmulationActivity.launch` 透传 `FLAG_GRANT_READ_URI_PERMISSION` 与 `clipData` 防止 Android 11+ 临时读权限过早失效。

---

## 天马G（Pegasus Frontend）启动命令行

```ini
launch: am start
  -n org.dolphinemu.dolphinemu.haoke/org.dolphinemu.dolphinemu.ui.main.MainActivity
  -a android.intent.action.MAIN
  -e AutoStartFile "{file.uri}"
  --activity-clear-task
  --activity-clear-top
  --activity-no-history
```

> Android 11+ 推荐优先使用 `{file.uri}`；若旧版天马G 仅支持路径变量，可替换为 `{file.path}`。

---

## 累计继承优化（Haoke.1 – Haoke.6）

- **Haoke.6**：倍速/温度悬浮胶囊移至顶部居中与原生 FPS 彻底分离且支持拖动与独立开关；屏幕「存 / 读」虚拟悬浮按键；物理手柄/键盘/音量键单键与双键组合（含模拟扳机 `L2/R2`）自定义快捷键。
- **Haoke.5**：6 槽位可视化即时存档卡片墙（`PixelCopy` 缩略图）+ 退出自动存档与首页一键继续进度；Wii 四档一键操控预设 + 悬浮摇晃键 + 外接手柄自动隐匿触屏 + 按键线性震动；首页实时搜索 + 全部/收藏/最近筛选 + 相册自定义封面（`HaokeCovers`）；游戏内 2.5D 6 键快捷工具栏；精简存档与配置一键 ZIP 备份/安全合并恢复（拦截 Zip Slip）；中文金手指 `.txt/.ini`/剪贴板自动识别 UTF-8/GB18030/GBK 导入；横屏双栏掌机书架与浅色陶瓷 / 深色钛灰 / 跟随系统主题切换。
- **方案 C 2.5D 经典主机收藏台 UI 与同风格 2.5D 应用图标**，内嵌商免可变字重字体 `Noto Sans SC`（`SIL OFL 1.1`），设计基准位于 `docs/design/`。
- **完整中英双语与系统首选语言跟随**：覆盖桌面应用名（中文 `海豚模拟器` / 英文 `Dolphin Emulator`）、Android 界面、C++ 核心文案（`zh_CN.po`）与优先简体中文 GameTDB 标题。
- **上游补丁与签名更新**：移植上游 PR #14978 / #14794，修复自定义 GPU 驱动解析（#14170），放宽自制 `.dol` 末段对齐，补齐启动失败中文提示；内置浩科 Android v2 Ed25519 签名更新客户端（固定信任公钥 `haoke-updates-000ef7a45a5a58d5`）。

---

## English Overview (`2609b-Haoke.7`)

**Dolphin Emulator — Haoke Optimized Android Edition (`2609b-Haoke.7`)** is a community Android build based on upstream Dolphin `2609b` (`3a5b3743b18d`). Official download page: **[https://www.haoke.org/software/bb2c161d7f24a99c](https://www.haoke.org/software/bb2c161d7f24a99c)**.

- **Coexisting Package ID**: `org.dolphinemu.dolphinemu.haoke` (`versionCode = 4313407`, `minSdk 24`, `targetSdk 37`, `arm64-v8a` & `x86_64`)
- **Formal APK Size & SHA-256**: `33,638,200` bytes / `fd10ef8224dcf432947cfa2e37d1c673a365a9c09754c685ee704eec5f46502f`
- **What's New in `Haoke.7`**:
  - **Save States & Recursive Subfolder Scan Enabled by Default**: `EnableSaveStates` and `RecursiveISOPaths` default to `true` on Android so in-game Quick Save/Load menu entries, on-screen Save/Load buttons, and subfolder Wii ISOs work out of the box; toggling on-screen Save/Load buttons also auto-enables Save States if previously disabled.
  - **Tablet & Landscape Drawer / Hotkeys Dialog Polish**: Compacted `InGameMenuOption` row height (`40dp`), widened `sw600dp` tablet drawer (`300dp`), compacted Hotkeys cards, and added vertical fading edges + persistent scrollbars.
  - **On-Screen Fast-Forward Floating Button + Configurable Speed Multiplier**: Toggleable, draggable on-screen Fast-Forward button (zero overlap with FPS/OSD/Save/Load) plus selectable `1.5x / 2x / 3x / MAX` speed multipliers.
  - **Native 200Hz Wii Shake Rebuild**: Routed Wii Shake shortcut through `InputOverrider` → `WiimoteEmu::EmulateShake()` & `Nunchuk::EmulateShake()` (6-axis sinusoidal shake, zero-latency press-and-hold + 300ms min pulse, immune to real accelerometer overwrite) and added a 6th physical hotkey action for **Wii Shake (Mario Galaxy Spin)**.
  - **Wii `.ISO` Compatibility & Library UX**: Case-insensitive extension checks (`.ISO`/`.WBFS`/`.RVZ`), `OpenDocument()` for single-file open & disc swap (improved >4GB Wii ISO seek), tab game counts, and auto-switching away from an empty initial platform tab.
  - **Pegasus Frontend (天马G) Launch Support**: Added `onNewIntent`, `SelectedGame`/`SelectedGames` aliases, and `FLAG_GRANT_READ_URI_PERMISSION` / `clipData` forwarding.
- **Inherited Highlights (Haoke.1–Haoke.6)**: Scheme C 2.5D Classic Console UI & adaptive icon, Light/Dark/System themes, bundled `Noto Sans SC` (`SIL OFL 1.1`), full Chinese/English system-primary-language localization, 6-slot visual savestate thumbnail wall + exit auto-save, separated draggable Speed & Temp pill, on-screen Quick Save/Load buttons, customizable single/2-key/L2/R2 physical hotkeys, compact ZIP backup, Chinese cheats importer, and Haoke Android v2 Ed25519 signed update client (`bb2c161d7f24a99c`, `stable`).

---

## 构建说明 / Build Instructions

1. 递归初始化上游子模块（含 `Externals/libadrenotools`、`Externals/zstd` 等）：
   ```bash
   git submodule update --init --recursive
   ```
2. 环境要求：Android NDK `30.0.16248370`（支持通过环境变量 `HAOKE_NDK_VERSION` 或 Gradle 属性 `haokeNdkVersion` 覆盖）、Android SDK Platform 37、JDK 21、CMake。Windows 下请在纯 ASCII 路径下构建（AGP 不支持非 ASCII 工程路径）。
3. 构建与测试命令（在 `Source/Android` 目录执行）：
   ```bash
   # 运行全部 36 项正式版 JVM 单元测试
   ./gradlew :app:testDebugUnitTest -PhaokeStage=formal

   # 构建正式版 APK（签名凭据通过进程环境变量提供，绝不写入源码）
   # 环境变量：HAOKE_KEYSTORE_PATH / HAOKE_KEY_ALIAS / HAOKE_STORE_PASS / HAOKE_KEY_PASS
   ./gradlew :app:assembleRelease -PhaokeStage=formal
   ```
4. 本仓库不包含任何游戏 ROM、BIOS、固件或受版权保护素材，游戏文件须由用户合法自备。

---

## 验证记录与未测边界 / Verification & Boundaries

- **JVM 单元测试（Formal 变体，`AUTO TESTED`）**：`36/36` 全部通过（0 失败，0 跳过；含更新后的 `HaokeOverlayLayoutStoreTest` 3 项、`HaokeLibraryStoreTest` 3 项、`HaokeHotkeyManagerTest` 5 项、`HaokeUpdateTest` 4 项及 `AppLanguageTest`、`HaokeBackupHelperTest`、`HaokeCheatImporterTest`、`GpuDriverMetadataTest`、`LocalizedResourcesTest`、`PoTranslationsTest`）。
- **正式 APK 静态与签名核验**：`:app:assembleRelease -PhaokeStage=formal`（NDK `30.0.16248370` 双架构 `arm64-v8a` / `x86_64` + R8 + `lintVitalRelease` 零报错）、`apksigner verify`（V2 通过，`CN=Haoke Tools Dolphin Emulator`，证书 SHA-256 `00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc`）、`aapt2 dump badging`（`org.dolphinemu.dolphinemu.haoke` / `4313407` / `2609b-Haoke.7` / 零新增权限 / 中英及繁中回退标签）、`inspect_apk`（`unmodified`，零远程弹窗/遥测）及归档零敏感泄漏、`NotoSansSC-VF.ttf`（SIL OFL 1.1）核验全部通过。
- **物理真机验收（`DEVICE TESTED`）**：已在 OnePlus `PKG110`（Android 17，USB 序列号 `ee723f1e`）上实际安装正式版 APK 完成冷启动、桌面图标与中文名「海豚模拟器」、设置顶层「快捷键与屏幕悬浮键」弹窗（含新增「显示加速虚拟按键」、默认 `2x` 加速倍率选择器、第 6 项「Wii 摇晃（马里奥银河旋转）」及右侧滚动条）、「常规 → 启用状态存档」默认开启、「路径 → 在子文件夹中搜索游戏文件」默认开启、「关于」页版本号 `2609b-Haoke.7` 与「浩科工具站」入口，以及手动点击「检查浩科版更新」通过真实线上 Ed25519 验签并弹出「当前已是最新浩科版 (2609b-Haoke.7)」提示；全程 `logcat -b crash` 零崩溃。
- **未测边界（`NOT TESTED`）**：因真机未内置商业 GC/Wii ROM 及外接物理手柄，实际 3D 游戏中《超级马力欧银河》摇晃手感、屏幕「存 / 读 / 加速」三键同屏、横屏平板实机左侧菜单、>4GB Wii `.ISO` 加载及天马G 前端实机唤起需在带真实游戏文件与硬件的环境体验确认。
