# iOS / Android 功能差异清单

日期：2026-12-26　基准：Android　目标：iOS 对齐，逻辑优先放在 `shared/commonMain`

> 结论以当前源码为准。Android 已在本机编译并通过共享核心单测；本机没有 macOS、Xcode 或 Apple 的 Kotlin/Native 工具链，
> 因此 iOS Kotlin/Swift **未在本地编译或真机运行**，iOS 侧改动仍需在 macOS/CI 上构建并做真机回归。

## 本轮已补齐

| 功能 | Android 参考 | iOS 处理 | 共用方式 |
|---|---|---|---|
| 收藏页全部类别：文件夹、Discover 歌单/歌手、VOD 站点/标题、IPTV 列表、远端目录/文件 | `FavoritesScreen.kt`、`MPlayerApp.kt` 的 `openFavorite` | 开放文件夹页签和音乐子页签；收藏项统一走 `IosApp.openFavorite` | 收藏页、弹窗和模型都在 `commonMain` |
| 远端浏览收藏、远端文件夹/文件收藏的打开与重播 | `RemoteBrowserScreen.kt`、`MPlayerApp.kt` | `IosRemoteBrowserScreen` 接入共享收藏参数；`iosRemoteFavoriteTrack` 重新解析链接 | 共享 `RemoteBrowserPage`，iOS 只补解析适配 |
| 收藏页长按管理（本地文件/文件夹可移入隐私空间） | `MPlayerApp.kt`、`FavoritesScreen.kt` | iOS 收藏页和首页收藏都使用共享 `ManageDialog`；只对本地文件/文件夹显示隐私开关 | 共享 `FavoritesScreen` 增加 `canSetPrivate` 能力位 |
| 歌单详情“导入”歌曲（本地 / 收藏 / 音乐源搜索） | `PlaylistAddSheet.kt`、`PlaylistDetailHost.kt` | iOS 歌单详情接入同一导入面板；写入时把本地 URI 转回 iOS 的文件名标识 | `PlaylistAddSheet` 移到 `commonMain`，搜索走共享 `MusicCatalog` |
| 订阅源页 AI 搜索帮助（复制提示词） | `AiSearchHelpSheet.kt`、`MainShell.kt` | iOS 网络页顶栏增加帮助按钮并接入同一弹层 | 面板移到 `commonMain`，剪贴板/提示由平台注入 |
| Emby 设为应用首页，以及多 Emby 源时指定首页源 | `MPlayerApp.kt` 的 `toggleEmbyHome` / `pickAppHome` | iOS Emby 页接入“更多 → 设为/取消首页”；首页按 `home_emby_source` 选取，无 Emby 源时提示 | 偏好键和 `AppPreferences` 共用 |
| 音乐效果（流动光背景、歌词模糊、迷你歌词）与网络音乐默认音质设置 | `SettingsUi.kt` | iOS 能力位改为支持，显示同一设置行 | 共享 `SharedSettingsPage` 与 `MusicPlayerScreen` |
| 网络音乐缓存清理与数量显示 | `SettingsPage.kt` | iOS 设置页接入 `IosMusicCache.songCount/clearAll` | 共享设置行与 `MusicCache` 接口 |
| 首页搜索（最近播放 / 收藏 / 最近添加分区） | `MainShell.kt`、`HomeSearchResults` | iOS 默认首页搜索改用共享 `HomeSearchResults` | 共享 `HomePage.kt` 的搜索实现 |
| 媒体行内“下一首播放” | `LocalPlayNext` | iOS 根组合提供 `LocalPlayNext`，共享列表行显示“+” | 共享 `MediaRow.kt` |
| 订阅多选“全部停用” | `SelectionActionBar` | 共享 `NetworkSelectionActions` 增加订阅“全部停用”动作，iOS 自动获得 | `NetworkSelection.kt` |
| 歌单页显示已收藏的 Discover 歌单/榜单/专辑 | `PlaylistsScreen` | iOS 传入 `favoriteSheets` 并复用统一收藏打开逻辑 | 共享 `PlaylistsScreen` |
| 媒体页/图片页“设为首页”状态与 M Pro 提示 | `MPlayerApp.kt` 的 `toggleHomePage` | iOS 改用 `activeHome == kind` 显示状态，并补 Pro 锁定/设置成功提示 | 共享 `AppPreferences` 与统一回调 |
| Pro 功能列表与音乐投屏门禁 | `ProScreen.kt`、`PlayerScreen.kt` | iOS Pro 页补歌词模糊/字幕样式/音乐投屏条目，音乐投屏按 Pro 拦截 | 共享字符串资源与能力说明 |
| iOS 视频下载携带请求头 | `VideoDownloader.kt` | 扩展 `VideoDownloads.start` 携带 `headers`；iOS 直链/HLS 下载发送 Referer/UA/认证头 | 共享 `VideoDownloads` 接口，平台各自实现 |
| iOS 播放失败写入调试日志 | `PlayerController` | 共享控制器在解析失败/引擎报错时写 `AppLog`，iOS 调试页不再为空 | 共享 `AppLog` 与控制器 |
| 默认网络音质真正用于首次解析与缓存键 | `NetMusicQuality.kt` | 共享 `SettingsKeys.qualityAt/qualityFallbackOrder`，iOS 搜索/发现/收藏歌曲均按该音质取流和缓存 | 共享音质回退规则 |
| 视频播放列表/下一首切换续播与直播断流重试 | `MPlayerApp.kt` 的 `resumeStartFor` / `liveRetrying` | 共享控制器新增 `startPositionFor`；iOS 接入本地/VOD/流历史续播，并重连直播源 | `PlayerController` 回调与 iOS `LaunchedEffect` |
| 订阅源级全局 headers 与 `rules` 域名镜像 | `ConfigNetwork.kt`、`PlayHeaders.kt` | 新增共享 `ConfigHeaders`，iOS 的 `iosHttp` / `IosPlayHeaders` 使用全局 headers 与镜像规则 | `ConfigHeaders` + `WebRules` |
| WebDAV 地址内凭据与默认协议 | `WebDavProvider.kt` | iOS 保存/加载来源时把 `user:pass@` 拆到凭据字段，空协议 WebDAV 默认改为 http | iOS `IosNetworkStore` |
| iOS 锁屏专辑名与歌曲信息里的歌手/专辑链接 | `PlayerScreen.kt`、`PlayerDialogs.kt` | `PlayerSystem.publishNowPlaying` 增加专辑；iOS 信息面板接入 `MusicCatalog.albumSheet` 和歌手链接 | 共享 `PlayerInfo` / `PlayerSystem` |
| 无扩展名 HLS 下载识别、音乐投屏重复模式、队列“下一首”状态、队列封面 | `VideoDownloader.kt`、`PlayerScreen.kt` | iOS 下载按响应 MIME 识别 mpegurl；投屏结束按播放模式处理；`hasNext` 与队列封面共用控制器数据 | 共享接口与控制器 |
| 本地音频音质徽标与完整歌曲信息 | `AudioQualityBadge.kt`、`PlayerScreen.kt` | 新增共享 `AudioFileProbe` 读取 FLAC/WAV/AIFF/MP3 格式头与 ID3/Vorbis 文本标签；iOS 媒体行显示 SQ/HQ/HR，歌曲信息补位深/码率/音质/专辑艺人/日期/作词/作曲/流派 | 共享 `AudioFileProbe`、`AudioProbeInfo`，iOS 只提供文件随机读 |
| 非搜索入口插件歌曲逐首切换音质 | `PlayerScreen.kt` 的音质菜单 | iOS `pluginTrack` 为 Discover、歌单、收藏等入口的插件歌曲统一挂载 `resolveQuality`，并复用缓存/封面/歌词/评论 | 共享 `PlayerController.replaceCurrent` 与 `MusicCatalog` |
| 中文拼音 A–Z 索引 | `AlphabetIndexBar.kt`（Android ICU） | 新增共享 `pinyinIndexLetter`：内嵌精简 CJK 首字母表，iOS 媒体库传入 `LibraryScreenCore.letterOf` | 共享 `PinyinIndex.kt`，Android 保持 ICU |
| iOS 锁屏/控制中心封面 | Media3 媒体通知封面 | `PlayerSystem.publishNowPlaying` 增加封面地址/本地路径；iOS 从内嵌图或网络封面生成 `MPMediaItemArtwork` 并缓存 | 共享 `PlayerSystem` 接口，iOS `IosPlayerSystem` 实现 |
| MusicFree 脚本缓存、Cookie、默认 UA、导入超时 | `MusicPluginEngine.kt` | iOS 插件脚本缓存 24 小时并离线回退；插件请求共享 Cookie/Credential 存储、默认 Chrome UA，`importMusicSheet` 超时 60 秒 | 共享 `MusicFreeClient` 增加脚本加载接口，iOS 提供缓存 |

