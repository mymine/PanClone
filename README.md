# PanClone

一个面向 Android 12 及以上设备的第三方网盘客户端实验项目，使用 Kotlin + Jetpack Compose + Material 3 编写。项目以“本地只写代码、构建与发布全部交给 GitHub Actions”为工作方式，重点复刻文件浏览、分享、回收站、图片预览和音视频播放，并研究百度网盘网页端真实接口与风控验证码链路。

> **非官方项目。** 本项目与百度、百度网盘及其关联公司没有隶属、合作、授权、审核或背书关系。

## 当前能力

- 网盘 Cookie 登录（WebView 登录 / 用户信息提取）与加密保存
- 文件列表 / 平铺浏览、搜索、排序、多选操作
- 新建文件夹、重命名、复制、移动、删除、分享与“所在位置”定位
- 应用内文件上传 / 下载队列；第三方应用 `ACTION_SEND` 文件分享上传
- 图片左右翻页、缩放、缩略图优先预览、下载 / 分享 / 删除 / 复制 / 移动 / 重命名 / 详情
- 音乐页（网盘音频分类列表）、后台音频播放、迷你播放器、全屏播放页、播放列表
- 专辑封面磁盘缓存：音乐页与播放列表滑动时按需拉取、已缓存秒显、无封面负缓存
- Media3 视频在线播放、进度记忆、倍速、画中画
- 回收站：列表、还原、彻底删除、清空、验证码流程
- 分享记录：列表、取消分享、复制链接与提取码
- 浅色 / 深色 / 跟随系统主题、实时背景模糊玻璃 UI

## 工作方式

- 本地：**只写代码，不构建、不签名**。
- 构建 / 发布：推送 `main` 触发 GitHub Actions；同一个 tree 只推送一次，避免重复 CI。
- 推送：使用项目内的 `push.py` 通过 GitHub Git Data API 创建 blob / tree / commit 并更新 `main`，不使用不稳定的 github.com 直连。
- 目录：`调研/`、`签名/`、`测试/`、`备份/` 以及 `push.py`、各种计划 / 结论文件会被 `push.py` 跳过，不进入仓库。

## 技术与组件

| 用途 | 实现 |
|---|---|
| 语言与 UI | Kotlin 2.4.20、Jetpack Compose、Material 3 |
| Android 构建 | AGP 9.5.2、Gradle 9.9.2、JDK 21、compileSdk 37.2 / minSdk 31 / targetSdk 37 |
| 状态管理 | AndroidX ViewModel、StateFlow、Compose state |
| 实时模糊 | `io.github.kyant0:backdrop:2.0.1`、`io.github.kyant0:shapes:1.2.1` |
| 图片加载 | Coil Compose 3.6.3 + Coil OkHttp |
| 音视频 | AndroidX Media3 ExoPlayer / Session 1.11.1 |
| 网络 | OkHttp 5.5.1、Kotlinx Serialization 1.13.0 |
| 登录信息 | AndroidX Security Crypto（EncryptedSharedPreferences） |
| 协程 | Kotlin Coroutines 1.10.2 |
| Release 日志 | R8 `assumenosideeffects` 移除全部 `android.util.Log` 调用 |

第三方组件继续适用其各自许可证；本仓库的 MIT 许可证不覆盖第三方代码、商标、图片、图标、二进制库或服务端接口。

## 接口与实现（抓包复刻）

以下接口来自浏览器网页版抓包与 JS 源码分析，`调研/网页抓包/抓包结论.md` 保存了原始结论。项目在 `data/net/PanApi.kt` 统一封装：浏览器 UA、Referer、Cookie、`clienttype=0`、`app_id=250528`、`web=1` 等通用参数，并用 `kotlinx.serialization` 解析响应。

### 文件列表与搜索

- 目录列表：`GET /api/list`，参数 `dir/order/desc/page/num/web/clienttype/app_id/channel`。
- 搜索：`GET /api/search`，参数 `key/dir/recursion/page/num`。搜索结果支持“所在位置”：按文件完整路径逐级加载父目录，超过一页继续分页，找到后无动画直达定位。

### 文件写操作

- 新建文件夹：`POST /api/create?a=commit&bdstoken=...&web=1`，`path` 必须是完整新目录路径。
- 通用文件管理：`POST /api/filemanager`，`opera` 为 `delete/rename/copy/move`，`async=2`、`newVerify=1`、`bdstoken` 缺一不可；`filelist` 为 JSON 数组字符串；提交返回 `taskid` 后轮询 `/share/taskquery` 直到 `task_errno=0`。
- 分享创建：`POST /share/set`，`fid_list` 为 fs_id 数组，4 位提取码，`schannel=4` 私密链接。
- 分享编辑：`POST /share/pset`，带 `shareid` 修改有效期与提取码。
- 取消分享：`POST /share/cancel`，body 字段是 `shareid_list`（JSON 数组字符串）。项目早期误用 `shareIdList`，已按抓包修正。

