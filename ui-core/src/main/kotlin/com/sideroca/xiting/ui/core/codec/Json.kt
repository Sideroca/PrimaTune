package com.sideroca.xiting.ui.core.codec

class JsonException(message: String) : IllegalArgumentException(message)

sealed interface JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    data class Arr(val items: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val value: Double) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

fun jsonObject(vararg entries: Pair<String, JsonValue?>): JsonValue.Obj = jsonObject(entries.asIterable())

fun jsonObject(entries: Iterable<Pair<String, JsonValue?>>): JsonValue.Obj {
    val m = LinkedHashMap<String, JsonValue>()
    for ((k, v) in entries) if (v != null) m[k] = v
    return JsonValue.Obj(m)
}

fun jsonArray(items: Iterable<JsonValue>): JsonValue.Arr = JsonValue.Arr(items.toList())
fun jsonStrings(items: Iterable<String>): JsonValue.Arr = JsonValue.Arr(items.map { JsonValue.Str(it) })
fun jsonString(s: String): JsonValue.Str = JsonValue.Str(s)
fun jsonNumber(n: Number): JsonValue.Num = JsonValue.Num(n.toDouble())
fun jsonBool(b: Boolean): JsonValue.Bool = JsonValue.Bool(b)

object Json {
    fun parse(text: String): JsonValue = Parser(text).parse()

    fun stringify(value: JsonValue, pretty: Boolean = false): String {
        val sb = StringBuilder()
        write(value, sb, pretty, 0)
        return sb.toString()
    }

    private fun write(v: JsonValue, sb: StringBuilder, pretty: Boolean, depth: Int) {
        when (v) {
            is JsonValue.Null -> sb.append("null")
            is JsonValue.Bool -> sb.append(if (v.value) "true" else "false")
            is JsonValue.Num -> {
                val d = v.value
                if (!d.isFinite()) throw JsonException("non-finite number")
                if (d == d.toLong().toDouble() && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) {
                    sb.append(d.toLong())
                } else sb.append(d)
            }
            is JsonValue.Str -> writeString(v.value, sb)
            is JsonValue.Arr -> {
                sb.append('[')
                if (v.items.isNotEmpty()) {
                    for ((i, item) in v.items.withIndex()) {
                        if (i > 0) sb.append(',')
                        if (pretty) { sb.append('\n'); indent(sb, depth + 1) }
                        write(item, sb, pretty, depth + 1)
                    }
                    if (pretty) { sb.append('\n'); indent(sb, depth) }
                }
                sb.append(']')
            }
            is JsonValue.Obj -> {
                sb.append('{')
                if (v.fields.isNotEmpty()) {
                    var i = 0
                    for ((k, item) in v.fields) {
                        if (i++ > 0) sb.append(',')
                        if (pretty) { sb.append('\n'); indent(sb, depth + 1) }
                        writeString(k, sb)
                        sb.append(':')
                        if (pretty) sb.append(' ')
                        write(item, sb, pretty, depth + 1)
                    }
                    if (pretty) { sb.append('\n'); indent(sb, depth) }
                }
                sb.append('}')
            }
        }
    }

    private fun indent(sb: StringBuilder, depth: Int) {
        repeat(depth) { sb.append("  ") }
    }

    private fun writeString(s: String, sb: StringBuilder) {
        sb.append('"')
        for (ch in s) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u")
                    sb.append(ch.code.toString(16).padStart(4, '0'))
                } else sb.append(ch)
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        private var i = 0

        fun parse(): JsonValue {
            skipWs()
            val v = value()
            skipWs()
            if (i != src.length) fail("trailing data at $i")
            return v
        }

