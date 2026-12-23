# 映厅 · 短剧与电影

Android TV 7.0 及以上。应用 ID 为 `com.yellowcow.directtv`，可和原版并存。沿用仓库的 [MIT 许可](../LICENSE)。本模块使用 Leanback、Media3 和 Room，设备直接访问网站和媒体服务器，无需自建中转、NAS 或原版的更新服务。没有内置用户账号或第三方资源库。

## 构建与使用

配置 Android SDK 34 和 JDK 17 或 21，在仓库根目录运行以下命令。Windows 可用 gradlew.bat。建议使用纯英文构建路径。

```sh
./gradlew :directtv:assembleDebug
adb install -r directtv/build/outputs/apk/debug/directtv-debug.apk
```

用方向键切换分类、海报和选集。详情页的播放按钮恢复上次分集和进度。播放时左右跳转 10 秒，确定暂停或继续，频道上下切换分集，返回先收起控制条再退出。退出播放页时写入设备数据库，剩余不足两秒时下次从头播放。强制终止进程可能丢失尚未保存的进度。

搜索优先匹配设备电影片单，未命中时把关键词发给红果官网。官网搜索不可用或首屏为空时，在线读取短剧分类最多前三页并按片名匹配，界面提示范围。网页可能只公开部分分集，片源也会随地区和时间变化。请只播放有权观看的内容。

## 外部片单

参考 [films.json](src/main/assets/films.json)。内置链接指向 Mux 和 W3C 提供的开放电影测试媒体，作品为 Big Buck Bunny 和 Sintel，© [Blender Foundation](https://studio.blender.org/films/)，[CC BY 3.0](https://creativecommons.org/licenses/by/3.0/)。不包含视频文件。

首次启动后，将自备 MacCMS JSON 快照放在应用专属外部文件目录，完全退出后重启。以下命令适用于已连接的测试设备。

```sh
adb push films.json /sdcard/Android/data/com.yellowcow.directtv/files/films.json
adb shell am force-stop com.yellowcow.directtv
```

文件为 UTF-8，最多 2,000,000 字节。顶层 `list` 数组每项需要唯一的 `vod_id`、片名 `vod_name` 和 `vod_play_url`。内置条目优先。只读第一条线路，线路用 `$$$` 分隔，分集用 `#` 分隔，单集格式为 `集名$HTTPS直链`。仅接受路径以 .mp4 或 .m3u8 结尾的直链。无效文件回退至内置列表。保持分集顺序稳定，进度按影片 ID 和分集序号关联。

## 模拟器验证

Android TV API 34 x86。原版与本模块均可构建。用方向键从首页切换分类、进入搜索，输入 Sintel 后选择结果，MP4 预告出画。Bunny 搜索命中两项，正片 HLS 起播。外部测试片单使用同一组公开媒体，新建 Fixture Demo，第一条线路含一个无效 HTTP 项和两个 HTTPS 分集，第二条线路为占位数据。重启后只显示两个有效分集，选中 Feature 后 HLS 出画。

用搜索页的 query 参数输入“闪婚”，在线分类匹配两部。选择《闪婚老公动了心》第 2 集后 H.264 MP4 直播放，退出前 16.836 秒，再按播放从该集 16.880 秒恢复。标称 84 集，网页只返回 3 集。未验证官网全库搜索成功、实体电视或全片长播。
