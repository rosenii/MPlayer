# MPlayer 双端源码移植记录

这是阶段性源码，不是已验证的安装包。Android 与 iOS 仍有功能差异。没有在本地构建 IPA。

## 已接入的共享代码

- `shared/src/commonMain`：首页、浏览、媒体库主体、本地搜索结果、外观与设置主体、排序菜单、媒体卡片、字母索引、播放进度条、播放队列、跳过片头片尾弹窗。平台负责文件访问、播放引擎和部分入口回调。
- 网络页复用两级标签、来源卡片、添加和更多菜单、编辑与删除弹窗、选择操作栏、订阅编辑器、分组卡片、网格行布局和分项开关。Android 的站点聚合、媒体详情、搜索、健康检测与 iOS 的实现仍有差异。
- `shared/src/iosMain`：mpv 播放引擎（AVPlayer 仅用于 AirPlay）、文件与相册导入、来源存储、WebDAV、Emby、OpenList 和 QuickJS-KT。`iosApp/Sources`：Swift 桥接、AMSMB2、FTP / 隐式 FTPS 和 AVAsset 分段读取。
- 订阅导入支持 HTTP(S)、粘贴和本地文件；支持部分 JSON CMS、仓库、M3U、TXT、内嵌频道与 MusicFree 插件。iOS 不加载 TVBox 蜘蛛 JAR。MusicFree 的脚本模块直接取自 Android 原资源目录，XcodeGen 打包时需要保留该目录。

## 验证边界

- 本地已执行 `python3 scripts/check-shared.py` 和 `bash gradlew :shared:compileAndroidMain --offline`。前者是有限的结构检查，后者只检查 Android 目标的共享模块，不编译整个应用、Swift 或 iOS Kotlin/Native。
- Android 完整应用离线编译未通过依赖解析（Media3 FFmpeg、QuickJS Android 等未缓存）。本地没有 Xcode。没有 GitHub 工作流运行结果。不能据此认定任一发行版构建成功。
- 已有 iOS 模拟器 QuickJS 离线测试：异步搜索、原始歌曲字段、去重、取链和禁用插件不下载。测试由 iOS 工作流在 macOS 上执行，本地仅核实任务注册。

## 2026-12-21 iOS 对齐修复

- 播放器：抽出共享 `PlayerChrome.kt`（Android 的玻璃顶栏、居中快进/快退/播放、进度条和音乐传输按钮），iOS 视频控制层与音乐传输/进度已改用这套共享组件。
- 悬浮播放栏：Android 的 `DiscoverFloatingBar` 改为调用共享 `AppFloatingBar`；iOS 删除自建迷你播放条，音乐页和“音乐设为首页”使用同一悬浮栏，其他页面在底栏显示 Android 同款旋转封面按钮。
- 底栏与首页：主壳补上底栏搜索按钮、搜索浮层和封面/搜索切换；`HomePages` 模型移到 `commonMain`，iOS 接入自定义首页、长按底栏切换首页和 `LibraryScreenCore` 嵌入式首页。
- 视频/音乐页：iOS 媒体页绑定共享库页的排序/视图菜单、搜索、更多菜单、设为首页、音乐悬浮栏和歌单入口。
- 设置：`SharedSettingsPage` 增加 `SettingsCapabilities`，iOS 不再显示 Media3、渲染器、画中画、手势、字幕样式、音频输出、调试日志、缓存下载、蜘蛛弹窗、自定义 DNS、隐私空间等 Android-only 行；M Pro 改为独立路由，避免与主壳“设置”标题双顶栏重叠；Pro 功能列表同步裁剪。
- 网络与订阅：网络源“添加/更多”弹出菜单提升到 `ShellHost` 根层，避免被页面内容背景遮挡；完整订阅解析（注释/尾逗号、隐藏 Base64、仓库、单站点、插件数组/脚本、IPTV 判定）放入共享 `SubscriptionContent`，iOS 下载补 User-Agent、8 MB 限制和二进制响应的 Latin-1 兜底。
- Emby/VOD/IPTV：VOD 站点和 IPTV 列表改为独立路由页；IPTV 按分组列出频道并带线路信息，VOD 复用共享 `CmsBrowser`（这两项已被下文「VOD / IPTV 对齐」替换）；Emby 首页增加“继续观看”（带观看进度），条目补充类型/年份/简介展示，Emby 页面支持按关键字搜索；新增 Emby 独立详情页（概览、进度、播放、季/集列表），并接通章节片头片尾标记与播放进度回传。
- 音乐页网络搜索：iOS 音乐页重新显示“绑定音乐站点”“添加音源订阅”菜单；新增共享 `MusicSiteBindSheet`，iOS 音乐搜索在本地结果下合并已绑定站点的 VOD 搜索与已启用 MusicFree 插件的音源搜索，点击即解析播放。
- 音乐播放器：新增共享 `SharedMusicPlayerContent`（封面 + 歌词、进度条、共享传输按钮，以及队列/睡眠/播放模式/信息底部按钮），iOS 音乐页已改用该共享布局；Android 独有的系统音量、音质切换等仍只保留在 Android。
- 当前仅剩编译/真机验证：按要求未在本地执行构建，iOS 需要在 macOS 或 CI 上编译并跑真机回归。

### VOD / IPTV 对齐（未编译验证）

- `VodProvider`、`IptvProvider` 移入 `shared/commonMain`，平台差异经 `SourcePlatform` 注入（`AndroidSourcePlatform` / `IosSourcePlatform`）。
- `EmbyBrowseScreen` 移入 `shared`，两端的 VOD、IPTV 页面共用（Android 的 Emby 页面也走它）；删除 `CmsBrowser`、`IosVodScreen`、`IosIptvScreen`。
- iOS 差异：不支持 TVBox JAR（type 3）；请求头经 `PlayerItem.headers` / `PlayerController.urlHeaders` 交给 MPV，逐条 `change-list` 追加；浏览缓存只在内存。
- iOS 尚缺：状态栏图标深浅色。
- iOS 旧订阅需要刷新一次，才能带上配置里的 `parses` 解析接口。

### 网页嗅探、VOD 收藏、续播、聚合首页（未编译验证）

- 嗅探规则（`WebRules`、`AdHosts`、`SniffRules`）和聚合卡片移入 `commonMain`；iOS 用 `IosWebSniffer`（WKWebView 注入脚本上报请求），不能像安卓那样拦截请求，也不向播放器传 Cookie。
- VOD 收藏与安卓共用 `vodFavorite` 和 `FavoritesStore`；iOS 收藏项暂无海报。
- VOD 续播用共享 `PlaybackHistory`（独立存储键 `vod_resume`），按站点和条目 id 记忆。
- 聚合：订阅源页的聚合卡片、站点首页「设为应用首页」、聚合首页。内嵌首页此前闪退过，需重点真机验证。

### Emby 页面统一（未编译验证）

- iOS 的 Emby 首页、分类、详情改用共享 `EmbyBrowseScreen`，删除 `IosEmbyHome`；进度回传、片头片尾跳过、续播开关保留。
- Emby 收藏并入共享 `FavoritesStore`，旧 `emby_favorites` 首次启动时迁移；首页收藏区会显示它们，删除来源时一并清除。
- iOS 尚无 Emby「设为应用首页」。

### 启动闪退修复

