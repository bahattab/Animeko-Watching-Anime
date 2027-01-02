# 即时配音

播放时把日语对白换成阿拉伯语或英语的合成语音。支持 Android 手机和电视、Windows x64、Linux 和 macOS；Koin 中没有 `LiveDubbingService` 的平台不显示，也不运行。
Windows ARM64 没有 ONNX Runtime 的 Java 构件，不支持。

## 流程

`LiveDubbingExtension` 在设置打开、模型就绪、本机播放器已经打开媒体时调用 `LiveDubbingService.dub`。投屏时不配音。

`LiveDubbingPipeline` 始终比播放位置领先约 90 秒：

1. `FFmpegDubbingAudioSource` 读取一段声音，转为 16 kHz 单声道。
2. `SileroSpeechDetector` 切出一句句对白。句子可以跨越两段。
3. `JapaneseSpeechRecognizer` 识别日语。
4. `joinSentences` 合并被短暂停顿切开的句子，再由 `DubbingTranslator` 分批翻译，见[翻译](#翻译)。
5. `ArabicDiacritizer` 为阿拉伯语补上标音，`SupertonicSynthesizer` 合成语音。模型先预测时长，语速按原句时长加 1.5 秒计算，最多 1.5 倍，且不压到下一句。

`DubbingPlayback` 每 50 毫秒按播放位置播放到时间的配音，期间压低原声。迟到超过 2.5 秒的句子跳过；连续跳过三句时，状态显示本机速度不足。
向后跳转 30 秒以内使用已经生成的配音，跳到没有生成的位置时从那里重新开始。

## 翻译

用户在 `DubbingTranslation` 中选择翻译方式，设置里可以试译一段对白来比较效果和速度：

| 方式 | 实现 | 对白文字发送到 |
|------|------|------|
| 本机模型 | `OnDeviceDubbingTranslator` | 英语：通常不发送，来不及时发送原文；阿拉伯语：英语译文发送给翻译设置中的服务 |
| 自己的 AI 服务 | `ApiDubbingTranslator` | 用户选择的服务 |
| 免费在线翻译 | `OnlineDubbingTranslator` | 翻译设置中的服务 |

用户没有选择时，内存约 8 GB 以上的设备使用本机模型，其他设备使用在线翻译，见 `LiveDubbingService.translationOf`。

- 本机模型直接把日语译为阿拉伯语时容易误解省略的主语，还会混入方言，所以先译为英语，再由在线翻译译为阿拉伯语；在线翻译不可用时仍用本机模型。
- 前几句的译文作为参考交给模型。跳转播放位置后从头开始。
- 本机模型没有下载完、无法运行，或预计来不及时，用在线翻译代替。AI 服务拒绝翻译某段时同样如此；密钥或网络有问题时不代替，而是显示 `DubbingFailure.API`。
- AI 服务中 Claude 使用 Messages 接口，其他使用与 OpenAI 兼容的 Chat Completions 接口。密钥保存在应用设置中，只发送给所选的服务，切换服务时清除。

阿拉伯语配音始终使用带完整标音和鼻音的标准语。`ArabicDiacritizer` 保留译文已有的标音，只补上缺少的。
句末按标准语的停顿规则朗读（`applyPauses`）：省略词尾短元音，ة 读作 h。文字中的标音不变，只影响交给语音模型的内容。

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

`DubbingModels` 列出全部文件、固定版本的地址、大小和 SHA-256。用户在设置中下载，约 630 MB，不随应用安装包提供。
`DubbingModelManager` 支持断点续传，校验通过的文件才会改为正式名字。

用户只需要打开配音，以下入口都只修改 `LiveDubbingSettings`：

- 播放页视频下方的 `LiveDubbingSection`：阿拉伯语和英语各一个按钮，同时显示下载进度和配音状态。投屏时不显示。
- 播放器上的 `LiveDubbingButton`：用当前语言开关，全屏时也可用。
- 电视播放器的 `TvPlayerPanel.Dubbing`。电视上没有声音、音量和翻译方式的设置。
- 设置中的 “下载并开启”。

`DubbingModelAutoDownloader` 据此下载缺少的模型，在按流量计费的网络上等待，失败后自动重试几次；模型就绪后 `LiveDubbingExtension` 开始配音。

| 用途 | 模型 | 许可证 |
|------|------|--------|
| 语音合成 | Supertonic 3 | OpenRAIL-M，全文随模型下载；它限制用途，并要求说明语音由机器生成 |
| 日语识别 | ReazonSpeech k2 v2 | Apache-2.0 |
| 语音检测 | Silero VAD | MIT |
| 阿拉伯语标音 | CATT (encoder-only) | Apache-2.0 |
| 本机翻译，可选 | Hy-MT3 1.8B (int8) | Apache-2.0 |

只使用模型自带的合成声音，不模仿角色或配音演员的声音。

翻译模型在 `DubbingTranslationModel` 中单独列出，约 1.8 GB，只在选择本机翻译时下载到 `translation` 子目录。它由 LiteRT-LM 在 CPU 上运行；
运行库第一次加载时在模型旁边生成同样大小的缓存，因此共占约 3.7 GB 存储。运行时约占 0.7 GB 内存，另有约 1.8 GB 是可以换出的文件映射。没有 Intel Mac 和 32 位 Android 的运行库。

其他模型由 ONNX Runtime 在一个专用线程上运行，配音结束后释放，约占 0.7 GB 内存。合成慢于播放速度的 0.6 倍时，还原步数从 8 降为 4。

## 测试

- `DubbingTranslatorTest`、`ArabicDiacritizerTest`、`DubbingPlaybackTest`、`LiveDubbingPipelineTest`、`LiveDubbingExtensionTest`、`DubbingModelManagerTest`、`DubbingModelAutoDownloaderTest`、`JavaSoundDubbingOutputTest`：使用假的模型、声音和播放设备。
- `FFmpegDubbingAudioSourceTest`：用应用内置的 FFmpeg 读取生成的片段。
- `OnnxDubbingEngineTest`：用真正的模型识别和合成。模型不在仓库里，需要用环境变量指定目录：

```shell
ANI_DUBBING_MODELS=/path/to/dubbing-models ANI_DUBBING_SAMPLE=/path/to/japanese-16khz-mono.wav \
  ./gradlew :app:shared:app-data:desktopTest --tests '*OnnxDubbingEngineTest'
```
