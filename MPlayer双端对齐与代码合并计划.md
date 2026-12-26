# MPlayer 双端对齐与代码合并计划

日期：2026-12-24　基准：安卓版　目标：Android / iOS 共用一套实现，后续支持 Windows

> 本清单来自对源码的静态阅读和检索，**没有编译或真机运行**。“缺失”指 iOS 侧找不到对应实现，动手前请按条目复核。
> `IOS-PORT.md` 有过时内容（例如仍写 iOS 使用 AVPlayer，实际主播放器是 mpv），本文以代码为准。

## 当前状态（2026-12-24 更新）

**阶段 2、阶段 3、阶段 4 已完成（打开方式、调试日志、订阅源聚合搜索/健康检查、iOS 上传与新建文件夹、弹幕与拖动进度预览图、iOS 自动获取歌曲封面与歌词、歌单导入共享、图像和写真、下载与缓存接口及 iOS 实现、iOS 音乐页投屏、订阅源长按管理、D14 媒体库模型统一、D4 网络页状态合并、下载核心逻辑共享、D1 应用壳与全局状态合并）。全部代码在本地通过 Android 编译，真机未验证。** 本地检查：`scripts/check-shared.py`、`:shared:compileAndroidMain`、`:app:compileDebugKotlin` 通过；Android 应用的 `media3-decoder-ffmpeg` 因本地没有 NDK 构建产物，使用占位 artifact 完成编译，不进入发布包。iOS Kotlin/Swift 尚未在 macOS 或 CI 编译。Android 已完成控制器切换：不再使用 MediaController/PlayerConnection；`PlaybackService` 通过 `AndroidPlayback` 暴露同一进程的 `PlayerController`、会话 `Player`（ControllerPlayer，保留作 MediaSession 与视频 Surface/轨道桥）和直接服务命令；根状态/入队/播放操作、视频页、音乐页状态与操作、底部播放态、发现页悬浮栏都直接使用 `PlayerController`。P2 项已决定（见“阶段 4 P2 决定与剩余”）。

已做（按补丁顺序）：

1. `build-fix`：修复 CI 日志里的 3 处编译错误（Android 2 处、iOS 1 处）。
2. `migrate-1`：`ArtistDirectory`、`AudioSources` 移到 `commonMain`；新增 `shared/src/jvmCommon`，迁入 HTTP 辅助类和 PCM 转换；删除 3 个空壳文件。
3. `migrate-2`：WebDAV / OpenList / Emby / SMB / FTP 实现、证书信任、认证、DNS、订阅配置解析移到 `jvmCommon`；用 `UriCodec` 代替 `android.net.Uri`。
4. `migrate-3`：`SkipSettings`、`ProSettings`、`SkipSettingsDialog` 移到 `commonMain`。
5. `migrate-4`：iOS 片头片尾默认 90 秒，固定时长只对 10 分钟以上视频生效。
6. `migrate-5`：iOS 增加“跳过片头片尾”开关（默认关闭）。Emby 章节标记的自动跳过现在也受开关控制。
7. `migrate-6`：D6 中 WebDAV、OpenList 的列目录合并到 `commonMain`（`WebDavBrowser`、`OpenListBrowser`），两端只保留 URL 拼接和 HTTP。iOS 随安卓改变：WebDAV 目录路径改为相对路径；OpenList 播放前会刷新签名（点击即播仍用列表链接）；来源连接检查不再读取整个目录。Emby 见下一条。
8. `migrate-7`：删除 iOS 多余的 `listEmby`（浏览页早已使用共享的 `EmbyClient`，它只剩连接检查在用）；iOS 的 Emby 连接检查改为同安卓，只读媒体库列表。
9. `migrate-8`：D5。两端订阅的读写、对话框、删除、启停、展开状态合并；存储文件和键名不变。
10. `migrate-9`：D7。榜单、歌单、专辑、歌手、评论、导入的解析移到 `commonMain/network/MusicFreeCatalog.kt`，iOS 可直接调用（界面未接）。
11. `migrate-10`：D8。`AudioSong` 与插件条目解析移到 `commonMain/network/AudioSong.kt`，站点结果 `NetworkSong` / `siteSongs` 移到 `commonMain/ui/NetworkSong.kt`。iOS 随安卓改变：站点搜索改走 `VodProvider`（可解析播放 ID 与网页线路），点播时才解析地址；歌手显示备注或首个类型；非音频结果按视频播放。
12. `stage3-1`：扩展 `PlayerEngine` 能力接口（`PlayerCapabilities`：音频延迟、声道、视频取色、字幕样式/延迟、副字幕、外挂字幕、解码器选择），`PlayerController` 持有并应用这些设置，状态补充 `bufferedMs` / `buffering`；Android `Media3PlayerEngine` 通过 PlaybackService 回调和 `AudioTweakProcessor` 接入，iOS `MPVPlayerEngine` 经 `MpvPlayerBridge` 复用 `commonMain` 的 mpv 映射。
13. `stage3-2`：`PlayerController` 补齐安卓行为：共享 `PlaybackModes` 持久化音乐/视频播放模式（沿用 `music_play_mode` / `video_play_mode`），`ShuffleOrder` 随机顺序，`replaceCurrent` 切换音质保持进度，淡入淡出，睡眠定时，`SkipRules` 跳过片头片尾。iOS 删除自己的睡眠定时和自动跳过循环。
14. `stage3-3`：D2 前半步。`PlaybackService` 内创建 `PlayerController` + `Media3PlayerEngine`，用 `ControllerPlayer`（`SimpleBasePlayer`）把控制器队列和状态包装成 MediaSession 的 `Player`，原界面仍走 `MediaController`；ExoPlayer 只负责当前项解码/画面，Media3 设置重建播放器时由 `replacePlayer` 接管。播放页尚未迁移（D3）。
15. `stage3-4`：共享 `SharedVideoPlayerScene`（视频场景、Surface/覆盖层/控制层槽）；iOS 补副字幕（mpv `secondary-sid`）、连续音量滑条（移除固定 5 档菜单）和 MusicFree 音质切换（`PlayerItem.resolveQuality` + `replaceCurrent` 保持进度）。
16. `stage3-5`：D3。共享 `SharedVideoPlayerPage` 接管视频页状态、控制层、菜单与弹窗；Android 通过同进程 `AndroidPlayback` 直接读控制器并使用 `AndroidVideoPlayerScreen`，iOS 视频页也改用共享页面；平台只提供视频 Surface、手势 Host 和专属按钮/弹窗槽。旧页面视频布局暂作回退保留。
17. `stage4-1`：打开方式与调试日志。`AppLog` 移入 `commonMain`（平台注入文件存储）；`DebugScreen` 移入 `commonMain`，iOS 增加调试路由和设置入口、崩溃异常处理器；共享 `ExternalOpen`，Android 沿用 Intent 流程，iOS 用 `.onOpenURL` 和 `CFBundleDocumentTypes` 接收文件/链接。
18. `stage4-2`：订阅源聚合搜索。`SubscriptionSearch` 移到 `commonMain`，VOD 来源通过 `EmbyBackend` 工厂注入；Android 改用共享实现，iOS 在「订阅源 → 站点」接通搜索（分组、健康状态过滤、分页、打开站点详情）。
19. `stage4-3`：iOS 远程上传与新建文件夹。`RemoteBrowser` 增加字节上传接口，OpenList 客户端补 `upload`；iOS 的 WebDAV/OpenList provider 实现 createFolder/upload，新增文档选择器和 `IosRemoteUploads`（进度、失败重试、刷新）。
20. `stage4-4`：弹幕共享。`Danmaku*` 模型/解析/注册/拉取移入 commonMain（平台 HTTP 注入），共享 `DanmakuOverlay` 用 Compose Canvas + TextMeasurer 重写，设置弹窗上移；共享视频页两端显示弹幕，播放回答注册接入 iOS。
21. `stage4-5`：拖动进度预览图共享。`DragPreview` 与设置移到 commonMain（沿用 `m3_drag_preview`，设置行在 “播放” 里）；`ScrubPreviewBubble` / `rememberScrubThumbnail` 移入 commonMain，新增 `ScrubThumbnailSource` / `ScrubThumbnailSession` 平台接口和 `LocalScrubThumbnailSource`；Android 用 `MediaMetadataRetriever`，iOS 用 AVFoundation（Swift `NativeScrubThumbnails` 经桥接返回 Base64 JPEG），共享视频页两端按设置显示时间/缩略图；旧 Android 回退页也改用共享组件。缩略图仅本地文件和普通 HTTP(S) 链接，SMB/FTP/认证来源只显示时间。
22. `stage4-6`：自动获取歌曲封面与歌词共享。`SongMetaFetcher` / `SongMetaTried` / `SongMetaKeys` 移到 commonMain（音源匹配、超时、去重、上限和缓存读写共享）；Android `FetchedSongMeta` 改为委托共享实现，仍用 OkHttp 和 Bitmap 重编码；iOS 新增 `IosAppState.songMetaFetcher`（MusicFreeClient、`iosHttp`、`iosSongMeta` 缓存），音乐页自动/手动获取并刷新封面与歌词，设置中显示“自动获取歌曲封面与歌词”开关。
23. `stage4-7`：歌单导入共享。`PlaylistImporter` 移到 commonMain（HTTP、音源列表和插件导入由平台注入），共享 `MusicFreeClient.importSheet` 与 `audioSiteKeyOf` / `isMusicAudioSiteKey` / `musicAudioSourceOf`；Android 改为薄包装，iOS 新增 `IosPlaylistImport`，歌单页接入从 URL 导入，歌单详情可播放、下一首和移除导入的音乐源歌曲。
24. `stage4-8`：iOS 音乐页下载。共享 `AudioDownload` 命名/扩展名/MIME 工具，Android `SongDownloader` 改用它；iOS 新增 `IosSongDownloader` 和 `MediaStorage.saveDownloaded`（写入 Documents/Media 并刷新媒体库），`iosHttp` 可跳过文本解码，共享音乐页显示下载状态与按钮。
25. `stage4-9`：评论共享。Android 的 `MusicCommentsSheet` 移到 `commonMain`（分页、状态与行布局共享，插件分页和日期格式由平台注入）；新增共享 `RemoteImage` / `RemoteImageLoader` 给评论头像，Android 与 iOS 各提供加载器；`MusicFreeClient.comments` 复用共享 `MusicFreeCatalog`；`PlayerItem.pluginComments` 让 iOS 的音乐源歌曲直接打开同一评论面板。
26. `stage4-10`：视频分享链接公共判断 `videoShareUrl`，Android 两个视频页与 iOS 视频页共用；iOS 视频页新增复制链接与系统分享入口。
27. `stage4-11`：iOS Emby 设为应用首页。`IosSettingsCapabilities.homeKinds` 加入 Emby，`IosEmbyPage` 支持嵌入式首页（复用共享 `EmbyBrowseScreen`，无返回按钮、底栏留白、无 Emby 源时提示先添加）。阶段 4 其余功能见后续条目与阶段 4 清单（D1/D4/D14 与 P2 决定见文末）。

