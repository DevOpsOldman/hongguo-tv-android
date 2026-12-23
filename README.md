# 红果短剧 TV

v1.1.0 已将在线电影、授权片单、分集续播和更新设置集成到原红果应用。本分支另提供[映厅 · 短剧与电影](directtv/README.md)，可独立安装，直接访问红果网页和授权电影片单。以下说明适用于原 `:app` 模块。

面向 **Android TV / 机顶盒** 的红果短剧客户端（Leanback），支持：

- 左侧分类 + 右侧 **5 列平铺海报墙**
- 分类 / 搜索 **懒加载翻页**
- 详情、收藏、观看历史
- Media3 全屏播放（D-pad）

发行版默认直连官网。自建时可优先使用 [hongguo-web](https://github.com/kid941005/hongguo-web)（NAS Docker），失败时回退内置官网引擎与演示数据。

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
gradlew.bat :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

```bat
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

## 影视和续播

首页“在线电影”提供 Big Buck Bunny 正片和两支预告。媒体由 Mux 和 W3C 直接提供，© [Blender Foundation](https://studio.blender.org/films/)，[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)。仅播放有权观看的内容。

首次启动后，可将自有 MacCMS JSON 片单放入 `/sdcard/Android/data/com.yellowcow.hongguotv/files/films.json` 并重启应用。参考[内置片单](app/src/main/assets/films.json)。文件上限 2 MB，按 vod_id 去重，内置优先。只读第一条线路，以 # 分集，集名和 HTTPS MP4 或 HLS 直链用 $ 分隔。播放记录以影片和分集标识关联，请保持片单 ID 和集序稳定。

搜索优先匹配电影片单，未命中再查询红果。若官网搜索不可用或首屏为空，在线匹配短剧分类最多前三页，并注明范围。官网公开分集可能少于标注集数。用方向键选集，播放时左右跳转十秒，确定暂停或继续。退出时保存进度，详情页“播放”恢复上次分集，余下不足两秒时从头播放。

## 版本更新

原包名不变。请在 [Latest Release](https://github.com/DevOpsOldman/hongguo-tv-android/releases/latest) 下载同签名 APK 覆盖安装，勿卸载旧版。原 v1.0.1 的启动检查依赖 GitHub API，遇限流等情况请手动覆盖。独立版 com.yellowcow.directtv 数据不会自动迁移。

默认启动检查正式版，左侧“设置”可关闭自动检查或立即手动检查。选“稍后”跳过该版本的自动提示，手动检查仍可重新提示。用户确认后才下载。允许此来源安装后仍需在系统界面确认。客户端验证应用 ID、签名、版本名和递增的版本码，并在 GitHub API 提供时核对大小和 SHA-256。API 不可用时通过 GitHub Latest 网页重定向获取标签。

维护者需同步递增 versionCode 与 versionName，使用与原版相同的签名身份构建非调试包，并将标签 vX.Y.Z、资产 hongguo-tv-X.Y.Z.apk 和 SHA-256 校验文件作为正式版发布。签名文件和个人配置不要提交。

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
