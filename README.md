# 红果短剧 TV（独立 Android TV 应用）

本工程为**独立 Android TV 客户端**，直接在设备上访问红果官网开放接口（`hongguoduanju.com`），**不依赖 NAS、不依赖 RuoYi 后端、不调用 hongguo-web 服务**。

NAS 上的 `hongguo-web` 仅供 RuoYi 网页管理端聚合多源；本 APK 面向电视机顶盒/电视，自带 `SourceEngine` 与播放管线。

## 功能概览

| 功能 | 说明 |
|------|------|
| 首页海报墙 | Leanback 多行分类：短剧 / 真人剧 / 漫剧 / 热播榜 |
| 搜索 | 官网 `/api/search/result` |
| 详情 + 选集 | SSR `_ROUTER_DATA` 详情（分集可能仅前几集） |
| 全屏播放 | Media3 ExoPlayer，D-pad 上一集/下一集，播完自动下一集 |
| 历史 / 收藏 | Room 本地库 |

## 引擎架构

- `SourceEngine`：统一目录/搜索/详情/播放接口
- `BuiltinHongguoEngine`：设备直连接口（对齐 `hongguo-web` 的 `provider.mjs` + `vendor/hongguo.cjs` 数据层）
- `DemoEngine`：离线示例海报 + 公网示例 MP4，上游失败时可导航 UI
- `EnginePipeline`：播放链路；已实现官网 `fallback-play-info`，**App 签名与 CENC 解密为占位阶段**（返回结构化 `EngineError`）

## 构建 APK

### 环境

- **JDK 17**（推荐：`C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot`）
- **Android SDK 34**（本机：`C:\Users\Administrator\AppData\Local\Android\Sdk`）
- `local.properties` 中已配置 `sdk.dir`（勿提交含密钥的文件）

### 命令行

```bat
cd /d d:\Cursor\ruo-yi\hongguo-tv-android
set JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.21.9-hotspot
gradlew.bat assembleDebug
```

产出：`app\build\outputs\apk\debug\app-debug.apk`

若无 `gradlew`，可用 Android Studio 打开工程并 **Build > Make Project**，或在本目录执行 `gradle wrapper` 生成 Wrapper 后再构建。

### 安装到 TV / 模拟器

```bat
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## 包名与 TV 配置

- 包名：`com.yellowcow.hongguotv`
- `minSdk 24`，`targetSdk 34`
- `LEANBACK_LAUNCHER` + `android:banner` 电视主屏幕图标

## 完成完整播放移植的后续工作

参考 `d:\Cursor\ruo-yi\tmp\hongguo-web-main\server\`：

1. **设备注册**：`device_register`（`vendor/hongguo.cjs` `registerPlaybackDevice`）
2. **App 详情完整分集**：`video_detail/v1` 签名（`hongguo.series.patch.js`）
3. **播放取址 V5**：`official.mjs` + `sign/v5.cjs`（x-khronos / x-helios / x-medusa）
4. **CENC 解密**：`deriveContentKey`、`decryptPartial`（`hongguo.cenc.patch.js`）
5. **HEVC / VVC**：可后续接入 MediaCodec 或服务端转码思路（TV 端优先 H.264 官网通道）

当前版本在官网 `fallback-play-info` 可用时可播放明文 MP4；不可用时播放器会提示管线错误码，演示源仍可验证 UI。

## 模块结构

```
hongguo-tv-android/
  app/                    # 唯一应用模块
  gradle/wrapper/         # Gradle Wrapper 配置
  settings.gradle.kts
  build.gradle.kts
```

## 许可证

应用代码可自由使用；红果内容版权归平台所有。签名算法参考实现来自 hongguo-web 同源文档，移植时请遵守相应许可（见 vendor NOTICE）。