28. `stage4-12`：发现页底层共享。`PluginSheet`、`DiscoverCache`、`AudioSearch` / `MusicNetworkSearch` 移到 `commonMain`；新增共享 `MusicCatalog` / `MusicCatalogApi`，Android 委托 `MusicPluginEngine`，iOS 复用共享 `MusicFreeClient`；`MusicNetworkSearch` 封面改用共享 `RemoteImage`。
29. `stage4-13`：发现页目录能力补齐。`MusicCatalogApi` 覆盖榜单/推荐歌单/标签/榜单详情/歌手/专辑/歌单歌曲；iOS 经共享 `MusicFreeClient` + `MusicFreeCatalog` 实现。
30. `stage4-14`：发现页收藏与绑定模型共享。`toDiscoverFavorite` / `toPluginSheet`、`ShelfSource` 和按订阅构建的 `allShelfSources(subscriptions)` 移到 commonMain。
31. `stage4-15`：榜单/歌单/歌手列表页共享。`DiscoverListScreen`、`ArtistDirectoryScreen`、`DiscoverBarSearch`、`ArtistCard` 移到 commonMain；底栏、返回键、消息、音源加载改为平台注入。
32. `stage4-16`：发现主页共享与 iOS 接入。`DiscoverScreen` 移到 commonMain；Android 用 `AndroidDiscoverScreen` 注入原有 VOD 行/底栏/回调；iOS 增加 `Route.Discover` / `Route.DiscoverArtists` / `Route.DiscoverList` 和 `LocalMusicNetworkSearch`。
33. `stage4-17`：补齐 iOS 发现页差异。`DiscoverFloatingBar`、`DiscoverVodShelf`、`MusicBindSheet` 移到 commonMain；`DiscoverBarHost`、`ShelfBinding`、`SourcePlatform`、订阅来源注入两端；iOS 使用共享悬浮栏、VOD/电台行、绑定弹窗和播放回调。
34. `stage4-18`：音乐源歌曲的歌手页入口共享。`PlayerItem` 增加 `pluginArtist` 回调；iOS 音乐页点击歌手经共享 `MusicCatalog.artistSheet` 打开共享 `DiscoverList`（已接入 iOS 发现/榜单路由），歌单与搜索来源都带上该回调。
35. `stage4-19`：安卓视频手势与默认画幅修复。Android 共享视频页恢复垂直滑动切换媒体（视频列表优先，其次播放队列；直播按频道切换，等待曲目切换后再完成动画）；共享视频页恢复安卓的默认画幅规则（宽视频只在横屏、竖屏视频只在竖屏套用设置，其余保持原比例），Android 传入视频宽高比时计入像素宽高比。
36. `stage4-20`：图像和写真共享与 iOS 接入。`ImagesView`、`ImageViewer`、`ImageThumb`、`ImagesScreen` 移到 `commonMain`（网格、排序/分组、分页选择、隐私标记、查看器缩放/翻页、长按管理弹窗共享）；新增共享 `MediaImageLoader` / `LocalMediaImageLoader`，Android 用 MediaStore/Media3 数据源实现，iOS 用 Photos（`ph://` 资源）+ 本地文件 + HTTP(S) 实现。iOS 接入图片页路由、浏览页入口、图像设为应用首页、Photos 权限、删除与“仅在应用内隐藏”的隐私空间；iOS 图片不能重命名（隐藏重命名输入框）。旧 Android 实现删除，Android 行为由共享页 + 薄包装保留。iOS 未在 macOS/CI 编译，真机未验证。
37. `stage4-21`：下载与缓存接口共享与 iOS 实现。新增共享 `VideoDownloads` / `VideoDownloadTask` / `VideoDownloadState`、`MusicCache` / `CachedMusicSong` 接口与 `LocalVideoDownloads` / `LocalMusicCache`；`CacheDownloadsScreen` 移到 `commonMain`（下载/缓存两页、搜索、排序、编辑、删除确认共享），Android 用原 `VideoDownloader` / `NetworkMusicCache` 适配。iOS 新增 `IosVideoDownloads`（Documents/Downloads/MPlayer，直接文件与 HLS，AES-128 经 Swift CommonCrypto 解密）和 `IosMusicCache`（音乐源歌曲按 源/歌曲/音质 全文件缓存，设置沿用 `net_music_cache_mb`，LRU 淘汰），分享菜单补下载，设置页打开“缓存与下载”，iOS 的音乐源歌曲播放优先使用完整缓存。Android 行为不变；iOS 未在 macOS/CI 编译，真机未验证。
38. `stage4-22`：iOS 音乐页投屏与订阅源管理。iOS 音乐页“更多”菜单接入 `IosMusicCast`（选择 DLNA 设备、发送、播放/暂停/拖动、切歌跟随、停止回到本机），复用共享 `SharedCastSheet` 与 `IosCast` 的分派/中继规则；iOS 订阅源站点/IPTV 长按改为共享 `ManageDialog`（收藏、停用），不再直接打开订阅编辑。iOS 未在 macOS/CI 编译，真机未验证。
39. `stage4-23`：D14 媒体库模型统一。iOS `MediaStorage.scan` 直接输出共享 `MediaEntry`，`IosAppState.library` / `privateMedia`、播放/删除/重命名、历史与收藏适配、iOS 列表组件和播放页全部改用 `MediaEntry`（新增共享侧 `lyricsPath` 字段保存 iOS 旁挂歌词路径）；删除 iOS 专用的 `LocalMedia` 模型，扫描器保留分平台，上层统一拿到 `MediaEntry` / `MediaLibrary`。收藏、歌单继续使用共享 `FavoritesStore` / `PlaylistStore`，iOS 仅保留按文件名标识本地文件的迁移/目标转换适配器。Android 行为不变；iOS 未在 macOS/CI 编译，真机未验证。
40. `stage4-24`：下载核心逻辑共享。`VideoDownloadNaming`（扩展名/MIME/安全文件名/HLS 地址判断）、`HlsPlaylistParser`（主播放列表选最高带宽、媒体播放列表分段与 init map、AES-128/无加密标记、直播判断）和 `MusicCacheKeys.songKey` 移到 `commonMain`；Android `VideoDownloader` 与 iOS `IosVideoDownloads` 共用解析，iOS 音乐缓存键改用与 Android 相同的“源/歌曲/音质”格式。iOS 下载的 AES-128 HLS 由 Swift `NativeHlsCrypto`（CommonCrypto）解密，未注册桥时任务失败而不写损坏文件。Android 行为不变；iOS 未在 macOS/CI 编译，真机未验证。
41. `stage4-25`：iOS 加密 HLS 下载。新增 `HlsCryptoBridge` / `HlsCrypto` 桥与 Swift `NativeHlsCrypto`（CommonCrypto AES-128-CBC/PKCS7），`ContentView` 启动时注册；iOS `IosVideoDownloads.runHls` 按分段密钥/IV（显式 IV 或媒体序号）解密后写入目标文件，未注册桥时任务失败且不写损坏文件。iOS 未在 macOS/CI 编译，真机未验证。
42. `stage4-26`：D4 网络页状态与操作合并。新增共享 `NetworkPageState` / `NetworkPagePlatform`：网络源编辑与启停、地址归一化、连接检查、订阅列表/导入/加载/删除/启停、站点与 IPTV 健康状态、选中模式（源/订阅/站点/IPTV 统一键）、隐藏无效源/站点分组/隐藏非媒体文件、聚合菜单与分组、刷新生效；Android `AndroidNetworkPagePlatform` 和 iOS `IosNetworkPagePlatform` 只提供存储、HTTP 探测、健康检查和提示。`SubscriptionController` 增加外部仓库/加载器、按需初始加载、状态接入回调、批量停用和带回调的保存/重载；两侧 `NetworkPage`/`IosNetworkPage`、主壳顶栏与更多/添加菜单改用共享状态；共享 `SubscriptionController` 的选择键改为带前缀的统一格式。Android 行为保持；iOS 未在 macOS/CI 编译，真机未验证。
43. `stage4-27`：D1 应用壳基础状态共享（D1 仍在进行）。新增共享 `AppRouteStack`（导航栈的 open/pop/popTo/openOrReturn/remove/clearToMain）、`KeepPagesBelowTransition`、`ShellSearchState`（搜索浮层目标/类型/展开）、`AppPreferences`（主题、布局、自定义首页页签、Emby 首页源，沿用既有键名）和 `rememberThemeController`；Android MPlayerApp/MainShell 与 iOS IosApp/IosAppState 改用这些共享状态，删除两端的重复实现。D1 剩余：全局媒体库/播放队列/收藏/网络等状态的统一持有与应用根装配、平台能力接口。Android 行为保持（主题现在随偏好持久化）；iOS 未在 macOS/CI 编译，真机未验证。
44. `stage4-28`：D1 共享媒体库控制器。`MediaLibraryController` 与 `List<MediaEntry>.toMediaLibrary()` 移到 `commonMain`；平台只注入扫描器，Android `rememberMediaLibrary` 与 iOS `IosAppState` 共用加载/刷新/首帧延迟/过滤短音频状态；iOS `IosApp` 通过共享控制器异步加载并在首页/浏览页/媒体库页显示加载状态。Android 行为保持；iOS 未在 macOS/CI 编译，真机未验证。
45. `stage4-29`：D1 全局状态与根装配完成。新增共享 `AppCollectionsState`（收藏与歌单的统一操作，保留各自存储文件）、`AppHistoryState`（Android 单一历史库与 iOS 本地/播放流/VOD 三库的统一持有、录制和查询；iOS `LocalRecents` 并入）、`AppPlaybackState`（以共享 `PlayerController` 为唯一队列所有者，统一队列/当前曲目/`NowPlaying` 快照并把位置与听歌回调接入历史）和 `AppRootState`（偏好、导航栈、媒体库、收藏、历史、播放的根状态）；Android `MPlayerApp` 与 iOS `IosAppState` 均改为持有这套根状态。Android 删除直接监听 Media3 的重复历史记录逻辑，由共享控制器回调统一记录；`PlayerController` 的“有效收听”改为两端共用的墙钟统计（与安卓原行为一致，跳进度不计数）。新增共享 `SharedAppRouteHost` 封装根 `Box` + miuix-nav `NavDisplay`、通用转场与根浮层，Android/iOS 根页面只注入各自路由与浮层。Android 行为保持；iOS Kotlin/Swift 未在 macOS/CI 编译，真机未验证。
46. `stage4-d2-controller-metadata`：安卓控制器直读推进（下一步）。`PlayerItem` / `PlayerMedia` 增加 `networkMusic`、`cacheKey`、`mimeType`，`ControllerPlayer` 从原 MediaItem 保留这些信息（网络音乐缓存键、HLS MIME、网络歌曲标记），`Media3PlayerEngine` 在建 MediaItem 时重新应用，修复控制器接管队列后网络音乐缓存与 HLS 识别丢失的问题；`Media3PlayerEngine` 每次加载新条目时重置“关闭视频轨”（听视频）状态，`PlayerController` 增加 `videoTrackDisabled` 和当前曲目封面更新（`updateCurrentArtwork`），`ControllerPlayer` 从 ExoPlayer 的回调同步。安卓 `MPlayerApp` 的底部 `NowPlaying` 与 `AndroidDiscoverBarHost`（发现页/音乐页悬浮栏）改为直接读共享 `PlayerController`，不再监听 Media3 Player；音乐播放页与根状态的其他播放操作仍待迁移。Android 编译通过；真机未验证。
47. `stage4-d2-android-direct-service`：安卓删除 MediaController 适配层。`MPlayerApp` 的播放/入队/切歌/直播重试/Emby 进度/停止视频等操作改用 `AndroidPlayback.controller`（`PlayerController`），新增 Android `androidPlaybackItem` 把 URI 转成带缓存键/MIME/网络歌曲标记/视频提示的 `PlayerItem`；直播队列项携带 `LiveSession` 以便共享历史跳过直播；`AndroidPlayback` 增加会话 `Player` 与 `AndroidPlayerCommands`，`PlaybackService` 在创建会话时注册 `MediaSession`（不再依赖 MediaController 绑定），应用用 `startService` 启动服务，`Media3Commands` 的扩展命令改为直接调用服务命令；`PlayerConnection.kt`（MediaController 连接与 Media3 队列辅助）删除。播放页 `PlayerScreen` 仍读取同进程会话 `Player`（`ControllerPlayer`）的 Media3 状态与操作视频 Surface；共享控制器状态与队列是唯一来源。Android 编译通过；真机未验证。
48. `stage4-d2-player-controller-ui`：安卓播放页状态与操作迁到共享控制器。`PlayerScreen` / `PlayerContent` 增加 `PlayerController`：音乐页的播放/缓冲/进度/时长/倍速/播放模式/队列/当前曲目状态从控制器读取，播放/暂停、拖动、上一首/下一首、队列点击/移动/删除、倍速、播放模式、睡眠定时、投屏控制、收藏/下载/歌词/评论/画质菜单等操作直接作用于控制器；`readQueue(PlayerController)` 生成队列条目，`MusicPlayerScreen` 仍由共享组件渲染。视频页保持共享 `SharedVideoPlayerPage` 直读控制器，Media3 `Player`（会话 `ControllerPlayer`）只用于 Media3 Surface、轨道选择和流媒体信息/命令桥；Android 编译通过；真机未验证。
49. `followup-cleanup-tests-ios`：收尾清理、测试与 iOS 补齐。Android `PlayerScreen` 删除旧视频回退布局，删除仅剩回退用途的 `SleepTimer.kt`、`readQueue(Player)` 旧重载与 MediaSession 自定义命令/`onAddMediaItems` 兼容回调；`Media3Commands` 改为直接调用 `AndroidPlayback.commands` 的顶层函数，`CastSheet` 改用控制器；`AndroidVideoPlayerScreen` 的视频轨/比例/听视频状态改读控制器，Media3 `Player` 仅保留 Surface 与轨道选择桥。新增 `app/src/test` 共享核心单测（队列规则、历史三库/收听、收藏歌单、控制器队列与模式、Emby 缓存编解码），CI 增加 `:app:testDebugUnitTest`。iOS：`EmbyCacheCodec` + `IosBrowseDisk` 把 Emby/VOD 浏览缓存落到 Caches 磁盘；`IosProScreen` 使用共享微信赞赏二维码资源（`wechat_reward_qr.png`）；CI 增加 `xcodegen` + `xcodebuild` 构建 iOS app。Android 编译/单测通过；iOS 未在 macOS 编译，真机未验证。

