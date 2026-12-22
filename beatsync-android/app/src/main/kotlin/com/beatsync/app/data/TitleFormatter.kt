package com.beatsync.app.data

import java.text.Normalizer
import java.util.Locale

object TitleFormatter {

    private val lowerWords = setOf(
        "a", "as", "o", "os", "e", "de", "da", "do", "das", "dos",
        "em", "na", "no", "nas", "nos", "com", "por", "para", "pra",
        "pro", "que", "se", "sem", "sob", "um", "uma", "the", "of",
        "in", "on", "at", "to", "for", "and", "or", "feat", "ft", "part"
    )

    private val upperAcronyms = setOf(
        "DVD", "DJ", "MC", "LP", "EP", "HD", "4K", "MP3", "M4A", "FLAC", "USB", "PPA"
    )

    private val noiseTagsRegex = Regex(
        """\s*[\(\[](?:v[íi]deo\s*oficial|clipe\s*oficial|official\s*(?:music\s*)?video|official\s*audio|lyric\s*video|[áa]udio\s*oficial|music\s*video|hd|4k)[\)\]]""",
        RegexOption.IGNORE_CASE
    )

    private val hashtagRegex = Regex("""\s*#[\p{L}\p{N}_]+""")
    private val multiSpaceRegex = Regex("""\s{2,}""")

    private fun normCompare(text: String): String {
        val noAccent = Normalizer.normalize(text, Normalizer.Form.NFKD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase(Locale.ROOT)
            .replace("&", " e ")
            .replace(Regex("""\b(oficial|official|cantor|canal|topic|vevo|lp)\b"""), " ")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
        return noAccent
    }

    fun cleanYouTubeTitle(title: String, artist: String): String {
        var cleaned = title.trim()
        if (cleaned.isEmpty()) return "Sem título"

        cleaned = buildString {
            for (ch in cleaned) {
                val type = Character.getType(ch)
                val keep = Character.isLetterOrDigit(ch) ||
                    Character.isWhitespace(ch) ||
                    ch in "-_()[]'.,&+!/|" ||
                    type == Character.DASH_PUNCTUATION.toInt()
                if (keep) append(ch)
            }
        }

        cleaned = noiseTagsRegex.replace(cleaned, "")
        cleaned = hashtagRegex.replace(cleaned, "")
        cleaned = multiSpaceRegex.replace(cleaned, " ").trim(' ', '-', '|', '–', '—')

        if (artist.isNotBlank()) {
            val normArtist = normCompare(artist)
            for (sep in listOf(" - ", " – ", " — ", " | ")) {
                if (sep in cleaned) {
                    val idx = cleaned.indexOf(sep)
                    val left = cleaned.substring(0, idx)
                    val right = cleaned.substring(idx + sep.length)
                    val normLeft = normCompare(left)
                    if (normArtist.isNotEmpty() && normLeft.isNotEmpty() &&
                        (normLeft == normArtist || normLeft in normArtist || normArtist in normLeft)
                    ) {
                        if (right.isNotBlank()) {
                            cleaned = right.trim()
                            break
                        }
                    }
                }
            }
        }

        cleaned = cleaned.replace("|", " ")
        cleaned = multiSpaceRegex.replace(cleaned, " ").trim(' ', '-', '|', '–', '—')
        return cleaned.ifEmpty { title.trim() }
    }

    fun standardizeTitle(text: String, mode: String): String {
        val raw = text.replace('\u00A0', ' ').trim()
        if (raw.isEmpty() || mode == "Original") return raw
        if (mode == "CAIXA ALTA") return raw.uppercase(Locale.forLanguageTag("pt-BR"))

        val tokens = Regex("""(\s+|[-/|()\[\]])""").splitWithDelimiters(raw)
        val sb = StringBuilder()
        var capNext = true
        for (tok in tokens) {
            if (tok.isEmpty()) continue
            if (tok.isBlank()) {
                sb.append(tok)
                continue
            }
            if (tok.length == 1 && tok[0] in "-/|([") {
                sb.append(tok)
                capNext = true
                continue
            }
            if (tok.length == 1 && tok[0] in ")]") {
                sb.append(tok)
                continue
            }
            val upper = tok.uppercase(Locale.forLanguageTag("pt-BR"))
            val lower = tok.lowercase(Locale.forLanguageTag("pt-BR"))
            when {
                upper in upperAcronyms -> sb.append(upper)
                !capNext && lower.trimEnd('.') in lowerWords -> sb.append(lower)
                else -> {
                    sb.append(
                        if (lower.length > 1) lower[0].uppercaseChar() + lower.substring(1)
                        else upper
                    )
                }
            }
            capNext = false
        }
        return sb.toString()
    }

    private fun Regex.splitWithDelimiters(input: String): List<String> {
        val out = mutableListOf<String>()
        var last = 0
        for (m in findAll(input)) {
            if (m.range.first > last) out.add(input.substring(last, m.range.first))
            out.add(m.value)
            last = m.range.last + 1
        }
        if (last < input.length) out.add(input.substring(last))
        return out
    }

    fun sanitizeFileName(name: String): String {
        return name
            .replace('\u00A0', ' ')
            .replace(Regex("""[\\/:*?"<>|]"""), " ")
            .replace(multiSpaceRegex, " ")
            .trim()
            .ifEmpty { "faixa" }
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return ""
        val mins = seconds / 60
        val secs = seconds % 60
        val hrs = mins / 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins % 60, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }
}
