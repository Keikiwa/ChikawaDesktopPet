# ちいかわ桌宠 (ChikawaDesktopPet)

给妹妹做的吉伊卡哇手机桌宠：点击摸头（挤压形变 + 叫叫鞋音效）、内置全部贴图图库、可保存到相册，也支持悬浮窗形态挂在所有应用上层。

## 功能

- **摸头交互**：按压 `scaleY(0.88) scaleX(1.05)` 挤压、弹簧曲线回弹、Ya1/Ya2 双音效精确衔接（手感对齐 [DeepSeek-Balance-Whale-Widget](https://github.com/MeteorNOX/DeepSeek-Balance-Whale-Widget)）
- **图库**：左上角 `···` 打开网格，全部 160 张官方贴图可选，同样可摸
- **滑动切图**：在角色图之外左右横滑，按「3 张裁剪图 → 160 张 raw」顺序切换
- **保存到相册**：右上角小圆钮，APK 内经 MediaStore 存入系统相册
- **悬浮桌宠**：右上角"浮"字按钮，当前图片悬浮于所有应用上层；单指拖拽 / 双指缩放 / 单击挤压 / 长按关闭
- **更新检测**：每 20 小时查 GitHub Releases 最新版（要求仓库公开）

## 目录结构

```
app/          Web 端（Capacitor webDir）
  assets/     角色图、音效、manifest.json
  assets/raw/ 160 张 LINE 官方贴图原图
android/      Capacitor 生成的安卓工程（含原生悬浮窗插件/服务）
keystore/     签名密钥（不入库，本地保存）
tools/        构建 JDK 21（不入库）
```

## 本地构建

环境：Node 22、Android SDK（`%LOCALAPPDATA%\Android\Sdk`）、JDK 21（Gradle 8.14 不支持 JDK 25）。

```bash
npm install                      # 安装 Capacitor 依赖
npx cap copy android             # 同步 Web 资源到安卓工程
cd android
export JAVA_HOME="E:/Project/Chikawa/tools/jdk-21.0.13.1+2"
./gradlew assembleRelease        # 出包到 app/build/outputs/apk/release/
```

APK 会生成到 `android/app/build/outputs/apk/release/app-release.apk`。

## 发新版流程

1. 改代码后 `npx cap copy android`
2. `android/app/build.gradle` 中 `versionCode` +1、`versionName` +0.1
3. `gradlew assembleRelease` 构建签名 APK
4. 提交推送代码
5. GitHub 仓库创建 Release（tag 建议 `v1.x` 与 versionName 一致），上传 APK 作为附件 —— 旧版本 App 的更新检测依赖这一步

## 注意事项

- **签名密钥**：`keystore/chikawa.keystore`（storePassword/keyPassword 见 `android/app/build.gradle`）。更新版本必须用同一 keystore，否则无法覆盖安装
- **贴图版权**：`app/assets/raw/` 内为 LINE 官方贴图，仅限个人使用，请勿公开分发
- 悬浮窗首次使用需授予"显示在其他应用上层"权限；保存到相册首次会请求媒体权限