50. `ios-parity-audit`：iOS 功能差异复核与补齐，清单见 `docs/ios-android-parity.md`。补齐 iOS 收藏页全部类别（文件夹、Discover、VOD 站点/标题、IPTV、远端目录/文件）、远端浏览收藏、收藏/首页长按管理、歌单详情导入（`PlaylistAddSheet` 移入 `commonMain`）、订阅源 AI 搜索帮助（`AiSearchHelpSheet` 移入 `commonMain`）、Emby 设为首页及多 Emby 源选择、iOS 设置里的音乐效果与默认音质、缓存清理、首页搜索分区、本地歌曲行内“下一首播放”等。Android 编译通过；iOS 未在 macOS 编译，真机未验证。

51. `ios-parity-audit-2`：继续补齐 iOS 剩余功能：共享 `AudioFileProbe`（本地 FLAC/WAV/AIFF/MP3 格式头与 ID3/Vorbis 标签、SQ/HQ/HR 判定）、iOS 媒体行音质徽标与完整歌曲信息、非搜索入口插件歌曲逐首音质切换、共享 `pinyinIndexLetter` 与 iOS 媒体库拼音索引、`PlayerSystem` 锁屏封面/专辑、共享 `ConfigHeaders` 与 iOS 订阅 headers/域名镜像、WebDAV 地址凭据与默认协议、视频列表续播与直播自动重连、音乐投屏重复模式、无扩展名 HLS 下载识别、iOS MusicFree 脚本 24h 缓存/离线回退与 Cookie/UA。Android 编译与单测通过；iOS 未在 macOS 编译，真机未验证。

