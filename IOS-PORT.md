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
3. 发布时推送与 Android versionName 匹配的 v 标签，或手动填写对应标签（如 v1.3.3）。配置 KEYSTORE_BASE64、KEYSTORE_PASSWORD、KEY_ALIAS、KEY_PASSWORD。两端都成功后才统一发布四种 APK、未签名 IPA 和可用的 R8 映射文件。已有标签必须指向所构建的提交。若失败，请提供同一次运行中对应任务的日志，勿上传签名材料。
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
