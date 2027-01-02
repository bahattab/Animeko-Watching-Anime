# 自动下载与剧集通知

应用自己检查并下载新剧集、发送通知和整理媒体库，不需要外部服务器。代码位于 `app-data` 的 `domain/autodownload`，设置页面位于 `ui-settings` 的 `tabs/autodownload`。
TV 没有下载功能，不注册这些模块。

## 组成

后台工作都实现 `EpisodeAutomation`，启动时各在自己的协程中运行。`EpisodeEventBus` 把剧集事件分发给通知和媒体库整理：

| 实现 | 平台 | 职责 |
|------|------|------|
| `DefaultAutoDownloadService` | 手机、桌面 | 按订阅检查并添加下载 |
| `EpisodeEventMonitor` | 手机、桌面 | 发布 `EpisodeEvent.Aired` 和 `EpisodeEvent.Downloaded` |
| `EpisodeNotifier` | 手机、桌面 | 系统通知 |
| `RemoteNotificationAutomation` | 手机、桌面 | 转发到 Telegram、Discord、ntfy、Gotify、Pushover、Bark 或 Webhook |
| `EpisodeCheckJobScheduler` | 手机 | 安排系统定期唤醒应用检查 |
| `DesktopMediaLibrary` | 桌面 | 整理成 Jellyfin、Emby、Plex 和 Kodi 能识别的目录 |

## 检查订阅

启动 20 秒后检查一次，之后按设置的间隔检查。条目依次检查，每个条目一次最多查询三集，等待最久的优先；没有资源的剧集留到下次。

- 需要下载的是已播出、没看过、没有下载、也没有自动添加过的正片。用户删除自动添加的下载后不会再次添加。默认只包含订阅当天及之后播出的剧集，`downloadAired` 打开时也补全更早的。
- 筛选与选源器相同。订阅指定的字幕组、分辨率和字幕语言必须满足；没有指定的沿用条目和全局偏好。
- 一个合集或同一线路可以一次满足多集，见 `BatchDownloadPlanner`。
- 同一字幕组发布 v2、v3 时下载修正版。修正版下载完成、且该集没有在播放时，下次检查才删除旧版。
- 计费网络上不查询，除非用户允许。
- BT 引擎在后台可能无法启动。添加超过 30 秒时不再等待，由应用作用域继续，期间不重复添加。

条目页的自动下载面板在 Koin 提供 `AutoDownloadService` 时使用应用内订阅，用户自己的 Auto-Bangumi 服务器是次要入口；没有该服务时只显示服务器模式。
条目页关闭开关会删除订阅，设置中的开关只是暂停。两处都用 `ui-foundation` 的 `renderAutoDownloadStatus` 显示状态。

## 事件与通知

`EpisodeEventMonitor` 每小时检查一次在看的条目。第一次见到一个条目时只记录，不通知；播出超过 14 天的剧集不通知。每个事件先保存再发布，崩溃时可能丢失，但不会重复。播放时产生的自动缓存不通知。

Android 由 `EpisodeCheckJobService` 在应用关闭时检查。BT 服务不能从后台启动，这样添加的 BT 下载在下次打开应用时开始；其他下载立即开始，被系统停止后下次继续。

外部渠道不受本机通知开关影响。网络错误、429 和 5xx 重试两次。令牌和地址不写入日志（`hideUrlInLog`），也不参与设置备份。
Webhook 收到 JSON：`event`（`episode_aired`、`download_completed` 或 `test`）、`title`、`message`；真实事件还有 `subject_id`、`subject_name`、`episode_id`、`episode`、`episode_name` 和可能为 `null` 的 `image_url`。

## 媒体库

下载完成的一集放到 `<目录>/<条目名> (<年份>)/Season 01/<条目名> S01E05.<扩展名>`，可以附带 NFO 和封面。优先使用硬链接，不占用额外空间；不在同一磁盘时复制到临时文件再改名。

- 只替换自己创建且之后没有被修改的文件，记录在 `mediaLibraryStore` 中。
- 目录必须已经存在，且不能在应用的下载目录内：应用会清理下载目录中不认识的文件。
- 有新文件 30 秒后请求媒体服务器扫描一次。