说明：

- `jvmCommon` 目前只是 `androidMain` 的附加源码目录，**iOS 用不了**；以后 Windows 目标可以复用。iOS 要共用网络实现，还需把 OkHttp 改为接口注入并移到 `commonMain`。
- iOS 老用户如果保存过任意播放设置，片头片尾仍是已存的 `0`，未强制改写。

待真机确认：

- [ ] SMB / FTP 中带中文、空格、`#` 的文件，旧历史记录和收藏仍能对上
- [ ] WebDAV、OpenList、Emby、SMB、FTP 浏览和播放正常（含自签名证书）
- [ ] iOS 续播不会被片头跳过覆盖
- [ ] iOS 开关打开后片尾跳过正常，并按播放模式继续
- [ ] iOS WebDAV：中文、空格、`#` 目录能进入和播放，旧续播位置仍在；带根目录的来源正常
- [ ] 两端音乐搜索：音源与站点的结果、翻页、点播、下一首播放、队列里未解析歌曲的自动解析；iOS 的 type 3 之外各类站点
- [ ] 安卓音源：榜单、推荐歌单与标签、歌单/专辑/歌手歌曲、评论、导入歌单
- [ ] 两端订阅：添加、编辑、删除、批量删除、启停、合集导入、分组展开；升级后原有订阅仍在
- [ ] 两端 OpenList：目录密码、两步验证、播放正常
- [ ] 两端视频拖动进度条：设置里切换“拖动预览”后显示时间 / 缩略图；本地文件和普通 HTTP(S) 链接有缩略图，SMB/FTP 只显示时间；iOS 不崩溃

