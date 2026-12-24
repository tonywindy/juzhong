# 句中 · Juzhong

让表达，自然发生。

「句中」是一款面向教师微课、教学视频和日常口播的轻量提词器，支持 Android 和 Windows。

> **适用场景**　请使用独立的摄像机、相机或另一台手机录制。运行「句中」的手机、平板或电脑仅用作提词屏，应用不拍摄、不录音。

## 下载

| 平台 | 下载 | 要求 |
| --- | --- | --- |
| Android 2.0 | [下载安装包 APK](https://github.com/tonywindy/juzhong/releases/download/v2.0/juzhong-2.0.apk) · [发布说明](https://github.com/tonywindy/juzhong/releases/tag/v2.0) | Android 7.0 及以上 |
| Windows 1.0 预览版 | [下载便携版 ZIP](https://github.com/tonywindy/juzhong/releases/download/windows-v1.0-preview/juzhong-windows-1.0-preview.zip) · [发布说明](https://github.com/tonywindy/juzhong/releases/tag/windows-v1.0-preview) | Windows 10 / 11，.NET Framework 4.8 |

两个版本均提供 SHA256SUMS.txt 校验文件。Android 安装包使用调试签名，Windows 预览版未做代码签名。

## Windows 预览版

解压 Windows 预览包后双击 `Juzhong.exe`，无需安装。

点左上方的稿件标题切换或导入讲稿。空格控制播放和暂停，方向键调整语速或定位，F11 切换全屏。支持窗口置顶、文字镜像和本地自动保存。可通过 UTF-8 TXT 或 JSON 备份与 Android 版互传稿件。

![Windows 版提词窗口](docs/screenshots/windows.png)

在仓库根目录运行 `powershell.exe -NoProfile -File .\windows\build.ps1 -Test` 可构建、测试并打包。详见 [Windows 版使用与构建说明](windows/README.md)。

## Android 安装与升级

从本仓库下载的 1.3 版可直接覆盖安装 2.0，无需卸载。首次启动会将稿件和阅读位置迁移到本地 SQLite 数据库。建议升级前备份重要稿件。自行构建的不同签名版本无法直接覆盖安装。

## 快速开始

1. 点「稿件」新建、选择或导入讲稿，点「编辑」输入或粘贴台词。编辑时自动保存。
2. 把提词屏放在镜头附近。在「设置」调整阅读位置、字号和行距，可选镜像、纯黑背景和双侧箭头。部分大屏设备请开启系统自动旋转并转动设备。
3. 点「开始」，中央倒计时后开始滚动。触摸正文暂停，点侧栏空白区域可恢复次要操作。横屏播放时中央台词区域保持固定。
4. 点「剩余」查看字数、总时长和本次播放时间。点「分段」跳到章节，没有章节时按段落选择。

![横屏预览](docs/screenshots/landscape.png)

![播放时的专注模式](docs/screenshots/focus.png)

<details>
<summary>查看竖屏界面</summary>

<img src="docs/screenshots/portrait.png" alt="句中竖屏界面" width="320">

</details>

## 语速与教学提示

默认保留 0.2× 至 2.0× 固定倍率。点速度数字或「设置」可切换每分钟字数模式，选择预设或自定义 30 至 600 字/分钟。目标时长以秒输入，5 分钟填 300。设置时会扣除停顿时间。稿件库和编辑页按设定字数语速估算，提词页根据当前模式计算。

在编辑器选中文字点「重点」，或用底部工具插入标记。导出的 TXT 会保留这些标记。

| 写法 | 提词效果 |
| --- | --- |
| `**折射**` | 珊瑚橙重点文字 |
| `[章节：课程导入]` 或行首 `# 课程导入` | 添加章节，可直接跳转 |
| `[提示：观察图片]` 或 `[切换PPT]` | 薄荷绿操作提示 |
| `[停顿2秒]` | 在对应行额外停留 2 秒 |

提示和章节各预留 1 秒，不计入口播字数。字数按字母和数字字符累计，包含汉字。开启「自然停顿」后，逗号、句号、问叹号和换段分别增加 0.2、0.5、0.6 和 1 秒，按屏幕行合并停顿并平滑滚动。时长为估算值，不使用麦克风。

## 键盘与翻页笔

兼容能发送键盘按键的翻页笔。空格播放或暂停，上下键调速，左右键定位前后句所在行，Page Up 和 Page Down 切换段落，Home 回开头。按键可在「设置 → 自定义按键」重新分配。系统拦截的按键可能无法使用。

## 稿件与备份

- 稿件库支持搜索、最近、收藏、置顶、重命名、复制、移入回收站和恢复。单篇导出在稿件旁的「•••」菜单中。
- 在「稿件 → 导入与备份」导入 UTF-8 TXT，或用 JSON 备份和恢复所有稿件（含回收站和阅读位置）。恢复会追加副本，不覆盖已有稿件。
- 「编辑 → 更多」可清空正文并撤销最近一次清空。撤销前新写的内容会另存一份。
- 稿件和设置保存在本地，无需注册，应用不申请联网、摄像头或麦克风权限。系统备份由 Android 设置决定。导出文件请自行妥善保管。

## Android 源码构建

项目使用原生 Java 和 Android 平台组件，没有第三方运行时依赖。

所需环境：

- JDK 17
- Android SDK，安装 Android API 36 平台及相应构建工具
- Gradle Wrapper 8.13（已包含）
- Android Gradle Plugin 8.13.2

用 Android Studio 打开仓库根目录，同步后运行 `app`。也可以在配置好 Android SDK 的终端中构建：

```sh
./gradlew assembleDebug
```

Windows：

```powershell
.\gradlew.bat assembleDebug
```

Android Studio 会生成本机 `local.properties`，也可以通过 `ANDROID_HOME` 指定 SDK 路径。本机 SDK 路径、缓存和签名文件不提交到仓库。

构建输出：`app/build/outputs/apk/debug/app-debug.apk`。

## 检查与回归验证

```sh
./gradlew lintDebug assembleDebugAndroidTest
```

项目包含自定义模拟器回归入口，覆盖清空撤销、滚动、后台暂停、倒计时、阅读位置与设置恢复、横屏居中、播放时三栏稳定、末尾停止、多稿迁移、备份恢复、按键映射、长稿和不同帧率下的播放进度。测试会暂存并恢复模拟器中的原有偏好设置，仍建议使用专用模拟器运行。

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w com.example.teleprompter.test/com.example.teleprompter.SmokeInstrumentation
```

成功时输出 `PASS: 58 regression assertions`。测试覆盖触摸与无障碍暂停、Windows 备份导入。验证环境为本地 Android 模拟器，欢迎通过 Issue 反馈实体设备的表现。

## 项目结构

```text
app/src/main/java/.../MainActivity.java     提词页与播放控制
app/src/main/java/.../ReaderView.java       当前行突出显示
app/src/main/java/.../TeleprompterEngine.java  逐行时间计算和滚动
app/src/main/java/.../Script.java           讲稿标记解析、字数和位置映射
app/src/main/java/.../DraftRepository.java  稿件存储与迁移
app/src/main/java/.../DraftListActivity.java 稿件库和本地文件
app/src/main/java/.../EditorActivity.java   全屏编辑
app/src/main/java/.../SettingsActivity.java 阅读、节奏与遥控设置
app/src/main/res/                          应用主题和图标
app/src/androidTest/java/.../              模拟器回归与截图入口
windows/                                   Windows 桌面版、构建脚本和测试
gradle/wrapper/                           Gradle 构建入口
docs/screenshots/                         实际运行截图
```

## 参与与许可

欢迎通过 Issue 提交问题或建议，也欢迎提交 Pull Request。界面修改请保留横屏的核心原则：**台词位于中央，状态与操作位于两侧，播放时文字区域保持稳定**。

本项目以 [MIT License](LICENSE) 开源，允许使用、修改和再分发，请保留许可声明。仓库内 Gradle Wrapper 文件保留其原有许可与版权声明。
