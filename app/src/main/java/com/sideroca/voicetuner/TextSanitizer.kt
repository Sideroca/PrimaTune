package com.sideroca.voicetuner

/**
 * 文本净化（2026-12-15 用户需求）：
 * 复制粘贴 AI/富文本输出时常带入零宽字符、NBSP、窄空格等「半宽空格」，
 * 在记录页/文本框中会显示为奇怪的空隙。这里统一清掉：
 *  - 零宽 / 格式控制字符直接删除；
 *  - 各种 Unicode 异常空格归一为普通空格；
 *  - 中日韩文字与中文标点之间的半角/制表空格删除（保留英文单词间空格）；
 *  - 多空格合并、每行首尾去空白。
 */
object TextSanitizer {

    private val ZERO_WIDTH = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\uFEFF]")
    private val WEIRD_SPACE = Regex("[\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000]")

    private const val CJK = "\\u2E80-\\u2EFF\\u3040-\\u30FF\\u3400-\\u4DBF\\u4E00-\\u9FFF\\uF900-\\uFAFF\\uAC00-\\uD7AF\\u3000-\\u303F\\uFF00-\\uFFEF"
    private val CJK_GAP = Regex("(?<=[$CJK])[ \\t]+(?=[$CJK])")
    private val MULTI_SPACE = Regex("[ \\t]{2,}")

    fun clean(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        var t = s.replace(ZERO_WIDTH, "")
        t = t.replace(WEIRD_SPACE, " ")
        t = CJK_GAP.replace(t, "")
        t = t.lines().joinToString("\n") { it.trim() }
        t = MULTI_SPACE.replace(t, " ")
        return t.trim()
    }
}