---

## 已定事项与前期进展

**决定：** 安卓改用共享播放控制器；iOS 加隐私空间（仅应用内隐藏，不加密）；Windows 暂不做，改动需便于以后接入。

**第一批已改（共享逻辑已编译并通过 12 个行为用例；Compose 与 iOS 原生部分未编译）：**

- 队列规则 `commonMain/player/QueueRules.kt`：安卓 `PlayerConnection` 与 `PlayerController` 共用“下一首播放”和“追加去重”。iOS 行为随安卓改变：已在队列的歌会移动而不是重复。
- iOS 隐私空间：媒体库长按或多选可隐藏文件和文件夹；首页或浏览页下拉，经 Face ID / 密码进入；进后台自动锁定；需开启 M Pro。隐藏规则在 `commonMain/library/PrivateHideStore.kt`，页面在 `commonMain/ui/pages/HiddenPrivatePage.kt`。

**iOS 隐私空间的边界：** 文件仍在原处，系统“文件”App 里看得到；网络来源和订阅站点暂不能隐藏；不支持新建私密子文件夹；设置里的“删除全部”不删隐藏文件，但会清掉它们的收藏和歌单记录。

**安卓控制器切换进度：** 前两步已接入并通过本地编译（2026-12-24），真机回归未做；界面仍直接调用 Media3 `Player`：

1. [x] 控制器补齐安卓行为：播放模式持久化、切换音质保持进度、随机顺序（另补了淡入淡出、定时、跳过）。
2. [x] 在 `PlaybackService` 内用控制器接管队列，通过 `ControllerPlayer` 适配层继续对外暴露 `Player`，界面暂不改。
3. [x] 界面逐页改为直接读控制器状态，删除 MediaController/PlayerConnection 适配层；服务以同一进程暴露 `PlayerController`、会话 `Player` 和直接服务命令，根状态、入队/播放操作、视频页、音乐页状态与操作、底部播放态和发现页悬浮栏都使用 `PlayerController`。`ControllerPlayer` 保留为 MediaSession 的 `Player` 及 Media3 Surface/轨道桥（不再作为界面状态来源）。

下面第 1–3 节是改动前的现状清单，其中 D6 的文件位置已变为 `shared/src/jvmCommon`。

---

## 0. 结论

1. **界面层已经共用了不少**：设置页、网络页、订阅远端目录、Emby/VOD/IPTV 浏览、音乐播放页、视频控制层、歌单/收藏/历史页、手势、DLNA 协议都在 `commonMain`。
2. **逻辑层分叉较大**：播放控制、应用状态与导航、MusicFree 插件引擎、网络源列目录、订阅管理各有两套。
3. **最大的一项是播放器**：`commonMain` 的 `PlayerController` 原来只有 iOS 在用；安卓已在 `PlaybackService` 内通过 `Media3PlayerEngine` 和 `ControllerPlayer` 适配层接入（2026-12-24，待真机验证），播放页和界面仍走 MediaController。
4. **Windows 的主要障碍**是大量功能代码还在 `app`（Android 模块）里。其中网络协议多为纯 JVM 代码，适合先抽到 Android 与 Windows 共用的 `jvmMain`。

| 源码集 | 文件数 | 行数 |
|---|---:|---:|
| `app`（Android 专有） | 123 | 31,788 |
| `shared/commonMain` | 196 | 36,079 |
| `shared/jvmCommon` | 20 | 2,899 |
| `shared/androidMain` | 6 | 241 |
| `shared/iosMain` | 39 | 7,894 |
| `iosApp/Sources`（Swift） | 10 | 1,740 |

（行数为本次更新时的统计。）

## 1. 重复实现清单

路径省略 `com/rosenii/player/`。`A`=`app`，`I`=`iosMain`，`C`=`commonMain`。括号内为整个文件行数，不代表全部重复。

