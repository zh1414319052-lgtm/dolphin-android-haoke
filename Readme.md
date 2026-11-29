# 海豚模拟器（Dolphin Emulator）Android 浩科优化版

> **正式版下载与详情页 / Official Download Page**：[https://www.haoke.org/software/bb2c161d7f24a99c](https://www.haoke.org/software/bb2c161d7f24a99c)  
> **上游项目 / Upstream**：[Dolphin Emulator](https://github.com/dolphin-emu/dolphin)（基于上游 `2609b` / `3a5b3743b18da3e8f04cbc44f20dc50fbd3a9ef3`）  
> **许可证 / License**：`GPL-2.0-or-later`（合并分发兼容 `GPL-3.0`，内嵌商免字体 **Noto Sans SC** 采用 `SIL OFL 1.1`，Ed25519 验签库 `org.bouncycastle:bcprov-jdk18on:1.86` 采用 `MIT`）

本仓库为 **海豚模拟器（Dolphin Emulator）Android 浩科优化版 `2609b-Haoke.5`** 的对应公开源码，基于上游 Dolphin `2609b` 保留完整上游历史与版权归属，所有浩科体验优化均在 Android 层及已核实上游补丁范围内落地，不改动模拟核心逻辑，联机与上游保持兼容。

---

## 当前正式版本（`2609b-Haoke.5`）

- **版本号 / Version**：`2609b-Haoke.5`（`versionCode = 4313405`）
- **独立共存包名 / Package ID**：`org.dolphinemu.dolphinemu.haoke`（与官方版 `org.dolphinemu.dolphinemu` 独立共存，互不覆盖数据）
- **支持平台与架构 / Requirements**：Android 7.0+（`minSdk 24`，`targetSdk 37`）、`arm64-v8a` / `x86_64`、OpenGL ES 3.0+
- **正式安装包文件大小 / APK Size**：`33,589,979` 字节（约 32.03 MB）
- **正式安装包 SHA-256**：`e35fce3d1c125138a1a0168609f84d31c1d976e07bd8ee27b4f002dbda1c8ce6`
- **APK 签名证书 SHA-256**（RSA-3072，`CN=Haoke Tools Dolphin Emulator`）：`00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc`
- **隐私与权限**：零新增权限（与上游 `2609b` 完全一致）、零遥测、零广告、零后台常驻服务；仅保留对 `haoke.org` 的只读 Ed25519 签名版本检查（可在关于页/更多菜单手动触发，不自动下载或静默安装）。

---

## 本版核心优化（累计 Haoke.1 – Haoke.5）

### Haoke.5 新增 7 项核心体验升级
1. **6 槽位可视化即时存档卡片墙 + 退出自动存 & 首页一键继续进度**：存档时通过 `PixelCopy` 自动保存游戏画面缩略图与时间戳；支持退出自动存档并在首页提供「继续上次进度」快捷直达。
2. **Wii 一键操控预设 + 悬浮摇晃键 + 外接物理手柄自动隐匿触屏 + 按键线性震动**：内置横握休闲 / 双截棍动作 + 摇晃 / 经典手柄 / 自定义四档按游戏记忆预设，检测到实体手柄输入时自动隐藏触屏按键。
3. **首页实时搜索 + 全部 / ★ 收藏 / 最近筛选 + 相册自定义封面**：按中英文名、游戏编号或厂商实时检索；支持从手机相册自定义封面并独立保存至用户目录 `HaokeCovers`（不受 Android 11+ SAF 只读限制）。
4. **游戏内 2.5D 高频快捷工具栏**：抽屉内置 6 枚 2.5D 实体快捷键（`2x 快进` 退出自动恢复 1x、`截图相册` 直存 `Pictures/Dolphin Emulator`、`画质 1x/2x/3x`、`性能/温度` 实时 FPS 与电池温度胶囊、`退出自动存`、`Wii 预设 / 按键震动`）。
5. **精简存档与配置一键备份 / 恢复（ZIP）**：仅打包 GC/Wii 存档、即时存档、缩略图、游戏配置、金手指与自定义封面，自动跳过大体积着色器缓存与 Dump；安全合并恢复并拦截 Zip Slip 路径穿越。
6. **中文金手指一键导入（`.txt/.ini` 文件或剪贴板）**：自动识别 UTF-8（含 BOM）与 GB18030/GBK 编码，兼容标准 Dolphin `[Gecko]`/`[ActionReplay]` 与国内常见中文 TXT 分享格式并自动去重。
7. **横屏 / 平板双栏掌机书架 + 浅色陶瓷 / 深色钛灰 / 跟随系统主题一键切换**：横屏自动展开左 3D 光盘盒画廊 + 右硬件液晶铭牌双栏掌机布局。

### 累计继承优化（Haoke.1 – Haoke.4）
- **方案 C「经典主机 · 2.5D 怀旧硬件收藏台」全套 UI 与同风格 2.5D 应用图标**，内嵌商免可变字重字体 `Noto Sans SC`（`SIL OFL 1.1`），设计基准位于 `docs/design/`。
- **完整中英双语与系统首选语言跟随**：覆盖桌面应用名（中文 `海豚模拟器` / 英文 `Dolphin Emulator`）、Android 界面、C++ 核心文案（`zh_CN.po`）与优先简体中文 GameTDB 标题。
- **上游关键修复与兼容改进**：移植上游 PR #14978（防快速退出偶发卡死）与 PR #14794（TitleDatabase 游戏标题）、修复自定义 GPU 驱动元数据解析（#14170）、放宽自制 `.dol` 末段对齐限制、补齐损坏文件启动失败中文提示。
- **浩科 Android v2 Ed25519 签名更新客户端**：内置于 `org.dolphinemu.dolphinemu.updates`，固定信任公钥 `haoke-updates-000ef7a45a5a58d5`，验签后再解析并防版本回滚。

---

## English Overview (`2609b-Haoke.5`)

**Dolphin Emulator — Haoke Optimized Android Edition (`2609b-Haoke.5`)** is a community Android build based on upstream Dolphin `2609b` (`3a5b3743b18d`). Official download page: **[https://www.haoke.org/software/bb2c161d7f24a99c](https://www.haoke.org/software/bb2c161d7f24a99c)**.

- **Coexisting Package ID**: `org.dolphinemu.dolphinemu.haoke` (`versionCode = 4313405`, `minSdk 24`, `arm64-v8a` & `x86_64`)
- **Scheme C 2.5D Classic Console UI & Adaptive Icon**: Light Ceramic / Dark Titanium / Follow System themes, vertical Cover Flow shelf, landscape two-pane handheld shelf, bundled `Noto Sans SC` (`SIL OFL 1.1`).
- **Full Chinese/English Localization**: Follows the system primary language across launcher label, Android UI, C++ core `.po` translations, and GameTDB titles.
- **Haoke.5 Features**: 6-slot visual savestate thumbnail wall (`PixelCopy`) + exit auto-save & Home quick resume; 6-button in-game 2.5D quick bar (2x fast-forward, gallery screenshot, 1x/2x/3x resolution, live FPS & battery temperature HUD pill, auto-save toggle, Wii presets/haptics); Wii one-tap control presets + floating Shake button + external gamepad auto-hide overlay; Home live search, All/Favorites/Recent filters & custom gallery covers; compact ZIP saves/config backup & safe restore (skipping shader caches/dumps, Zip Slip guarded); Chinese cheats `.txt/.ini`/clipboard importer (UTF-8/GB18030/GBK).
- **Signed Update Notifications**: Haoke Android v2 Ed25519 signed read-only update check (`bb2c161d7f24a99c`, `stable`), zero telemetry, zero extra permissions.

---

## 构建说明 / Build Instructions

1. 递归初始化上游子模块（含 `Externals/libadrenotools`）：
   ```bash
   git submodule update --init --recursive
   ```
2. 环境要求：Android NDK `30.0.15729638`（r30-beta2）、Android SDK Platform 37、JDK 21、CMake。Windows 下建议在纯 ASCII 路径下构建（AGP 不支持非 ASCII 工程路径）。
3. 构建与测试命令（在 `Source/Android` 目录执行）：
   ```bash
   # 运行全部 27 项 JVM 单元测试
   ./gradlew :app:testReleaseUnitTest -PhaokeStage=formal

   # 构建正式版 APK（签名凭据通过环境变量提供，绝不写入源码）
   # 环境变量：HAOKE_KEYSTORE_PATH / HAOKE_KEY_ALIAS / HAOKE_STORE_PASS / HAOKE_KEY_PASS
   ./gradlew :app:assembleRelease -PhaokeStage=formal
   ```
4. 本仓库不包含任何游戏 ROM、BIOS、固件或受版权保护素材，游戏文件须由用户合法自备。

---

## 验证记录与未测边界 / Verification & Boundaries

- **JVM 单元测试（Formal 变体）**：`27/27` 全部通过（`HaokeCheatImporterTest`、`HaokeBackupHelperTest`、`HaokeLibraryStoreTest`、`LocalizedResourcesTest`、`HaokeUpdateTest`、`AppLanguageTest`、`GpuDriverMetadataTest`、`PoTranslationsTest`）。
- **APK 校验**：`apksigner verify`（V2 通过）、`aapt2 dump badging`、`inspect_apk`（无远程弹窗/遥测）。
- **真机测试**：同源码 `Haoke.5-QA` 构建在 OPPO PKG110（Android 17）完成 3 轮全链路界面与功能实测（含搜索/收藏、属性换封面、中文金手指导入、精简备份 UI、深色钛灰模式、横屏双栏掌机书架、游戏内 2.5D 快捷抽屉、实时速度与温度胶囊、6 槽即时存档实机写入），全程零崩溃。
- **未测边界**：测试环境未连接实体蓝牙/USB 手柄且未载入大型商业 Wii ROM，「外接物理手柄自动隐匿触屏」与「Wii 商业游戏体感预设/摇晃快捷键」请在真实设备与游戏上按需体验。
