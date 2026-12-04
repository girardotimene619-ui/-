# 龙娘の节拍器

一款用于音乐节奏和音游基本功练习的原生 Android 应用。支持 Android 8.0 及以上，构建目标为 Android 15。所有功能可离线使用。

## 使用

- **节拍器**：拖动旋钮、短按或长按 ±，也可点目标 BPM 输入 20～1200。拍号、细分、目标 BPM 和音量均可在播放时修改。
- **拍号和细分**：默认 4/4，每个拍位响一次。节拍器 BPM 表示每分钟经过的拍位数。四分、八分、三连音、十六分和三十二分模式分别在一个拍位内安排 1、2、3、4、8 个脉冲。分母为 8 的拍号仍以界面上的拍位为 BPM 单位。
- **重音**：点按拍位循环切换静音、普通、重音、强重音。亮条表示重音等级，外侧亮框表示播放位置。静音拍的细分音也会静音。
- **敲击测速**：在 L、R 区按下即计数，支持同侧多指、双手交替和双手同时敲。三个读数分别按最近 8 个间隔计算，窗口可调整。完全同一时间戳的输入都计数，并把下一段正时间跨度均分给这一组输入。单个时间点无有效间隔时显示 `--`，各路停止 3.5 秒后独立清空。
- **设置**：齿轮内可调音量、音色、敲击声、闪烁、震动、平滑窗口、方向及屏幕常亮。横竖屏重排时保留状态。应用退到后台或失去音频焦点时暂停播放。
- 角色和节拍音效是为本项目绘制和合成的。

## 获取 APK

打开仓库 [Actions](https://github.com/girardotimene619-ui/-/actions/workflows/android.yml)，选择一次成功的 **Android APK** 运行，从 **Artifacts** 下载 ZIP，解压后安装其中的 APK。也可以在 Actions 点击 **Run workflow** 手动构建。

- `test` 是可覆盖升级的测试渠道。它使用固定证书和递增的 `versionCode`。
- `preview` 使用独立应用 ID 和运行器的调试证书，可作为签名配置前的预览。来自不同运行器的预览 APK 可能需要先卸载旧预览。

## 本地构建

使用 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0，设置 `ANDROID_HOME` 或在 `local.properties` 中设置 `sdk.dir`。

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
# 已启动 Android 模拟器或连接设备时，可运行多点触控、旋转和设置恢复集成测试。
./gradlew connectedDebugAndroidTest
```

本地默认使用 Android 调试证书。使用固定测试证书时，设置 `TEST_KEYSTORE`（密钥库绝对路径）与 `TEST_KEYSTORE_PASSWORD`。

## 配置固定测试签名

在可信设备上生成并备份一个专用 PKCS#12 测试密钥库。密钥库和密钥共用密码，别名为 `metronome-test`。

```bash
keytool -genkeypair -storetype PKCS12 -keystore metronome-test.p12 \
  -alias metronome-test -keyalg RSA -keysize 3072 -validity 10000
base64 -w0 metronome-test.p12 | gh secret set ANDROID_TEST_KEYSTORE_BASE64
gh secret set ANDROID_TEST_KEYSTORE_PASSWORD
```

也可在 GitHub **Settings → Secrets and variables → Actions** 创建这两个仓库 Secrets。默认分支的构建会使用这把密钥。在同一渠道后续始终使用同一个密钥库，并将密钥库和密码安全保存在仓库之外。
