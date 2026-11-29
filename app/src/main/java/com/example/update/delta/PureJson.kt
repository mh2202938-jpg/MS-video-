package com.example.update.delta

/**
 * Lightweight, zero-dependency RFC-8259 JSON parser & pretty-printer for pure JVM + Android.
 * Ensures `:app:generateDeltaPatch` runs offline on any JDK/Gradle/GitHub runner without
 * requiring `org.json` from Android framework stubs.
 */
internal object PureJson {

    fun parseObject(raw: String): Map<String, Any?>? {
        val parsed = runCatching { Parser(raw).parseRoot() }.getOrNull()
        @Suppress("UNCHECKED_CAST")
        return parsed as? Map<String, Any?>
    }

    fun parseArray(raw: String): List<Any?>? {
        val parsed = runCatching { Parser(raw).parseRoot() }.getOrNull()
        @Suppress("UNCHECKED_CAST")
        return parsed as? List<Any?>
    }

    fun encodeObject(map: Map<String, Any?>, indentSpaces: Int = 2): String {
        val sb = StringBuilder()
        writeValue(sb, map, 0, indentSpaces)
        return sb.toString()
    }

    fun encodeArray(list: List<Any?>, indentSpaces: Int = 2): String {
        val sb = StringBuilder()
        writeValue(sb, list, 0, indentSpaces)
        return sb.toString()
    }

    private fun writeValue(sb: StringBuilder, value: Any?, depth: Int, indent: Int) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Number -> sb.append(value.toString())
            is String -> writeEscapedString(sb, value)
            is Map<*, *> -> {
                if (value.isEmpty()) {
                    sb.append("{}")
                    return
                }
                sb.append("{")
                val entries = value.entries.toList()
                entries.forEachIndexed { idx, (k, v) ->
                    if (indent > 0) {
                        sb.append('\n')
                        appendIndent(sb, (depth + 1) * indent)
                    }
                    writeEscapedString(sb, k.toString())
                    sb.append(if (indent > 0) ": " else ":")
                    writeValue(sb, v, depth + 1, indent)
                    if (idx < entries.lastIndex) sb.append(',')
                }
                if (indent > 0) {
                    sb.append('\n')
                    appendIndent(sb, depth * indent)
                }
                sb.append("}")
            }
            is Iterable<*> -> {
                val items = value.toList()
                if (items.isEmpty()) {
                    sb.append("[]")
                    return
                }
                sb.append("[")
                items.forEachIndexed { idx, item ->
                    if (indent > 0) {
                        sb.append('\n')
                        appendIndent(sb, (depth + 1) * indent)
                    }
                    writeValue(sb, item, depth + 1, indent)
                    if (idx < items.lastIndex) sb.append(',')
                }
                if (indent > 0) {
                    sb.append('\n')
                    appendIndent(sb, depth * indent)
                }
                sb.append("]")
            }
            else -> writeEscapedString(sb, value.toString())
        }
    }

    private fun appendIndent(sb: StringBuilder, count: Int) {
        repeat(count) { sb.append(' ') }
    }

    private fun writeEscapedString(sb: StringBuilder, s: String) {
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
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u%04x".format(ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class Parser(private val src: String) {
        private var pos = 0

        fun parseRoot(): Any? {
            if (src.startsWith("\uFEFF")) pos = 1
            skipWhitespace()
            val v = parseValue()
            skipWhitespace()
            return v
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalStateException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObj()
                '[' -> parseArr()
                '"' -> parseString()
                't', 'f' -> parseBool()
                'n' -> parseNull()
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalStateException("Unexpected char '$ch' at $pos")
            }
        }

        private fun parseObj(): Map<String, Any?> {
            pos++ // {
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                require(pos < src.length && src[pos] == ':') { "Expected ':' after key" }
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == '}') {
                    pos++
                    break
                } else {
                    throw IllegalStateException("Expected ',' or '}' in object at $pos")
                }
            }
            return map
        }

        private fun parseArr(): List<Any?> {
            pos++ // [
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(parseValue())
                skipWhitespace()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == ']') {
                    pos++
                    break
                } else {
                    throw IllegalStateException("Expected ',' or ']' in array at $pos")
                }
            }
            return list
        }

        private fun parseString(): String {
            require(pos < src.length && src[pos] == '"') { "Expected '\"' at $pos" }
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalStateException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hex = src.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalStateException("Unterminated string")
        }

        private fun parseBool(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4
                true
            } else if (src.startsWith("false", pos)) {
                pos += 5
                false
            } else {
                throw IllegalStateException("Invalid boolean at $pos")
            }
        }

        private fun parseNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalStateException("Invalid null at $pos")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloat) {
                token.toDouble()
            } else {
                token.toLongOrNull() ?: token.toDouble()
            }
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }
}

internal fun Map<String, Any?>.str(key: String, fallback: String = ""): String {
    val v = this[key] ?: return fallback
    return v as? String ?: v.toString()
}

internal fun Map<String, Any?>.intVal(key: String, fallback: Int = 0): Int {
    val v = this[key] ?: return fallback
    return when (v) {
        is Number -> v.toInt()
        is String -> v.toIntOrNull() ?: fallback
        else -> fallback
    }
}

internal fun Map<String, Any?>.longVal(key: String, fallback: Long = 0L): Long {
    val v = this[key] ?: return fallback
    return when (v) {
        is Number -> v.toLong()
        is String -> v.toLongOrNull() ?: fallback
        else -> fallback
    }
}

internal fun Map<String, Any?>.boolVal(key: String, fallback: Boolean = false): Boolean {
    val v = this[key] ?: return fallback
    return when (v) {
        is Boolean -> v
        is String -> v.equals("true", ignoreCase = true)
        else -> fallback
    }
}

@Suppress("UNCHECKED_CAST")
internal fun Map<String, Any?>.objList(key: String): List<Map<String, Any?>> {
    val raw = this[key] as? List<*> ?: return emptyList()
    return raw.mapNotNull { it as? Map<String, Any?> }
}
