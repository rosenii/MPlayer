# MPlayer

<div align="center">

<img src="assets/launcher-icon.png" width="112" alt="MPlayer 图标" />

**一个播放器，装下本地视频、音乐、NAS 与订阅源。**

Android 原生 · Kotlin + Jetpack Compose · Media3 / ExoPlayer · Miuix 玻璃质感界面

</div>

---

## 速览

| 项目 | 值 |
| --- | --- |
| 应用名 / 包名 | MPlayer / `com.rosenii.player` |
| 系统要求 | Android 7.0（API 24）及以上 |
| 编译 / 目标 SDK | compileSdk 37.2 · targetSdk 37 |
| 技术形态 | Kotlin、Compose 声明式 UI、单 Activity |
| 播放内核 | AndroidX Media3 / ExoPlayer 1.12.0-rc01 |
| 界面组件 | Miuix（玻璃 / 模糊材质） |
| 构建工具 | AGP 9.5.3 · Gradle 9.9.3 · JDK 21 |
| 界面语言 | English、简体中文、繁體中文、日本語、한국어、Русский、Español、Français、Deutsch |
| 许可证 | [PolyForm Noncommercial 1.0.0](LICENSE)（源码可见，非商业使用）· 第三方组件见 [THIRD-PARTY-LICENSES.md](THIRD-PARTY-LICENSES.md) |

## 目录