## 已核对为对齐（或同一实现）

| 模块 | 核对内容 |
|---|---|
| 应用壳与导航 | `AppRootState`、`AppRouteStack`、`ShellHost`、底栏/搜索浮层、首页与媒体页排序/视图、自定义首页、下拉进隐私空间、主题/语言 |
| 本地媒体 | 导入、扫描、文件夹、收藏/歌单/历史、重命名/删除、短音频过滤、图片/Photos、隐私空间应用内隐藏 |
| 播放内核与控制 | `PlayerController` 队列/播放模式/睡眠定时/续播/跳过片头片尾、mpv 能力位、字幕双轨/样式/延迟、音轨/声道/延迟、画面比例/手势/画质调色、弹幕、拖动预览、投屏/画中画、视频分享/下载、只听模式 |
| 音乐播放 | 共享 `MusicPlayerScreen`、歌词（文件/内嵌/在线）、封面取色与自动获取、歌词偏移、评论、歌曲信息、音质切换、下载、缓存、音乐投屏、队列 |
| 网络与订阅 | WebDAV/OpenList/SMB/FTP/Emby、证书信任、订阅解析/编辑/批量停用/健康检查、站点/IPTV 浏览与聚合首页、远端上传/新建文件夹、Emby/VOD/IPTV 详情与继续观看 |
| 发现与音源 | 推荐/榜单/歌单/歌手/专辑、Discover 收藏、绑定音乐站点、音乐源与站点搜索、歌单 URL 导入 |
| 系统能力 | 打开方式（单文件/链接）、调试日志与崩溃记录、证书固定、Keychain、DLNA/AirPlay、媒体通知/锁屏控制、后台音频 |

