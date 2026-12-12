# VUSION4.2BWR_GL340
A working NFC demo for EPD VUSION4.2BWR_GL340

## 安卓墨屏助手

安装 [Vusion-NFC.apk](binary/Vusion-NFC.apk)（调试签名，Android 7.0 及以上）。新应用独立安装，包名为 `io.gl340.ink`。旧的 `binary/app-debug.apk` 和源码压缩包保留用于对照。下方原项目截图中的工具入口只适用于旧应用。

1. 打开 NFC，启动「墨屏 NFC」。可先点「测试图」检查黑、白、红三色和方向。
2. 点击预览区域或「选择图片」，从系统文件选择器打开图片。默认等比缩放、白底留边，可切换居中裁剪、旋转、抖动和红色。文字或二维码建议关闭抖动。图片只在手机本地处理。
3. 预览确认后点「开始写入」，将手机 NFC 天线贴近已供电的 GL340，保持应用在前台。等显示 500 包已确认后再移开手机，等待屏幕刷新。
4. 如果中断或超时，先移开手机，让标签退出上一次会话，再重新开始。进度代表固件已确认的数据包，无法通过此协议获知屏幕是否完成物理刷新。

<img src="img/ink-preview.png" width="300" alt="安卓墨屏助手测试图预览，来自 Robolectric 渲染">

### 固件与协议

- [修正版 cc-nfc.bin](binary/cc-nfc.bin) 是从地址 0 写入 CC2510 的原始镜像。原 [cc.bin](binary/cc.bin) 保留。单纯解决选图问题可以先安装新应用。使用 Flasher Pro 时按芯片丝印选择容量，烧录会整片擦除，请先备份并检查烧录后的读回校验结果。
- 修正握手末块地址和清零长度，读取握手响应以清除就绪位。按照会话寄存器判断收发，校验通过后只在红色层第一包切换一次。收齐后等待末次 ACK 被读取或射频场消失，再发出刷新命令。
- 安卓端识别 NT3H2111/NT3H2211，读取会话页 `EC`，读取握手 `3A F0 FF` 后写入 64 个零。兼容原固件未填充握手标记的情况。通过 `30 FC` 检查应答第 12 字节的 A/N 和第 14 字节的已收包数低 8 位（下标从 0 开始）。
- 每层 400 × 300 位，逐行、高位优先。黑层在前，红层在后，0 表示对应墨色。每层 250 包，`A6 F0 FF` 后跟 60 字节图像、3 字节零和前 63 字节的 CRC-8（初值 0，多项式 0x31，不反射）。仅在固件明确返回 N 时重传，单包最多重试 4 次。

### 构建与验证

Android Studio 打开 [android](android) 目录，或使用 JDK 21 和 Android SDK 35，在仓库根目录运行以下 PowerShell 命令。调试 APK 输出到 `android/app/build/outputs/apk/debug/app-debug.apk`。

```powershell
.\android\gradlew.bat -p android assembleDebug testDebugUnitTest lintDebug
```

固件使用 SDCC 4.6.0。将 SDCC 的 bin 目录加入 PATH，执行 `.\build-firmware.ps1`，也可通过 `-SdccBin` 指定目录。输出为 `build/firmware/cc.bin`。

在已加载 MSVC x64 工具链的开发者 PowerShell 中，可运行以下联调测试。它把安卓发送代码接到实际的 C 接收状态机，模拟 NFC 寄存器和屏幕接口，在第 251 包注入一次 CRC 错误，检查重传、分层和刷新。此测试不覆盖手机射频链路或真实屏幕。

```powershell
New-Item -ItemType Directory -Force build | Out-Null
cl /nologo /std:c11 /utf-8 /D_CRT_SECURE_NO_WARNINGS /Itests /Isrc /Fobuild\receiver.obj /Febuild\receiver.exe tests\receiver.c
javac -encoding UTF-8 -d build/loop android/app/src/main/java/io/gl340/ink/InkFrame.java android/app/src/main/java/io/gl340/ink/EpdTransfer.java tests/Loopback.java
java -cp build/loop io.gl340.ink.Loopback build/receiver.exe
```

## 原项目说明

## 大图警告

## 新增PCB分析及烧录接线图
见PCB_Tool文件夹

## 效果图

### 手机界面

界面入口：主界面左下角工具->MainEpdTool

![](img/Screenshot_20230905_011119_de.syss.NfcTool.jpg)
![](img/Screenshot_20230905_004955_de.syss.NfcTool.jpg)

### 墨水屏显示效果

![](img/IMG_20230903_034036.jpg)
![](img/IMG_20230903_123715.jpg)
![](img/IMG_20230903_124842.jpg)
![](img/IMG_20230905_011313.jpg)
![](img/IMG_20230905_004157.jpg)
![](img/IMG_20230816_010023.jpg)

## PCB图片

![](img/top_thumb.jpg)

![](img/bottom_thumb.jpg)

![](img/Rev.png)

