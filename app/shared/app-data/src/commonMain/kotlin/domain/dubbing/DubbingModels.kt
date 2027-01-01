/*
 * Copyright (C) 2024-2026 OpenAni and contributors.
 *
 * 此源代码的使用受 GNU AFFERO GENERAL PUBLIC LICENSE version 3 许可证的约束, 可以在以下链接找到该许可证.
 * Use of this source code is governed by the GNU AGPLv3 license, which can be found at the following link.
 *
 * https://github.com/open-ani/ani/blob/main/LICENSE
 */

package me.him188.ani.app.domain.dubbing

import me.him188.ani.app.data.models.preference.DubbingVoice

/**
 * 配音所需的一个模型文件.
 *
 * @property name 在模型目录中的文件名.
 * @property sha256 内容的校验和. 下载地址都指向固定的版本, 内容不符的文件不会被使用.
 */
data class DubbingModelFile(
    val name: String,
    val url: String,
    val size: Long,
    val sha256: String,
)

/**
 * 配音使用的全部模型文件.
 *
 * - 语音合成: [Supertonic 3](https://huggingface.co/Supertone/supertonic-3), OpenRAIL-M 许可证. 许可证要求随模型提供其全文,
 *   所以它也在列表里; 它限制用途, 例如必须说明语音由机器生成, 不得冒充他人.
 * - 日语识别: [ReazonSpeech k2 v2](https://huggingface.co/reazon-research/reazonspeech-k2-v2), Apache-2.0.
 * - 语音检测: [Silero VAD](https://github.com/snakers4/silero-vad), MIT.
 * - 阿拉伯语标音: [CATT](https://github.com/abjadai/catt), Apache-2.0. 压缩包内是两个 ONNX 文件.
 */
object DubbingModels {
    const val VAD = "silero_vad.onnx"
    const val ARABIC_DIACRITIZER = "ar_diacritizer.zip"
    const val ASR_ENCODER = "asr_encoder.onnx"
    const val ASR_DECODER = "asr_decoder.onnx"
    const val ASR_JOINER = "asr_joiner.onnx"
    const val ASR_TOKENS = "asr_tokens.txt"
    const val TTS_DURATION_PREDICTOR = "tts_duration_predictor.onnx"
    const val TTS_TEXT_ENCODER = "tts_text_encoder.onnx"
    const val TTS_VECTOR_ESTIMATOR = "tts_vector_estimator.onnx"
    const val TTS_VOCODER = "tts_vocoder.onnx"
    const val TTS_INDEXER = "tts_unicode_indexer.json"

    fun voiceFileName(voice: DubbingVoice): String = "tts_voice_${voice.styleName}.json"

    private const val SUPERTONIC =
        "https://huggingface.co/Supertone/supertonic-3/resolve/724fb5abbf5502583fb520898d45929e62f02c0b"
    private const val REAZON =
        "https://huggingface.co/reazon-research/reazonspeech-k2-v2/resolve/291488c8151be24d7da4bf7af26e533fad96e407"

    val files: List<DubbingModelFile> = listOf(
        DubbingModelFile(
            "tts_LICENSE.txt", "$SUPERTONIC/LICENSE", 15007,
            "0d944a9110fed9a9602d60e0423a272903e7bd21ab060490774efc77c2275e9f",
        ),
        DubbingModelFile(
            VAD, "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", 643854,
            "9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6",
        ),
        DubbingModelFile(
            ARABIC_DIACRITIZER, "https://github.com/abjadai/catt/releases/download/v2/eo_model_onnx.zip", 72109998,
            "5343bfdfda70c981b587811b79348b8dde91f65c0a551ca98f232ea5cb62ceac",
        ),
        DubbingModelFile(
            ASR_TOKENS, "$REAZON/tokens.txt", 45754,
            "2c3ac659818a48a0c04010e0593bbc4d7c8a24a054340b01131499c05fd52def",
        ),
        DubbingModelFile(
            ASR_JOINER, "$REAZON/joiner-epoch-99-avg-1.int8.onnx", 2696970,
            "49cc7ea1d3d35a40a27442db5e89996da64bf0e683a903dce76e99e57a12e4de",
        ),
        DubbingModelFile(
            ASR_DECODER, "$REAZON/decoder-epoch-99-avg-1.int8.onnx", 2959337,
            "8f0bff94d38797b03b762634ed03211a8e303d06cc4603cdd0cf4199d6eb1485",
        ),
        DubbingModelFile(
            ASR_ENCODER, "$REAZON/encoder-epoch-99-avg-1.int8.onnx", 154670139,
            "2c7bd08a8a99f9ddd0d9e458456577b1f6279214e51426f114f9eced44c54e1d",
        ),
        DubbingModelFile(
            TTS_INDEXER, "$SUPERTONIC/onnx/unicode_indexer.json", 277676,
            "9bf7346e43883a81f8645c81224f786d43c5b57f3641f6e7671a7d6c493cb24f",
        ),
        DubbingModelFile(
            voiceFileName(DubbingVoice.FEMALE), "$SUPERTONIC/voice_styles/F1.json", 292046,
            "bbdec6ee00231c2c742ad05483df5334cab3b52fda3ba38e6a07059c4563dbc2",
        ),
        DubbingModelFile(
            voiceFileName(DubbingVoice.MALE), "$SUPERTONIC/voice_styles/M1.json", 291748,
            "e35604687f5d23694b8e91593a93eec0e4eca6c0b02bb8ed69139ab2ea6b0a5b",
        ),
        DubbingModelFile(
            TTS_DURATION_PREDICTOR, "$SUPERTONIC/onnx/duration_predictor.onnx", 3700147,
            "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db",
        ),
        DubbingModelFile(
            TTS_TEXT_ENCODER, "$SUPERTONIC/onnx/text_encoder.onnx", 36416150,
            "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff",
        ),
        DubbingModelFile(
            TTS_VOCODER, "$SUPERTONIC/onnx/vocoder.onnx", 101424195,
            "085de76dd8e8d5836d6ca66826601f615939218f90e519f70ee8a36ed2a4c4ba",
        ),
        DubbingModelFile(
            TTS_VECTOR_ESTIMATOR, "$SUPERTONIC/onnx/vector_estimator.onnx", 256534781,
            "883ac868ea0275ef0e991524dc64f16b3c0376efd7c320af6b53f5b780d7c61c",
        ),
    )

    val totalSize: Long = files.sumOf { it.size }
}

/**
 * 在本机翻译对白的模型: [Hy-MT3 1.8B](https://huggingface.co/litert-community/Hy-MT3-1.8B), Apache-2.0.
 */
object DubbingTranslationModel {
    const val MODEL = "translation.litertlm"

    private const val HY_MT3 =
        "https://huggingface.co/litert-community/Hy-MT3-1.8B/resolve/8d7f0b21b453264482d1a44798fc4c44777f04d5"

    val files: List<DubbingModelFile> = listOf(
        DubbingModelFile(
            "translation_LICENSE.txt", "$HY_MT3/LICENSE.txt", 9673,
            "974b62424d5627567283a4808181293e3ea53894cea7e75341d8e9f5f1b874cc",
        ),
        DubbingModelFile(
            MODEL, "$HY_MT3/Hy-MT3-1.8B_int8.litertlm", 1827115008,
            "3f85ee21ad6b1b86991a5510ec4669098cea54763a9c46b6aad4d8936d265963",
        ),
    )
}