- [简介](#简介)
- [功能特性](#功能特性)
- [界面结构](#界面结构)
- [支持的来源与格式](#支持的来源与格式)
- [快速开始（使用）](#快速开始使用)
- [构建](#构建)
- [持续集成与发布](#持续集成与发布)
- [项目结构](#项目结构)
- [技术栈](#技术栈)
- [架构速览](#架构速览)
- [数据与隐私](#数据与隐私)
- [已知限制](#已知限制)
- [常见问题](#常见问题)
- [致谢](#致谢)
- [许可证](#许可证)
- [第三方许可证](#第三方许可证)
- [免责声明](#免责声明)

## 简介

MPlayer 是一款面向 Android 的本地 / 网络媒体播放器。它想解决的事情很具体：**视频、音乐、局域网共享和订阅源，不要分装在三四个 App 里**。

- **一个播放器覆盖三类内容**：设备上的视频与音乐、NAS / 网盘上的文件（OpenList、WebDAV、SMB、FTP）、媒体服务器与订阅源（Emby、TVBox 兼容的站点订阅、IPTV、MusicFree 音源插件）。
- **视频与音乐共用同一套播放器**：同一个全屏页会根据内容切换成视频布局或音乐布局；长视频可以只当音乐听（「只听」）。
- **播放与界面解耦**：播放由前台 `MediaSessionService` 持有；音频（音乐或「只听」）在退出播放页、锁屏、切后台时都不中断，视频是否继续由「后台播放」设置决定。同时接入系统媒体通知、锁屏与蓝牙控制。
- **本地优先**：没有账号体系、没有统计 SDK、没有云端同步；收藏、历史、设置都只留在本机。
- **能调**：从解码器、HDR、缓冲策略，到每一个手势、字幕样式、歌词模糊，都做成了可切换的选项。

> 本 README 对应 0.1.0 源码快照。文中路径均相对于仓库根目录。
> 本项目是**源码可见（source-available）**项目：源码公开供阅读、学习与非商业使用，但不是 OSI 定义的开源软件，详见[许可证](#许可证)。

## 功能特性

### 本地媒体库

- 通过 MediaStore 扫描设备上的视频、音乐与文件夹，三个入口互相独立（视频 / 音乐 / 文件夹）。
- **列表 / 网格**两种排布，**四种排序**（默认、打开时间、添加时间、名称）与升 / 降序；每个页面独立记住自己的选择（首页、视频、音乐、文件夹、网络、隐私空间各不相同）。
- **收藏**：本地视频、音乐、文件夹，网络目录 / 文件，Emby 条目，以及站点歌曲，都能收进收藏页（按音乐 / 视频 / 文件夹分栏）。
- **最近播放**、**最近添加**与**媒体库入口**组成首页。
- 首页与媒体页的**搜索**（带结果分组），以及音乐列表的 **A–Z 快速定位条**。
- 音频文件右下角显示 **SQ / HQ / HR** 音质角标（本地文件探测；无损且高采样率记为 Hi-Res）。
- 可在设置里**过滤 60 秒以下的短音频**。
- 文件**重命名 / 删除**走系统 MediaStore 的写授权，不越权操作。

### 视频播放

- 支持本地文件、HTTP(S) 直链、**HLS** 与 **DASH**。
- **解码**：硬解优先 / 软解优先 / 自动；解码器失败自动回退；可选隧道播放、32 位浮点输出、MediaCodec 异步入队等 Media3 选项。
- 内置自编译的 **FFmpeg 音频软解**（AC3 / E-AC3 / DTS / MLP / TrueHD），补上手机 MediaCodec 常缺的杜比 / DTS 音轨——很多 4K 文件「有画面没声音」就是缺这一段。
- **HDR**：跟随系统 / HDR 直出 / 转 SDR；视频卡片上会标出 **DV（Dolby Vision）** 与 **Atmos** 徽标。
- **画面比例**：原始、铺满、裁切、16:9、4:3、21:9、1:1；另有循环播放、保持亮屏、屏幕旋转。
- **手势**（全部可配置）：单击 / 双击（中间或两侧）、水平滑动快进快退、左侧上下滑调亮度、右侧调音量、中间上下滑切换媒体、长按临时倍速、双指缩放 / 移动 / 双击重置，以及震动反馈开关与灵敏度。
- **字幕**：主字幕 + 副字幕双轨，ASS 样式覆盖，字体颜色、描边颜色、描边宽度、字号、位置逐项可调。
- **音频**：音轨选择、声道模式（自动 / 立体声 / 单声道）、音频延迟微调。
- **跳过片头片尾**：固定秒数（默认 90 秒，可设 0–300 秒）或优先使用 Emby 章节标记；只对 10 分钟以上的长视频生效。
- **色彩均衡器**：亮度、对比度、饱和度与 RGB 三通道。
- **画中画**（含自动进入）、后台播放（视频转音频继续播）、断点续播。
- **播放列表与模式**：同文件夹的视频 / 同季的剧集连播，单集循环、列表循环、随机、播完停止。
- **投屏**：局域网 DLNA 设备发现与 AVTransport 推送；不支持的项目可退回系统镜像或交给其他播放器。

### 音乐播放

- **封面取色**：从内嵌封面或系统缩略图取色，生成整页渐变；可切换成流动光背景。
- **封面来源**：文件内嵌图片 → MediaStore 缩略图 → 网络音源的封面地址 / 插件，逐级兜底。
- **歌词**：优先读取同目录 `.lrc`，其次读内嵌标签（ID3 / FLAC）；网络歌曲的歌词由其音源插件提供。
  - 逐行滚动、当前行居中、邻行淡出，点击任意一句跳转；
  - **歌词校准**（整体时间偏移）、**迷你歌词**（进度条上方一行，点击展开）、**渐进模糊**（Pro）。
- 全屏歌词：点歌词按钮后封面收起，歌词铺满整页。
- **播放队列**：查看、选择、移除、拖动排序，「下一首播放」，以及 Automix 总览（当前 / 下一首 / 队列位置 / 播放模式）。
- **播放模式**、**睡眠定时器**（退出播放页后仍然生效）、**播放速度**、**歌曲信息**（标题、艺术家、专辑、时长、来源、码率、位深、采样率等）。
- **网络音源**：订阅 MusicFree 插件后，可在音乐页搜索「站点」（把订阅里的 VOD 站点绑定为音乐站点）与「音源」，在线播放、切换音质（流畅 / 标准 / 高品质 / 超高品质 / 无损）、收藏、下载。
- **下载**：把在线歌曲存到 `Music/MPlayer`，出现在本地音乐列表。
- **网络音乐缓存**：100 MB / 200 MB / 500 MB / 1 GB 可选，LRU 淘汰，可一键清空。
- **音乐投屏**：把当前歌曲推给局域网 DLNA 设备（Pro）。
- **视频只听**：把正在播放的视频切成纯音频模式（Pro），适合听演唱会、讲座。

### 网络来源

- 支持的协议：**OpenList、WebDAV、SMB（SMB2/3）、FTP / FTPS / FTPES、Emby**。
- 统一的浏览体验：逐级进入文件夹、排序与视图、收藏、直接播放（`smb://`、`ftp(s)://` 由自定义 DataSource 交给 ExoPlayer）。
- **自签名证书**：首次连接时展示证书主体、签发者、有效期与 SHA-256 指纹，由用户决定是否信任；指纹变化会再次确认。
- OpenList 支持**访客浏览**、**文件夹密码**与**二步验证**登录。
- **Emby**：登录后可看「继续观看」、媒体库分组、季 / 集、类型；详情页展示音视频与字幕参数；播放进度会回传服务器；章节标记可用于跳过片头。

### 订阅源（Pro）

- 兼容 **TVBox** 的站点订阅：支持 type 0（XML）、type 1（JSON）、type 3（`csp_` 蜘蛛 jar）、type 4（带筛选的 JSON）；站点以 Emby 风格页面展示。
- **蜘蛛 jar**：下载后用 `DexClassLoader` 加载（仅支持 dex 转换后的 jar），需要 `127.0.0.1:9978` 的网盘蜘蛛由内置本地代理应答。
- **网页嗅探**：对把播放地址藏在网页里的站点，用不可见 WebView 嗅探出真实流地址（TVBox 的 type 0 解析）。
- **IPTV**：导入 M3U 直播列表，按分组切换频道，断流自动重连（最多 6 次）并可切换线路。
- **音源订阅**：MusicFree 插件在 QuickJS 中运行，内置 axios / qs / he / crypto-js / Buffer 的垫片。
- **订阅源弹窗净化**：可选「允许全部 / 拦截广告 / 全部拦截」，屏蔽订阅源弹出的对话框、Toast 与全屏广告。

### 隐私与个性化

- **隐私空间**（Pro）：下拉首页或媒体页并验证生物识别 / 锁屏后进入；可新建文件夹、导入媒体。其中的条目会从首页、媒体、搜索、收藏与最近播放中隐藏。
- **界面语言**：9 种，Android 13+ 也可在系统「应用 → MPlayer → 语言」里单独设置。
- **主题**：亮色 / 暗色 / 跟随系统，玻璃材质会随主题切换。
- **首页内容**：最近播放、最近添加、收藏可分别显示 2 / 4 / 6 项或隐藏，媒体库入口可单独开关。
- **自定义首页**（Pro）：把「视频」「音乐」「文件夹」设为 App 首页，长按底部「首页」页签即可切换。
- **调试日志**：默认开启，只写本机（上限 512 KB，超出后丢弃最旧的一半），地址中的密码与查询参数会被去掉；可筛选、复制、清空。上次异常退出的堆栈会在启动时提示并可复制。
- **M Pro**：微信赞赏码 + 「我善意捐助过」勾选解锁，纯本地开关（无服务器校验），用于支持开发。

### M Pro 包含的功能

| 功能 | 说明 |
| --- | --- |
| 只听 | 把视频当纯音频播放 |
| 歌词渐进模糊 | 当前行上下逐渐模糊 |
| 字幕样式 | 自定义字体、字号、颜色、描边 |
| 订阅源 | 站点、IPTV、音源订阅 |
| 自定义首页 | 把视频 / 音乐 / 文件夹设为首页 |
| 隐私空间 | 下拉进入并管理 |
| 音乐投屏 | 歌曲推送到 DLNA 设备 |

## 界面结构

底部是一条玻璃导航栏，四个页签：**首页 / 媒体 / 网络 / 设置**。首页与媒体页的右侧圆形按钮平时是搜索；**有音频在播时它会变成旋转的封面**，点一下回到正在播放，搜索则移到顶栏。

| 页面 | 内容 |
| --- | --- |
| 首页 | 最近播放、收藏、最近添加、媒体库入口；下拉进入隐私空间；长按页签切换自定义首页 |
| 媒体 | 视频 / 音乐 / 文件夹、重新扫描、打开文件、网络串流（HTTP / HLS / DASH） |
| 网络 | 「网络源」添加 OpenList / WebDAV / SMB / FTP / Emby；「订阅源」管理站点、IPTV 与音源 |
| 设置 | M Pro、外观、布局、视频播放、音乐播放、高级（订阅源净化、Media3、调试）、关于（版本、项目地址 [github.com/rosenii/mplayer](https://github.com/rosenii/mplayer)、许可证、第三方组件与版本） |
| 全屏播放器 | 从被点击的卡片展开；视频与音乐按内容切换布局；返回时收回到卡片 |
| 搜索 | 顶栏搜索覆盖层，按页面范围搜索 |

深层页面（媒体库、网络源浏览、站点、IPTV、收藏、播放器、设置子页）都放在 miuix-nav 的返回栈里，带转场动画并支持系统预测式返回手势。

## 支持的来源与格式

| 来源 | 协议 / 格式 | 备注 |
| --- | --- | --- |
| 本地文件 | MediaStore、`content://`、`file://` | 需要媒体读取权限 |
| HTTP(S) 串流 | MP4 / MKV 等直链、HLS（m3u8）、DASH（mpd） | 解码依赖设备与 FFmpeg 软解 |
| OpenList | HTTP(S) API | 支持访客、文件夹密码、二步验证 |
| WebDAV | HTTP(S) | 自签名证书可手动信任 |
| SMB | SMB2 / SMB3（`smb://`） | 支持域账号 `DOMAIN\user` |
| FTP | `ftp://`、`ftpes://`、`ftps://` | 支持匿名与显式 / 隐式 TLS |
| Emby | HTTP(S) REST | 继续观看、季 / 集、进度回传 |
| 站点订阅 | TVBox CMS：XML / JSON / 蜘蛛 jar | js / py 脚本型蜘蛛不支持 |
| IPTV | M3U / M3U8 播放列表 | 分组、重连、多线路 |
| 音源订阅 | MusicFree 插件（CommonJS） | 由 QuickJS 执行 |

## 快速开始（使用）

1. 安装 APK（发布产物按 CPU 架构拆分；不确定就用 `universal`）。
2. 首次打开时授予**媒体读取权限**，等待媒体库扫描。
3. 首页 / 媒体页即可浏览本地视频与音乐；点开条目进入全屏播放器。
4. 需要 NAS 或网盘时，到 **网络 → 网络源 → 添加**，选 OpenList / WebDAV / SMB / FTP / Emby 并填写地址与账号。
5. 需要在线内容时，到 **网络 → 订阅源** 添加订阅地址（TVBox 配置、IPTV 列表或 MusicFree 插件）。
6. 想解锁 Pro 功能时，到 **设置 → M Pro**。

> Android 17 起，投屏与局域网来源会额外请求「本地网络」权限；拒绝后仍可播放本地文件，但发现不了设备。

## 构建

### 环境要求

| 依赖 | 版本 / 说明 |
| --- | --- |
| JDK | 21（Miuix main 与 Compose 1.13 使用 JVM 21 字节码） |
| Android SDK | Platform 37（minor 2，即 `compileSdk 37.2`），首次构建前接受许可 |
| Android NDK | `27.2.12479018`，仅本地编译 FFmpeg 音频解码器时需要 |
| Gradle | 9.9.3（仓库自带 wrapper，无需另装） |
| 网络 | 首次构建需要克隆 Miuix 与 Media3 / FFmpeg 源码 |

### 第一步：发布两个本地依赖

`settings.gradle.kts` 把下面两个依赖**只**指向 `mavenLocal()`——它们没有发布到公共 Maven，必须先在本地构建并发布：

```bash
# 1) 从上游 main 构建 Miuix，发布为 0.9.5-alpha-main
./scripts/publish-miuix-main.sh

# 2) 从 Media3 源码构建 FFmpeg 音频解码器，发布为 1.12.0-rc01
export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/27.2.12479018"
./scripts/publish-media3-ffmpeg.sh

# 3) 编译
./gradlew :app:assembleDebug
```

两个脚本的要点：

- `scripts/publish-miuix-main.sh [目录]`：克隆 `compose-miuix-ui/miuix` 的 `main`，用 `-Palpha=-main` 发布依赖到的模块到 `~/.m2`。可用 `MIUIX_REF` 固定某个分支 / tag / commit。
- `scripts/publish-media3-ffmpeg.sh [工作目录]`：取 `gradle/libs.versions.toml` 里的 Media3 版本，编译 `decoder_ffmpeg`（只含 AC3 / E-AC3 / DTS / MLP / TrueHD 五个解码器，避免 APK 膨胀）并发布到 `~/.m2`。可用 `MEDIA3_REF`、`FFMPEG_REF` 覆盖版本。

> 缓存好 `~/.m2` 后，日常构建不再需要重复这两步。

### 编译与安装

```bash
./gradlew :app:assembleDebug      # 调试包（包名带 .debug 后缀，可与正式包共存）
./gradlew :app:assembleRelease    # 正式包（R8 压缩 + 资源收缩）
```

产物在 `app/build/outputs/apk/<buildType>/` 下，按 ABI 拆分，并额外生成 universal 包；用 `adb install -r` 安装其中任意一个即可。

### 签名

正式包从环境变量读取签名配置，未提供时回退到 debug key：

| 变量 | 含义 |
| --- | --- |
| `KEYSTORE_PATH` | keystore 文件路径 |
| `KEYSTORE_PASSWORD` | keystore 密码 |
| `KEY_ALIAS` | 密钥别名 |
| `KEY_PASSWORD` | 密钥密码 |

keystore 已被 `.gitignore` 排除（`*.jks`、`*.keystore`），不要提交到仓库。

### ABI 与体积

- 拆分的 ABI：`armeabi-v7a`、`arm64-v8a`、`x86_64`，另出 universal 包。
- Release 开启 R8 与资源收缩；`android.enableResourceOptimizations=false` 是为规避 AGP 9.5 在 ABI 拆分下产出空资源包的已知问题（见 `gradle.properties`）。

## 持续集成与发布

`.github/workflows/release.yml`：

- 触发：推送到 `main`、推送 `v*` 标签，或手动 `workflow_dispatch`（可填 tag 与 prerelease）。
- 流程：JDK 21 → 接受 SDK 许可 → 解析 Miuix main 的 commit 并缓存 / 构建 → 缓存 / 构建 FFmpeg 解码器 → 从 secret 解码 keystore → `assembleRelease` → 收集产物。
- 需要的 Secrets：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。
- 每次推送都会上传签名 APK 作为 workflow artifact；**只有 tag 才会创建 GitHub Release**。
- 产物命名：`MPlayer-v{版本}-{universal|arm64-v8a|armeabi-v7a|x86_64}.apk`，以及 R8 的 `mapping-v{版本}.txt`。

## 项目结构

```
.
├── app/
│   ├── build.gradle.kts              # 应用模块：SDK、ABI 拆分、签名、依赖
│   ├── proguard-rules.pro            # R8 保留规则（SMBJ、蜘蛛 jar、QuickJS 等）
│   └── src/main/
│       ├── AndroidManifest.xml       # 权限、单 Activity、MediaSessionService
│       ├── kotlin/com/rosenii/player/
│       │   ├── MainActivity.kt       # 唯一 Activity，承载 Compose 与崩溃提示
│       │   ├── PlayerApplication.kt  # 崩溃日志、为蜘蛛 jar 补发 Activity 生命周期
│       │   ├── PlaybackService.kt    # MediaSessionService，持有并重建 ExoPlayer
│       │   ├── AppLog.kt / CrashLog.kt / AppLanguage.kt
│       │   ├── library/              # 媒体库、收藏、播放历史、隐私空间（本地状态）
│       │   ├── network/              # 网络来源、订阅、Emby / VOD / IPTV、插件引擎、缓存、投屏
│       │   ├── player/               # 播放设置、字幕样式、音频处理、色彩、睡眠定时
│       │   └── ui/                   # Compose：外壳、页面、播放器、各类组件
│       └── res/                      # 图标与 9 种语言的字符串
├── assets/launcher-icon.png          # 启动图标源图（脚本据此生成各密度图标）
├── gradle/libs.versions.toml         # 版本目录（依赖与插件版本）
├── LICENSE                           # PolyForm Noncommercial License 1.0.0
├── THIRD-PARTY-LICENSES.md           # 第三方组件及其许可证（含 Apache-2.0、LGPL-2.1 全文）
├── scripts/
│   ├── publish-miuix-main.sh         # 从上游 main 发布 Miuix 到 mavenLocal
│   ├── publish-media3-ffmpeg.sh      # 构建并发布 FFmpeg 音频解码器
│   └── generate-launcher-icons.py    # 由源图生成启动图标
├── .github/workflows/release.yml     # 构建签名 APK 与 GitHub Release
├── settings.gradle.kts               # mavenLocal 专属仓库、模块声明
├── build.gradle.kts / gradle.properties / gradlew
└── README.md
```

规模参考：128 个 Kotlin 文件、约 3.9 万行代码。

## 技术栈

| 领域 | 选择 |
| --- | --- |
| 语言 / UI | Kotlin 2.5.0、Jetpack Compose、Miuix `0.9.5-alpha-main`（玻璃 / 模糊） |
| 播放 | Media3 `1.12.0-rc01`：ExoPlayer、Session、Effect、DASH、HLS |
| 音频软解 | 自编译 `media3-decoder-ffmpeg`（FFmpeg `release/6.0`） |
| 网络 | OkHttp `5.5.1`、SMBJ `0.14.0`、Apache Commons Net `3.9.0` |
| 脚本引擎 | QuickJS（`wang.harlon.quickjs:wrapper-android` `3.2.3`） |
| 图形 | Compose Canvas（封面占位、图标）；`androidsvg-aar 1.4` 已在构建中声明，但当前源码未引用，可考虑移除 |
| JSON | `org.json`（应用本体）、Gson `2.13.1`（仅供蜘蛛 jar 解析） |
| 构建 | AGP `9.5.3`、Gradle `9.9.3`、JDK 21、R8 |

## 架构速览

- **单 Activity + Compose**：`MainActivity` 只负责边到边窗口、通知跳转与崩溃提示；`MPlayerApp` 是 Compose 根，持有主题、权限、媒体库、历史、收藏、隐私空间、设置与导航栈。
- **播放与 UI 分离**：`PlaybackService`（`MediaSessionService`）持有 ExoPlayer 并对外暴露 `MediaSession`；界面通过 `MediaController` 控制。因此播放可跨页面、跨后台，并天然获得媒体通知、锁屏卡片与蓝牙按键。
- **播放器即页面**：全屏播放器是 miuix-nav 返回栈里的普通页面，从被点击的卡片展开、关闭时收回，返回手势与转场一致。
- **设置存储**：全部使用 `SharedPreferences`（`settings`、`favorites`、`playback_history`、`private_space`、`network_sources`、`network_subscriptions`、`music_binding` 等文件），不引入数据库；网络源密码用 Android Keystore 的 AES-GCM 密钥加密。
- **网络层**：HTTP 类请求统一由 OkHttp 出站，配合按来源维护的证书指纹信任；`NetworkDataSourceFactory` 在 `open()` 时按 scheme 把 `smb://`、`ftp(s)://` 路由到自定义 DataSource，其余交给 ExoPlayer。
- **订阅与插件**：VOD 站点走 TVBox CMS 协议，type 3 用 `DexClassLoader` 加载蜘蛛 jar；音源走 QuickJS 执行 MusicFree 插件；蜘蛛需要的本地代理由 `LocalProxyServer` 监听 `127.0.0.1:9978`。
- **防御式接入第三方代码**：蜘蛛 jar 与插件的异常被 `SpiderCrashGuard` / 各 Guard 捕获，弹窗可被 `SpiderPopupGuard` 拦截，避免第三方脚本把宿主带崩。

## 数据与隐私

- **无账号、无统计、无上传**：应用本身不收集任何使用数据；唯一的出站请求来自你配置的网络源、订阅源与插件。
- **本地存储**：收藏、播放历史、设置、订阅、网络源配置都保存在应用私有目录。
- **凭据保护**：网络源密码使用 Android Keystore 中的 AES-GCM 密钥加密，既不以明文存储，也不以明文进入备份。
- **证书信任**：自签名证书按来源保存 SHA-256 指纹；指纹变化时重新询问。
- **日志**：只写本机私有目录，上限 512 KB，超出后丢弃最旧部分；地址会去掉密码与查询参数。可在「设置 → 高级 → 调试」关闭或清空。
- **隐私空间是「隐藏」而非加密**：它把条目从各列表中过滤掉，文件本身仍留在原位置。需要真正的加密请使用系统级的加密方案。
- **第三方内容**：订阅源与插件由你自行添加，其内容、可用性与安全性由提供方负责。

## 已知限制

- **蜘蛛类型**：只支持 dex 转换后的 TVBox 蜘蛛 jar；js / py 脚本型蜘蛛需要额外运行时，当前不支持。
- **网页嗅探**依赖页面结构，站点改版后可能失效。
- **自签名证书**必须由用户手动信任；不信任则无法连接。
- **投屏**需要设备支持 DLNA；部分编码的视频无法被接收端接受，此时只能镜像屏幕或交给其他应用。
- **音乐投屏**不支持网络共享上的歌曲。
- **隐私空间**不做文件加密（见上）。
- **M Pro** 是本地开关，无服务器校验，依赖用户自觉。
- **Media3 实验性选项**（动态调度、同步编解码调用等）可能在某些设备上影响稳定性，设置页也给出了 reset。
- 仓库目前**没有自动化测试**（无 `src/test` / `src/androidTest`），改动主要靠手工回归。
- 构建强依赖本地发布的 Miuix 与 FFmpeg 解码器；不运行两个脚本无法直接编译。

## 常见问题

**编译报找不到 `top.yukonga.miuix.kmp:*` 或 `media3-decoder-ffmpeg`？**
没有先执行 `scripts/publish-miuix-main.sh` 与 `scripts/publish-media3-ffmpeg.sh`。`settings.gradle.kts` 对这两组依赖只查 `mavenLocal`。

**找不到 `compileSdk 37.2` / 构建提示 SDK 版本不匹配？**
更新 Android Studio 与 SDK Manager，安装 Platform 37 的 minor 版本；本项目需要 AGP 9.5 对 minor API level 的支持。

**4K 视频有画面没声音？**
大概率是 AC3 / E-AC3 / DTS / TrueHD 音轨。正式包内置了自编译的 FFmpeg 解码器；本地调试请确认已发布 `media3-decoder-ffmpeg`。

**连接 NAS 提示证书不可信？**
这是自签名证书的常见情况。核对页面显示的 SHA-256 指纹与服务端一致后再信任。

**订阅站点打不开或没有画面？**
先确认订阅地址有效、站点未被关闭；js / py 蜘蛛不支持，网页嗅探也可能因站点改版失效。

**想换语言？**
Android 13+：系统设置 → 应用 → MPlayer → 语言；更低版本在应用内「设置 → 外观 → 语言」。

**投屏找不到设备？**
确认手机与接收端在同一局域网，并允许「本地网络」权限；Android 17 起该权限是运行时申请的。

## 致谢

- [Miuix](https://github.com/compose-miuix-ui/miuix)（`top.yukonga.miuix.kmp`）：玻璃材质、导航、偏好设置等 Compose 组件。
- [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media)：播放内核、会话与效果框架。
- [FFmpeg](https://ffmpeg.org/)：音频软解。
- [OkHttp](https://square.github.io/okhttp/)、[SMBJ](https://github.com/hierynomus/smbj)、[Apache Commons Net](https://commons.apache.org/proper/commons-net/)：网络与协议实现。
- [QuickJS Android wrapper](https://github.com/HarlonWang/quickjs-android)：运行 MusicFree 插件。
- TVBox / catvod 蜘蛛生态与 MusicFree 插件生态：订阅源与音源的格式基础。

## 许可证

本项目以 **[PolyForm Noncommercial License 1.0.0](LICENSE)** 发布，属于**源码可见**而非开源：

- **允许**：阅读、学习源码；个人使用；为非商业目的修改、编译、再分发（须附带许可证文本或其链接，并保留 `Required Notice:` 行）；研究、教学、公益及其他[许可证所列的非商业用途](https://polyformproject.org/licenses/noncommercial/1.0.0)。
- **不允许**：出售、收费分发、集成进商业产品或服务，以及其他以盈利为目的的使用。需要商业授权请联系作者。
- 许可证原文是唯一有效版本；上面只是便于阅读的概括，如有出入以 [LICENSE](LICENSE) 为准。
- 版权声明（`Required Notice`）在 `LICENSE` 开头，发布前请确认其中的署名与年份。

> 「M Pro」是本地开关，用于支持开发，不是商业授权。M Pro 的赞赏码图片（`wechat_reward_qr.png`）不在授权范围内，衍生版本请不要沿用。

## 第三方许可证

MPlayer 依赖的 Miuix、Media3、OkHttp、SMBJ、Apache Commons Net、Gson、QuickJS wrapper 等组件各自遵循自己的许可证，**不受**上面的 PolyForm 许可证约束。完整清单与许可证全文见 **[THIRD-PARTY-LICENSES.md](THIRD-PARTY-LICENSES.md)**，要点：

- 多数组件为 **Apache-2.0**。
- **FFmpeg**（AC3 / E-AC3 / DTS / MLP / TrueHD 音频软解）为 **LGPL-2.1-or-later**，由 `scripts/publish-media3-ffmpeg.sh` 从上游源码构建。分发含该解码器的 APK 时需保留声明并说明源码获取方式，详见该文件第 2 节。
- 订阅源、站点蜘蛛 jar、MusicFree 插件由用户自行添加，不随本项目分发。
- 「关于」页的动态渐变背景与标题前景模糊取自 Miuix 示例应用（`ui/effect/`，Apache-2.0，保留原版权头）；Android 13 以下不支持运行时着色器，自动退回静态渐变。
- 应用内 **设置 → 关于 → 第三方许可证** 会列出各组件及版本，版本号在构建时从 `gradle/libs.versions.toml` 读取，不会和实际构建不一致。
- 新增或升级依赖时，请同步更新该文件，并在 `AboutScreen.kt` 的 `AboutLibs` 与 `app/build.gradle.kts` 的版本清单里加上它。

## 免责声明

- 本项目**不提供、不内置**任何影视、音乐或订阅源内容。所有站点、直播源、音源插件均由用户自行添加，请遵守当地法律法规与内容服务条款。
- Dolby、DTS、Emby 等名称与标识归各自所有者，本项目仅用于说明兼容性，与其所有者无隶属或背书关系。
- 本项目与 MPlayer（多媒体播放器）仅同名，但二者没有关系。
