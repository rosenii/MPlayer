# 更新日志 / Changelog

<!--
发布流程（每次 release 都要做）：
1. 在 app/build.gradle.kts 里把 versionName / versionCode 升到新版本。
2. 在本文件最上方（本注释下面）新增一节，标题格式固定为：
       ## [版本号] - YYYY-MM-DD
   版本号必须和 versionName、git tag（去掉前缀 v）一致，例如 tag v1.3.3 对应 `## [1.3.3] - 2026-12-31`。
3. 小节内容使用 Markdown：`###` 分类标题、`-` 列表、**粗体**、`代码`、[链接](https://…)。
4. 打 tag（v1.3.3）推送后，CI 会按版本号取出对应小节作为 GitHub Release 说明；
   App 检测到新版本时，弹窗里会渲染同一段 Markdown。
   找不到对应小节时，带 tag 的发布会直接失败，避免发出没有说明的版本。
-->

## [1.3.3] - 2026-12-20

### 说明

- 新增 `CHANGELOG.md`：每个版本的更新说明统一写在这里，发布时自动写入 GitHub Release。
- 检查到新版本时，更新弹窗现在会按 Markdown 渲染更新日志（标题、列表、粗体、行内代码、链接）。
