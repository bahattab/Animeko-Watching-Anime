<div align="center">

<img src=".github/assets/logo.png" alt="Animeko" width="128"/>

# Animeko

**English** · [العربية](README.ar.md)

| Stable | Beta | Community |
|:---:|:---:|:---:|
| [![Stable](https://img.shields.io/github/release/open-ani/ani.svg?maxAge=3600&label=Stable&labelColor=06599d&color=043b69)](https://github.com/open-ani/ani/releases/latest) | [![Beta](https://img.shields.io/github/v/release/open-ani/ani.svg?maxAge=3600&label=Beta&labelColor=2c2c47&color=1c1c39&include_prereleases)](https://github.com/open-ani/ani/releases) | [![Group](https://img.shields.io/badge/Telegram-2CA5E0?style=flat-squeare&logo=telegram&logoColor=white)](https://t.me/openani) |

</div>

[dmhy]: http://www.dmhy.org/

[Bangumi]: http://bangumi.tv

[ddplay]: https://www.dandanplay.com/

[Compose Multiplatform]: https://www.jetbrains.com/compose-multiplatform/

[acg.rip]: https://acg.rip

[Mikan]: https://mikanani.me/

[Ikaros]: https://ikaros.run/

[Kotlin Multiplatform]: https://kotlinlang.org/docs/multiplatform.html

[ExoPlayer]: https://developer.android.com/media/media3/exoplayer

[VLC]: https://www.videolan.org/vlc/

[libtorrent]: https://libtorrent.org/

Animeko is an all-in-one app for finding, following and watching anime. It syncs your watch history
with [Bangumi][Bangumi], combines many video sources, and supports downloads and danmaku (comments that scroll over the video).

> This repository is a fork of [open-ani/animeko](https://github.com/open-ani/animeko). It adds a complete English and
> Arabic interface, automatic translation of online content, and permanent hiding of adult content.

## Features

### Your language

- The whole interface is available in English and Arabic (right-to-left), plus Simplified and Traditional Chinese. English is the default; you can change it in settings.
- Titles, summaries, comments, tags and danmaku are translated into the interface language as they appear. Chinese interfaces show the original text.
- Android phones and TVs, Windows x64 and Linux: live dubbing of Japanese speech into Arabic or English with an AI-generated voice that runs on the device (trial). Tap Arabic or English under "Dubbing" below the video (on a TV, the Dubbing button in the player). The first time, this downloads the voice models over Wi-Fi (about 630 MB), then dubbing turns on. Choose how the dialogue is translated: a model on the device (1.8 GB more), your own AI service through an API key, or free online translation, and try each one in the settings. Arabic is spoken in fully vocalised Modern Standard Arabic.

> By default, this text is sent to Google Translate's public web endpoint, which has no availability guarantee.
> In settings you can use your own LibreTranslate server instead, or turn translation off.

### No adult content, no advertisements

- Adult titles are hidden on every platform, including Android TV. They cannot be opened or played, and there is no setting to turn them on.
- The advertisements and announcements that the upstream server sends are never shown.

### Browse titles and community ratings from [Bangumi][Bangumi]

| <img src=".readme/images/en/subject-details.png" alt="" width="200"/> | <img src=".readme/images/en/subject-rating.png" alt="" width="200"/> |
|:---:|:---:|

### Find shows by airing schedule or tag

| <img src=".readme/images/en/anime-schedule.png" alt="" width="200"/> | <img src=".readme/images/en/search-by-tag.png" alt="" width="200"/> |
|:---:|:---:|

### Synced watch progress

- Progress updates by itself when you finish an episode.
- Open the app and continue where you stopped.

| <img src=".readme/images/en/subject-collection.png" alt="" width="200"/> | <img src=".readme/images/en/home.png" alt="" width="200"/> |
|:---:|:---:|

### Many sources in one place

- [Video sources](https://github.com/creamycake-anime/ani-subs) are combined and picked automatically. BitTorrent, Jellyfin, Emby and custom sources are supported too.
- Danmaku come from [DanDanPlay][ddplay] and from Animeko's own [danmaku service](https://danmaku-cn.myani.org/swagger/index.html).

| <img src=".readme/images/en/mediaselector-simple.png" alt="" width="200"/> | <img src=".readme/images/en/mediaselector-detailed.png" alt="" width="200"/> | <img src=".readme/images/en/episode.png" alt="" width="200"/> |
|:---:|:---:|:---:|

### Offline viewing

- Episodes from every source can be downloaded.
- "Auto download" on a show's page downloads its new episodes by itself, with the release group, quality and subtitle language you choose. It can fill in earlier episodes and replace a release with its corrected version (v2). No server is needed. Manage the shows in Settings → Auto download. Phones and computers only.
- Notifications when a new episode of a show you are watching is out and when a download finishes, on the device and, if you like, through Telegram, Discord, ntfy, Gotify, Pushover, Bark or your own webhook.
- On a computer, finished episodes can be organised into a folder that Jellyfin, Emby, Plex and Kodi recognise, without using extra space when it is on the same disk.
- If you already run an [Auto-Bangumi](https://github.com/EstrellaXD/Auto_Bangumi) 4 server, the same button can subscribe there instead.

| <img src=".readme/images/en/cache-list.png" alt="" width="200"/> |
|:---:|

| <img src=".readme/images/en/pc-downloads.png" alt="" width="600"/> |
|:---:|

### Phones, tablets, TVs and desktops

| <img src=".readme/images/en/player-fullscreen.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/en/pc-home.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/en/pc-search.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/en/pc-subject-details.png" alt="" width="600"/> |
|:---:|

### Personal settings

| <img src=".readme/images/en/danmaku-settings.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/en/theme-settings.png" alt="" width="200"/> | <img src=".readme/images/en/media-preferences.png" alt="" width="200"/> |
|:---:|:---:|

> The screenshots are rendered from this app's own interface with sample data. Titles are fictional and covers are generated placeholders.

## Download

Animeko runs on Android (phones, tablets and TV), iOS, Windows, macOS and Linux.

**[Download this fork](https://github.com/bahattab/Animeko-Watching-Anime/releases/latest)** for Windows, Android (phones, tablets and TV) and Linux. On a TV, install `Animeko-android-tv.apk`.
The app does not update itself: new versions are published on the [releases page](https://github.com/bahattab/Animeko-Watching-Anime/releases).

The official [stable and beta versions](https://animeko.org/downloads/) are built by the upstream project and do not include this fork's changes.

For other systems, [build it yourself](docs/contributing/building.md) (guide in Chinese). For Android:

```bash
./gradlew :app:android:assembleDefaultDebug
```

For Android TV:

```bash
./gradlew :app:android:assembleTvDebug
```

## Technical overview

- [Kotlin Multiplatform][Kotlin Multiplatform] project with a [Compose Multiplatform][Compose Multiplatform] interface.
- Built-in BitTorrent engine based on [libtorrent][libtorrent], tuned for watching while downloading.
- Danmaku engine with a public danmaku server and online sources.
- [Video player](https://github.com/open-ani/mediamp) for every platform.
- Built-in [dmhy][dmhy] and [Mikan][Mikan] sources, a custom source editor and automatic source selection.

Pull requests are welcome. See the [contributing guide](docs/contributing/README.md) (in Chinese).

## FAQ

### Where do the videos come from?

All video comes from the internet; Animeko stores and provides none. There are two kinds of sources: BitTorrent, where people on the
public peer-to-peer network share files, and online sources, which are other video sites. Online sources currently use
[creamycake ani-subs](https://github.com/creamycake-anime/ani-subs).

When you use BitTorrent, Animeko also shares (seeds) data with others. Its fingerprint is `-AL4123-`, where `4123` stands for version `4.12.3`,
and its user agent looks like `ani_libtorrent/4.12.3`.

### Where do danmaku come from?

Danmaku sent in the app go to Animeko's own public server and are linked to your Bangumi username to prevent abuse.
Animeko also loads danmaku from [DanDanPlay][ddplay], which collects them from other platforms such as Bilibili and Bahamut.
