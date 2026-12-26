# mpv 跨平台计划清单

目标：mpv 版做到 iOS、安卓、以后的 Windows 共用；安卓同时发布 Media3 版和 mpv 版。
标记：[x] 代码已写（是否编译、真机验证见“待验证”） [ ] 未做

## 路线

先把安卓和 iOS 重复的“胶水层”（把控制器数据交给共享界面、处理投放 / 歌词 / 收藏 / 下载的代码）逐块移到
`shared/commonMain`，再拆掉 mpv 版的 Media3。原因：界面和控制器已经共用，剩下的重复主要在
`PlayerScreen.kt` 与 `IosPlayerScreens.kt`；合并后改一处两端生效，拆 Media3 时要动的安卓代码也更少。

规则：
- 每步只移一块，两端同时接入，删掉旧实现，不保留两套。
- 参照 iOS 只读 `PlayerController` 的写法；系统 API（libmpv 绑定、画面、通知 / 锁屏、后台、音频设备）留在各平台，用接口注入。
- 默认版（Media3）行为不能退化。
- 上一步 CI 通过后再开始下一步。

## 分层

| 层 | 内容 |
|---|---|
| shared/commonMain（三端） | 队列、播放控制、投放会话、mpv 参数和事件、音效、字幕、缓存规则、共享界面与页面状态 |
| shared/jvmCommon（安卓 + Windows） | SMB/FTP/认证源本机代理、网络源、磁盘缓存 |
| androidMain / iosMain / desktopMain | libmpv 绑定、画面、系统媒体控制、音频设备、后台保活 |

## 待验证（先做）

- [ ] CI 三个任务全部通过（Android APK、Android mpv APK、iOS IPA）
- [ ] libmpv 最新 release 编译、链接通过（mbedTLS / curl 的 PIC 补丁）
- [ ] mpv 版：网络视频播放（请求头、HTTPS 证书）、均衡器 / 混响 / 压缩器
- [ ] mpv 版：通知栏标题和封面随歌曲切换
- [ ] mpv 版：SMB / FTP / WebDAV / Emby 图片的缩略图和大图
- [ ] mpv 版：通知栏 / 锁屏 / 耳机按键（播放、暂停、上下首、拖进度、划掉通知）、后台连续切歌、暂停超过 10 分钟后从通知恢复
- [ ] 默认版和 mpv 版：音质角标、歌曲信息（M2 重点：MP3 大封面不误标 HQ、AAC / ALAC 的 m4a、APE / DSD、在线歌曲）
- [ ] iOS：歌曲信息里的音质、码率，在线歌曲和本地歌曲各看一次
- [ ] 两端：歌词（同名 .lrc、内嵌、插件）、封面与背景取色、歌词偏移切歌归零、获取封面和歌词（自动 / 菜单）
- [ ] iOS：只有 .srt / .vtt 的本地歌曲能显示歌词
- [ ] iOS：发现页浮动条显示当前歌词行，切歌和暂停时正常
- [ ] 两端：收藏 / 取消收藏（本地、站点歌曲）、下载中 / 已下载状态、下载失败后重试、加入歌单
- [ ] 两端：音质切换（成功 / 失败）、睡眠定时（预设 / 自定义 / 取消 / 到时按钮收起）、评论、点歌手名和歌曲信息里的歌手 / 专辑
- [ ] 两端：队列点击 / 拖动排序 / 删除、播放模式切换
- [ ] 两端：投放中切歌、单曲循环、队列放完、停止投放后续播

## 已完成

### 阶段 1：mpv 版播放全部走 mpv
- [x] 去掉回退 ExoPlayer 的路由
- [x] SMB / FTP / 认证 HTTP 经本机代理
- [x] 视频画面、“仅听声音”移进各版本的 VideoBackend

### 阶段 2：公共层
- [x] 本机代理移到 shared/jvmCommon，去掉 android.net.Uri
- [x] 均衡器、混响（近似）、压缩器、ReplayGain 写进 commonMain
- [x] 滤镜可用性确认（依据上游构建脚本，未对二进制实测）：安卓上游原版一个都没有；iOS MPVKit 1.1.1 只有 equalizer、volume
- [x] 安卓 mpv 版补回均衡器 / 混响 / 压缩器：`scripts/publish-libmpv.sh` 自编译，跟随上游最新 release
- [x] iOS 设置页接入音效和 ReplayGain
- [x] 网络音乐缓存和离线重播（安卓 mpv 版）；iOS 沿用 IosMusicCache
- [x] NetworkMusicCache 去掉 Media3 引用，SimpleCache 移到 src/nompv
- [x] 输出采样率、指定输出设备、关闭音频焦点（安卓 mpv 版，需真机验证）
- [x] USB 独占：mpv 版隐藏入口（现有实现依赖 Media3）
- [x] 本地歌曲内嵌封面、标签读取；通知刷新

## 合并胶水层（当前阶段，按顺序）

