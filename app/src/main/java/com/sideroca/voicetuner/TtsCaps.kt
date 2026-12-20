package com.sideroca.voicetuner

/**
 * **模型级**参数能力表（2026-10-15 新建）。
 *
 * 为什么要有它：以前"参数能不能用"只在**百炼**做到逐模型，其余十家是**按形态(shape)一刀切**
 * （`fish` 就全按 fish 判）——用户指出"每个厂商又有不同系列的模型"，这不对。
 *
 * 本表按 **(厂商, 模型)** 精确声明参数集合；查不到的再退到 **厂商级**，最后才回退老逻辑
 * （`TtsModels.supports`），所以**不会比现状更差**。
 *
 * 参数键与界面一致：rate(语速) / pitch(音调) / volume(音量) / seed(种子) /
 * instruction(情绪·风格指令) / langhints(语言提示) / hotfix(纠错表) / extra(额外参数) / ssml
 *
 * ⚠️ 每行都标了出处（2026-10-15 两轮：先核 7 家，再补 xAI / 阶跃 / MiMo / IndexTTS / 系统 / 自定义）。
 */
object TtsCaps {

    private const val SRC_ALI = "阿里云百炼文档 + 本仓库既有核对结论"
    private const val SRC_OPENAI = "OpenAI 文档 audio/speech：gpt-4o-mini-tts 支持 instructions；speed 0.25~4"
    private const val SRC_11L = "ElevenLabs 文档 Models/TTS：**v3 不支持 speed**；audio tags 只在 v3/v4；SSML break 只在 v2 系"
    private const val SRC_MM = "MiniMax 文档 t2a_v2：voice_setting{speed,vol,pitch} + emotion + pronunciation_dict"
    private const val SRC_FISH = "Fish Audio 文档 TTS：prosody.speed 0.5~2 + volume；s1 用圆括号情绪标签，s2 系用方括号；用户实测支持 seed"
    private const val SRC_GROQ = "Groq 文档 TTS/Orpheus：english 支持 vocal directions，arabic-saudi 不支持"
    private const val SRC_GEMINI = "Gemini API 模型页 + Cloud TTS：prompt/style + inline tags，无数值语速/音调；型号已按官方更新"
    private const val SRC_XAI = "docs.x.ai Text to Speech：POST /v1/tts，字段只有 text/voice_id/language/codec/sample_rate/bit_rate"
    private const val SRC_STEP = "platform.stepfun.com 语音合成：input/voice/response_format/sample_rate + extra_body{volume,text_normalization,instruction,pronunciation_map,voice_label}"
    private const val SRC_MIMO = "mimo.mi.com/docs 语音合成：/v1/chat/completions + **api-key 头**；messages(user=指令,assistant=文本) + audio{format,voice}"
    private const val SRC_INDEX = "siliconflow 文档/模型页：POST /v1/audio/speech，speed[0.25,4.0] + response_format；模型 id IndexTeam/IndexTTS-2"

    private fun p(vararg s: String) = s.toSet()

    private const val RATE = "rate"; private const val PITCH = "pitch"; private const val VOL = "volume"
    private const val SEED = "seed"; private const val INSTR = "instruction"; private const val LANG = "langhints"
    private const val HOT = "hotfix"; private const val EXTRA = "extra"; private const val SSML = "ssml"