| # | 模块 | Android | iOS | 已共用 | 合并方向（以安卓行为为准） |
|---|---|---|---|---|---|
| D1 | 应用壳、导航、全局状态 | `A/ui/MPlayerApp.kt`(3494)、`MainShell.kt`(623) | `I/IosApp.kt`(1177)、`IosAppState.kt`(416) | `Route`、`ShellHost`、底栏、搜索浮层 | 路由表和状态持有类移到 `C`，平台只提供能力接口 |
| D2 | 播放控制与队列 | `A/player/PlayerConnection.kt`(262)、`PlaybackService.kt`(804) | `I/IosPlayback.kt`(168) | `C/player/PlayerController`（仅 iOS 用） | 队列、播放模式、续播、跳过片头尾统一到控制器 |
| D3 | 播放页 | `A/ui/PlayerScreen.kt`(2782) | `I/IosPlayerScreens.kt`(1360) | 控制层、菜单、弹窗、音乐页 | 抽 `C/ui/PlayerScreen`，平台只给视频 Surface |
| D4 | 网络页状态与操作 | `A/ui/pages/NetworkPage.kt`(1012) | `I/IosNetworkScreens.kt`(235) | `SharedNetworkPage` | 页面状态移到 `C` |
| D5 | 订阅管理 | `A/network/SubscriptionStore.kt`、`VodConfig.kt` | `C` 的 `SubscriptionController`（仅 iOS 用） | 解析、编解码 | 两端统一走一个仓库 + 控制器 |
| D6 | WebDAV / OpenList / Emby 列目录 | `A/network/WebDavProvider.kt`、`OpenListProvider.kt`、`EmbyProvider.kt` | `I/IosNetwork.kt`(431)、`IosRemoteProvider.kt` | `WebDavListing`、`OpenListClient`、`EmbyClient` | Provider 移到 `C`，HTTP 用接口注入 |
| D7 | MusicFree 插件引擎 | `A/network/MusicPluginEngine.kt`(996) | `I/IosMusicFree.kt`(131) | `MusicFreeClient` / `Runtime` / `Bridge` | 安卓的榜单、歌单、评论等调用移到 `C`，平台只实现 JS 运行时 |
| D8 | 音乐网络搜索数据 | `A/ui/MusicNetworkSearch.kt`(270) | `I/IosMusicSearch.kt`(289) | `SharedMusicSearchResults` | 数据实现移到 `C` |
| D9 | 投屏本地中继 | `A/network/CastMediaServer.kt`(499) | `NativeCast.swift` 内的 HTTP 服务 | `Dlna.kt`、`CastPanel` | Range 与转发规则共用，仅 socket 分平台 |
| D10 | 网页嗅探 | `A/network/WebSniffer.kt` | `I/IosWebSniffer.kt` | `WebRules` | 保留两个 WebView 实现，判定与超时逻辑上移 |
| D11 | 封面取色 | `A/ui/MusicTrackInfo.kt` | `I/IosArtworkColors.kt` | 无 | 取色算法（`edgeColors`、`paletteOf`、`averageOf`）移到 `C`，纯重复，最易合并 |
| D12 | 歌词读取 | `A/ui/Lyrics.kt` | `I/IosLyrics.kt` | 解析器、内嵌歌词 | 文件读取抽接口，查找顺序与编码判断共用 |
| D13 | 设置读写与页面装配 | `A/ui/SharedPrefsGlue.kt`、`pages/SettingsPage.kt` | `I/IosSettings.kt`、`IosSettingsScreen.kt` | `SharedSettingsPage`、`KeyValueStore` | 设置模型和键名统一（iOS 有多个 `ios_` 前缀键，需迁移） |
| D14 | 媒体库模型与收藏适配 | `A/library/MediaLibrary.kt` | `I/library/MediaStorage.kt`、`IosCollections.kt` | 模型与各 Store | 扫描器保留分平台，对上层输出同一模型 |
| D15 | 投屏分派规则 | `A/network/CastDispatch.kt`、`ui/CastSheet.kt` | `I/IosCast.kt` | `DlnaClient` | “直连 / 中继 / 不支持”的判断移到 `C` |

**无需合并**（系统能力，只需统一接口）：SMB / FTP 协议实现（安卓 JVM 库，iOS 为 AMSMB2 和自写 FTP）、媒体扫描、凭据加密（Keystore / Keychain）、文件选择器、画中画、锁屏与通知控制。

## 2. iOS 未实现清单

优先级：P0 核心体验，P1 常用功能，P2 进阶功能。

### 播放
| 优先级 | 功能 | 安卓参考 |
|---|---|---|
| P1 | 弹幕（加载、显示、设置） | `player/Danmaku.kt`、`ui/DanmakuOverlay.kt` |
| P1 | 拖动进度预览图 | `ui/ScrubPreview.kt` |
| P1 | 副字幕（双字幕） | `ui/PlayerScreen.kt` |
| P1 | 网络音质切换与音质标识 | `ui/AudioQualityBadge.kt`、`network/NetMusicQuality.kt` |
| P1 | 音乐页：评论、歌手/专辑跳转、下载、投屏 | `ui/MusicCommentsSheet.kt`、`MusicCast.kt`（iOS 调用共享播放页时未传这些参数） |
| P1 | 视频分享菜单中的下载、复制链接 | `network/VideoDownloader.kt`（iOS 只有系统分享面板） |
| P2 | 音频输出设置：均衡器、响度、淡入淡出、焦点 | `ui/pages/AudioOutputScreen.kt`、`player/Audio*.kt` |
| P2 | USB 独占 | `player/UsbExclusive.kt`（iOS 系统限制，建议标记为不做） |
| P2 | 蓝牙输出选择 | `ui/AudioOutputs.kt`（iOS 可用系统路由按钮代替） |
| P2 | 画中画“回桌面自动进入” | iOS 仅手动 |

### 首页、发现、媒体库
| 优先级 | 功能 | 安卓参考 |
|---|---|---|
| P1 | 发现页：推荐、榜单、歌单、歌手库 | `ui/pages/DiscoverScreen.kt` 等 4 个页面 |
| P1 | 歌单导入 | `network/PlaylistImporter.kt`（iOS 无 `PlaylistImportService`） |
| P1 | 图像和写真、图片查看器 | `ui/pages/ImagesScreen.kt`、`ui/ImageViewer.kt` |
| P1 | Emby、图像页“设为应用首页” | iOS 的 `homeKinds` 缺这两项 |
| P1 | 自动获取歌曲封面与歌词 | `network/FetchedSongMeta.kt`、`NetSongMeta.kt` |
| P2 | 隐私空间（本轮已补应用内隐藏版） | `library/PrivateSpaceStore.kt`、`PrivateVault.kt` |

### 网络与订阅
| 优先级 | 功能 | 安卓参考 |
|---|---|---|
| P0 | 证书信任（自签名服务器） | `network/TlsTrust.kt` |
| P1 | 远端上传、新建文件夹 | `RemoteProvider.upload / createFolder` |
| P1 | 订阅源聚合搜索 | `ui/pages/SubscriptionSearch.kt` |
| P1 | 站点/直播健康检查（来源连接检查 iOS 已有） | `network/VodSiteCheck.kt` |
| P1 | 网络音乐缓存、缓存与下载管理页 | `NetworkMusicCache.kt`、`CacheDownloadsScreen.kt` |
| P2 | M3U8 广告过滤、本地代理 | `M3u8AdFilter.kt`、`LocalProxyServer.kt` |
| P2 | 自定义 DNS | `CustomDns.kt`、`ConfigDns.kt` |
| — | TVBox 蜘蛛 JAR（type 3） | 依赖 Android Dex，iOS / Windows 原生无法加载，建议明确不支持 |