- 旧版本曾把「自定义首页」的选择写入 `ios_home_page`，但该功能实际未生效；新版本若启动时自动激活它，会直接进入尚未在 iOS 验证过的内嵌首页而闪退。现在迁移只保留可选列表，不自动激活；并一次性清除已持久化的当前内嵌首页，先回到必然可用的普通首页。
- 主壳中被隐藏时也会组合的悬浮层（搜索浮层、切换首页面板）改为仅在打开时组合，减少启动路径风险。

## 音乐搜索统一（移植计划阶段 2）

- Android 与 iOS 共用 `SharedMusicSearchResults`，统一数据接口 `MusicSearchData`；Android 旧的结果页和站点结果代码已删除。
- 共享页补齐网络封面、下一首播放、失败点按重试、翻页、超时和按“关键词 + 音源”缓存结果。
- `MusicBindSheet` 只负责读取数据和提示，界面合并到 `MusicSiteBindSheet`（含广播电台的订阅源 / 音源标签）。
- 修正绑定相关字符串占位符为 `%1$d`（Compose 资源不替换 `%d`）。
- 歌词解析此前已在 `shared`，iOS 插件歌曲经 `pluginLyric` 显示歌词；CMS 站点歌曲按标题（及 `vod_actor`）在音源里匹配在线歌词。
- iOS 按“搜索结果加入播放列表”设置处理点播（仅当前 / 已加载 / 新列表）；排队的音源歌曲播放时才取链接，失败弹出提示。
- `SongNameMatch` 移入 `shared`。
- 仅做了静态检查，两端均未完整编译或真机验证。

## 播放器菜单与弹窗统一

- `PlayerMenus.kt`（`commonMain`）：视频/音乐“更多”、定时、倍速、播放模式菜单。平台传状态和回调，不支持的项传 `null` 即不显示。
- `PlayerDialogs.kt`（`commonMain`）：单选、时间偏移、自定义定时弹窗，歌曲信息和加入歌单面板。
- iOS 删除自建的更多 / 定时 / 倍速 / 信息面板，改用上述实现；播放器内的加入歌单改用共享面板。视频播放队列面板仍是 iOS 自有。
- 画质切换、字幕样式、弹幕设置、投屏、评论、画面调色、分享、蓝牙输出依赖 Android 实现，仍在 `app`。
- 修正 `%d` 占位符（`music_sleep_minutes`、`music_sleep_running`、`audio_track_n`、`subtitle_track_n`、`media_count_music`）。
- 仅做了静态检查，两端均未编译或真机验证。

## 视频控制层统一（2026-12-23）

安卓和 iOS 现在都使用 `C/ui/PlayerChrome.kt` 的 `SharedVideoControls`（此前安卓仍用自己的一套）。安卓独有按钮经插槽传入。尚未编译和真机验证。

## iOS 视频控件对齐第一批（2026-12-23）

播放控件的组成部分在 `C/ui/VideoControlParts.kt`，两端共用。尚未编译和真机验证。手势、投屏、画中画、弹幕、字幕样式等尚未接入 iOS。

## 在 GitHub 上复核

1. 将压缩包解压到仓库根目录，保留 `.github`、`gradle/wrapper`、`app`、`shared`、`iosApp`、`scripts`。先不要打发布标签。
2. 只保留 `.github/workflows/release.yml`，从旧版覆盖更新时请删除旧的 `.github/workflows/ios.yml`。运行 **Release**（tag 留空）验证并行的 Android 和 iOS 构建。普通分支构建只上传产物，不创建 Release。缺少签名文件时非发布构建使用 Debug APK。
3. 发布时推送与根目录 version 文件中 versionName 匹配的 v 标签，或手动填写对应标签（如 v1.3.3）。配置 KEYSTORE_BASE64、KEYSTORE_PASSWORD、KEY_ALIAS、KEY_PASSWORD。两端都成功后才统一发布四种 APK、未签名 IPA 和可用的 R8 映射文件。已有标签必须指向所构建的提交。若失败，请提供同一次运行中对应任务的日志，勿上传签名材料。
4. 真机验收：五种来源分别测试根目录、子目录、带认证播放、拖动及切换；测试无效源过滤、批量停用、刷新后保留开关、切换 IPTV 线路、MusicFree 搜索和播放。仅加载可信来源的脚本。

## 尚未对齐

- 显式 FTPES、完整 Emby 详情与标记、部分来源认证播放、证书交互、XML CMS、网页解析、聚合搜索与复杂插件仍需补齐或验证。QuickJS 运行时已写入源码，不等同于真实音源兼容性验证。
- 播放器整体、歌单/历史、远端目录、部分设置仍有平台独立界面。画中画、手势配置、字幕样式、音效、隐私空间、投屏、下载缓存等未完全接通。主播放器是 mpv，格式支持与 Media3 不同。
- 账号信息目前随来源保存在设备偏好，导出或共享配置前应清理；后续应将敏感凭据迁移至 Keychain。普通 FTP 明文传输，只建议在可信测试网络使用。

## 资料库播放与长按对齐（2026-12-23，未编译、未真机验证）

以安卓为准，仅改 iOS 行为：
- 点本地视频（首页、媒体库、搜索、收藏、历史）时，队列为同文件夹视频，按自然顺序排列。规则 `folderSiblings` 移到 `commonMain`，两端共用。“播放全部”和歌单仍用各自的队列。
- 音乐总是从头播放；续播只对视频生效。
- 收藏页长按改用共享的收藏开关弹窗；历史页长按改为“从历史中移除”单条。这两页不再提供重命名、删除文件、下一首播放和添加到歌单。

仍未对齐：
- 历史只记录本地文件，安卓还记录网络播放。
- “隐藏无效源”只隐藏检查失败的。需先像安卓那样保存检查结果，否则冷启动后聚合页会变空。
- 订阅页长按站点打开订阅编辑（安卓是“管理”弹窗）。
- Emby 没有“设为应用首页”；远端目录没有上传、新建文件夹、证书信任、长按收藏。
- 弹幕、拖动预览图、副字幕、分享/缓存未接。
- D10 中的榜单、歌单、评论、导入仍只有安卓有。

## 投屏与画中画（2026-12-23，未编译、未真机验证）

投屏（DLNA，以安卓为准）：
- 协议在 `commonMain/network/Dlna.kt`，面板在 `commonMain/ui/CastPanel.kt`，两端共用。安卓 `DlnaCast` 只保留组播搜索和 HTTP。协议用模拟设备单独编译测试通过。
- iOS 原生部分在 `NativeCast.swift`。没有 Apple 组播权限，搜索时向本机 /24 网段逐个单播，只响应组播的设备会搜不到。
- 本地文件和需要请求头的直链由手机提供；带请求头的 HLS、SMB / FTP 不能投。投屏期间需停在播放页并亮屏，锁屏后中继会中断。
- 仅接了视频页；音乐投屏（含切歌和远程控制）未接。

画中画：
- `PictureInPicture.swift`：进入时 mpv 改用软件渲染，画面送进 `AVSampleBufferDisplayLayer`，退出后切回 Metal。宽度上限 960。
- 仅手动按钮，没有安卓的“回桌面自动进入”。调色着色器和缩放在画中画里不生效。

真机重点：画中画的进入、返回、关闭、后台续播、暂停时进入、4K 和 HEVC 的耗电与卡顿；投屏搜索、本地文件、http 直链、带请求头直链。安卓回归：投屏面板、搜索、发送、音乐投屏。