    /** (厂商, 模型) → 支持的参数 */
    private val byModel: Map<String, Set<String>> = mapOf(
        // 阿里云百炼：ws 系全套；http 系只有语言提示，Instruct 版才有风格指令
        "aliyun-bailian/cosyvoice-v3.5-plus" to p(RATE, PITCH, VOL, SEED, INSTR, HOT, EXTRA, SSML, LANG),
        "aliyun-bailian/cosyvoice-v3-flash" to p(RATE, PITCH, VOL, SEED, INSTR, HOT, EXTRA, SSML, LANG),
        "aliyun-bailian/qwen-audio-3.1-tts-flash" to p(RATE, PITCH, VOL, SEED, INSTR, HOT, EXTRA, SSML, LANG),
        "aliyun-bailian/qwen-audio-3.0-tts-plus" to p(RATE, PITCH, VOL, SEED, INSTR, HOT, EXTRA, SSML, LANG),
        "aliyun-bailian/qwen3-tts-flash" to p(LANG, EXTRA),
        "aliyun-bailian/qwen3-tts-instruct-flash" to p(LANG, INSTR, EXTRA),
        "aliyun-bailian/qwen-tts-latest" to p(LANG, EXTRA),
        "aliyun-bailian/qwen-tts" to p(LANG, EXTRA),

        // OpenAI
        "openai/gpt-4o-mini-tts" to p(INSTR, RATE, EXTRA),

        // ElevenLabs（v3 无 speed）
        "elevenlabs/eleven_v3" to p(SEED, EXTRA),
        "elevenlabs/eleven_v4" to p(RATE, SEED, EXTRA),
        "elevenlabs/eleven_v4_turbo" to p(RATE, SEED, EXTRA),

        // MiniMax
        "minimax/speech-2.8-hd" to p(RATE, VOL, PITCH, INSTR, EXTRA),
        "minimax/speech-2.8-turbo" to p(RATE, VOL, PITCH, INSTR, EXTRA),
        "minimax/speech-2.6-hd" to p(RATE, VOL, PITCH, INSTR, EXTRA),
        "minimax/speech-2.6-turbo" to p(RATE, VOL, PITCH, INSTR, EXTRA),

        // Fish Audio
        // 2026-10-20 用户实测：Fish Audio 的模型支持 seed（骰子）。以前这里漏了 SEED，界面把它置灰了。
        "fish/s2.1-pro-free" to p(RATE, VOL, INSTR, EXTRA, SEED),
        "fish/s2.1-pro" to p(RATE, VOL, INSTR, EXTRA, SEED),
        "fish/s2-pro" to p(RATE, VOL, INSTR, EXTRA, SEED),
        "fish/s1" to p(RATE, VOL, INSTR, EXTRA, SEED),

        // Groq（只有 orpheus 两个；只有 english 支持 vocal directions）
        "groq/canopylabs/orpheus-v1-english" to p(EXTRA),
        "groq/canopylabs/orpheus-arabic-saudi" to p(EXTRA),

        // Gemini（prompt/style + inline tags）—— 2026-10-15 按官方模型页更新在售型号
        "gemini/gemini-3.8-flash-tts" to p(EXTRA),
        "gemini/gemini-3.8-flash-lite-tts" to p(EXTRA),
        "gemini/gemini-2.5-flash-preview-tts" to p(EXTRA),
        "gemini/gemini-2.5-pro-preview-tts" to p(EXTRA),

        // xAI：POST /v1/tts 只有 text / voice_id / language / codec / sample_rate / bit_rate
        //      → 没有风格指令、没有数值语速。language 对应我们的「语言提示」。
        "xai/grok-tts" to p(LANG, EXTRA),

        // 阶跃 StepFun：input / voice / response_format / sample_rate
        //      + extra_body{volume, text_normalization, instruction(≤200字), pronunciation_map, voice_label}
        //      ⚠️ 现行文档里**没有 speed**；本仓库 v0.5.14 曾核过"语速 0.5~2"，先保留放行（被忽略无副作用）。
        "step/stepaudio-2.5-tts" to p(INSTR, VOL, RATE, LANG, EXTRA),
        "step/step-tts-mini" to p(INSTR, VOL, RATE, LANG, EXTRA),

        // MiMo 小米：messages（user=自然语言指令 / assistant=待合成文本）+ audio{format, voice}
        //      没有数值语速/音调/音量/种子；指令与 audio tags 都支持。
        "mimo/mimo-v2.5-tts" to p(INSTR, EXTRA),
        "mimo/mimo-v2.5-tts-voiceclone" to p(INSTR, EXTRA),
        "mimo/mimo-v2.5-tts-voicedesign" to p(INSTR, EXTRA),

        // IndexTTS（开源；本 App 按硅基流动托管接入）：POST {base}/audio/speech
        //      参数：model / input / voice / speed[0.25,4.0] / response_format / gain
        "index-tts/IndexTeam/IndexTTS-2" to p(RATE, EXTRA),

        // 本机系统 TTS：TextToSpeech.setSpeechRate / setPitch
        "system/系统引擎" to p(RATE, PITCH)
    )

