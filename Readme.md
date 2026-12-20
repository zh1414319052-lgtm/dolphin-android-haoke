# 海豚模拟器 · Android 浩科优化版 2609b-Haoke.8

[浩科工具站软件详情与下载 / Download page](https://www.haoke.org/software/bb2c161d7f24a99c) · [本版源码 / Tagged source](https://github.com/zh1414319052-lgtm/dolphin-android-haoke/tree/2609b-Haoke.8) · [上游 Dolphin 2609b](https://github.com/dolphin-emu/dolphin/tree/3a5b3743b18da3e8f04cbc44f20dc50fbd3a9ef3)

这是基于 Dolphin Emulator 的社区修改版，由 Dolphin 项目贡献者与浩科版维护者分别维护。此处发布对应源码和构建说明。安装包上架时间以软件详情页为准，游戏文件由使用者合法自备。

Community edition based on [Dolphin Emulator](https://dolphin-emu.org/). This repository contains source and build instructions. Installer availability is managed separately. Bring your own legally obtained games.

| 项目 / Item | 内容 / Value |
| --- | --- |
| 版本 / Version | `2609b-Haoke.8` · 4313408 · 2026-12-20 |
| 系统 / Platform | Android 7.0+ (API 24), target 37, arm64-v8a / x86_64 |
| 程序 / Package | `海豚模拟器_2609b-Haoke.8_Android_正式版.apk` |
| 大小 / Size | 45,451,328 bytes (43.35 MiB) |
| SHA-256 | `0d121a10827e6142632bc2b41bdd9b0348c5e59036e4c3173263fc94b54c0b06` |
| 签名 / Signature | APK v2 + v3 · same signing identity as Haoke.7 |
| 证书指纹 / Certificate SHA-256 | `00b08cf5d8ee48b38113b0f2a6bf24bee83fb262ec0286a2d0fa8fe3c2e19dcc` |
| 应用 ID / Application ID | `org.dolphinemu.dolphinemu.haoke` |

## Haoke.8 更新

- **平板与分屏**。宽屏游戏库分区展示，窄窗保留搜索和视图切换。存档面板按剩余宽度和字体大小显示一至三列。金手指编辑器可左右分栏，切换时保护未保存的草稿。
- **操控**。横竖屏分别换算原有按键位置。Wii 触屏体感键可轻点挥动或摇晃，按住倾斜，松手回正。支持按游戏保存布局。设置和游戏内菜单都能检查手柄输入。
- **存读与加速**。屏幕上的「存」「读」短按提示，长按执行。菜单读档和覆盖存档前会确认。退出加速会恢复之前的模拟速度。
- **迁移与扫描**。备份恢复增加预览、取消和中断恢复。目录授权失效时保留旧列表。扫描提示区分空目录、子目录、压缩包和暂不可用的存储。

保留中文游戏名、双语界面、Wii 摇晃、子目录扫描和外部前端启动。关于页提供本版源码和许可证链接。安卓保留 Dolphin 的可选使用情况报告，首次询问时可拒绝。浩科更新客户端只校验版本提示，更新需要用户确认并自行安装。

## English overview

Haoke.8 adapts the game library, savestate grid and cheat editor to tablets, rotation and split-screen windows. It keeps per-game touch layouts, adds Wii motion controls and controller input checks, and restores the original speed after fast-forward. Hold the save or load button to act. Interrupted ZIP restores can recover without replacing local device settings. The library keeps existing entries when storage access fails. Optional Dolphin usage reporting can be declined. The update client checks signed notices and leaves installation to the user.

## 双端迁移 / Save transfer

退出游戏后，通过「精简备份」或「备份」导出 ZIP。在目标设备先核对来源、冲突和跳过项。默认保留同名文件。按需勾选快捷档和退出档，旧包没有来源时手动选择导出平台。旧版 Windows 的第 10 槽按快捷档处理。即时档受核心、游戏版本和设置影响，迁移前请先在游戏内正常保存。

| 进度 / State | Android | Windows |
| --- | --- | --- |
| 手动 1–6 / Manual | `.s00`–`.s05` | `.s01`–`.s06` |
| 快捷 10 / Quick | `.s09` | `.s10` |
| 退出自动保存 / Exit | `.haoke_auto.sav` | `.haoke_auto.sav` |

Exit the game before exporting the compact ZIP. Review conflicts on the destination and select the quick and exit states explicitly. Set the source platform for older archives. Use in-game saves as the primary transfer method. Savestates can depend on the game, core revision and settings.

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

## 从源码构建 / Build from source

使用短的纯英文工作路径。需要 JDK 21、Android SDK 37、NDK 30.0.16248370 和 CMake 3.31.6。使用仓库自带的 Gradle Wrapper。先准备 `Data/Sys` 下的字体到 Android 字体路径，JNI 构建会另外同步系统资源和中文翻译。

Start in an ASCII-only directory with the Android SDK configured. Use Git with submodules because GitHub's automatic archives omit their contents. The font is versioned once in `Data/Sys/Fonts`. Materialize the second Android asset path before building.

```sh
git clone --branch 2609b-Haoke.8 --recurse-submodules https://github.com/zh1414319052-lgtm/dolphin-android-haoke.git
cd dolphin-android-haoke
mkdir -p Source/Android/app/src/main/assets/fonts
cp Data/Sys/Fonts/NotoSansSC-VF.ttf Source/Android/app/src/main/assets/fonts/
cd Source/Android
./gradlew :app:testDebugUnitTest :app:assembleRelease -PhaokeStage=formal
```

Windows 可用 Git Bash 运行上述准备步骤，再调用 `gradlew.bat`。正式构建参数是 `-PhaokeStage=formal`，缺省为 QA。未提供签名身份时生成未签名 APK。独立签名的构建无法覆盖不同签名的已安装版本。

The formal flavor produces an unsigned APK when no signing configuration is provided. Use your own signing identity for independent builds. To run the cross-platform test, point `HAOKE_INTEROP_TEST_EXE` to `haoke-transfer-tests.exe` built from the [Windows Haoke.2 source](https://github.com/zh1414319052-lgtm/dolphin-windows-haoke/tree/2609b-Haoke.2). That test is skipped without its desktop counterpart. Bouncy Castle bcprov-jdk18on 1.86 is resolved through Gradle under its MIT-style license.

## 验证范围 / Verification

JVM 58 项通过，含跨端 ZIP 测试。双架构 Release 构建、R8、lintVitalRelease 与 APK 签名检查通过。在 Android 15 x86_64 的 MuMu 上从 Haoke.7 升级，保留原有配置和存档，最终签名包原位安装后读回了 Haoke.7 的自制程序快捷档。大屏布局在测试阶段通过模拟窗口验证。MuMu 的 OpenGL 驱动提示缺少 EXT_buffer_storage。

58 JVM tests passed including ZIP exchange. The signed APK loaded the old homebrew quick state after an in-place upgrade on MuMu. Tablet-sized windows were tested during QA. Physical ARM64 phones, physical tablets, controllers and commercial game compatibility remain unverified for this release.

## 来源与许可 / Attribution and licensing

© 2003–2024+ Dolphin Team. Haoke modifications dated 2026-12-20. Based on [Dolphin 2609b](https://github.com/dolphin-emu/dolphin/commit/3a5b3743b18da3e8f04cbc44f20dc50fbd3a9ef3). This independent community build is unaffiliated with Nintendo and the upstream release team. GameCube and Wii are trademarks of Nintendo.

上游许可和各组件权利以 [COPYING](COPYING)、[LICENSES](LICENSES)、[第三方清单](Externals/licenses.md) 和各文件 SPDX 标记为准。主要源码遵循 [GPL-2.0-or-later](LICENSES/GPL-2.0-or-later.txt)，整个代码库与 GPLv3 兼容。Noto Sans SC 使用 [SIL OFL 1.1](LICENSES/NotoSansSC-OFL.txt)。软件按原样提供，无明示或默示担保。

See [release metadata](docs/HAOKE_RELEASE_INFO.json) and the files linked above for the upstream notice and individual licenses. Most original code is GPL-2.0-or-later. The aggregate is GPLv3-compatible. Provided as is, without warranty. Public update verification keys are included in the client. Private signing material remains external.