## AirPlay（2026-12-23，未编译、未真机验证）

仅 iOS。投屏面板的 “AirPlay” 行打开系统播放器（`AVPlayerViewController`），由它的 AirPlay 按钮选设备，关闭后进度带回 mpv。
- 只支持 AVPlayer 能打开的格式（MP4、MOV、HLS）。MKV、FLV、SMB、FTP、带请求头的 HLS 不支持。
- 外挂字幕、调色、字幕样式在系统播放器里不生效；队列不会自动接下一个。
- 带请求头的直链经手机中继，需保持 App 在前台亮屏。

## 双端合并阶段 0 / 1（2026-12-23，应用未编译、未真机验证）

- D11 封面取色：`commonMain/ui/ArtworkPalette.kt`。安卓仍先缩放位图，iOS 仍取样，之后的算法相同。
- D12 歌词：两端共用 `.lrc` 文件名顺序；iOS 现在也认 `.LRC`、`.Lrc`，并限制 2 MB。
- D15 投屏：直连 / 中继判断和 MIME 表在 `commonMain/network/CastRules.kt`。
- D13 设置键名：`commonMain/platform/SettingsKeys.kt`，iOS 启动时迁移旧 `ios_` 键。音质改存与安卓相同的字符串。
- iOS 硬编码文案：Emby 类型名改为字符串资源；删除了永远不会弹出的设置说明。
- 仍为各端独有的键（内部缓存与一次性标记）：`ios_media_meta_v1`、`ios_network_sources_v1`、`ios_music_bound_sites_v1`、`ios_home_current_reset_v1`。

## 网络播放历史（2026-12-23，未编译、未真机验证）

- http(s) 网络播放写入 `stream_history`，在播放历史页显示、重播、删除；视频按“续播”设置接着播。
- WebDAV 账号在重播时按来源地址重新查找，不写进历史。Emby 等地址自带的令牌会随地址保存（安卓同样保存完整地址）。
- 不记录：直播、SMB / FTP、在线歌曲。站点视频的地址可能过期。首页“最近播放”仍只有本地文件。

## 证书信任（2026-12-23，应用未编译、未真机验证）

- WebDAV、OpenList、Emby 的 https 自签名证书可在浏览页查看并信任，指纹与安卓存在同一字段。原生部分在 `NativeTrust.swift`，证书字段解析在 `commonMain/network/CertificateDer.kt`。
- 播放：mpv 不能按指纹放行，所以受信任服务器的链接经 `PinnedRelay.swift`（只监听 127.0.0.1，路径带随机令牌）转发，指纹仍由 `NativeTrust` 校验；其他链接 mpv 照常直连并校验。
- 投屏中继也按指纹放行。AirPlay 直连和 FTPS 未支持；外挂字幕若另行加载，不经中继。
- 真机重点：播放、拖动进度、暂停几分钟后继续、切后台、大文件内存占用、指纹不匹配时应播放失败。

## 播放器接口扩展（阶段 3 第一步，2026-12-23）

- `PlayerEngine` 增加能力标记 `PlayerCapabilities`，菜单按标记显示音频延迟、声道、取色、字幕样式、字幕延迟、
  副字幕、外挂字幕和解码器选项；两端不再各自判断平台。
- 新增引擎操作：音频延迟、声道模式、视频调色、字幕样式、主/副字幕轨道选择、解码器选择和添加外挂字幕。
  `PlayerController` 持有这些设置并在每次打开新媒体后重新应用；状态快照补充 `bufferedMs` 和 `buffering`。
- Android：`Media3PlayerEngine` 通过 `AudioTweakProcessor` 和 PlaybackService 的回调接入这些操作，
  `AudioTweakProcessor` 移到 `shared/androidMain`；补上缓冲进度回报。字幕样式仍由 Android 的 Compose 字幕层
  绘制，Media3 也不支持字幕延迟，因此这两项能力在 Android 引擎标记为 false。
- iOS：`MPVPlayerEngine` 实现全部接口，mpv 属性映射经 `MpvPlayerBridge` 调用 `commonMain` 的
  `MpvOptions`，不重复实现；iOS 的副字幕和解码器切换不支持，标记为 false。iOS 播放页改用控制器设置音频延迟、
  声道、取色和字幕样式。
- `DecoderChoice` 的键和取值移到 `commonMain`，两端共用。
- 验证边界：共享 Android 目标已编译；Android 应用和 iOS（Kotlin/Swift）尚未本地编译，Android 播放页仍未切到
  `PlayerController`（后续阶段完成）。

## 控制器对齐安卓行为（阶段 3 第二步，2026-12-23）

- 播放模式：新增共享 `MusicPlayMode`、`VideoPlayMode` 和 `PlaybackModes`，读写安卓原有键
  `music_play_mode` / `video_play_mode`。Android 的应用层改用共享读写；iOS 在每次播放前按音乐 / 视频读取并保存
  模式，视频菜单改成安卓同款四项（单一循环、列表循环、随机播放、播完即止）。
- 随机顺序：`ShuffleOrder` 生成从当前项开始的随机排列，音乐随机播放会把整队各放一遍再重复；视频随机仍按安卓
  的“随机另一集”处理。播完即止模式下，视频播放结束停在当前项，手动下一首仍可切换。
- 切换音质保持进度：`PlayerController.replaceCurrent` 替换当前队列项并保留位置、播放状态和其余队列，供两端音质
  切换调用。
- 淡入淡出：`PlayerController.setFadeEnabled` 在播放 / 暂停时按安卓的 15 步 × 20ms 斜坡控制音量，和用户音量相乘；
  Android 的旧 `FadingPlayer` 要等播放服务切到控制器时再删除。
- 睡眠定时：移到控制器，持有时长、剩余毫秒和四舍五入的剩余分钟，结束后暂停；iOS 删除自己的定时循环。
- 跳过片头片尾：`SkipRules` 解析固定时长和来源标记，`PlayerController` 在播放位置更新时自动跳过并保留手动跳过
  规则；iOS 删除自己的自动跳过循环，手动跳过按钮改用共享规则。退出播放页后仍由控制器继续生效。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS（Kotlin/Swift）尚未在 macOS/CI 编译。Android 播放页与
  PlaybackService 仍未切到 `PlayerController`，上面这些行为要在阶段 3 第三步接通后才在 Android 生效。

## Android 播放服务切到控制器（阶段 3 第三步，2026-12-24）

- `PlaybackService` 现在由 `PlayerController` 持有播放队列，`Media3PlayerEngine` 只把当前项交给 ExoPlayer 解码和
  渲染；`ControllerPlayer`（`SimpleBasePlayer`）把控制器状态包装成 Media3 `Player` 交给 `MediaSession`，界面仍是
  原来的 `MediaController`，所以这一步不改页面。
- 队列的 set / add / move / replace / remove、播放、暂停、拖动、播放模式、音量、倍速都经适配层转给控制器；
  轨道选择、视频 Surface 和音轨/字幕轨道仍直接转发给 ExoPlayer。睡眠定时、跳过片头片尾、淡入淡出、随机顺序、
  播完即止和切换音质保持进度现在在 Android 的这条链路上生效。
