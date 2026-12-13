package com.naofunyan.bookcover.data

sealed interface LuaValue {
    data class LuaTable(
        val entries: Map<String, LuaValue>,
        val listEntries: List<LuaValue>
    ) : LuaValue {
        fun string(key: String): String? = (entries[key] as? LuaString)?.value
        fun double(key: String): Double? = (entries[key] as? LuaNumber)?.value
        fun int(key: String): Int? = double(key)?.toInt()
        fun long(key: String): Long? = double(key)?.toLong()
        fun table(key: String): LuaTable? = entries[key] as? LuaTable
    }

    data class LuaString(val value: String) : LuaValue
    data class LuaNumber(val value: Double) : LuaValue
    data class LuaBoolean(val value: Boolean) : LuaValue
    data object LuaNull : LuaValue
}

object LuaTableMiniParser {

    const val MAX_INPUT_CHARS = 512 * 1024
    private const val MAX_DEPTH = 16

    fun parseRootTable(source: String): LuaValue.LuaTable? {
        if (source.isBlank() || source.length > MAX_INPUT_CHARS) return null
        return try {
            val parser = Parser(source)
            parser.skipWhitespaceAndComments()
            if (parser.matchKeyword("return")) {
                parser.skipWhitespaceAndComments()
            }
            parser.parseTable(depth = 0)
        } catch (_: Exception) {
            null
        }
    }

    private class Parser(private val src: String) {
        private var pos: Int = 0
        private val len: Int = src.length

        fun skipWhitespaceAndComments() {
            while (pos < len) {
                val c = src[pos]
                if (c.isWhitespace()) {
                    pos++
                    continue
                }
                if (c == '-' && pos + 1 < len && src[pos + 1] == '-') {
                    pos += 2
                    if (pos + 1 < len && src[pos] == '[' && src[pos + 1] == '[') {
                        pos += 2
                        val closeIdx = src.indexOf("]]", pos)
                        pos = if (closeIdx >= 0) closeIdx + 2 else len
                    } else {
                        while (pos < len && src[pos] != '\n') pos++
                    }
                    continue
                }
                break
            }
        }

        fun matchKeyword(keyword: String): Boolean {
            if (!src.startsWith(keyword, pos)) return false
            val end = pos + keyword.length
            if (end < len && (src[end].isLetterOrDigit() || src[end] == '_')) return false
            pos = end
            return true
        }

        fun parseValue(depth: Int): LuaValue {
            skipWhitespaceAndComments()
            if (pos >= len) return LuaValue.LuaNull
            val c = src[pos]
            return when {
                c == '{' -> parseTable(depth + 1)
                c == '"' || c == '\'' -> LuaValue.LuaString(parseQuotedString(c))
                c == '[' && pos + 1 < len && src[pos + 1] == '[' -> LuaValue.LuaString(parseLongString())
                c == '-' || c.isDigit() -> parseNumber()
                matchKeyword("true") -> LuaValue.LuaBoolean(true)
                matchKeyword("false") -> LuaValue.LuaBoolean(false)
                matchKeyword("nil") -> LuaValue.LuaNull
                else -> error("Unexpected token at $pos")
            }
        }

