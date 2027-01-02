package dev.kira.agent.tools

import kotlin.math.pow

/**
 * Pure-Kotlin safe recursive-descent arithmetic evaluator — NEVER uses `eval` or scripting engines
 * (T-R1-TOOL-01). Supports `+`, `-`, `*`, `/`, `%`, `^`, unary `+/-`, parentheses, decimals, and
 * scientific notation, with bounded input length and recursion depth.
 */
object SafeCalculator {
    const val MAX_LENGTH: Int = 4_096
    const val MAX_DEPTH: Int = 64

    fun evaluate(expression: String): Result<Double> = runCatching {
        require(expression.length <= MAX_LENGTH) { "expression exceeds maximum length ($MAX_LENGTH)" }
        val parser = Parser(expression)
        val value = parser.parseExpression()
        parser.skipSpaces()
        require(parser.isAtEnd()) { "unexpected trailing token at position ${parser.pos}" }
        require(value.isFinite()) { "result is not finite" }
        value
    }

    private class Parser(private val src: String) {
        var pos: Int = 0
            private set
        private var depth: Int = 0

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipSpaces() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private inline fun <T> withDepth(block: () -> T): T {
            depth++
            require(depth <= MAX_DEPTH) { "expression exceeds maximum nesting depth ($MAX_DEPTH)" }
            return try {
                block()
            } finally {
                depth--
            }
        }

        fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                skipSpaces()
                when {
                    consume('+') -> left += parseTerm()
                    consume('-') -> left -= parseTerm()
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parseUnary()
            while (true) {
                skipSpaces()
                when {
                    consume('*') -> left *= parseUnary()
                    consume('/') -> {
                        val right = parseUnary()
                        require(right != 0.0) { "division by zero" }
                        left /= right
                    }
                    consume('%') -> {
                        val right = parseUnary()
                        require(right != 0.0) { "modulo by zero" }
                        left %= right
                    }
                    else -> return left
                }
            }
        }

        private fun parseUnary(): Double {
            skipSpaces()
            return when {
                consume('+') -> withDepth { parseUnary() }
                consume('-') -> withDepth { -parseUnary() }
                else -> parsePower()
            }
        }

        private fun parsePower(): Double {
            val base = parsePrimary()
            skipSpaces()
            return if (consume('^')) {
                withDepth { base.pow(parseUnary()) }
            } else {
                base
            }
        }

        private fun parsePrimary(): Double {
            skipSpaces()
            if (consume('(')) {
                return withDepth {
                    val value = parseExpression()
                    skipSpaces()
                    require(consume(')')) { "missing closing parenthesis" }
                    value
                }
            }
            val start = pos
            var sawDigit = false
            var sawDot = false
            while (pos < src.length) {
                val ch = src[pos]
                if (ch in '0'..'9') {
                    sawDigit = true
                    pos++
                } else if (ch == '.' && !sawDot) {
                    sawDot = true
                    pos++
                } else {
                    break
                }
            }
            require(sawDigit) { "expected number at position $pos" }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                val expMark = pos
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) {
                    pos++
                }
                val expDigitsStart = pos
                while (pos < src.length && src[pos] in '0'..'9') {
                    pos++
                }
                require(pos > expDigitsStart) { "invalid exponent at position $expMark" }
            }
            return src.substring(start, pos).toDouble()
        }

        private fun consume(expected: Char): Boolean {
            if (pos < src.length && src[pos] == expected) {
                pos++
                return true
            }
            return false
        }
    }
}

/**
 * Minimal, pure-Kotlin readability extractor for `url_read` (T-R1-TOOL-02).
 * Strips `<script>`, `<style>`, `<noscript>`, `<svg>`, HTML comments and tags, decodes common entities,
 * normalizes whitespace, and caps output at [maxChars] (default 200 KB).
 */
object HtmlReadability {
    private val TITLE_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val STRIP_BLOCKS = listOf(
        Regex("""<!--[\s\S]*?-->"""),
        Regex("""<(script|style|noscript|svg|head)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE),
        Regex("""<(?:script|style|noscript|svg|head)\b[^>]*>[\s\S]*$""", RegexOption.IGNORE_CASE),
    )
    private val BLOCK_TAG = Regex("""</?(?:p|div|br|li|h[1-6]|tr|section|article|blockquote|pre)[^>]*>""", RegexOption.IGNORE_CASE)
    private val ANY_TAG = Regex("""<[^>]+>""")
    private val MULTI_SPACE = Regex("""[ \t]+""")
    private val MULTI_NEWLINE = Regex("""\n{3,}""")
    private val HTML_ENTITY = Regex("""&(amp|lt|gt|quot|apos|nbsp|#([0-9]{1,7})|#x([0-9a-fA-F]{1,6}));""", RegexOption.IGNORE_CASE)

    data class ExtractedPage(val title: String?, val text: String, val truncated: Boolean)

    fun extract(html: String, maxChars: Int = 200_000): ExtractedPage {
        val effectiveMax = maxChars.coerceAtLeast(0)
        val rawTitle = TITLE_REGEX.find(html)?.groupValues?.get(1)?.let(::decodeEntities)?.trim()?.takeIf { it.isNotEmpty() }
        var cleaned = html
        for (block in STRIP_BLOCKS) {
            cleaned = block.replace(cleaned, " ")
        }
        cleaned = BLOCK_TAG.replace(cleaned, "\n")
        cleaned = ANY_TAG.replace(cleaned, " ")
        cleaned = decodeEntities(cleaned)
        cleaned = MULTI_SPACE.replace(cleaned, " ")
        cleaned = cleaned.lines().joinToString("\n") { it.trim() }
        cleaned = MULTI_NEWLINE.replace(cleaned, "\n\n").trim()
        val truncated = cleaned.length > effectiveMax
        return ExtractedPage(
            title = rawTitle,
            text = if (truncated) cleaned.take(effectiveMax) else cleaned,
            truncated = truncated,
        )
    }

    private fun decodeEntities(s: String): String {
        if ('&' !in s) return s
        return HTML_ENTITY.replace(s) { m ->
            val dec = m.groupValues[2]
            val hex = m.groupValues[3]
            when {
                dec.isNotEmpty() -> codePointToString(dec.toIntOrNull()) ?: m.value
                hex.isNotEmpty() -> codePointToString(hex.toIntOrNull(16)) ?: m.value
                else -> when (m.groupValues[1].lowercase()) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> " "
                    else -> m.value
                }
            }
        }
    }

    private fun codePointToString(cp: Int?): String? {
        if (cp == null || cp <= 0 || cp > 0x10FFFF || cp in 0xD800..0xDFFF) return null
        return if (cp <= 0xFFFF) {
            cp.toChar().toString()
        } else {
            val offset = cp - 0x10000
            val high = (0xD800 + (offset shr 10)).toChar()
            val low = (0xDC00 + (offset and 0x3FF)).toChar()
            "$high$low"
        }
    }
}
