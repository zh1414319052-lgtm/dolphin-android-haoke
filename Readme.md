# 海豚模拟器（Dolphin Emulator）Android 浩科优化版

> **正式版下载与详情页 / Official Download Page**：[https://www.haoke.org/software/bb2c161d7f24a99c](https://www.haoke.org/software/bb2c161d7f24a99c)  
> **上游项目 / Upstream**：[Dolphin Emulator](https://github.com/dolphin-emu/dolphin)（基于上游 `2609b` / `3a5b3743b18da3e8f04cbc44f20dc50fbd3a9ef3`）  
> **许可证 / License**：`GPL-2.0-or-later`（合并分发兼容 `GPL-3.0`，内嵌商免字体 **Noto Sans SC** 采用 `SIL OFL 1.1`，Ed25519 验签库 `org.bouncycastle:bcprov-jdk18on:1.86` 采用 `MIT`）

本仓库为 **海豚模拟器（Dolphin Emulator）Android 浩科优化版 `2609b-Haoke.6`** 的对应公开源码，基于上游 Dolphin `2609b` 保留完整上游历史与版权归属，所有浩科体验优化均在 Android 层及已核实上游补丁范围内落地，不改动模拟核心逻辑，联机与上游保持兼容。

---

## 当前正式版本（`2609b-Haoke.6`）

- **版本号 / Version**：`2609b-Haoke.6`（`versionCode = 4313406`）
- **独立共存包名 / Package ID**：`org.dolphinemu.dolphinemu.haoke`（与官方版 `org.dolphinemu.dolphinemu` 独立共存，互不覆盖数据）
- **支持平台与架构 / Requirements**：Android 7.0+（`minSdk 24`，`targetSdk 37`）、`arm64-v8a` / `x86_64`、OpenGL ES 3.0+
- **正式安装包文件大小 / APK Size**：`33,625,944` 字节（约 32.07 MB）
- **正式安装包 SHA-256**：`232267c711f7b5d8490c60a7f96ce7169a5568e1050468f6bdeed49bbf47479d`
- **APK 签名证书 SHA-256**（RSA-3072，`CN=Haoke Tools Dolphin Emulator`）：`00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc`
- **隐私与权限**：零新增权限（与上游 `2609b` 完全一致）、零遥测、零广告、零后台常驻服务；仅保留对 `haoke.org` 的只读 Ed25519 签名版本检查（可在关于页/更多菜单手动触发，不自动下载或静默安装）。

---

## 本版更新内容（`2609b-Haoke.6`）

1. **彻底分离倍速/温度胶囊与原生帧率统计，并支持自由拖动**：
   - 将倍速与电池温度胶囊默认挪至屏幕顶部安全区正中（自动避开挖孔/刘海、右上角原生 FPS/VPS/速度统计与左上角 OSD 提示），彻底解决重叠问题；
   - 随时按住温度胶囊即可拖至屏幕任意空位并按横/竖屏独立记住位置，「重置布局」可一键复位；
   - 在 **「图形设置 → 统计」** 中新增独立开关 **「显示倍速与电池温度浮窗」**，可与原生 FPS 独立开/关。
2. **新增屏幕虚拟「存 / 读」快捷悬浮按键**：
   - 开启状态存档后，游戏画面顶部中左/中右（竖屏位于下半屏底行两侧）对称显示精致半透明硬件按键「存」「读」，图标、色调与间距三重防误触；
   - 透明度与缩放联动原版「调整按键」设置，进入 **「屏幕按键 → 编辑布局」** 后自动显示青色虚线框并支持自由拖动（同步纳入 Wii 摇晃键），「重置布局」一键复位；外接手柄自动隐藏触屏时一并隐匿；支持空槽位读档提示与 350ms 防连点保护。
3. **新增实体手柄 / 键盘 / 掌机「快捷键设置」（单键 & 双键组合）**：
   - 在 **设置顶层**、**游戏内左侧抽屉** 与 **「屏幕按键」菜单** 均提供「快捷键与屏幕悬浮键」入口；
   - 支持绑定 **5 项高频动作**：快速存档、快速读档、切换 2x 快进、高清截图（同步相册）、打开/关闭游戏内菜单；
   - 原生支持 **单键** 与 **双键组合**（如 `Select + R1`、`L3 + R3`、手机音量键、键盘 `F5`/`F7`），组合键无序匹配且优先于单键，触发后消费事件避免误输入游戏，并兼容仅发送模拟轴值的蓝牙手柄 `L2 / R2` 扳机；支持自定义快捷存读档目标槽位（默认快速槽位 10，也可选槽位 1–6）。

---

## 累计继承优化（Haoke.1 – Haoke.5）

- **Haoke.5 七项实用功能**：6 槽位可视化即时存档卡片墙（`PixelCopy` 缩略图）+ 退出自动存档与首页一键继续进度；Wii 四档一键操控预设 + 悬浮摇晃键 + 外接物理手柄自动隐匿触屏 + 按键线性震动；首页实时搜索 + 全部/收藏/最近筛选 + 相册自定义封面（独立存放 `HaokeCovers` 不受 SAF 限制）；游戏内 2.5D 6 键快捷工具栏；精简存档与配置一键 ZIP 备份/安全合并恢复（拦截 Zip Slip）；中文金手指 `.txt/.ini`/剪贴板自动识别 UTF-8/GB18030/GBK 导入；横屏双栏掌机书架与浅色陶瓷 / 深色钛灰 / 跟随系统主题切换。
- **方案 C「经典主机 · 2.5D 怀旧硬件收藏台」全套 UI 与同风格 2.5D 应用图标**，内嵌商免可变字重字体 `Noto Sans SC`（`SIL OFL 1.1`），设计基准位于 `docs/design/`。
- **完整中英双语与系统首选语言跟随**：覆盖桌面应用名（中文 `海豚模拟器` / 英文 `Dolphin Emulator`）、Android 界面、C++ 核心文案（`zh_CN.po`）与优先简体中文 GameTDB 标题。
- **上游关键修复与兼容改进**：移植上游 PR #14978（防快速退出偶发卡死）与 PR #14794（TitleDatabase 游戏标题）、修复自定义 GPU 驱动元数据解析（#14170）、放宽自制 `.dol` 末段对齐限制、补齐损坏文件启动失败中文提示。
- **浩科 Android v2 Ed25519 签名更新客户端**：内置于 `org.dolphinemu.dolphinemu.updates`，固定信任公钥 `haoke-updates-000ef7a45a5a58d5`，验签后再解析并防版本回滚。

---

## English Overview (`2609b-Haoke.6`)

**Dolphin Emulator — Haoke Optimized Android Edition (`2609b-Haoke.6`)** is a community Android build based on upstream Dolphin `2609b` (`3a5b3743b18d`). Official download page: **[https://www.haoke.org/software/bb2c161d7f24a99c](https://www.haoke.org/software/bb2c161d7f24a99c)**.

- **Coexisting Package ID**: `org.dolphinemu.dolphinemu.haoke` (`versionCode = 4313406`, `minSdk 24`, `arm64-v8a` & `x86_64`)
- **What's New in `Haoke.6`**:
  - **Separated Draggable Speed & Temp Pill**: Moved to top-center safe area so it never overlaps the top-right native FPS/VPS/Speed overlay; freely draggable with per-orientation persistence, plus an independent toggle in Graphics → Statistics.
  - **On-Screen Quick Save / Load Floating Buttons**: Symmetric anti-misclick Save & Load buttons on screen (toggleable, follows overlay scale/opacity, draggable with dashed guides in Edit Layout, resets with overlay, guards empty slots).
  - **Customizable Physical Hotkeys**: Bind single keys or 2-key combos (e.g. `Select + R1`, `L3 + R3`, keyboard `F5`/`F7`, volume keys, plus analog `L2`/`R2` triggers) for Quick Save, Quick Load, Toggle 2x Fast-Forward, HD Screenshot, and Toggle In-Game Menu, with selectable quick savestate slot.
- **Inherited Highlights (Haoke.1–Haoke.5)**: Scheme C 2.5D Classic Console UI & adaptive icon, Light/Dark/System themes, vertical Cover Flow & landscape two-pane handheld shelf, bundled `Noto Sans SC` (`SIL OFL 1.1`), full Chinese/English system-primary-language localization, 6-slot visual savestate thumbnail wall + exit auto-save, Wii control presets & floating Shake key, Home search/filters/custom covers, compact ZIP saves/config backup, Chinese cheats importer, and Haoke Android v2 Ed25519 signed update client (`bb2c161d7f24a99c`, `stable`).

---

## 构建说明 / Build Instructions

1. 递归初始化上游子模块（含 `Externals/libadrenotools`）：
   ```bash
   git submodule update --init --recursive
   ```
2. 环境要求：Android NDK `30.0.15729638`（r30-beta2）、Android SDK Platform 37、JDK 21、CMake。Windows 下建议在纯 ASCII 路径下构建（AGP 不支持非 ASCII 工程路径）。
3. 构建与测试命令（在 `Source/Android` 目录执行）：
   ```bash
   # 运行全部 35 项 JVM 单元测试
   ./gradlew :app:testDebugUnitTest -PhaokeStage=formal

   # 构建正式版 APK（签名凭据通过环境变量提供，绝不写入源码）
   # 环境变量：HAOKE_KEYSTORE_PATH / HAOKE_KEY_ALIAS / HAOKE_STORE_PASS / HAOKE_KEY_PASS
   ./gradlew :app:assembleRelease -PhaokeStage=formal
   ```
4. 本仓库不包含任何游戏 ROM、BIOS、固件或受版权保护素材，游戏文件须由用户合法自备。

---

## 验证记录与未测边界 / Verification & Boundaries

- **JVM 单元测试（Formal 变体，`AUTO TESTED`）**：`35/35` 全部通过（0 失败，0 跳过；含新增 `HaokeHotkeyManagerTest` 5 项、`HaokeOverlayLayoutStoreTest` 3 项，以及 `HaokeCheatImporterTest`、`HaokeBackupHelperTest`、`HaokeLibraryStoreTest`、`LocalizedResourcesTest`、`HaokeUpdateTest`、`AppLanguageTest`、`GpuDriverMetadataTest`、`PoTranslationsTest`）。
- **APK 签收核验**：`apksigner verify`（V2 通过，`CN=Haoke Tools Dolphin Emulator`）、`aapt2 dump badging`（`org.dolphinemu.dolphinemu.haoke` / `4313406` / `2609b-Haoke.6` / 零新增权限）、`inspect_apk`（`unmodified`，无远程弹窗/遥测）。
- **模拟器全链路实测（`EMULATOR TESTED`）**：同源码 `2609b-Haoke.6-QA` 在 MuMu 模拟器 Android 15.0 完成设置顶层入口、快捷键弹窗、实体键录制（`F5`/`F7`/`音量+`）与冷启持久化、统计页独立温度浮窗开关、横屏游戏画面顶部居中温度胶囊与两侧「存/读」虚拟键、空槽防呆提示、屏幕快存、`F7` 快读、`音量+` 2x 快进、温度胶囊直接拖拽与「编辑布局」虚线框拖拽保存全链路截屏验证，全程零崩溃。
- **未测边界（`NOT TESTED`）**：本轮按要求使用 MuMu 模拟器测试，未在实体手机及真实蓝牙/USB 外接手柄与商业 GC/Wii ROM 上复测；实体手柄双键组合（如 `Select + R1`、模拟扳机 `L2/R2`）与商业游戏开启原生 FPS 同屏观感请在实际设备体验确认。