## 平台能力差异：不强行补齐

这些是系统限制或既有产品决定，iOS 用系统能力或隐藏入口处理：

- Android 专属：Media3 解码器/渲染器设置、SurfaceTexture、均衡器/响度/音频焦点、USB 独占、自定义 DNS、M3U8 广告过滤/本地代理、TVBox 蜘蛛 JAR、应用内自更新
- iOS 系统限制：自动进入画中画、Photos 资源重命名、没有分组播权限时 DLNA 只能单播扫描、WKWebView 嗅探不能拦截请求/传 Cookie、锁屏后投屏中继暂停
- iOS 隐私空间按应用内隐藏实现（不搬移文件、不支持隐藏网络来源）；AirPlay 依赖 AVPlayer 格式，外挂字幕/队列/调色不生效

## 仍待后续处理（不阻塞本轮）

### P1 / P2

1. **iOS 隐私空间管理简化**：目前是共享 `HiddenPrivatePage` 的扁平隐藏列表（打开/恢复），Android 的 `PrivateSpaceScreen` 支持导入、新建/重命名文件夹、多选、排序/视图、收藏和进入隐藏目录；iOS 也还不能隐藏网络来源/订阅条目。
2. **订阅源级 HLS 广告过滤**：顶层 headers、站点 raw 内嵌 headers 和 `rules` 域名镜像已接入；Android 还会按 `rules.regex` 裁剪 HLS 播放列表中的广告分段，iOS 尚未在 mpv/AirPlay 路径实现。
3. **WebDAV Digest 认证（已接入，待 macOS 编译与真机验证）**：方案选择和 Digest 计算移到 `commonMain/network/HttpAuth.kt`，Android `SourceAuth` 与 iOS 共用。iOS 的浏览、上传、下载走 `iosHttp` 应答质询；播放时把账号写进交给 mpv 的地址（历史与续播键不变）。限制：FFmpeg 只支持 MD5 类 Digest；自签名证书中继不支持 Digest 播放；冷启动后直接从历史播放，需先浏览一次该来源。iOS 在明文 http 上不再预发 Basic（同 Android）。
4. **iOS 远端 SMB/FTP/认证 WebDAV 图片**：WebDAV/OpenList 的 HTTP 图片已接入；SMB/FTP 与需要认证的图片尚未接入 `IosMediaImageLoader`。
5. **iOS 插件重定向与 FTPS**：MusicFree 脚本缓存、Cookie、默认 UA 已对齐，但插件 HTTP 的 `maxRedirects: 0` / `follow=false` 尚未在 iOS 的 NSURLSession 路径实现；FTP 的显式 AUTH TLS (`ftpes://`) 未实现。
6. **更多无损格式位深解析（大部分已接入）**：FLAC/WAV/AIFF/ALAC(MP4)/APE/DSF 已读取位深与采样率；DFF/WavPack/TTA 仍只按扩展名判为 SQ。判定规则同 Android（24bit 且 96kHz 及以上为 Hi-Res）。
7. **iOS 自动画中画与“分享网址打开”**：iOS 只能手动进入画中画；没有 Share Extension / URL 文档类型，无法从浏览器分享链接给 MPlayer，多文件“打开方式”也只处理第一个。

### P2 / P3

8. **iOS 状态栏图标颜色**：深色播放页尚未像 Android 一样切换状态栏图标颜色。
9. **iOS 应用内语言切换即时生效与本地化权限文案**：iOS 仍写入 `AppleLanguages` 下次启动生效，系统权限提示只有英文。

## 验证

- Android：`:shared:compileAndroidMain`、`:app:compileDebugKotlin`、`:app:testDebugUnitTest`、`python3 scripts/check-shared.py`。
- iOS：需要在 macOS 上执行 `xcodegen generate` 后 `xcodebuild` 模拟器构建；重点回归收藏页各页签、远端收藏、歌单导入、AI 帮助、Emby 首页源、设置里的音乐效果/默认音质、视频列表续播与直播重连。
