# MPlayer 双端源码移植记录

这是阶段性源码，不是已验证的安装包。Android 与 iOS 仍有功能差异。没有在本地构建 IPA。

## 已接入的共享代码

- `shared/src/commonMain`：首页、浏览、媒体库主体、本地搜索结果、外观与设置主体、排序菜单、媒体卡片、字母索引、播放进度条、播放队列、跳过片头片尾弹窗。平台负责文件访问、播放引擎和部分入口回调。
- 网络页复用两级标签、来源卡片、添加和更多菜单、编辑与删除弹窗、选择操作栏、订阅编辑器、分组卡片、网格行布局和分项开关。Android 的站点聚合、媒体详情、搜索、健康检测与 iOS 的实现仍有差异。
- `shared/src/iosMain`：AVPlayer、文件与相册导入、来源存储、WebDAV、Emby、OpenList 和 QuickJS-KT。`iosApp/Sources`：Swift 桥接、AMSMB2、FTP / 隐式 FTPS 和 AVAsset 分段读取。
- 订阅导入支持 HTTP(S)、粘贴和本地文件；支持部分 JSON CMS、仓库、M3U、TXT、内嵌频道与 MusicFree 插件。iOS 不加载 TVBox 蜘蛛 JAR。MusicFree 的脚本模块直接取自 Android 原资源目录，XcodeGen 打包时需要保留该目录。

## 验证边界

- 本地已执行 `python3 scripts/check-shared.py` 和 `bash gradlew :shared:compileAndroidMain --offline`。前者是有限的结构检查，后者只检查 Android 目标的共享模块，不编译整个应用、Swift 或 iOS Kotlin/Native。
- Android 完整应用离线编译未通过依赖解析（Media3 FFmpeg、QuickJS Android 等未缓存）。本地没有 Xcode。没有 GitHub 工作流运行结果。不能据此认定任一发行版构建成功。
- 已有 iOS 模拟器 QuickJS 离线测试：异步搜索、原始歌曲字段、去重、取链和禁用插件不下载。测试由 iOS 工作流在 macOS 上执行，本地仅核实任务注册。

## 在 GitHub 上复核

1. 将压缩包解压到仓库根目录，保留 `.github`、`gradle/wrapper`、`app`、`shared`、`iosApp`、`scripts`。先不要打发布标签。
2. 只保留 `.github/workflows/release.yml`，从旧版覆盖更新时请删除旧的 `.github/workflows/ios.yml`。运行 **Release**（tag 留空）验证并行的 Android 和 iOS 构建。普通分支构建只上传产物，不创建 Release。缺少签名文件时非发布构建使用 Debug APK。
3. 发布时推送与 Android versionName 匹配的 v 标签，或手动填写对应标签（如 v1.3.3）。配置 KEYSTORE_BASE64、KEYSTORE_PASSWORD、KEY_ALIAS、KEY_PASSWORD。两端都成功后才统一发布四种 APK、未签名 IPA 和可用的 R8 映射文件。已有标签必须指向所构建的提交。若失败，请提供同一次运行中对应任务的日志，勿上传签名材料。
4. 真机验收：五种来源分别测试根目录、子目录、带认证播放、拖动及切换；测试无效源过滤、批量停用、刷新后保留开关、切换 IPTV 线路、MusicFree 搜索和播放。仅加载可信来源的脚本。

## 尚未对齐

- 显式 FTPES、完整 Emby 详情与标记、部分来源认证播放、证书交互、XML CMS、网页解析、聚合搜索与复杂插件仍需补齐或验证。QuickJS 运行时已写入源码，不等同于真实音源兼容性验证。
- 播放器整体、歌单/历史、远端目录、部分设置仍有平台独立界面。画中画、手势配置、字幕样式、音效、隐私空间、投屏、下载缓存等未完全接通。AVPlayer 格式支持与 Media3 不同。
- 账号信息目前随来源保存在设备偏好，导出或共享配置前应清理；后续应将敏感凭据迁移至 Keychain。普通 FTP 明文传输，只建议在可信测试网络使用。