### 音频分类列表（音乐页）

- `GET /api/categorylist?category=2&order=time&desc=1&num=100&page=1`。
- `category=2` 是音频，一次 100 条，分页 `page++`；早期逐关键词 `/api/search` 的方案已移除。
- 抓包确认该接口**不返回 `thumbs`**，因此专辑封面不能走服务端缩略图，只能从音频文件内嵌 artwork 读取。
- 音乐页列表缓存在 `cacheDir/music_index.txt`，只存可重建的索引字段；刷新时回源覆盖。

### 回收站

- 列表：`GET /api/recycle/list/`。
- 还原：`POST /api/recycle/restore?channel=chunlei&async=1&bdstoken=...`，body `fidlist=[...]`。
- 彻底删除：`POST /api/recycle/delete?channel=chunlei&async=1&bdstoken=...`，body `fidlist=[...]`。
- 清空：`POST /api/recycle/clear?async=1&channel=chunlei&bdstoken=...`，无 `fidlist`。
- 写操作返回 `errno=132` 时进入风控短信验证流程；回收站图片点击可进入预览，预览底栏为“还原 / 删除”。

### 分享记录

- 列表：`GET /share/record`，参数 `order=ctime&desc=1&is_batch=1`，不是 `/share/list`。
- 每条记录包含 `shareId`、`shortlink`、`passwd`、`typicalPath`、`fsIds`、`lastExpireTime`、`vCnt`。
- 复制链接格式为 `shortlink + " 提取码:" + passwd`，列表行内也显示提取码与到期时间。

### 风控强制验证（errno=132）

写操作返回 `errno=132` 时，`SimpleResponse` 携带 `authwidget` 与 `verify_scene`。流程：

1. `GET /api/gettemplatevariable?fields=["bdstoken","token","uk"]` 取 `result.token`。
2. `GET https://passport.baidu.com/v2/sapi/authwidgetverify?action=getapi` 查询验证方式，成功标志为字符串 `"110000"`，并取 `ppAuthName`（本项目为 `recyclebin`）。
3. `action=send&type=mobile&authAction=<ppAuthName>` 发送短信。
4. `GET /v2/getpublickey` 取 RSA 公钥与 `key`。
5. 验证码用 RSA PKCS#1 v1.5 公钥加密后，`action=check&type=mobile&authAction=<ppAuthName>&vcode=...&rsakey=...` 提交。
6. `GET /api/report/user?action=sapi_auth` 写入会话。
7. 重试原写操作。

实现要点：passport 的 `errno` 是字符串 `"110000"` / `"0"`，`VerifyApiResponse` / `VerifyActionResponse` 用自定义 `StringIntSerializer` 兼容字符串与数字；JSONP 响应用 `cleanJsonp()` 去壳，`isLenient=true` 容忍单引号。

### 上传与下载直链

- 上传：网页三步链 `/api/precreate` → `d.pcs.baidu.com/rest/2.0/pcs/superfile2`（4MB 分片 multipart）→ `/api/create` 落盘；秒传命中 `return_type=2` 直接完成。
- 下载：`d.pcs.baidu.com/rest/2.0/pcs/file?method=locatedownload` 取带签名 CDN 直链，下载器支持分块并发。

## 专辑封面：省流量实现

`ArtworkFetcher.kt` + `AudioPlaybackManager.kt` 实现“只读文件头、本地解析、缓存复用”：

- `locatedownload` 取直链后，用 `Range: bytes=0-262143` 只拉前 256KB；若 ID3 标签更大，再用 512KB 兜底。
- 本地解析 ID3v2 `APIC` 帧（v2.3 / v2.4、UTF-16 描述）与 FLAC `PICTURE` 块，不下载整首音频。
- 封面压缩到最大边 320px 的 JPEG，写入 `cacheDir/audio_artwork/<fsId>.img`；再次打开直接读磁盘，不联网。
- 音乐页与播放页列表：静止进入不联网；只有用户真正滑动时才对可见行中“无内存缓存、无磁盘缓存、且无负缓存标记”的曲目按需拉取，并发上限 50。
- 确认无内嵌封面的曲目写 `<fsId>.nocover` 负缓存标记，之后滑过也不再重复拉取。
- 播放时只拉当前曲的封面；`cachedArtwork()` 内存优先、磁盘兜底并写回稳定引用，避免 Coil 重新解码造成闪烁。
- 播放页列表与底栏音乐页共享同一套缓存 / 滑动拉取逻辑；展开列表时直接定位当前播放曲。