- Media3 设置或音频输出要求重建 ExoPlayer 时，`Media3PlayerEngine.replacePlayer` 把当前项、位置和播放状态带到
  新播放器，`ControllerPlayer.updateEnginePlayer` 跟随新的 ExoPlayer；旧 `FadingPlayer` / `MusicQueueLoop`
  （及旧的懒解析队列跳过监听）不再挂到播放器上，改由控制器的淡入淡出和 `onPlaybackFailed` 处理。
- 尚未在真机验证：通知栏、锁屏、蓝牙/耳机线控、后台播放、画中画、投屏、切歌/队列拖动、播放模式、重建播放器
  与 Media3 设置页；iOS 本轮未改动、未编译。下一步才是把播放页抽到 `commonMain`。

## 阶段 3 收尾：共享视频场景与 iOS 功能（2026-12-24）

- `commonMain/ui/VideoPlayerScene.kt`：两端视频播放页共用的场景层（全屏黑底、尺寸约束、手势层、视频 Surface 槽、
  字幕/弹幕等覆盖层槽、控制层槽）。Android 与 iOS 的 `PlayerScreen` 都改用它；平台仍各自保留页面状态、菜单和
  专属弹窗，完整页面壳尚未完全迁入 `commonMain`（D3 后续）。
- iOS 副字幕：`MPVPlayerEngine` 声明支持副字幕，`selectSubtitles` 同时设置 `sid` 与 `secondary-sid`；iOS 视频菜单
  增加副字幕开关和副字幕轨道选择，轨道选择经共享 `PlayerController.selectSubtitles` 下传。
- iOS 音量：视频菜单不再使用固定 5 档音量选择；音量使用共享播放器底部的连续音量滑条/面板。
- iOS 音质切换：`PlayerItem` 增加 `resolveQuality`，MusicFree 插件搜索结果带上切音质回调；iOS 音乐页显示共享
  音质胶囊和档位菜单，切换后通过 `PlayerController.replaceCurrent` 保持播放进度，失败给出提示。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 播放页迁移完成（D3，2026-12-24）

- 新增共享 `SharedVideoPlayerPage`（`commonMain/ui/VideoPlayerPage.kt`）：页面状态、共享控制层、视频菜单、音轨/字幕
  轨选择、声道/延迟、字幕样式、取色、跳过、睡眠定时、信息、画幅和返回/队列/收藏入口都在 commonMain；平台只通过槽
  传入视频 Surface、手势 Host、顶部/底部平台按钮、额外菜单/弹窗（Android 投屏、分享、画中画、弹幕、解码器，iOS
  投屏、画中画、队列/歌单面板等）。
- Android：`PlaybackService` 把 `PlayerController` 暴露给同进程界面（`AndroidPlayback`），视频页由
  `AndroidVideoPlayerScreen` 调用共享页面；旧 `PlayerScreen` 的视频布局只作为服务未就绪时的回退，音乐页仍保留。
  `Media3PlayerEngine` 增加字幕轨道映射，共享页的副字幕/音轨选择同样可驱动 Media3。
- iOS：`IosPlayerScreen` 的视频布局改为调用共享页面；旧 `IosVideoPlayerContent` 暂作为未使用的回退代码保留。
- 共享 `VideoAspect` / `videoFrame` 与 `PlayerPageController`（控件显隐/交互计数）取代了两端各自的页面滚动逻辑。
- 真机重点：Android 投屏/画中画/分享/弹幕/解码器/Cast 与音乐页回归、系统通知/锁屏/耳机线控；iOS 副字幕、
  音质切换、投屏/画中画和退出全屏。

## 阶段 4 开始：打开方式与调试日志（2026-12-24）

- 调试日志核心 `commonMain/AppLog.kt`：分类记录、JSONL 文件格式、地址脱敏、复制导出和时间格式统一；平台只提供
  `AppLogStorage`（文件读写、开关持久化、设备信息）。Android 的 `AndroidLogStorage` 保留原有 `app-log.jsonl`
  格式与后台写入；iOS 新增 `IosLogStorage`，记录写到 Application Support 的同一文件名，开关沿用
  `debug_log_enabled`。
- `DebugScreen` 移到 `commonMain`，复制动作由平台提供（Android 剪贴板 / iOS `UIPasteboard`）；iOS 设置页重新显示
  调试入口并新增 `Route.Debug`。iOS 启动时安装 `NSSetUncaughtExceptionHandler` 把崩溃写入日志（不含信号崩溃）。
- 打开方式：共享 `ExternalOpen` / `ExternalItem` 模型；Android 的 Intent 处理改用它。iOS 在 `ContentView` 的
  `.onOpenURL` 接住文件或链接，文件经安全作用域授权后导入媒体库并播放，http(s) 链接按流播放；`project.yml`
  增加 `CFBundleDocumentTypes`（Audio / Video）。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：共享弹幕（2026-12-24）

- `DanmakuItem`、`DanmakuSettings`、`DanmakuRegistry`、`DanmakuLoader` 移到 `commonMain`；XML/JSON 解析统一，
  评论链接从播放回答注册在共享 `SourcePlatform.onPlayAnswer` 上，Android/iOS 都调用同一注册逻辑。
- 弹幕拉取通过 `expect/actual fetchDanmakuText`：Android 走 OkHttp，iOS 走 `iosHttp`；设置改用 `KeyValueStore`。
- `DanmakuOverlay` 改为共享 Compose Canvas + `TextMeasurer`（不再依赖 Android Paint），`DanmakuSettingsDialog` 也移到
  commonMain；共享视频播放页直接在 VideoMore 菜单/会话中加载和显示弹幕，iOS 与 Android 都使用它。
- Android 旧回退播放页仍保留旧的 Media3 位置提供回调；新共享页只传位置。
- 拖动进度预览图见下一节。

## 阶段 4 续：拖动进度预览图（2026-12-24）

- `DragPreview`（关闭 / 仅时间 / 缩略图和时间）和读写移到 `commonMain`（沿用安卓原键 `m3_drag_preview`）；设置项从
  Android 的 Media3 页移到共享设置的“播放”分组，两端和以后的 Windows 共用同一行。`Media3Settings` 不再保存该项。
- `ScrubPreviewBubble`、`rememberScrubThumbnail` 移到 `commonMain`；平台只实现 `ScrubThumbnailSource` /
  `ScrubThumbnailSession` 接口（取帧、尺寸、关闭），通过 `LocalScrubThumbnailSource` 注入，Windows 以后实现同一接口即可。
- Android：`AndroidScrubThumbnailSource`（`shared/androidMain`）使用 `MediaMetadataRetriever`，支持 content/file、
  android.resource 和普通 HTTP(S)；旧 `app/.../ScrubPreview.kt` 删除，Android 旧回退播放页也调用共享组件。
- iOS：`IosScrubThumbnailSource`（`shared/iosMain`）经 `ScrubThumbnailBridge` 调到 Swift `NativeScrubThumbnails`
  （`AVAssetImageGenerator`，返回 Base64 JPEG，由共享 `decodeArtwork` 解码）；`ContentView` 启动时注册桥。
- 共享 `SharedVideoPlayerPage` 新增 `dragPreview` 和 `videoRatio` 参数，拖动时把预览气泡放在进度条上方；两端视频页
  从各自的播放设置传入。缩略图只对本地文件和普通 HTTP(S) 链接生效，SMB / FTP / 需认证的来源只显示时间。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：订阅源聚合搜索（2026-12-24）

