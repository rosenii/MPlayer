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
