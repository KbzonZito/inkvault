package dev.martinvergara.pizarra.excalidraw

import kotlinx.serialization.Serializable
import java.text.Normalizer

/** What can be searched of a drawing besides its name: its words and its Obsidian tags. */
@Serializable
data class DrawingInfo(val text: String = "", val tags: List<String> = emptyList()) {
    /** [text] ready to compare: same length, so positions match. */
    val folded: String by lazy(LazyThreadSafetyMode.PUBLICATION) { fold(text) }

    companion object {
        private val frontmatter = Regex("""\A\s*---[ \t]*\n(.*?)\n---[ \t]*(?:\n|\z)""", RegexOption.DOT_MATCHES_ALL)
        private val tagsLine = Regex("""(?m)^tags?[ \t]*:[ \t]*(.*)$""")

        /** Reads the top of a drawing's file: everything before its data is enough. */
        fun parse(markdown: String): DrawingInfo {
            val head = markdown.replace("\r\n", "\n").trimStart('\uFEFF')
            val text = Normalizer.normalize(DrawingDocument.texts(head).joinToString("\n"), Normalizer.Form.NFC)
            return DrawingInfo(text, frontmatter.find(head)?.let { tags(it.groupValues[1]) }.orEmpty())
        }

        /** `tags: [a, b]`, `tags: a b` or a list with one per line. The plugin's own "excalidraw" is left out. */
        private fun tags(front: String): List<String> {
            val line = tagsLine.find(front) ?: return emptyList()
            val inline = line.groupValues[1].substringBefore(" #").trim()
            val raw = if (inline.isNotEmpty()) inline.trim('[', ']').split(',', ' ')
            else front.substring(line.range.last + 1).lineSequence().drop(1).map { it.trim() }.takeWhile { it.startsWith("-") }.map { it.removePrefix("-") }.toList()
            return raw.map { it.trim().trim('"', '\'').removePrefix("#").trim() }
                .filter { it.isNotEmpty() && !it.equals("excalidraw", true) }.distinctBy { it.lowercase() }
        }
    }
}

/** Lower case and without accents, one character for each one of [s]. */
fun fold(s: String): String = buildString(s.length) {
    for (c in s) append(if (c.code < 128) c.lowercaseChar() else Normalizer.normalize(c.toString(), Normalizer.Form.NFD)[0].lowercaseChar())
}
