# mpv 跨平台计划清单

目标：mpv 版做到 iOS、安卓、以后的 Windows 共用；安卓同时发布 Media3 版和 mpv 版。
标记：[x] 代码已写（尚未在 Android Studio / CI 编译验证） [ ] 未做

## 分层

| 层 | 内容 |
|---|---|
| shared/commonMain（三端） | 队列、播放控制、mpv 参数和事件、音效、字幕、缓存规则 |
| shared/jvmCommon（安卓 + Windows） | SMB/FTP/认证源本机代理、网络源、磁盘缓存 |
| androidMain / iosMain / desktopMain | libmpv 绑定、画面、系统媒体控制、音频设备、后台保活 |

## 阶段 1：mpv 版播放全部走 mpv
- [x] 去掉回退 ExoPlayer 的路由
- [x] SMB / FTP / 认证 HTTP 经本机代理
- [x] 视频画面、“仅听声音”移进各版本的 VideoBackend

## 阶段 2：公共层
- [x] 本机代理移到 shared/jvmCommon，去掉 android.net.Uri
- [x] 均衡器、混响（近似）、压缩器、ReplayGain 写进 commonMain
- [ ] 确认安卓 / iOS 的 libmpv 构建带 equalizer、aecho、acompressor、volume 滤镜
- [x] iOS 设置页接入音效和 ReplayGain
- [x] 网络音乐缓存（代理边下边存）和离线重播：安卓 mpv 版；只缓存从头完整下载的歌曲
- [x] NetworkMusicCache 去掉 Media3 引用，SimpleCache 移到 src/nompv
- [x] iOS 缓存：沿用原有 IosMusicCache，不接 MpvFileCache
- [ ] 输出采样率、指定输出设备、关闭音频焦点
- [ ] USB 独占（先验证 mpv 能否做到）
- [ ] 本地歌曲内嵌封面、标签读取

## 阶段 3：去掉 mpv 版的 Media3
- [ ] PlayerScreen 音乐页只读 PlayerController
- [ ] MPlayerApp 不再引用 Media3 类型
- [ ] PlaybackService 拆成公共部分和 nompv / mpv 两份
- [ ] mpv 版用系统 MediaSession 和通知
- [ ] 字幕叠加层、ControllerPlayer、DataSource、音效处理器移到 src/nompv
- [ ] shared/androidMain 里的 Media3PlayerEngine、AudioTweakProcessor 移出公共模块
- [ ] Media3 依赖只给默认版；mpv 的 CI 任务去掉 FFmpeg 解码器构建

## 阶段 4：Windows
- [ ] shared 增加 desktop 目标
- [ ] libmpv 绑定和画面
- [ ] 系统媒体控制、打包

## 每步验证
    ./gradlew :app:assembleDebug
    ./gradlew :app:assembleDebug -Pmpv
    iOS 工程编译（改到 commonMain 时）
