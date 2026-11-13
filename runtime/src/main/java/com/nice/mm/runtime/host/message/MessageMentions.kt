package com.nice.mm.runtime.host.message

internal object MessageMentions {
    enum class AtMentionType {
        NONE,
        AT_ME,
        AT_ALL,
        ANNOUNCEMENT_ALL,
        OTHERS
    }
        private val quoteTokens by lazy { Regex("<!\\[CDATA\\[.*?]]>|<!--.*?-->|</?([A-Za-z_][A-Za-z0-9_:.-]*)\\b[^>]*>",
                setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)) }
        private class XmlTagRules(private val tag: String) {
            val cdata by lazy {
                Regex("<$tag>\\s*<!\\[CDATA\\[(.*?)]]>\\s*</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            }
            val plain by lazy {
                Regex("<$tag>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            }
        }
        // Only fixed literal hot tags are retained. Dynamic caller expressions keep their old path.
        private val atUserRules = XmlTagRules("atuserlist")
        private val atAllRules = XmlTagRules("atall")
        private val typeRules = XmlTagRules("type")
        private val titleRules = XmlTagRules("title")
        private fun fixedXmlTagRules(tag: String): XmlTagRules? = when (tag) {
            "atuserlist" -> atUserRules
            "atall" -> atAllRules
            "type" -> typeRules
            "title" -> titleRules
            else -> null
        }
        private const val WECHAT_AT_SEPARATOR = '\u2005'
        private const val MAX_WECHAT_AT_LENGTH = 40
        private val AT_ALL_LABELS = setOf("所有人", "all", "everyone", "全員", "모두")

        @JvmStatic
        fun parseAtUserList(msgSource: String?): List<String> {
            val source = withoutQuotedMessage(msgSource.orEmpty())
            val atUsers = xmlTag(source, "atuserlist")
                .ifBlank { msgSourceValue(source, ".msgsource.atuserlist") }
                .ifBlank { msgSourceValue(source, "atuserlist") }
            if (atUsers.isBlank()) return emptyList()
            return atUsers.split(',', ';', '|', ' ')
                .map { it.trim() }
                .filter { it.isNotBlank() }
        }

        @JvmStatic
        fun classifyAtMention(
            msgSource: String?,
            content: String?,
            selfWxId: String?
        ): AtMentionType {
            val source = withoutQuotedMessage(unescapeXml(msgSource.orEmpty()))
            val atUsers = parseAtUserList(source)
            if (atUsers.any { it.equals("announcement@all", ignoreCase = true) } ||
                source.contains("announcement@all", ignoreCase = true)
            ) {
                return AtMentionType.ANNOUNCEMENT_ALL
            }
            val explicitAtAll = atUsers.any {
                it.equals("notify@all", ignoreCase = true) ||
                    it.equals("all", ignoreCase = true) ||
                    it.equals("@all", ignoreCase = true)
            } || source.contains("notify@all", ignoreCase = true) || hasPositiveAtAllFlag(source)
            val self = selfWxId.orEmpty()
            val expandedAtAll = self.isNotBlank() &&
                atUsers.any { it.equals(self, ignoreCase = true) } &&
                containsWechatAtAllMention(withoutQuotedMessage(content.orEmpty()))
            if (explicitAtAll ||
                expandedAtAll
            ) {
                return AtMentionType.AT_ALL
            }
            if (self.isNotBlank() && atUsers.any { it.equals(self, ignoreCase = true) }) {
                return AtMentionType.AT_ME
            }
            return if (atUsers.isEmpty()) AtMentionType.NONE else AtMentionType.OTHERS
        }
        // Walk XML tokens before searching metadata. CDATA and comments are opaque:
        // quoted XML must not become metadata belonging to the new sender.
        private fun withoutQuotedMessage(raw: String): String {
            if (!raw.contains("refermsg", ignoreCase = true)) return raw
            val result = StringBuilder(raw.length)
            var depth = 0
            var cursor = 0
            for (token in quoteTokens.findAll(raw)) {
                if (!token.groupValues[1].equals("refermsg", ignoreCase = true)) continue
                val closing = token.value.startsWith("</")
                val selfClosing = token.value.endsWith("/>")
                if (!closing) {
                    if (depth == 0) result.append(raw, cursor, token.range.first)
                    if (!selfClosing) depth++ else if (depth == 0) cursor = token.range.last + 1
                } else if (depth > 0) {
                    depth--
                    if (depth == 0) cursor = token.range.last + 1
                }
            }
            // An incomplete reference must not expose its partial metadata.
            if (depth == 0) result.append(raw, cursor, raw.length)
            return result.toString()
        }

        private fun hasPositiveAtAllFlag(source: String): Boolean {
            val value = xmlTag(source, "atall")
                .ifBlank { msgSourceValue(source, ".msgsource.atall") }
                .ifBlank { msgSourceValue(source, "atall") }.trim()
            return value.toIntOrNull()?.let { it > 0 } == true ||
                value.equals("true", ignoreCase = true)
        }

        private fun containsWechatAtAllMention(rawContent: String): Boolean {
            val senderPrefix = rawContent.indexOf(":\n")
            val content = if (senderPrefix > 0) rawContent.substring(senderPrefix + 2) else rawContent
            var cursor = 0
            while (cursor < content.length) {
                val at = content.indexOf('@', cursor)
                if (at < 0) return false
                val end = content.indexOf(WECHAT_AT_SEPARATOR, at + 1)
                if (end < 0) return false
                if (end - at <= MAX_WECHAT_AT_LENGTH) {
                    val label = content.substring(at + 1, end).substringAfterLast('@').trim()
                    if (AT_ALL_LABELS.any { it.equals(label, ignoreCase = true) }) return true
                }
                cursor = end + 1
            }
            return false
        }
        @JvmStatic
        fun xmlTag(xml: String?, tag: String): String {
            if (xml.isNullOrBlank() || tag.isBlank()) return ""
            val rules = fixedXmlTagRules(tag)
            val cdata = (rules?.cdata ?: Regex("<$tag>\\s*<!\\[CDATA\\[(.*?)]]>\\s*</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)))
                .find(xml)
            if (cdata != null) return cdata.groupValues[1]
            val plain = (rules?.plain ?: Regex("<$tag>(.*?)</$tag>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)))
                .find(xml)
            return plain?.groupValues?.getOrNull(1)?.trim().orEmpty()
        }
        fun msgSourceValue(source: String?, key: String): String {
            val raw = unescapeXml(source.orEmpty())
            if (raw.isBlank() || key.isBlank()) return ""
            val escaped = Regex.escape(key)
            val match1 = Regex("$escaped\\s*=\\s*(['\"])(.*?)\\1", RegexOption.IGNORE_CASE).find(raw)
            if (match1 != null) return match1.groupValues.last().trim()
            val match2 = Regex("$escaped\\s*=\\s*<!\\[CDATA\\[(.*?)]]>", RegexOption.IGNORE_CASE).find(raw)
            if (match2 != null) return match2.groupValues.last().trim()
            val match3 = Regex("$escaped\\s*=\\s*([^,;\\s}]+)", RegexOption.IGNORE_CASE).find(raw)
            if (match3 != null) return match3.groupValues.last().trim()
            return ""
        }

        private fun unescapeXml(value: String): String {
            return value
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&amp;", "&")
        }
}