        private fun value(): JsonValue {
            skipWs()
            if (i >= src.length) fail("unexpected end")
            return when (val c = src[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> JsonValue.Str(str())
                't' -> literal("true", JsonValue.Bool(true))
                'f' -> literal("false", JsonValue.Bool(false))
                'n' -> literal("null", JsonValue.Null)
                else -> if (c == '-' || c in '0'..'9') num() else fail("unexpected char '$c' at $i")
            }
        }

        private fun obj(): JsonValue.Obj {
            i++
            val map = LinkedHashMap<String, JsonValue>()
            skipWs()
            if (peek('}')) { i++; return JsonValue.Obj(map) }
            while (true) {
                skipWs()
                if (!peek('"')) fail("object key expected at $i")
                val k = str()
                skipWs()
                if (!peek(':')) fail("':' expected at $i")
                i++
                val v = value()
                map[k] = v
                skipWs()
                when {
                    peek(',') -> i++
                    peek('}') -> { i++; return JsonValue.Obj(map) }
                    else -> fail("',' or '}' expected at $i")
                }
            }
        }

        private fun arr(): JsonValue.Arr {
            i++
            val list = ArrayList<JsonValue>()
            skipWs()
            if (peek(']')) { i++; return JsonValue.Arr(list) }
            while (true) {
                list.add(value())
                skipWs()
                when {
                    peek(',') -> i++
                    peek(']') -> { i++; return JsonValue.Arr(list) }
                    else -> fail("',' or ']' expected at $i")
                }
            }
        }

        private fun str(): String {
            if (!peek('"')) fail("string expected at $i")
            i++
            val sb = StringBuilder()
            while (i < src.length) {
                val c = src[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= src.length) fail("unterminated escape")
                        when (val e = src[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > src.length) fail("bad unicode escape")
                                val hex = src.substring(i, i + 4)
                                val code = hex.toIntOrNull(16) ?: fail("bad unicode escape '$hex'")
                                sb.append(code.toChar())
                                i += 4
                            }
                            else -> fail("bad escape '\\$e'")
                        }
                    }
                    else -> if (c.code < 0x20) fail("control char in string") else sb.append(c)
                }
            }
            fail("unterminated string")
        }

        private fun num(): JsonValue.Num {
            val start = i
            if (peek('-')) i++
            while (i < src.length && src[i] in '0'..'9') i++
            if (i < src.length && src[i] == '.') {
                i++
                while (i < src.length && src[i] in '0'..'9') i++
            }
            if (i < src.length && (src[i] == 'e' || src[i] == 'E')) {
                i++
                if (i < src.length && (src[i] == '+' || src[i] == '-')) i++
                while (i < src.length && src[i] in '0'..'9') i++
            }
            val s = src.substring(start, i)
            val d = s.toDoubleOrNull() ?: fail("bad number '$s'")
            return JsonValue.Num(d)
        }

        private fun literal(text: String, value: JsonValue): JsonValue {
            if (!src.startsWith(text, i)) fail("expected $text at $i")
            i += text.length
            return value
        }

        private fun peek(c: Char): Boolean = i < src.length && src[i] == c
        private fun skipWs() {
            while (i < src.length && src[i].let { it == ' ' || it == '\n' || it == '\r' || it == '\t' }) i++
        }
        private fun fail(msg: String): Nothing = throw JsonException("$msg (position $i)")
    }
}

fun JsonValue?.asObjOrNull(): JsonValue.Obj? = this as? JsonValue.Obj
fun JsonValue?.asArrOrNull(): JsonValue.Arr? = this as? JsonValue.Arr
fun JsonValue?.asStringOrNull(): String? = (this as? JsonValue.Str)?.value
fun JsonValue?.asDoubleOrNull(): Double? = (this as? JsonValue.Num)?.value
fun JsonValue?.asFloatOrNull(): Float? = (this as? JsonValue.Num)?.value?.toFloat()
fun JsonValue?.asIntOrNull(): Int? = (this as? JsonValue.Num)?.value?.toInt()
fun JsonValue?.asLongOrNull(): Long? = (this as? JsonValue.Num)?.value?.toLong()
fun JsonValue?.asBoolOrNull(): Boolean? = (this as? JsonValue.Bool)?.value

fun JsonValue.Obj.optObj(name: String): JsonValue.Obj? = fields[name].asObjOrNull()
fun JsonValue.Obj.optArr(name: String): JsonValue.Arr? = fields[name].asArrOrNull()
fun JsonValue.Obj.optString(name: String): String? = fields[name].asStringOrNull()
fun JsonValue.Obj.optFloat(name: String): Float? = fields[name].asFloatOrNull()
fun JsonValue.Obj.optInt(name: String): Int? = fields[name].asIntOrNull()
fun JsonValue.Obj.optLong(name: String): Long? = fields[name].asLongOrNull()
fun JsonValue.Obj.optBool(name: String): Boolean? = fields[name].asBoolOrNull()
