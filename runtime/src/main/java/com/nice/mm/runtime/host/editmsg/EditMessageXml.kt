package com.nice.mm.runtime.host.editmsg

/** Bounded source ranges for the small, non-DTD XML payloads edited here.
 * Keeps unrelated markup byte-for-byte and never treats CDATA text as message structure.
 * This is a range locator, not an XML validator or an entity/DTD processor.
 */
internal object EditMessageXml {
    data class Element(val start: Int, val innerStart: Int, val innerEnd: Int, val end: Int, val empty: Boolean)

    fun element(source: String, tag: String): Element? {
        var offset = 0
        var depth = 0
        var start = -1
        var innerStart = -1
        while (offset < source.length) {
            val opening = source.indexOf('<', offset)
            if (opening < 0) break
            val specialEnd = when {
                source.startsWith("<![CDATA[", opening) -> endAfter(source, "]]>", opening + 9)
                source.startsWith("<!--", opening) -> endAfter(source, "-->", opening + 4)
                source.startsWith("<?", opening) -> endAfter(source, "?>", opening + 2)
                else -> -1
            }
            if (specialEnd >= 0) {
                offset = specialEnd
                continue
            }
            require(!source.startsWith("<!", opening)) { "Unsupported local message XML declaration" }
            val closing = source.getOrNull(opening + 1) == '/'
            val nameStart = opening + if (closing) 2 else 1
            var nameEnd = nameStart
            while (nameEnd < source.length && source[nameEnd].let { it.isLetterOrDigit() || it in "_:-." }) nameEnd++
            if (nameEnd == nameStart) return null
            val end = tagEnd(source, nameEnd)
            if (end < 0) return null
            val empty = !closing && source.getOrNull(end - 1) == '/'
            if (source.regionMatches(nameStart, tag, 0, tag.length, ignoreCase = true) && nameEnd - nameStart == tag.length) {
                if (closing) {
                    if (depth == 0) return null
                    if (--depth == 0) return Element(start, innerStart, opening, end + 1, false)
                } else {
                    if (depth == 0) {
                        if (empty) return Element(opening, end, end, end + 1, true)
                        start = opening
                        innerStart = end + 1
                    }
                    if (!empty) depth++
                }
            }
            offset = end + 1
        }
        return null
    }

    fun replace(source: String, tag: String, escapedValue: String, maximum: Int): String {
        val element = element(source, tag) ?: return source
        val insertion = if (element.empty) ">" + escapedValue + "</$tag>" else escapedValue
        val from = if (element.empty) element.innerStart - 1 else element.innerStart
        val to = if (element.empty) element.end else element.innerEnd
        require(source.length.toLong() - (to - from) + insertion.length <= maximum)
        return source.replaceRange(from, to, insertion)
    }

    /** Decode one text-payload layer; CDATA is literal even when it contains XML entities. */
    fun text(value: String, decodeEntities: (String) -> String): String {
        val first = value.indexOf("<![CDATA[")
        if (first < 0) return decodeEntities(value)
        return buildString {
            var offset = 0
            var cdata = first
            while (cdata >= 0) {
                append(decodeEntities(value.substring(offset, cdata)))
                val end = value.indexOf("]]>", cdata + 9)
                require(end >= 0) { "Unclosed local message CDATA" }
                append(value, cdata + 9, end)
                offset = end + 3
                cdata = value.indexOf("<![CDATA[", offset)
            }
            append(decodeEntities(value.substring(offset)))
        }
    }

    private fun endAfter(source: String, terminator: String, from: Int): Int {
        val end = source.indexOf(terminator, from)
        require(end >= 0) { "Unclosed local message XML section" }
        return end + terminator.length
    }

    private fun tagEnd(source: String, from: Int): Int {
        var quote: Char? = null
        for (index in from until source.length) {
            val character = source[index]
            if (quote != null) {
                if (character == quote) quote = null
            } else when (character) {
                '\'', '"' -> quote = character
                '>' -> return index
            }
        }
        return -1
    }
}
