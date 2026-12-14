<img src="icon.png" align="right" width="88" alt="">

# 白箱

**简洁轻量的 Android TV 桌面。**

没有广告、内容推荐或常驻后台服务。

[下载 APK](https://github.com/code-tsao/bako-launcher/releases/latest/download/Bako-Launcher.apk) · Android TV 8.0 及以上版本

[从源码编译](#从源码编译) · [观看演示](remote-en.mp4) · [English](../README.md)

![英文版主页以暮色山湖为背景，第一排选中了 YouTube，右侧依次是 Netflix、Plex、Kodi 和 Steam Link](home.png)

## 桌面设置

在 **设置 → 桌面偏好设置** 中可更改布局、壁纸、焦点配色、语言和默认桌面。

<p>
  <img src="background.png" width="49%" alt="背景菜单中的月夜与自定义照片选项">
  <img src="moonlight.png" width="49%" alt="切换到月夜后，焦点边框随壁纸变成蓝色">
</p>

## 快捷操作

- 长按 **确认键** 拿起图标，用方向键移动。按 **确认键** 放下，按 **返回键** 取消。
- 按 **菜单键** 或进入 **整理主页** 可管理快捷方式。
- **第二排按下键** 打开全部应用。
- **数字键 1–9 和 0** 直接打开主页第 1–10 个应用。

## 从源码编译

JDK 17 或 21 · Android SDK Platform 35 · Build Tools 36.0.0

```sh
./gradlew assembleDebug
```

[Apache 2.0](../LICENSE) · [参与开发](../CONTRIBUTING.md)

预览中的第三方标志归各自的权利人所有。