## 主要页面与代码

- 根导航：`ui/AppRoot.kt`（`Screen` 分支：登录、主界面、视频、图片预览、音频播放页、本地选择、回收站、分享记录）
- 文件页：`ui/screen/files/FilesScreen.kt`、`FilesViewModel.kt`
- 音乐页：`ui/screen/music/MusicScreen.kt`
- 播放器：`ui/screen/player/AudioPlayerScreen.kt`、`PlayerScreen.kt`（视频）、`player/AudioPlaybackManager.kt`、`player/AudioPlaybackService.kt`
- 图片预览：`ui/screen/preview/PreviewScreen.kt`
- 回收站：`ui/screen/recycle/RecycleBinScreen.kt`
- 分享记录：`ui/screen/myshare/MyShareScreen.kt`
- 网络与数据：`data/net/PanApi.kt`、`data/repo/FileRepository.kt`、`data/model/Models.kt`
- 缓存：`data/CacheStore.kt`（音频索引、封面、直链窗口、上传中转）

## 已移除 / 未启用

- **分享深链转存与分享下载**：未接入。`ui/screen/share/ShareScreen.kt` 为遗留代码，不在导航图中；Manifest 仅保留 `ACTION_SEND` 文件分享上传，没有 `pan.baidu.com/s/...`、`bdnetdisk://` 等深链入口。
- **逐关键词搜索生成音频列表**：已移除，音乐页统一使用 `/api/categorylist?category=2`。
- **进入音乐页自动批量预取封面**：已移除，避免静止进入列表就消耗流量；现在只在用户滑动时按需拉取。
- **播放器窗口批量拉封面**：已移除，播放时只拉当前曲。
- **Debug / 探测日志的 Release 输出**：`Diag.kt` 与 `DownloadProbe.kt` 仍保留在源码中但未被业务调用；Release 由 R8 移除所有 `android.util.Log`。

## 构建

### GitHub Actions

推送到 `main` 后，`.github/workflows/build.yml` 会：

1. 配置 JDK 21 与 Gradle 9.9.2；
2. 安装 Android SDK 37.2；
3. 执行 `:app:assembleRelease`，启用 R8 代码压缩、混淆与资源收缩；
4. 上传 APK Artifact；
5. 为 `main` 推送创建 GitHub Release，Release tag 形如 `v1.2.0-<日期>-<run_number>`。

### 本地 Debug

准备 JDK 21、Gradle 9.9.2 和 Android SDK 37.2 后执行：

```bash
gradle :app:assembleDebug
```

Release 构建需要自行提供合法签名文件与 `keystore.properties`。不要把私人签名密码、Cookie 或访问令牌提交到公开仓库。

## 安全、合规与免责声明

- 本项目仅用于学习、研究和个人技术验证，不提供任何网盘服务。
- 使用者必须遵守所在地法律法规、百度网盘服务协议及接口使用规则，不得用于绕过权限、滥用接口、侵犯版权或访问无权使用的数据。
- Cookie 等同于账号访问凭据。Release 已移除 Log，但仍应避免上传日志、截图或配置文件中的登录信息。
- 项目不保证接口长期可用、数据完整、上传下载可靠、账号安全或与官方客户端行为完全一致。
- 使用、编译、安装或分发本项目造成的账号限制、数据丢失、设备故障、隐私泄露或其他损失，由使用者自行承担。
- “百度”“百度网盘”及相关名称、商标和官方视觉资源归其权利人所有。仓库中用于兼容性研究的图标、图片或二进制资源不属于 MIT 授权范围；如有权利问题请提交 Issue。
- 不应将本项目描述为百度官方客户端、授权客户端或安全审计通过的产品。

## AI 生成声明

本项目的大部分源代码、UI 迭代、调试修改和文档由项目维护者通过 AI 编程助手生成或辅助生成。AI 生成内容可能存在逻辑错误、安全问题、无效实现或许可证识别遗漏，且没有经过百度官方审核。使用或贡献代码前请进行人工审查、真机测试和安全检查。

## 开源协议

项目维护者原创部分采用 [MIT License](LICENSE) 发布。

以下内容不包含在 MIT 授权中：

- 第三方依赖及其源码；
- 百度及其他权利人的名称、商标、图标、图片与视觉资源；
- 未由项目维护者原创的二进制库；
- 远端服务、接口、数据和内容。

分发修改版时，请保留本 README、MIT License、AI 生成声明与免责声明，并根据实际使用的第三方组件补充对应许可证。
