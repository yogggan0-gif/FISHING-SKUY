package com.example.engine

object TextFilter {

    private val bannedWords = setOf(
        "anjing", "babi", "bangsat", "asu", "bajingan", "kontol", "memek",
        "jembut", "ngentot", "tolol", "goblok", "idiot", "bodoh", "fuck",
        "shit", "bitch", "asshole", "bastard", "dick", "cunt", "nigger", "slut"
    )

    fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (isEmojiCodePoint(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun stripEmojis(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (!isEmojiCodePoint(cp)) {
                sb.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return sb.toString()
    }

    fun sanitizeChatInput(raw: String, maxLen: Int = 200): String {
        val noEmoji = stripEmojis(raw).trim()
        if (noEmoji.isEmpty()) return ""
        var filtered = noEmoji
        for (word in bannedWords) {
            val regex = Regex("\\b${Regex.escape(word)}\\b", RegexOption.IGNORE_CASE)
            filtered = regex.replace(filtered) { match ->
                "*".repeat(match.value.length)
            }
        }
        return filtered.take(maxLen)
    }

    fun sanitizeDisplayName(raw: String): String {
        val clean = stripEmojis(raw)
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "")
            .trim()
            .take(24)
        return clean.ifBlank { "Pemancing" }
    }

    private fun isEmojiCodePoint(cp: Int): Boolean {
        return cp in 0x1F300..0x1FAFF ||
            cp in 0x2600..0x27BF ||
            cp in 0x1F000..0x1F2FF ||
            cp == 0xFE0F ||
            cp == 0xFE0E ||
            cp == 0x200D ||
            cp in 0xE0020..0xE007F
    }
}
