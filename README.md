# 红果短剧 TV

面向 **Android TV / 机顶盒** 的红果短剧客户端（Leanback），支持：

- 左侧分类 + 右侧 **5 列平铺海报墙**
- 分类 / 搜索 **懒加载翻页**
- 详情、收藏、观看历史
- Media3 全屏播放（D-pad）

数据源优先走可选的 [hongguo-web](https://github.com/kid941005/hongguo-web)（NAS Docker），失败时回退内置官网引擎与演示数据。

> 本仓库仅提供客户端代码。短剧内容版权归原平台所有；请自行合规使用。

## 截图

在 Android TV 模拟器（1080p）上验证过：分类切换、海报墙懒加载、搜索输入、详情与返回。

## 功能

| 功能 | 说明 |
|------|------|
| 海报墙 | `PageRow` + `VerticalGridSupportFragment`，5 列平铺去重 |
| 分类 | 对齐 NAS `/api/home` 八分类（短剧 / 真人剧 / 漫剧 / AI剧 / 热播榜等） |
| 懒加载 | 触底自动请求下一页；兼容 NAS 错误的 `hasMore=false` |
| 搜索 | 自定义搜索页 + 平铺结果；输入时不抢焦点 |
| 播放 | Media3 ExoPlayer + HLS；历史 / 收藏存 Room |

## 引擎

```
NAS hongguo-web  →  BuiltinHongguoEngine  →  DemoEngine
```

- `NasHongguoEngine`：`/api/home|category|search|detail|play`
- `BuiltinHongguoEngine`：直连官网开放页（无 NAS 时可用）
- `DemoEngine`：离线演示海报

NAS 地址在 `app/src/main/res/values/config.xml`：

```xml
<string name="nas_hongguo_base_url" translatable="false">http://192.168.x.x:18787</string>
```

留空则跳过 NAS，仅用内置 / 演示引擎。

## 环境要求

- JDK **17**
- Android SDK **34**
- 本机配置 `local.properties` → `sdk.dir=...`（已加入 `.gitignore`）

## 构建

```bat
gradlew.bat assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

```bat
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## 包名

- `applicationId`：`com.yellowcow.hongguotv`
- `minSdk 24` / `targetSdk 34`
- `LEANBACK_LAUNCHER` + TV banner

## 目录结构

```
hongguo-tv-android/
  app/src/main/java/com/yellowcow/hongguotv/
    engine/     # NAS / Builtin / Demo / Registry
    net/        # OkHttp clients
    ui/         # browse / search / detail / player
    data/       # Room 历史收藏
  app/src/main/res/
```

## 许可证

- 本仓库代码：**MIT**（见 [LICENSE](LICENSE)）
- 第三方：AndroidX Leanback / Media3 / OkHttp / Glide / Room 等按其各自许可证
- 红果平台内容与商标归原权利方所有

## 免责声明

本项目为学习与个人部署用途的开源客户端，不提供任何破解、绕过付费或批量爬取能力。使用本软件产生的一切后果由使用者自行承担。