### 系统与维护
| 优先级 | 功能 | 安卓参考 |
|---|---|---|
| P1 | 从其他应用“打开方式”播放 | `MainActivity`；iOS `project.yml` 无 `CFBundleDocumentTypes`，也无 `onOpenURL` |
| P1 | 调试日志、崩溃记录 | `AppLog.kt`、`CrashLog.kt`、`DebugScreen.kt` |
| P2 | 检查更新与更新日志弹窗 | `update/`（iOS 只能提示并跳转下载页） |

## 3. iOS 简易实现清单

| 优先级 | 功能 | iOS 现状 | 应对齐到 |
|---|---|---|---|
| P0 | 播放历史 | 本地用 `LocalRecents`，VOD 只记续播；网络播放不进历史 | 安卓 `PlaybackHistory` 全量记录 |
| P0 | 订阅页长按站点 | 打开订阅编辑 | 安卓的“管理”弹窗 |
| P1 | Emby 列目录 | 类型名写死中文（`IosNetwork.kt`） | 走字符串资源 |
| P1 | 设置说明文案 | `IosSettingsScreen.kt` 内中英二选一 | 走字符串资源，覆盖全部语言 |
| P1 | 音量菜单 | 固定 5 档 | 安卓的连续音量滑条 |
| P1 | “隐藏无效源” | 只隐藏本次检查失败的 | 持久化检查结果 |
| P1 | 投屏 | 单播扫描 /24；带请求头 HLS、SMB/FTP 不能投；锁屏中断；仅视频页 | 申请组播权限、复用中继规则、接入音乐页 |
| P1 | AirPlay | 仅 AVPlayer 可解码格式；无外挂字幕和队列 | 作为 iOS 附加能力保留 |
| P2 | 网页嗅探 | 注入脚本上报，不能拦截请求、不传 Cookie | 补 Cookie 传递 |
| P2 | 画中画 | 软件渲染，宽度上限 960，调色和缩放不生效 | 性能实测后决定 |
| P2 | VOD 缓存与收藏 | 浏览缓存仅内存；收藏无海报 | 磁盘缓存、海报 |
| P2 | M Pro 页 | 打赏码处是占位文字 | 显示实际二维码或改为 iOS 方案（注意上架规则） |

## 4. 目标架构

```
shared/
  commonMain/   模型、仓库、控制器、协议解析、全部 Compose 页面
  jvmCommon/    已建（暂挂在 androidMain）：Android + Windows 共用（OkHttp、FTP、SMB、下载、缓存、中继、代理）
  androidMain/  Media3、MediaStore、Keystore、WebView、QuickJS(Android)
  iosMain/      mpv 桥接、Photos/Files、Keychain、WKWebView、QuickJS-KT
  desktopMain/  新增：libmpv、文件扫描、DPAPI、WebView2
app/            只保留 Activity、Service、Manifest、系统集成
iosApp/         只保留 Swift 原生桥
desktopApp/     新增：窗口、托盘、快捷键、安装包
```

### 平台接口

| 接口 | 状态 | 说明 |
|---|---|---|
| `KeyValueStore`、`CredentialCipher`、`SourcePlatform`、`EmbyBackend`、`PlaylistStorage`、`MetaFiles`、`DlnaHttp` | 已有 | Windows 补实现 |
| `PlayerEngine`、`PlayerSystem` | 需扩展 | 补音频延迟、声道、调色、字幕样式、外挂/副字幕、解码方式、缓冲状态；用能力标记控制菜单显示 |
| `VideoSurface` | 新增 | 三端视频控件 |
| `JsRuntime` | 已有 `MusicFreeRuntime` | 安卓改为实现它 |
| `MediaScanner`、`FilePicker` | 新增 | 本地媒体 |
| `LanFileSystem` | 新增 | SMB / FTP 列目录与分段读取 |
| `Downloader`、`MediaCache` | 新增 | 下载与缓存 |
| `WebSnifferHost` | 新增 | 嗅探 |
| `PlatformCapabilities` | 扩展 `SettingsCapabilities` | 一处声明各端支持项，页面不再写平台分支 |

**引擎建议**：安卓继续用 Media3，iOS 和 Windows 用 mpv。只统一控制器和接口，不强行换播放内核。`MpvOptions`、`AudioDsp` 中可复用部分供两个 mpv 端共用。

## 5. 适配计划清单

规模：S（小）/ M（中）/ L（大），为相对工作量，不代表工期。按阶段顺序做，每阶段结束都应能发版。

### 阶段 0：打基础
- [x] (S) CI 通过 `migrate-5` 及之前的改动
- [x] (S，工作流已加，待首次运行) 每个 PR 跑 `:shared:compileAndroidMain`、`:shared:compileKotlinIosSimulatorArm64` 和 `:app` 编译
- [x] (M，`docs/android-regression.md`) 整理安卓行为回归清单（播放、队列、续播、五种来源、订阅、投屏）
- [x] (S) 更新 `IOS-PORT.md`
- 验收：CI 绿灯；有可勾选的回归表

### 阶段 1：低风险合并
- [x] (S，已编译) D11 封面取色移到 `commonMain`
- [x] (S，已编译) D12 歌词查找与解码
- [x] (M，已编译) D13 设置模型与键名统一，含旧键迁移
- [x] (S，已编译) D15 投屏分派规则
- [x] (M，已编译) iOS 硬编码文案改字符串资源
- 验收：安卓行为不变；iOS 升级后设置不丢

### 阶段 2：数据与网络层
- [x] (M) 新建 `jvmCommon` 源码集，迁入无 Android 依赖的网络代码（已编译；目前是 `androidMain` 的附加目录）
- [x] (M) D6 三个 Provider 合并（WebDAV、OpenList 走共享浏览器；Emby 两端共用 `EmbyClient`）
- [x] (M) D5 订阅仓库与控制器合并（`KeyValueSubscriptionRepository`、`SubscriptionManager`；选择模式、健康检查、提示仍分平台）
- [x] (L) D7 插件引擎合并（浏览类调用已移到 `MusicFreeCatalog`；两端 QuickJS 宿主决定不合并）
- [x] (M) D8 音乐搜索数据合并（已编译，待真机验证）
- [x] (M) 补 iOS P0：证书信任、网络播放历史（历史与证书信任已接，已编译，待真机验证；自签名服务器经本地中继播放）
- 验收：同一套单元测试覆盖解析与列目录；两端同一订阅结果一致