- `SubscriptionSearch.kt` 从 `app` 移到 `commonMain`：分组搜索、去抖、分站点超时、全部/站点标签、分页加载、
  海报结果与站点健康状态过滤统一；VOD 数据接口改为注入 `(VodSiteEntry, VodLabels) -> EmbyBackend`，平台各自提供
  `VodProvider`（Android 走 `AndroidSourcePlatform`，iOS 走 `IosSourcePlatform`）。
- Android：`MainShell` 传入 `shellContext` 的 `VodProvider` 工厂，`siteFavorite` / `subscriptionSearchGroups` 改为共享，
  `NetworkPage` 不再保留重复实现。
- iOS：`IosMainShell` 的搜索在「订阅源 → 站点」（Pro）时可打开，按站点健康状态组装分组，结果打开对应
  `Route.Vod`；`ShellSearchOverlay` 使用 tabbed 头部。
- 健康检查：iOS 进入「站点/IPTV」页或无缓存地打开订阅搜索时会自动探测（与 Android 的自动补检一致；结果仍是内存态，
  按站点签名失效）；正在进行的探测不会因页面切换被误标失败。
- iOS 远程上传与新建文件夹：`RemoteBrowser` 增加可移植的 `upload(bytes)`；`IosRemoteProvider` 为 WebDAV（MKCOL / PUT）
  和 OpenList（`/api/fs/mkdir` / `/api/fs/put`）实现，SMB/FTP 仍不支持；iOS 新增文档选择器与 `IosRemoteUploads`
  （进度/失败重试/完成后刷新）并接入共享 `RemoteBrowserPage` 的「添加」菜单。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：iOS 自动获取封面与歌词（2026-12-24）

- 匹配、评分、时段与尝试记录、缓存与大小限制移到共享 `SongMetaFetcher` / `SongMetaTried` / `SongMetaKeys`；Android
  `FetchedSongMeta` 改为委托共享实现（OkHttp 下载和 Bitmap 重编码仍是 Android 部分）。
- iOS 通过 `IosAppState.songMetaFetcher` 接入 `MusicFreeClient`、`iosHttp` 和 `iosSongMeta` 缓存；音乐页进入后若无本地
  封面 / 歌词会自动搜索（1500ms 后开始，可在设置关闭），更多菜单增加“获取封面和歌词”，结果写入同一缓存并刷新封面
  与歌词；iOS 设置页显示“自动获取歌曲封面与歌词”开关。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：歌单导入共享（2026-12-24）

- `PlaylistImporter` 移到 `commonMain`：链接 / 分享文本 / 网易云和 QQ 歌单 API / Open Graph 解析、平台歌单歌曲与插件导入
  回退共享；HTTP、音源列表、插件 `importSheet` 和默认名称由平台注入。Android 保留 `AndroidPlaylistImport` 薄包装。
- 共享 `MusicFreeClient.importSheet` 和 `audioSiteKeyOf` / `isMusicAudioSiteKey` / `musicAudioSourceOf`；Android 的
  `MusicPluginEngine` 改为调用这些共享函数。
- iOS 新增 `IosPlaylistImport`（`iosHttp` 带最终地址、`MusicFreeClient`、当前启用的音源），歌单页显示“从URL导入”并把
  导入的歌单保存到共享 `PlaylistStore`；歌单详情保留并播放音乐源歌曲（队列、下一首、移除），本地文件行为不变。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：iOS 音乐页下载（2026-12-24）

- 共享 `AudioDownload`（安全文件名、按地址或 Content-Type 取扩展名、MIME），Android `SongDownloader` 改为使用它。
- iOS 新增 `IosSongDownloader` 与 `MediaStorage.saveDownloaded`：下载当前网络歌曲写入 Documents/Media，重新扫描本地媒体库；
  `iosHttp` 增加 `decodeText = false`，二进制下载不再解码正文；共享音乐页传入下载按钮和状态，完成/失败给出提示。
- 只对当前已解析出 http(s) 地址的非本地歌曲显示下载；SMB / FTP 等 `lanRequest` 来源不提供下载。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：评论共享（2026-12-24）

- `MusicCommentsSheet` 从 `app` 移到 `commonMain`：分页、加载/失败/空状态、评论行和分页触发共享；插件分页调用与日期格式
  由平台传入，不再保留 Android 专属评论界面。
- 新增共享 `RemoteImage` / `RemoteImageLoader`（评论头像等普通 URL 图片），Android 提供 `AndroidRemoteImageLoader`（复用
  `EmbyCache` 与 HTTP），iOS 提供 `IosRemoteImageLoader`（`iosHttp` + 共享解码器）。
- `MusicFreeClient.comments` 直接复用共享 `MusicFreeCatalog.comments`；`PlayerItem` 增加 `pluginComments`，iOS 音乐页的
  音乐源歌曲显示评论按钮并打开同一个共享面板（歌单里的音乐源歌曲也带上评论加载器）。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：视频分享复制链接（2026-12-24）

- 新增共享 `videoShareUrl`：只把公网 http(s) 链接作为可分享地址，本地文件、局域网/回环和内部流返回 null；Android 两个
  视频页与 iOS 视频页共用。
- iOS 视频页新增分享入口（查看共享 `GlassIconDropdownMenu`）：复制到 `UIPasteboard`、系统分享；下载仍待做。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：iOS Emby 设为首页（2026-12-24）

- `IosSettingsCapabilities.homeKinds` 加入 `LibraryKind.Emby`；`IosEmbyPage` 增加 `embedded` / `bottomPadding`，复用共享
  `EmbyBrowseScreen`（没有返回按钮，内容避开底栏）；首页渲染选中的 Emby 源，没有 Emby 源时提示“请先添加 Emby 源”。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：发现页底层共享（2026-12-24）

- `PluginSheet`、`DiscoverCache`、`AudioSearch` / `MusicNetworkSearch` 移到 `commonMain`；Android 的 `MPlayerApp` 继续注入
  `LocalMusicNetworkSearch`，封面用共享 `RemoteImage`。
- 新增共享 `MusicCatalog` / `MusicCatalogApi` / `CatalogPage`：Android 的 `AndroidMusicCatalogApi` 委托现有
  `MusicPluginEngine`（未改变安卓实现），iOS 的 `IosMusicCatalogApi` 复用共享 `MusicFreeClient`。发现页/H5 UI 后续批次再上移。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：发现页目录共享 API（2026-12-24）

- `MusicCatalogApi` 补齐榜单、推荐歌单、标签、歌单/专辑/歌手歌曲、歌手查找和缓存；Android 的 `AndroidMusicCatalogApi` 继续
  直接委托 `MusicPluginEngine`，没有复制逻辑。
- iOS 的 `IosMusicCatalogApi` 通过共享 `MusicFreeClient` 调用 `MusicFreeCatalog`（本机 QuickJS 运行时），返回同样的
  `PluginSheet` / `CatalogPage`；下一步发现页和歌手页上移后可直接使用。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：发现页收藏与绑定模型（2026-12-24）

- `PluginSheet.toDiscoverFavorite` / `FavoriteItem.toPluginSheet` 移到 `commonMain`，改用共享 JSON 与音频站点键；Android 仍
  调用同一函数。
- `ShelfSource`（站点 / IPTV / 音乐源）和 `allShelfSources(subscriptions)` 移到 `commonMain`；Android 只保留按本地
  `SubscriptionStore` 读取并调用的薄包装。为发现页 UI 与 iOS 接入继续做准备。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：榜单与歌手列表页共享（2026-12-24）

