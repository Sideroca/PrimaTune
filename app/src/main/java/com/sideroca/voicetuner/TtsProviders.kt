package com.sideroca.voicetuner

/**
 * 厂商目录（P1）：内置几家 + 每家"形态(shape)"，形态决定用哪个客户端。
 *
 * shape:
 *  - "dashscope" → 阿里云百炼（内部再按模型分 ws / http，见 DashScopeClient + QwenTtsClient）
 *  - "openai"    → OpenAI 兼容：POST {base}/audio/speech，Bearer 鉴权，直接返回音频二进制
 *  - "xai"       → xAI：POST {base}/tts，参数名不同（text / voice_id / language）
 *
 * 模型清单只放**最近两代**（分系列则每系列两代）；未核实的用注释标明。
 */
object TtsProviders {

    data class P(
        val id: String,
        val name: String,
        val baseUrl: String,
        val shape: String,
        val keyHint: String,
        val models: List<String>,
        /** 是否支持"声音复刻/克隆"。目前只有百炼实现；Fish / ElevenLabs / MiniMax 计划中 */
        val canClone: Boolean = false,
        /** 端点预设（Base URL 下拉里的候选；第一项视为"推荐"） */
        val presets: List<String> = emptyList(),
        /**
         * 该厂商**支持**的输出格式（keys；清单见 MainActivity.formats）。
         * 主页「格式」下拉按它过滤 —— **不可能选的就不显示**（而不是列出来再置灰）。
         * 默认＝全部；写死的厂商（ElevenLabs/MiniMax 固定 mp3、Gemini/MiMo 固定 wav…）各自声明。
         */
        val formats: List<String> = listOf("wav24", "wav48", "wav16", "mp3_256", "mp3_128")
    )

    val all: List<P> = listOf(
        P(
            "aliyun-bailian", "阿里云百炼", "https://dashscope.aliyuncs.com", "dashscope", "sk-ws-…",
            TtsModels.all.map { it.id }, canClone = true      // 目前唯一已实现复刻的厂商
        ),
        P(
            "openai", "OpenAI", "https://api.openai.com/v1", "openai", "sk-…",
            listOf("gpt-4o-mini-tts"),          // 官方 models 页已核实；tts-1 / tts-1-hd 属旧代
            formats = listOf("mp3_256", "mp3_128")
        ),
        P(
            "groq", "Groq", "https://api.groq.com/openai/v1", "openai", "gsk_…",
            // 2026-10-15 按 Groq 官方 TTS 文档核过：官方只列 orpheus 这两个
            // （english 支持 vocal directions＝风格标签；arabic-saudi 不支持）。
            // 旧的 playai-tts 已不在官方在售清单里 → 移除，避免用户选中后必失败。
            listOf("canopylabs/orpheus-v1-english", "canopylabs/orpheus-arabic-saudi"),
            formats = listOf("wav24", "mp3_256", "mp3_128")
        ),
        P(
            "step", "Step 阶跃星辰", "https://api.stepfun.com/v1", "openai", "…",
            // 2026-10-15 官方文档核实：在售为下面两个（旧的 stepaudio-3-tts 文档里没有）
            listOf("stepaudio-2.5-tts", "step-tts-mini"),
            formats = listOf("mp3_256", "mp3_128")
        ),
        P(
            "xai", "xAI", "https://api.x.ai/v1", "xai", "xai-…",
            // 2026-10-15 官方文档核实：POST /v1/tts **没有 model 字段**（只有 text/voice_id/language/codec）
            listOf("grok-tts"),
            formats = listOf("mp3_256", "mp3_128")
        ),

        P(
            "elevenlabs", "ElevenLabs", "https://api.elevenlabs.io", "elevenlabs", "xi-…",
            listOf("eleven_v4", "eleven_v4_turbo", "eleven_v3"),      // 官方 openapi 已核实（最近两代）
            formats = listOf("mp3_256", "mp3_128")                    // 我们固定 mp3 输出
        ),
        P(
            "minimax", "MiniMax", "https://api.minimax.io/v1", "minimax", "eyJ…",
            listOf("speech-2.8-hd", "speech-2.8-turbo", "speech-2.6-hd", "speech-2.6-turbo"),
            formats = listOf("mp3_256", "mp3_128")                    // 客户端固定 mp3
        ),
        P(
            "fish", "Fish Audio", "https://api.fish.audio", "fish", "…",
            listOf("s2.1-pro-free", "s2.1-pro", "s2-pro", "s1"),  // s2.1-pro-free = 官方免费档（Fair Use 不限量）
            canClone = true                                       // 【已实测】建音色 + 免费档合成均通过
        ),

        P(
            "gemini", "Gemini", "https://generativelanguage.googleapis.com", "gemini", "AIza…",
            // 2026-10-15 官方模型页核实（Gemini API 现役 TTS）
            listOf("gemini-3.8-flash-tts", "gemini-3.8-flash-lite-tts",
                "gemini-2.5-pro-preview-tts", "gemini-2.5-flash-preview-tts"),
            formats = listOf("wav24", "wav48", "wav16")
        ),
        P(
            // 2026-10-15 官方文档（mimo.mi.com/docs）核实：地址 api.xiaomimimo.com/v1、
            // 鉴权头是 **api-key**（不是 Bearer）、模型 id 全小写；三个变体。
            "mimo", "MiMo 小米", "https://api.xiaomimimo.com/v1", "mimo", "…",
            listOf("mimo-v2.5-tts", "mimo-v2.5-tts-voiceclone", "mimo-v2.5-tts-voicedesign"),
            formats = listOf("wav24", "wav48", "wav16")
        ),
        P(
            "index-tts", "B站 IndexTTS", "", "openai", "自建服务的 Key（可留空）",
            // 2026-10-15 硅基流动模型页核实：id 形如 IndexTeam/IndexTTS-2
            listOf("IndexTeam/IndexTTS-2"),
            presets = listOf("https://api.siliconflow.cn/v1"),   // 国内最知名：硅基流动（已核实其 IndexTTS-2 模型页可达）
            formats = listOf("mp3_256", "mp3_128")
        ),
        P(
            "system", "系统 TTS（本地）", "", "system", "（无需 Key）",
            listOf("系统引擎"),
            formats = listOf("wav24")            // 本地引擎直接产出 wav
        ),

        // 自定义渠道：Base URL 自己填，默认按 OpenAI 兼容形态（POST {base}/audio/speech）
        // 模型名自由输入（不预设清单）—— 做 TTS 的厂商多，随时可能出新家
        P(
            "custom", "自定义渠道", "", "openai", "你的服务商 Key",
            emptyList()
        )
    )