- [x] M1 投放与队列：`MusicCastSession`、`playFromQueue`
- [x] M2 音质与歌曲信息（代码已写；待 CI 与两端真机验证）
  - 判定和文件头解析并到 commonMain 的 `AudioFileProbe`，安卓角标缓存升到 v5
  - `PlayerItem` 增加专辑艺人、发行日期、作词、作曲、流派；两个引擎经 `onSongTags` 填写（`SongTags.kt`）
  - 歌曲信息不再读 `player.mediaMetadata`（原阶段 3 第一项剩余部分）
- [x] M3 歌词与封面（代码已写；待 CI 与两端真机验证）
  - commonMain：歌词会话缓存 `rememberSongLyrics`、偏移状态 `rememberLyricsOffset`、封面取色 `trackInfoOf`
  - “获取封面和歌词”并到 `SongMetaRequests` + `rememberSongMetaFetch`（自动查找、菜单、提示）
  - iOS 的封面和歌词加载移到 `IosSongArt.kt`，删除 `IosArtworkColors.kt`
  - iOS 发现页浮动条接入歌词，与播放页共用 `rememberIosLyrics`
  - 读文件、插件调用、磁盘缓存仍在各平台
- [x] M4 收藏与下载（代码已写；待 CI 与两端真机验证）
  - commonMain：收藏 / 下载按钮状态 `songButtons`，下载状态与流程 `SongDownloads`，接口 `SongSaver`，地址规则 `downloadableAddress`
  - 安卓 `SongDownloader`、iOS `IosSongDownloader` 只负责抓取和写入本地音乐
  - 待定：下载范围两端不同（iOS 任意 http 音频，安卓仅音乐源 / 站点搜索歌曲；安卓下载器不带请求头和证书设置）
- [x] M5 更多菜单（代码已写；待 CI 与两端真机验证）
  - commonMain：音质切换 `QualitySwitcher`、睡眠定时 `rememberSleepTimer`、歌手页规则 `songPages`
  - 评论面板原本已共享（`MusicCommentsSheet`），取数仍由各平台注入
- [x] M6 音乐页状态组装（代码已写；待 CI 与两端真机验证）
  - commonMain：`MusicPageState`（播放 / 缓冲 / 进度 / 时长 / 播放模式状态，播放、拖动、切歌、队列操作，含投放分流）
  - 安卓 `PlayerContent` 改为只做音乐页，直接读 `PlayerController`，删掉不可达的视频代码和 250ms 轮询
  - 两端行为统一：投放时不显示本机缓冲、时长优先用设备的、拖动只控制投放设备
  - 菜单、弹窗、音量、封面歌词加载仍由各平台组装

每步完成标准：两端编译通过、旧实现已删、该功能在两端各测一遍。

## 阶段 3：去掉 mpv 版的 Media3（M6 之后）

- [x] PlayerScreen 音乐页只读 PlayerController（待 CI 验证）
- [x] MPlayerApp 不再引用 Media3 类型（待 CI 与真机验证）
- [x] PlaybackService 拆成公共部分和 nompv / mpv 两份（待 CI 与真机验证）
  - [x] 公共部分抽到 `PlaybackCore`（控制器设置、失败跳歌、续队列、封面与标签；待 CI 与真机验证）
  - [x] 两份服务：`src/nompv`（Media3）与 `src/mpv`（框架 `Service`）；mpv 版不再创建 ExoPlayer
- [x] mpv 版用系统 MediaSession 和通知（代码已写；待 CI 与真机验证）
  - [x] `src/mpv` 的 `SystemMediaControls`（仅用 Android 框架）
  - [x] mpv 版服务接线（前台服务、封面位图、进度刷新），替换 Media3 会话；隐藏系统均衡器入口（mpv 无可挂接的音频会话）
- [x] 字幕叠加层、ControllerPlayer、DataSource、音效处理器移到 src/nompv（代码已写；待 CI 与真机验证）
  - 同时移走字幕轨选择器、USB 独占及其页面、播放失败日志、会话播放器引用；删除无人使用的 `FadingPlayer`
  - 网络图片读取分两份：默认版用 Media3 DataSource，mpv 版经 `MpvStreamProxy`
  - `app/src/main` 已不再 import Media3
- [x] shared/androidMain 里的 Media3PlayerEngine、AudioTweakProcessor 移出公共模块（移到 app/src/nompv，shared 不再依赖 Media3；待 CI 验证）
- [x] Media3 依赖只给默认版；mpv 的 CI 任务去掉 FFmpeg 解码器构建（代码已写；待 CI 验证）
  - 显式声明 `androidx.core`（原先间接引入）；mpv 版的开源许可页不再列 Media3

## 待定

- [ ] iOS 补回混响 / 压缩器（需自编译 MPVKit）
- [ ] mpv 版读取 WebDAV / SMB 等网络文件的内嵌封面、视频缩略图

## 阶段 4：Windows

- [ ] shared 增加 desktop 目标
- [ ] libmpv 绑定和画面
- [ ] 系统媒体控制、打包

## 每步验证

    ./gradlew :app:testDebugUnitTest
    ./gradlew :app:assembleDebug
    ./gradlew :app:assembleDebug -Pmpv
    iOS 工程编译（改到 commonMain 或 iosMain 时）