    /**
     * 厂商级兜底（模型不在上表时用）——只写核实到厂商级的结论。
     *
     * seed（骰子）支持现状（2026-10-20 逐家核对）：
     *  - 已放行：百炼 CosyVoice/Qwen-Audio(ws)、ElevenLabs、Fish Audio（用户实测）、自定义渠道
     *  - 不放行：OpenAI / Groq Orpheus / MiniMax T2A / StepFun / Gemini TTS / xAI / MiMo / IndexTTS(硅基流动) / 系统 TTS
     *    这些家的官方 TTS 请求体里**没有** seed 字段；硬塞可能 422，也会让界面显示一个不生效的种子。
     *  - 特别说明：Gemini 的 GenerateContentConfig 有 seed（0~20），但 speech-generation 文档没把它列为 TTS 参数；
     *    暂不放行，避免“看起来能复现、实际不保证”。
     */
    private val byVendor: Map<String, Set<String>> = mapOf(
        "openai" to p(INSTR, RATE, EXTRA),
        "groq" to p(EXTRA),
        "elevenlabs" to p(RATE, SEED, EXTRA),
        "minimax" to p(RATE, VOL, PITCH, INSTR, EXTRA),
        "fish" to p(RATE, VOL, INSTR, EXTRA, SEED),
        "gemini" to p(EXTRA),
        "xai" to p(LANG, EXTRA),
        "step" to p(INSTR, VOL, RATE, LANG, EXTRA),
        "mimo" to p(INSTR, EXTRA),
        "index-tts" to p(RATE, EXTRA),
        "system" to p(RATE, PITCH),
        "custom" to p(EXTRA, SEED)          // 自定义渠道：端点由用户填，种子也放行（支持就用）
    )

    /** 逐家出处（给人看，也写进 README） */
    val sources: List<Pair<String, String>> = listOf(
        "阿里云百炼" to SRC_ALI,
        "OpenAI" to SRC_OPENAI,
        "ElevenLabs" to SRC_11L,
        "MiniMax" to SRC_MM,
        "Fish Audio" to SRC_FISH,
        "Groq" to SRC_GROQ,
        "Gemini" to SRC_GEMINI,
        "xAI" to SRC_XAI,
        "Step 阶跃" to SRC_STEP,
        "MiMo 小米" to SRC_MIMO,
        "IndexTTS（硅基流动托管）" to SRC_INDEX,
        "本机系统 TTS" to "Android TextToSpeech：setSpeechRate / setPitch",
        "自定义渠道" to "端点由用户填：只放行「额外参数」与「种子」（服务支持就用，不支持会被忽略）"
    )

    /** 该 (厂商,模型) 的已核能力集；null = 本表没有 → 调用方回退老逻辑 */
    fun of(providerId: String?, modelId: String?): Set<String>? {
        if (providerId.isNullOrBlank()) return null
        val m = modelId?.trim().orEmpty()
        if (m.isNotBlank()) {
            byModel["$providerId/$m"]?.let { return it }
            val base = m.replace(Regex("-\\d{4}-\\d{2}-\\d{2}$"), "")   // 带日期的快照
            if (base != m) byModel["$providerId/$base"]?.let { return it }
        }
        return byVendor[providerId]
    }

    /** 本表有没有这家/这个模型的已核数据 */
    fun verified(providerId: String?, modelId: String?): Boolean = of(providerId, modelId) != null
    /** 正文内标签语法（智能填参第二条请求用） */
    data class TagSpec(val supported: Boolean, val guide: String)