    /** 自定义渠道的请求配置（留空则按形态默认） */
    data class Cfg(
        val path: String = "",                 // 端点路径，空 = openai→/audio/speech，xai→/tts
        val auth: String = "",                 // 鉴权头模板，空 = "Authorization: Bearer {key}"
        val resp: String = "binary",           // binary | base64:<json路径> | url
        val extra: org.json.JSONObject? = null // 「额外参数」按厂商合并进请求体
    )

    fun byId(id: String?): P? = if (id.isNullOrBlank()) null else all.firstOrNull { it.id == id }

    /** 自动补全：空串给全部；否则按 名称 / id 前缀或包含匹配 */
    fun match(prefix: String): List<P> {
        val p = prefix.trim().lowercase()
        if (p.isEmpty()) return all
        return all.filter { it.name.lowercase().contains(p) || it.id.lowercase().startsWith(p) }
    }

    fun display(p: P): String = p.name + "    " + p.id

    /** 从下拉显示文字（名称 + 4 空格 + id）或手打文字里解析厂商 id */
    fun idOf(text: String): String {
        val s = text.trim()
        val sep = "    "
        val i = s.indexOf(sep)
        if (i >= 0) return s.substring(i + sep.length).trim()
        // 手打时可能是名称/简称/id：优先精确匹配名称或 id，否则原样返回（让调用方继续包含匹配）
        return all.firstOrNull { it.id.equals(s, true) || it.name.equals(s, true) }?.id ?: s
    }

    /** 该厂家的模型清单（自动补全用；接上用户手动添加的新模型） */
    fun modelsOf(providerId: String?, custom: List<String> = emptyList()): List<String> {
        val builtIn = byId(providerId)?.models ?: emptyList()
        return (builtIn + custom).distinct()
    }

    /** 某厂商的模型下拉项文字：百炼带「系列 · 说明」，其他家只有 id；自定义模型排最后 */
    fun modelDisplays(providerId: String?, custom: List<String> = emptyList()): List<String> {
        val p = byId(providerId)
        val base = if (p == null) emptyList<String>()
        else if (p.shape == "dashscope")
            TtsModels.all.filter { it.id in p.models }.map { TtsModels.display(it) }
        else p.models
        return (base + custom).distinct()
    }

    /** 从下拉文字取回模型 id（两种形态通用） */
    fun modelIdOf(text: String): String =
        if (text.contains("    ")) text.substringBefore("    ").trim() else text.trim()
}