### 阶段 3：播放器
- [x] (M) 扩展 `PlayerEngine` 能力接口（已编译，待真机验证）
- [x] (L) 控制器补齐安卓行为（淡入淡出、随机、下一首播放、定时、跳过；已编译，待真机验证）
- [x] (L) D2 安卓改为 `PlaybackService` + `PlayerController` + `Media3PlayerEngine`（MediaSession 适配层已接管队列，界面未改；已编译，待真机回归）
- [x] (L) D3 播放页抽到 `commonMain`（共享 `SharedVideoPlayerPage` 已由两端视频页使用；平台保留 Surface 与专属槽）
- [x] (S，待编译验证) iOS 片头片尾开关与默认值对齐安卓
- [x] (M) iOS 补副字幕、音量滑条、音质切换（代码已完成，未在 macOS/CI 编译）
- 验收：安卓通知栏、耳机线控、后台播放、画中画回归通过
- 注意：此阶段回归风险最高，建议用开关保留旧实现一个版本

### 阶段 4：应用壳与功能补齐
- [x] (L) D1 应用壳与导航、全局状态合并（stage4-27～stage4-29：导航栈、搜索状态、主题布局与首页偏好、媒体库控制器、全局收藏/历史/播放队列状态与根装配）
- [x] (L) D4 网络页状态与操作合并（stage4-26）
- [x] (L) D14 媒体库模型与收藏适配合并（stage4-23）
- [x] (L) 发现页、歌手库、歌单导入上移到 `commonMain`（已由 stage4-12～4-18 完成并接入 iOS）
- [x] (M) 图像页与查看器上移；补“设为首页”（stage4-20）
- [x] (M) 聚合搜索、健康检查、上传/新建文件夹（已编译，iOS 未编译，待真机验证；SMB/FTP 上传仍不支持）
- [x] (L) 下载与缓存接口及 iOS 实现（stage4-21，iOS AES-128 HLS 经 Swift CommonCrypto 解密）
- [x] (M) 弹幕、拖动预览图（弹幕与拖动预览已共享并接通两端；缩略图仅本地文件和普通 HTTP(S) 链接；已编译，iOS 未编译，待真机验证）
- [x] (M) 打开方式、调试日志（已编译，iOS 未编译，待真机验证）
- [x] iOS 隐私空间（应用内隐藏，待编译和真机验证）
- [ ] (L, P2) 均衡器、自定义 DNS（iOS 决定暂不做，Android 保留；见“阶段 4 P2 决定与剩余”）
- 验收：第 2、3 节 P0/P1 全部关闭，P2 明确“做或不做”

### 阶段 5：Windows（暂缓）
- [ ] (M) 验证依赖的桌面支持：Miuix（含 glass、blur、nav）、QuickJS-KT、Compose Resources
- [ ] (S) `shared` 增加 `jvm("desktop")` 目标
- [ ] (S) 补 6 个 `expect`：`rememberAppIcon`、`rememberSettingsStore`、`decodeArtwork`、`decodeCardArtwork`、`sortByLocalizedName`、`nfkc`
- [ ] (L) libmpv 引擎与视频渲染嵌入（先做原型，风险最大）
- [ ] (M) 本地媒体扫描、文件选择、DPAPI 凭据
- [ ] (M) 嗅探（WebView2 或内置浏览器组件）
- [ ] (M) 键鼠操作、窗口缩放、全屏、媒体键
- [ ] (M) 安装包与 CI
- 验收：本地播放、五种来源、订阅、歌词可用

## 阶段 4 P2 决定与剩余

阶段 4 验收要求 P2 项明确“做或不做”。本轮决定：

- 均衡器、响度/淡入淡出/音频焦点、自定义 DNS：iOS 暂不做；Android 保留现有实现（`AudioOutputScreen`、`AudioDsp`、`CustomDns`）。iOS 播放内核 mpv 的音频滤镜与 NSURLSession 的按应用 DNS 解析尚未接入，强行上移只会形成空壳 UI，因此不在本轮铺开。
- M3U8 广告过滤、本地代理：iOS 暂不做；Android 保留。
- USB 独占：iOS 不做（系统限制）。
- 蓝牙输出选择：iOS 使用系统音频路由（控制中心）替代，不再做应用内列表。
- 画中画“回桌面自动进入”：iOS 仅手动按钮，暂不做自动进入。
- TVBox 蜘蛛 JAR（type 3）：iOS / Windows 明确不支持。
- 检查更新：iOS 不内置下载安装，继续由系统/发布页更新。
- 网页嗅探：维持 iOS 现有实现（WKWebView 注入脚本报告请求），拦截请求与传 Cookie 暂不做。
- iOS M Pro 页：使用共享的微信赞赏二维码图片（`shared/src/commonMain/composeResources/drawable/wechat_reward_qr.png`）；iOS 浏览缓存已落盘（Caches/emby_pages），旧“仅内存/占位码”说明不再适用。

阶段 4 清单项已全部完成：D1（应用壳/导航/全局状态）由 stage4-27～stage4-29 合并，D4（网络页状态与操作）由 stage4-26 完成，D14（媒体库模型与收藏适配）由 stage4-23 完成。D1 将路由栈、搜索状态、主题/布局/自定义首页偏好、媒体库控制器、收藏/歌单、播放历史与全局播放队列状态移到 commonMain，并共用根导航装配（`AppRootState` / `SharedAppRouteHost`）；平台仍保留各自的页面和系统能力。iOS 侧改动未在 macOS/CI 编译，需真机回归。

## 6. 风险与待定事项

| 事项 | 说明 |
|---|---|
| 安卓播放器重构 | 影响面最大，需先有阶段 0 的回归表 |
| Windows 视频嵌入 | Compose Desktop 与原生渲染叠加玻璃控件可能受限，先做原型再排期 |
| Miuix 桌面产物 | `publish-miuix-main.sh` 在 macOS 分支只发布 iOS；Windows/Linux 走 `publishToMavenLocal`，是否包含桌面目标需实测 |
| TVBox JAR | 建议 iOS / Windows 不支持，并在界面提示 |
| iOS 分发 | 当前产出未签名 IPA；组播权限、App Store 审核会影响投屏、打赏解锁等设计 |

**仍待决定：** USB 独占和蜘蛛 JAR 在 iOS / Windows 是否放弃。

## 阶段 4 回归修复（2026-12-24）

- 视频播放页菜单恢复安卓基线：移除从音乐页带入的倍速、歌曲信息、睡眠定时、听视频、队列、循环等重复入口；主/副字幕开关与字幕样式、主/副字幕轨道重新常显。
- 恢复安卓视频页的玻璃采样：Video 页重新在播放场景内建立 layerBackdrop，SurfaceView 下继续用 `#3A3A3C` 实色底垫，菜单/弹窗/按钮恢复原采样。
- `Media3PlayerEngine` 重新上报 `onVideoInfo`（分辨率、编码、Dolby Vision / Atmos），恢复标题下的视频徽章。