    /**
     * 当前 (厂商, 模型) 是否支持正文内情感/音频标签，以及正确写法。
     * 依据：TTS-PROVIDERS.md + 各厂商官方文档（2026-12-16 复核）。
     */
    fun tagSpec(providerId: String?, modelId: String?): TagSpec {
        val pid = providerId.orEmpty()
        val m = modelId?.trim().orEmpty()
        return when (pid) {
            "aliyun-bailian" -> if (TtsModels.supports(pid, m, INSTR))
                TagSpec(false, "该模型不识别正文内情感标签；情绪/语气请写在「情绪/风格指令」字段，正文不要加 [标签]。")
            else
                TagSpec(false, "该模型不支持风格指令，也不支持正文标签；正文保持原样，不要加任何标签。")

            "openai" -> TagSpec(false, "该模型不识别正文内方括号标签；风格/情绪请写在 instructions（「情绪/风格指令」）里，正文不要加标签。")

            "groq" -> if (m.contains("english", ignoreCase = true))
                TagSpec(true, "支持正文内英文方括号 vocal directions，例如 [cheerful]、[sad]、[excited]、[whisper]，放在对应句子前。")
            else
                TagSpec(false, "该模型不支持 vocal directions / 正文标签；正文保持原样，不要加标签。")

            "step" -> TagSpec(true, "支持正文内圆括号 inline 指令，例如（轻声）、（放慢）、（加重），放在对应句子前；也可配合全局风格指令（≤200字）。")

            "xai" -> TagSpec(false, "该模型不支持风格指令或正文标签；正文保持原样，不要加任何标签。")

            "elevenlabs" -> TagSpec(true, "支持正文内方括号 audio tags，例如 [whisper]、[sighs]、[excited]、[laughs]，可用自然语言描述，放在对应句子/片段前。")

            "minimax" -> TagSpec(false, "该模型不识别正文内方括号标签；情绪由全局 emotion 参数表达（happy/sad/angry/fearful/disgusted/surprised/calm/fluent/whisper），正文保持原样，自然语言风格指令写进「情绪/风格指令」。")

            "fish" -> if (m == "s1")
                TagSpec(true, "该模型（s1）使用圆括号情绪标签，例如 (happy)、(sad)、(angry)、(excited)，放在对应句子前；不要用方括号。")
            else
                TagSpec(true, "该模型（S2/S2.1）使用方括号自然语言情绪/语气提示，例如 [happy]、[whispering]、[excited]、[laugh]，放在对应句子前。")

            "gemini" -> TagSpec(true, "支持正文内标签：可用方括号音频标签（如 [excited]、[whisper]、[determination]）或尖括号人声事件（如 <breath>、<sigh>、<short pause>），放在对应位置；风格也可写在自然语言指令里。")

            "mimo" -> TagSpec(true, "支持在正文任意位置插入方括号音频标签，例如 [低声耳语]、[放声大笑]、[叹气]、[停顿]、[咳嗽] 等，用来细粒度控制语气/情绪/表达。")

            "index-tts" -> TagSpec(false, "该模型不支持正文标签；正文保持原样，不要加标签。")

            "system" -> TagSpec(false, "本机系统 TTS 不支持正文标签；正文保持原样，不要加标签。")

            "custom" -> TagSpec(false, "自定义渠道是否支持正文标签未知；默认不要加标签，保持正文原样，风格指令按服务端需要填写。")

            else -> TagSpec(false, "当前模型未知是否支持正文标签；默认不要加标签，保持正文原样。")
        }
    }

    /**
     * 各 (厂商, 模型) 的种子可用范围（null = 不支持）。
     * 百炼 CosyVoice / Qwen-Audio：官方 [0, 65535]；ElevenLabs：官方 integer [0, 4294967295]；
     * Fish / 自定义：按现有实测/透传保留 [0, 65535]。
     */
    fun seedRange(providerId: String?, modelId: String?): LongRange? {
        if (!TtsModels.supports(providerId, modelId, SEED)) return null
        return when (providerId) {
            "elevenlabs" -> 0L..4294967295L
            else -> 0L..65535L
        }
    }

}