        fun parseTable(depth: Int): LuaValue.LuaTable {
            if (depth > MAX_DEPTH) error("Lua table nesting depth exceeded")
            skipWhitespaceAndComments()
            if (pos >= len || src[pos] != '{') error("Expected '{' at $pos")
            pos++ // consume '{'

            val entries = linkedMapOf<String, LuaValue>()
            val listEntries = mutableListOf<LuaValue>()

            while (pos < len) {
                skipWhitespaceAndComments()
                if (pos >= len) break
                if (src[pos] == '}') {
                    pos++
                    return LuaValue.LuaTable(entries, listEntries)
                }

                when {
                    src[pos] == '[' && !(pos + 1 < len && src[pos + 1] == '[') -> {
                        pos++ // consume '['
                        skipWhitespaceAndComments()
                        val key = when {
                            pos < len && (src[pos] == '"' || src[pos] == '\'') -> parseQuotedString(src[pos])
                            pos < len && (src[pos] == '-' || src[pos].isDigit()) -> {
                                val num = parseNumber()
                                val d = (num as? LuaValue.LuaNumber)?.value
                                if (d != null && d % 1.0 == 0.0) d.toLong().toString() else d?.toString().orEmpty()
                            }
                            else -> error("Unsupported bracket key at $pos")
                        }
                        skipWhitespaceAndComments()
                        if (pos >= len || src[pos] != ']') error("Expected ']' at $pos")
                        pos++ // consume ']'
                        skipWhitespaceAndComments()
                        if (pos >= len || src[pos] != '=') error("Expected '=' at $pos")
                        pos++ // consume '='
                        val value = parseValue(depth)
                        entries[key] = value
                        if (key.toIntOrNull() != null) {
                            listEntries.add(value)
                        }
                    }
                    isIdentifierStart(src[pos]) -> {
                        val savedPos = pos
                        val ident = parseIdentifier()
                        skipWhitespaceAndComments()
                        if (pos < len && src[pos] == '=') {
                            pos++ // consume '='
                            val value = parseValue(depth)
                            entries[ident] = value
                        } else {
                            pos = savedPos
                            val value = parseValue(depth)
                            listEntries.add(value)
                        }
                    }
                    else -> {
                        val value = parseValue(depth)
                        listEntries.add(value)
                    }
                }

                skipWhitespaceAndComments()
                if (pos < len && (src[pos] == ',' || src[pos] == ';')) {
                    pos++
                }
            }
            return LuaValue.LuaTable(entries, listEntries)
        }

        private fun isIdentifierStart(c: Char): Boolean = c.isLetter() || c == '_'

        private fun parseIdentifier(): String {
            val start = pos
            while (pos < len && (src[pos].isLetterOrDigit() || src[pos] == '_')) {
                pos++
            }
            return src.substring(start, pos)
        }

        private fun parseQuotedString(quote: Char): String {
            pos++ // consume opening quote
            val sb = StringBuilder()
            while (pos < len) {
                val c = src[pos++]
                if (c == quote) {
                    return sb.toString()
                }
                if (c == '\\' && pos < len) {
                    val esc = src[pos++]
                    when (esc) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        '\'' -> sb.append('\'')
                        '\n' -> sb.append('\n') // Lua multiline continuation \<newline>
                        '\r' -> {
                            if (pos < len && src[pos] == '\n') pos++
                            sb.append('\n')
                        }
                        in '0'..'9' -> {
                            var code = esc - '0'
                            var count = 1
                            while (count < 3 && pos < len && src[pos] in '0'..'9') {
                                code = code * 10 + (src[pos++] - '0')
                                count++
                            }
                            sb.append(code.coerceIn(0, 255).toChar())
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            error("Unterminated Lua string")
        }

        private fun parseLongString(): String {
            pos += 2 // consume "[["
            if (pos < len && src[pos] == '\n') pos++
            else if (pos + 1 < len && src[pos] == '\r' && src[pos + 1] == '\n') pos += 2
            val closeIdx = src.indexOf("]]", pos)
            if (closeIdx < 0) error("Unterminated Lua long string")
            val result = src.substring(pos, closeIdx)
            pos = closeIdx + 2
            return result
        }

        private fun parseNumber(): LuaValue {
            val start = pos
            if (pos < len && src[pos] == '-') pos++
            while (pos < len && (src[pos].isDigit() || src[pos] == '.' || src[pos] == 'e' || src[pos] == 'E' ||
                    ((src[pos] == '+' || src[pos] == '-') && pos > start && (src[pos - 1] == 'e' || src[pos - 1] == 'E')))
            ) {
                pos++
            }
            val token = src.substring(start, pos)
            val value = token.toDoubleOrNull() ?: error("Invalid Lua number '$token' at $start")
            return LuaValue.LuaNumber(value)
        }
    }
}
