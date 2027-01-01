# 即时配音

播放时把日语对白换成阿拉伯语或英语的合成语音。支持 Android 手机、Windows x64、Linux 和 macOS；Koin 中没有 `LiveDubbingService` 的平台不显示，也不运行。
Windows ARM64 没有 ONNX Runtime 的 Java 构件，不支持。Android 电视没有设置入口。

## 流程

`LiveDubbingExtension` 在设置打开、模型就绪、本机播放器已经打开媒体时调用 `LiveDubbingService.dub`。投屏时不配音。

`LiveDubbingPipeline` 始终比播放位置领先约 90 秒：

1. `FFmpegDubbingAudioSource` 读取一段声音，转为 16 kHz 单声道。
2. `SileroSpeechDetector` 切出一句句对白。句子可以跨越两段。
3. `JapaneseSpeechRecognizer` 识别日语。
4. 用户在翻译设置中选择的 `TranslationBackend` 翻译，一段声音里的各句合并为一次请求。
5. `SupertonicSynthesizer` 合成语音。模型先预测时长，语速按原句时长加 1.5 秒计算，最多 1.5 倍，且不压到下一句。

`DubbingPlayback` 每 50 毫秒按播放位置播放到时间的配音，期间压低原声。迟到超过 2.5 秒的句子跳过；连续跳过三句时，状态显示本机速度不足。
向后跳转 30 秒以内使用已经生成的配音，跳到没有生成的位置时从那里重新开始。

## 播放声音

各平台提供两样东西，由 `createLiveDubbingService` 组装：

| 平台 | 语音 `DubbingAudioOutput` | 压低原声 `OriginalVolumeController` |
|------|------|------|
| Android | `AudioTrackDubbingOutput` | ExoPlayer 的 `volume` |
| 桌面 | `JavaSoundDubbingOutput` | mpv 的 `volume-gain` |

两种压低方式都独立于用户调节的音量。Java Sound 不能变速，倍速播放时由 `stretchSpeech` 先处理语音，音高不变。

## 读取声音

播放器只提前解码几百毫秒，来不及识别和合成，所以声音单独读取一遍。FFmpeg 读的是回环地址上的转发，见[投屏](cast.md)的 “媒体的发布”；
请求头、代理设置和广告过滤都由应用处理。代价是网络视频的数据要多下载一遍。

- 应用内的 FFmpeg 同一时刻只能执行一条命令，缓存合并和投屏转码也用它，所以每次只读 30 秒。
- 它没有裸 PCM 的封装格式。只有一条 `pcm_s16le` 音轨的 MP4，`mdat` 的内容就是连续的采样，由 `Mp4PcmReader` 取出。
- 正在下载的 BT 只能打开一次，播放器已经占用，因此不能配音。

## 模型

`DubbingModels` 列出全部文件、固定版本的地址、大小和 SHA-256。用户在设置中下载，约 560 MB，不随应用安装包提供。
`DubbingModelManager` 支持断点续传，校验通过的文件才会改为正式名字。

用户只需要打开配音：设置中的 “下载并开启” 和播放器上的 `LiveDubbingButton` 都只是把 `LiveDubbingSettings.enabled` 设为 `true`。
`DubbingModelAutoDownloader` 据此下载缺少的模型，在按流量计费的网络上等待，失败后自动重试几次；模型就绪后 `LiveDubbingExtension` 开始配音。

| 用途 | 模型 | 许可证 |
|------|------|--------|
| 语音合成 | Supertonic 3 | OpenRAIL-M，全文随模型下载；它限制用途，并要求说明语音由机器生成 |
| 日语识别 | ReazonSpeech k2 v2 | Apache-2.0 |
| 语音检测 | Silero VAD | MIT |

只使用模型自带的合成声音，不模仿角色或配音演员的声音。

模型由 ONNX Runtime 在一个专用线程上运行，配音结束后释放，约占 0.7 GB 内存。合成慢于播放速度的 0.6 倍时，还原步数从 8 降为 4。

## 测试

- `DubbingPlaybackTest`、`LiveDubbingPipelineTest`、`LiveDubbingExtensionTest`、`DubbingModelManagerTest`、`DubbingModelAutoDownloaderTest`、`JavaSoundDubbingOutputTest`：使用假的模型、声音和播放设备。
- `FFmpegDubbingAudioSourceTest`：用应用内置的 FFmpeg 读取生成的片段。
- `OnnxDubbingEngineTest`：用真正的模型识别和合成。模型不在仓库里，需要用环境变量指定目录：

```shell
ANI_DUBBING_MODELS=/path/to/dubbing-models ANI_DUBBING_SAMPLE=/path/to/japanese-16khz-mono.wav \
  ./gradlew :app:shared:app-data:desktopTest --tests '*OnnxDubbingEngineTest'
```