- `DiscoverListScreen`（榜单/歌单/专辑/歌手的歌曲列表）和 `ArtistDirectoryScreen`（歌手库）移到 `commonMain`，歌曲/歌手数据经
  共享 `MusicCatalog`，封面经共享 `RemoteImage`；`DiscoverBarSearch`、`ArtistCard` 一并共享。
- 页面把平台相关部分改成参数：底栏（Android 注入 `DiscoverFloatingBar`）、返回键处理、Toast 消息、音源列表加载。
  Android 已改为传入现有实现，未改变其界面与行为；iOS 路由接入留待下一步。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：发现主页共享与 iOS 接入（2026-12-24）

- `DiscoverScreen` 移到 `commonMain`：音乐源加载、底栏、VOD/电台行和弹层作为槽/回调，封面统一用 `RemoteImage`，歌曲/歌手统一经
  共享 `MusicCatalog`。Android 新增 `AndroidDiscoverScreen` 薄包装，继续注入原有 `rememberVodShelf`、`DiscoverFloatingBar`、
  `SubscriptionStore` 加载和所有回调，界面与行为保持安卓原样。
- iOS 新增 `Route.Discover` / `Route.DiscoverArtists` / `Route.DiscoverList`；`LocalMusicNetworkSearch` 由 `IosApp` 提供，
  音乐源歌曲经 `IosAppState.audioSongTrack` 解析播放，`DiscoverListScreen` / `ArtistDirectoryScreen` / `DiscoverScreen` 共用
  共享实现；iOS 暂时不显示 VOD/电台行与发现页悬浮底栏。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：补齐 iOS 发现页差异（2026-12-24）

- `DiscoverFloatingBar` 移到 `commonMain`；`DiscoverBarHost` 由平台提供当前曲目（及歌词），Android 继续用 Media3 播放器与原有歌词，iOS 用 `PlayerController` 状态，共享栏负责布局/按钮/搜索框/歌词行。
- `DiscoverVodShelf` 与 `MusicBindSheet` 移到 `commonMain`；`ShelfBinding`、`SourcePlatform`、订阅来源由平台注入，Android 保持原 `DiscoverVideoBinding`、`AndroidSourcePlatform` 与 `SubscriptionStore`，iOS 使用 `IosShelfBinding`、`IosSourcePlatform` 和 `state.network.subscriptions`。
- iOS 的发现页接上共享悬浮栏、VOD/电台行、绑定弹窗和频道/歌曲回调；Java/Android 依赖已从 commonMain 移除，Android 编译通过；iOS 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：iOS 音乐页歌手入口（2026-12-24）

- `PlayerItem` 增加 `pluginArtist`（按歌手名打开插件的歌手页）；iOS 音乐页点击歌手名调用共享 `MusicCatalog.artistSheet`，再用共享
  `Route.DiscoverList` 打开歌手作品页；歌单/搜索/收藏来源的歌曲都带上该回调。
- 已验证 Android 目标编译；iOS 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：视频手势与默认画幅修复（2026-12-24）

- Android 视频页恢复中心垂直滑动切换：有视频播放列表时切列表相邻项，否则切控制器队列上一项/下一项；直播按频道切换并等待
  曲目/频道切换完成；共享手势 HUD 的位置提示同步使用列表/队列位置。
- 共享视频页恢复 Android 默认画幅规则：宽视频只在横屏、竖屏视频只在竖屏套用设置中的默认比例（填充/裁剪/原比例），其余
  保持原比例；可用于手动选择画幅（手动选择后不再被默认值覆盖）。Android 计算视频比例时计入选中视频轨的像素宽高比。
- 验证边界：共享 Android 目标和 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：图像和写真共享与 iOS Photos（2026-12-24，iOS 未编译）

- `ImagesView`（图片分组/排序/列数）、`ImageViewer`（全屏查看器、缩放/双击/滑动、缩略图组件 `ImageThumb`）、`ImagesScreen` 移到 `commonMain`；Android 保留薄包装 `AndroidImagesScreen`（图片权限请求与本地化日期格式），旧 `app/.../ImagesScreen.kt`、`ImagesView.kt`、`ImageViewer.kt` 删除。
- 新增共享 `MediaImageLoader` / `LocalMediaImageLoader`：Android 用 `AndroidMediaImageLoader`（MediaStore、Media3 数据源，支持 content/file/http(s)/SMB/FTP 与来源凭据），iOS 用 `IosMediaImageLoader`（Photos 资源、本地文件、普通 HTTP(S)）。图片查看器与网格的缓存/加载状态共用。
- iOS 新增 `IosPhotos`：读取 Photos 权限、列出图片（标题取原始文件名，`ph://<localIdentifier>` 作为地址）、删除（系统确认）。图片页接入 `Route.Images` / `Route.ImageViewer`、浏览页入口、`Images` 设为应用首页；设置 `IosSettingsCapabilities.homeKinds` 加入 Images。
- iOS 隐私空间：新增 `ios_hidden_photos_v1` 保存应用内隐藏的图片，长按管理弹窗可隐藏/取消隐藏，隐私空间页列出并打开隐藏图片。iOS 不能重命名 Photos 资源，管理弹窗隐藏重命名输入框。
- 远程目录图片：iOS 的 WebDAV/OpenList 远程浏览页接入共享 `ImageThumb` 与查看器（HTTP(S) 图片）；SMB/FTP 图片暂不在 iOS 查看（依赖来源流，后续可接）。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。`project.yml` 增加 `NSPhotoLibraryUsageDescription` / `NSPhotoLibraryAddUsageDescription`。

## 阶段 4 续：下载与缓存接口及 iOS 实现（2026-12-24，iOS 未编译）

- 共享模型与接口 `commonMain/network/DownloadModels.kt`：`VideoDownloads` / `VideoDownloadTask` / `VideoDownloadState`、`MusicCache` / `CachedMusicSong`、`MUSIC_CACHE_OPTIONS_MB`；`commonMain/ui/DownloadLocals.kt` 提供 `LocalVideoDownloads` / `LocalMusicCache`。
- `CacheDownloadsScreen` 从 `app` 移到 `commonMain`：下载/缓存两页、搜索、排序、编辑歌名/歌手、删除确认共用；Android 用 `AndroidCacheDownloadsScreen` 包装并注入原 `VideoDownloader` / `NetworkMusicCache` 适配器，行为不变。
- iOS：`IosVideoDownloads`（增量状态、持久化任务、Documents/Downloads/MPlayer；直接文件与不加密 HLS；加密 HLS 暂不支持）接入视频分享菜单下载与“缓存和下载”页；`IosMusicCache`（应用缓存目录，全文件缓存、限制 `net_music_cache_mb`、LRU 淘汰、封面/标题编辑）接入设置页缓存开关/清理与“缓存和下载”页。iOS 音乐源歌曲解析时优先使用完整缓存，未命中时后台缓存（音乐源插件歌曲；站点歌曲暂不缓存）。
- iOS 设置页启用 `netMusicCache` / `cacheDownloads` 两项并新增 `Route.CacheDownloads` 入口；`onOpenCacheDownloads` 从设置页开到该路由。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：iOS 音乐页投屏与订阅源管理（2026-12-24，iOS 未编译）

