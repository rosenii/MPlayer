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
- [ ] 默认版和 mpv 版：音质角标、歌曲信息（M2 重点：MP3 大封面不误标 HQ、AAC / ALAC 的 m4a、APE / DSD、在线歌曲）
- [ ] iOS：歌曲信息里的音质、码率，在线歌曲和本地歌曲各看一次
- [ ] 两端：歌词（同名 .lrc、内嵌、插件）、封面与背景取色、歌词偏移切歌归零、获取封面和歌词（自动 / 菜单）
- [ ] iOS：只有 .srt / .vtt 的本地歌曲能显示歌词
- [ ] iOS：发现页浮动条显示当前歌词行，切歌和暂停时正常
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
- [ ] M4 收藏与下载
  - 统一“当前歌曲能否收藏 / 下载、当前状态”的判断
  - 下载器定义接口，安卓 `SongDownloader`、iOS `IosSongDownloader` 实现
- [ ] M5 更多菜单：音质切换、评论、歌手 / 专辑跳转、睡眠定时
- [ ] M6 音乐页状态组装
  - commonMain 提供音乐页状态与操作，两端只注入平台能力
  - `PlayerScreen.kt` 删掉音乐页用不到的 Media3 代码；先确认视频分支是否仍可达
  - 完成后勾掉“PlayerScreen 音乐页只读 PlayerController”

每步完成标准：两端编译通过、旧实现已删、该功能在两端各测一遍。

## 阶段 3：去掉 mpv 版的 Media3（M6 之后）

- [ ] PlayerScreen 音乐页只读 PlayerController（播放控制、队列、投放、音质已完成，其余在 M2、M6）
- [ ] MPlayerApp 不再引用 Media3 类型
- [ ] PlaybackService 拆成公共部分和 nompv / mpv 两份
- [ ] mpv 版用系统 MediaSession 和通知
- [ ] 字幕叠加层、ControllerPlayer、DataSource、音效处理器移到 src/nompv
- [ ] shared/androidMain 里的 Media3PlayerEngine、AudioTweakProcessor 移出公共模块
- [ ] Media3 依赖只给默认版；mpv 的 CI 任务去掉 FFmpeg 解码器构建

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
