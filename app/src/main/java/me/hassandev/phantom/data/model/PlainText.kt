package me.hassandev.phantom.data.model

private val fence = Regex("""^\s*(```|~~~).*$""")
private val rule = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")
private val underline = Regex("""^\s{0,3}=+\s*$""")
private val lineBreak = Regex("""\\\s*$""")
private val heading = Regex("""^\s{0,3}#{1,6}\s+(.*?)(\s+#+)?\s*$""")
private val quote = Regex("""^\s{0,3}(>\s?)+""")
private val bullet = Regex("""^(\s*)[-*+]\s+(\[[ xX]]\s+)?""")
private val image = Regex("""!\[([^\]]*)]\([^)]*\)""")
private val link = Regex("""\[([^\]]+)]\(\s*<?([^()\s>]*(?:\([^()\s>]*\)[^()\s>]*)*)>?(?:\s+"[^"]*")?\s*\)""")
private val autolink = Regex("""<(https?://[^>\s]+)>""")
private val code = Regex("""(`+)(.+?)\1""")
private val strong = Regex("""(\*\*|__)(?=\S)(.+?)(?<=\S)\1""", RegexOption.DOT_MATCHES_ALL)
private val starEmphasis = Regex("""(?<![\w*])\*(?=[^\s*])([^*\n]+?)(?<=\S)\*(?![\w*])""")
private val lineEmphasis = Regex("""(?<![\w_])_(?=[^\s_])([^_\n]+?)(?<=\S)_(?![\w_])""")
private val strike = Regex("""~~(?=\S)(.+?)(?<=\S)~~""")
private val escape = Regex("""\\([\\`*_{}\[\]()#+\-.!>~|])""")
private val shielded = Regex("""[\uE000-\uF8FF]""")

/** An address without the parts people leave out when they write it. */
private fun bare(url: String) = url.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.").trimEnd('/')

/** Markdown as someone would type it into a post box: no markers, "•" bullets, links written out. */
fun markdownToPlainText(markdown: String): String {
    // Escaped characters, code and addresses step out of the way (private-use code points) so nothing below touches them.
    val kept = mutableListOf<String>()
    fun keep(text: String): String {
        if (kept.size >= 6_400) return text // The private-use block is full; no real post gets here.
        kept += text
        return (0xE000 + kept.size - 1).toChar().toString()
    }

    var inFence = false
    val lines = markdown.replace("\r\n", "\n").lines().mapNotNull { line ->
        when {
            fence.matches(line) -> { inFence = !inFence; null }
            inFence -> if (line.isEmpty()) "" else keep(line)
            rule.matches(line) -> ""
            underline.matches(line) -> null
            else -> {
                val text = heading.matchEntire(line)?.groupValues?.get(1) ?: line.replace(quote, "").replace(lineBreak, "")
                text.replace(bullet, "$1• ")
                    .replace(code) { keep(it.groupValues[2]) }
                    .replace(escape) { keep(it.groupValues[1]) }
                    .replace(image, "")
                    .replace(link) { m ->
                        val (label, url) = m.destructured
                        if (bare(label) == bare(url)) keep(url) else "$label (${keep(url)})"
                    }
                    .replace(autolink) { keep(it.groupValues[1]) }
                    .replace(Regex("""https?://\S+""")) { keep(it.value) }
            }
        }
    }
    var text = lines.joinToString("\n")
    text = text.replace(strong, "$2").replace(starEmphasis, "$1").replace(lineEmphasis, "$1").replace(strike, "$1")
    // Kept text can hold other kept text (code inside a link label), so unwrap until none is left.
    repeat(4) { text = text.replace(shielded) { kept.getOrElse(it.value[0].code - 0xE000) { _ -> it.value } } }
    return text.lines().joinToString("\n") { it.trimEnd() }.replace(Regex("\n{3,}"), "\n\n").trim()
}