- 新增 `IosMusicCast`：音乐页“更多”菜单的选择设备（复用共享 `SharedCastSheet`）、DLNA 发送、播放/暂停、拖动、切歌跟随与停止回到本机；复用 `IosCast` 的直连/中继/不支持判断与 `IosCastSession`。音乐页显示“正在 X 播放”，播放/进度/倍速之外的传输按钮与渲染器同步（切歌时把下一首也发给渲染器）。
- iOS 订阅源长按站点/IPTV 改为共享 `ManageDialog`：可收藏/取消收藏、停用（写入订阅的 disabledSites / disabledLives），替代原先直接打开订阅编辑。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：D14 媒体库模型统一（2026-12-24，iOS 未编译）

- iOS 扫描器 `MediaStorage.scan` 不再输出旧的 `LocalMedia`，直接输出共享 `MediaEntry`（标题、艺人/专辑、时长、大小、文件夹路径/名、封面歌词旁挂路径）；新增共享 `MediaEntry.lyricsPath` 字段（Android 不使用，保持 null）。
- `IosAppState` 的 `library` / `privateMedia`、播放/队列/收藏、删除/重命名/全部删除、历史与收藏页面适配全部改用 `MediaEntry`；新增 `MediaEntry.toIosTrack()`。iOS 列表组件（`IosMediaRow`、`mediaSummary`）、删除确认弹层和播放页也改用 `MediaEntry`。
- 删除旧的 `LocalMedia` 模型，扫描器仍留在 iOS 侧（文件系统 + AVAsset 探测），上层与 Android 共用 `MediaEntry` / `MediaLibrary`。收藏和歌单本来就是共享 `FavoritesStore` / `PlaylistStore`，iOS `IosCollections` 只保留旧数据迁移与“本地文件按文件名标识”的目标转换适配。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：下载核心共享（2026-12-24，iOS 未编译）

- 新增 `commonMain/network/VideoDownloadHelpers.kt`：`VideoDownloadNaming`（扩展名、MIME、安全文件名、HLS 判断）、`HlsPlaylistParser`（主播放列表最高带宽、媒体播放列表分段/init map/密钥/直播）、`MusicCacheKeys.songKey`。
- Android `VideoDownloader` 和 iOS `IosVideoDownloads` 改为共用同一份 HLS 解析和命名规则；iOS 音乐缓存的键改用共享的 `源/歌曲/音质` 格式（与此前写入的 iOS 缓存键不同，旧 iOS 缓存文件可手动清理）。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：iOS 加密 HLS 下载（2026-12-24，iOS 未编译）

- 新增 Kotlin `HlsCryptoBridge` / `HlsCrypto`（`iosMain`）与 Swift `NativeHlsCrypto`（CommonCrypto AES-128-CBC/PKCS7），`ContentView` 启动时注册；iOS `IosVideoDownloads` 的 HLS 分段按 `#EXT-X-KEY` 的密钥地址与显式 IV / 媒体序号 IV 解密。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：D4 网络页状态与操作合并（2026-12-24，iOS 未编译）

- 新增共享 `NetworkPageState` / `NetworkPagePlatform`：网络源配置与连接检查、订阅导入/加载/删除/启停、站点与 IPTV 健康状态、统一选择键、隐藏无效源/站点分组/隐藏非媒体文件、聚合菜单、刷新均由 commonMain 的状态类负责。
- Android 使用 `AndroidNetworkPagePlatform` 适配原有 `NetworkSourceStore` / `SubscriptionStore` / `SourceHealth` / `NetworkAuthRegistry` 与设置文件；iOS 使用 `IosNetworkPagePlatform` 适配 `IosNetworkStore` 与共享 `SubscriptionController`。旧 Android `NetworkPageState` 与 iOS 页面内重复的状态逻辑删除，主壳顶栏、更多/添加菜单、网络页和弹层共用一份状态。
- `SubscriptionController` 增加外部仓库/加载器（Android 保存自己的文件与键）、按需初始加载、加载/导入回调、批量停用；选择键统一为 `source` / `subscription` / `site:` / `live:` 前缀，站点 IPTV 健康映射仍按订阅/切换键。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：D1 应用壳基础状态共享（2026-12-24，iOS 未编译）

- 新增共享 `AppRouteStack`（导航栈操作）、`KeepPagesBelowTransition`、`ShellSearchState`（搜索浮层状态）、`AppPreferences`（主题/布局/自定义首页/Emby 首页源，沿用现有键名）和 `rememberThemeController`。
- Android `MPlayerApp` / `MainShell` 与 iOS `IosApp` / `IosAppState` 共用导航栈、搜索状态、主题控制器和这些全局偏好；删除两端重复的导航跳转、搜索状态、主题控制器和偏好读写。Android 主题模式现在也持久化到共享键 `theme_mode`。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。D1 剩余全局媒体/播放/收藏状态持有与根装配。

## 阶段 4 续：D1 共享媒体库控制器（2026-12-24，iOS 未编译）

- 新增共享 `MediaLibraryController` 与 `List<MediaEntry>.toMediaLibrary()`：首帧延迟、后台扫描、generation 刷新、过滤短音频、loading 状态、清空统一在 commonMain；平台仅注入扫描器。
- Android `app/.../library/MediaLibrary.kt` 删除本地控制器，使用共享控制器与原有 MediaStore 扫描器；iOS `IosAppState` 使用共享控制器（`MediaStorage.scan` 作为扫描器），`IosApp` 通过 `LaunchedEffect` 触发加载，首页/浏览/媒体库页显示加载状态。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：D1 全局状态与根装配（2026-12-24，iOS 未编译）

- 新增共享 `AppCollectionsState`（收藏 `FavoritesStore` + 歌单 `PlaylistStore` 的统一操作，存储键和文件不变）；iOS `IosCollections` 删除，改为 `createIosCollections` 迁移工厂 + 本地文件名适配扩展，Android `MPlayerApp` 与 iOS `AppRootState` 都持有同一个共享状态类。
- 新增共享 `AppHistoryState`：Android 的单一 `PlaybackHistory` 与 iOS 的本地文件（原名 `LocalRecents`，现为共享 `localHistory` 工厂）、播放流地址、VOD 续播三库由同一个状态持有；提供统一的 `recordPosition` / `recordListen` / `positionFor` / `clear` 等操作并保留 iOS 原有存储键。iOS `IosAppState` 的 `localRecents` / `streamHistory` / `vodHistory` / `recents` 删除，界面改为读共享历史状态。
- 新增共享 `AppPlaybackState`：绑定各端的 `PlayerController`（Android 为 `PlaybackService` 的控制器，iOS 为应用控制器），统一提供播放队列、当前曲目、`NowPlaying` 快照与历史回调；`PlayerController` 的有效收听改为两端共用的墙钟统计（跳进度不计有效收听，视频不计数，循环重新计数）。Android `MPlayerApp` 删除直接监听 Media3 播放器的重复历史记录逻辑，改由共享控制器回调记录。
- 新增共享 `AppRootState`（偏好、导航栈、媒体库控制器、收藏、历史、播放状态）与 `SharedAppRouteHost`（根 Box、miuix-nav `NavDisplay`、通用转场和根浮层），Android `MPlayerApp` 与 iOS `IosApp` 都改用共享根装配，只注入各自路由与浮层。
- 验证边界：共享 Android 目标与 Android 应用已编译；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：安卓控制器直读推进：队列项语义与底部/悬浮栏（2026-12-24）

- `PlayerItem` / `PlayerMedia` 增加 `networkMusic`、`cacheKey`、`mimeType`。`ControllerPlayer` 在把 MediaItem 转成 PlayerItem 时保留网络音乐缓存键、MIME 和网络歌曲标记，`Media3PlayerEngine` 建 MediaItem 时重新应用，避免控制器接管队列后网络音乐缓存与 HLS 识别失效。
- `Media3PlayerEngine` 在加载新条目时重置视频轨禁用状态；`PlayerController` 增加 `videoTrackDisabled` 与 `updateCurrentArtwork`，`ControllerPlayer` 从 ExoPlayer 的轨选择/元数据回调同步当前封面，供底部播放态与历史记录使用。
- Android `MPlayerApp` 的底部 `NowPlaying` 与 `AndroidDiscoverBarHost` 改为直接读共享 `PlayerController`；视频页保持直读。音乐播放页与根状态的其余播放操作仍走 Media3 适配层，后续继续迁移。
- 验证边界：共享 Android 目标与 Android 应用已编译；真机和 iOS 未验证。

## 阶段 4 续：安卓删除 MediaController 适配层（2026-12-24）

- `MPlayerApp` 的播放启动、队列追加/下一首、搜索点播、收藏/歌单入队、直播重试、Emby 进度上报、视频退出清理等都改为操作 `AndroidPlayback.controller`（`PlayerController`）；新增 `androidPlaybackItem` 构造带网络缓存键/MIME/网络歌曲标记/视频提示的 `PlayerItem`，直播条目带 `LiveSession`。
- `AndroidPlayback` 暴露同一进程的 `PlayerController`、会话 `Player`（`ControllerPlayer`）与 `AndroidPlayerCommands`；`PlaybackService` 创建会话时调用 `addSession` 并暴露命令，应用用 `startService` 启动服务，不再建立 MediaController 连接；`Media3Commands` 扩展改为直接调用服务命令。删除 `PlayerConnection.kt`（MediaController 连接与 Media3 队列辅助）。
- 播放页暂时仍使用同进程的会话 `Player`（`ControllerPlayer`）读取 Media3 状态/操作 Surface；控制器仍是队列、播放状态和历史记录的唯一来源。下一步可将播放页内部状态读取也改为 `PlayerController`。
- 验证边界：共享 Android 目标与 Android 应用已编译；真机未验证（尤其服务启动、通知媒体会话与后台播放需真机回归）。

## 阶段 4 续：安卓播放页迁到共享控制器（2026-12-24）

- `PlayerScreen` 的 `PlayerContent` 增加 `PlayerController`：音乐页的播放/缓冲/进度/时长/倍速/播放模式/队列/当前曲目状态从控制器读取；播放/暂停、拖动、上一首/下一首、队列点击/移动/删除、倍速、播放模式、睡眠定时、投屏控制及音乐菜单动作直接作用于控制器。新增 `readQueue(PlayerController)`。
- 视频页继续使用共享 `SharedVideoPlayerPage` 直接读控制器；会话 `Player`（`ControllerPlayer`）只保留作 Media3 Surface、视频/音频轨道选择和媒体信息/命令桥，不再作为界面状态来源。Android 编译通过；真机未验证。

## 阶段 4 续：收尾清理、共享核心单测与 iOS 补齐（2026-12-24）

- Android `PlayerScreen` 删除旧视频回退布局；删除 `SleepTimer.kt`、`readQueue(Player)` 旧重载、MediaSession 自定义命令与 `onAddMediaItems` 兼容回调；`Media3Commands` 改为直接调用 `AndroidPlayback.commands` 的顶层函数，`CastSheet` 改用控制器；`AndroidVideoPlayerScreen` 的视频轨/画幅/听视频状态改读控制器，Media3 `Player` 只保留 Surface 与轨道选择桥。
- 新增 `app/src/test/kotlin/com/rosenii/player/SharedCoreTest.kt`：覆盖队列规则、历史三库/收听计数、收藏歌单改名删除、控制器队列/播放模式、Emby 缓存编解码；CI Android job 运行 `:app:testDebugUnitTest`。
- iOS：新增共享 `EmbyCacheCodec` 与 `IosBrowseDisk`，`IosBrowseCache` 的 Emby/VOD 浏览结果写入 `Caches/emby_pages` 并可在重启后读回；`IosProScreen` 改用共享微信赞赏二维码图片；CI iOS job 增加 `xcodegen` + `xcodebuild` 模拟器构建，真正编译 Swift app。
- 验证边界：Android 编译与本地单测通过；iOS Kotlin/Swift 未在 macOS 本地编译，需 CI/真机验证。

## 阶段 4 续：iOS 功能差异复核与补齐（2026-12-26）

完整差异清单见 `docs/ios-android-parity.md`。本轮补齐：iOS 收藏页全部类别、远端浏览收藏与远端文件重播、首页/收藏长按管理、歌单详情导入（`PlaylistAddSheet` 移入 `commonMain`）、订阅源 AI 搜索帮助（`AiSearchHelpSheet` 移入 `commonMain`）、Emby 设为首页与多 Emby 源选择、设置里的音乐效果与默认音质、缓存清理与数量、首页搜索分区、本地歌曲行内“下一首播放”、订阅多选“全部停用”、歌单页 Discover 收藏、媒体/图片设为首页的 Pro 提示与状态、Pro 功能列表/音乐投屏门禁、iOS 视频下载请求头、iOS 播放失败调试日志。
- 仍待处理（详见清单）：iOS 隐私空间管理简化、订阅源级全局 headers/镜像、WebDAV Digest/地址凭据/默认协议、SMB/FTP/认证图片、MusicFree 脚本缓存与 Cookie、iOS 锁屏封面/专辑、视频列表切换续播与直播重试、自动画中画/分享网址打开、本地音频音质徽标与完整歌曲信息、插件歌曲信息链接与全局音质切换、拼音索引与状态栏图标等。
- 验证边界：Android 编译、共享源检查与 `:app:testDebugUnitTest` 通过；iOS 未在 macOS/CI 编译，真机未验证。

## 阶段 4 续：本地音频、锁屏与插件兼容补齐（2026-12-26）

- 共享 `AudioFileProbe` 读取 FLAC/WAV/AIFF/MP3 格式头与 ID3/Vorbis 文本标签；iOS 媒体行显示 SQ/HQ/HR 徽标，歌曲信息补位深、码率、音质、专辑艺人、日期、作词、作曲、流派。非搜索入口的插件歌曲也挂载逐首音质切换。
- 共享 `pinyinIndexLetter` 内嵌 CJK 首字母表，iOS 媒体库接入拼音 A–Z 索引；锁屏/控制中心发布封面与专辑；iOS MusicFree 插件脚本缓存 24h 并支持离线回退、共享 Cookie 存储、默认 UA 与导入 60s 超时。
- 另补齐订阅顶层 headers/`rules` 域名镜像、WebDAV 地址凭据/默认协议、视频列表续播与直播重连、音乐投屏重复模式、无扩展名 HLS 下载识别。
- 仍待处理：iOS 隐私空间完整管理、WebDAV Digest、HLS 广告分段过滤、自动画中画/分享网址打开、状态栏图标颜色、应用内语言即时生效、插件 `follow=false` 重定向、FTPS 显式 TLS、SMB/FTP 图片预览等。
