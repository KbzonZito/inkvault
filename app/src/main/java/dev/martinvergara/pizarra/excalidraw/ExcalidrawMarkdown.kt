package dev.martinvergara.pizarra.excalidraw

import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.Scene
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * A `.excalidraw.md` file as the Obsidian Excalidraw plugin writes it:
 *
 * ```
 * ---
 * excalidraw-plugin: parsed
 * ---
 * (notes)
 * # Excalidraw Data
 * ## Text Elements
 * Hello ^abcd1234
 *
 * ## Embedded Files            (optional, also ## Element Links)
 * f1: [[image.png]]
 *
 * %%
 * ## Drawing
 * ```compressed-json
 * N4Ig…
 * ```
 * %%
 * ```
 *
 * Everything Inkvault does not own (frontmatter, notes, links, embedded files, trailing
 * sections) is kept byte for byte; only the text blocks and the drawing are rewritten.
 */
class DrawingDocument(
    val scene: Scene,
    /** Up to and including "# Excalidraw Data\n" (or the plugin header for new files). */
    private val head: String,
    /** Whether the original had a `## Text Elements` section. */
    private val hasTextSection: Boolean,
    /** Between the text blocks and "## Drawing" (links, embedded files, the opening %%). */
    private val middle: String,
    /** After the drawing's closing fence. */
    private val tail: String,
    val compressed: Boolean,
    /** fileId → link target from `## Embedded Files`, e.g. "Attachments/photo.png". */
    val embeddedFiles: Map<String, String>,
) {
    fun withScene(scene: Scene) = DrawingDocument(scene, head, hasTextSection, middle, tail, compressed, embeddedFiles)

    fun withCompression(compress: Boolean) = DrawingDocument(scene, head, hasTextSection, middle, tail, compress, embeddedFiles)

    /** Lists an image file in `## Embedded Files`, the way the plugin links images kept in the vault. */
    fun withEmbeddedFile(id: String, link: String): DrawingDocument {
        if (embeddedFiles[id] == link) return this
        val line = "$id: [[$link]]\n"
        val heading = Regex("""(?m)^#{1,2} Embedded [Ff]iles[ \t]*\n""").find(middle)
        val newMiddle = if (heading != null) {
            middle.substring(0, heading.range.last + 1) + line + middle.substring(heading.range.last + 1)
        } else {
            val insert = "## Embedded Files\n$line\n"
            val at = middle.indexOf("%%")
            if (at >= 0) middle.substring(0, at) + insert + middle.substring(at) else insert + middle
        }
        return DrawingDocument(scene, head, hasTextSection, newMiddle, tail, compressed, embeddedFiles + (id to link))
    }

    fun serialize(): String = buildString {
        append(head)
        if (hasTextSection) {
            append("\n## Text Elements\n")
            for (e in scene.elements) {
                if (!e.isText || e.isDeleted) continue
                append(e.markdownText ?: e.originalText.ifEmpty { e.text })
                append(" ^").append(e.id).append("\n\n")
            }
        }
        append(middle)
        append("## Drawing\n")
        val json = prettyJson.encodeToString(JsonObject.serializer(), scene.toJson(SOURCE))
        if (compressed) {
            append("```compressed-json\n")
            append(chunk(LZString.compressToBase64(json)))
        } else {
            append("```json\n")
            append(json)
        }
        append("\n```")
        append(tail)
    }

    companion object {
        const val SOURCE = "https://github.com/KbzonZito/inkvault"

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }
        private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "\t" }

        private const val FRONTMATTER = "---\n\nexcalidraw-plugin: parsed\ntags: [excalidraw]\n\n---\n" +
            "==⚠  Switch to EXCALIDRAW VIEW in the MORE OPTIONS menu of this document. ⚠== " +
            "You can decompress Drawing data with the command palette: 'Decompress current Excalidraw file'. " +
            "For more info check in plugin settings under 'Saving'\n\n"

        fun newDocument(scene: Scene = Scene(), compressed: Boolean = true) = DrawingDocument(
            scene = scene,
            head = "$FRONTMATTER\n# Excalidraw Data\n",
            hasTextSection = true,
            middle = "%%\n",
            tail = "\n%%",
            compressed = compressed,
            embeddedFiles = emptyMap(),
        )

        /** Same as the plugin: 256-character lines separated by a blank line. */
        fun chunk(data: String, size: Int = 256): String =
            data.chunked(size).joinToString("\n\n")

        private val ml = setOf(RegexOption.MULTILINE)
        private val dataHeading = Regex("""^#{1,2} Excalidraw Data[ \t]*\n""", ml)
        private val textHeading = Regex("""\n?#{1,2} Text Elements[ \t]*\n""")
        private val textSectionEnd = Regex("""^(#{1,2} Element Links|#{1,2} Embedded [Ff]iles|#{1,2} Drawing|%%)[ \t]*$""", ml)
        private val drawingHeading = Regex("""^#{1,2} Drawing[ \t]*\n""", ml)
        private val fenceStart = Regex("""```(compressed-json|json)[ \t]*\n""")
        private val textBlock = Regex("""\s\^([A-Za-z0-9_-]{8})\n+""")
        private val embeddedLine = Regex("""(?m)^([\w\d]+):\s*!?\[\[([^\]]*)]]""")
        private val embeddedUrl = Regex("""(?m)^([\w\d]+):\s*((?:https?|file|ftps?)://\S+)""")

        fun parse(markdown: String): DrawingDocument {
            val text = markdown.replace("\r\n", "\n")
            val drawingMatch = drawingHeading.find(text) ?: throw InvalidDrawingException("No ## Drawing section")
            val drawingStart = drawingMatch.range.first
            val fence = fenceStart.find(text, drawingMatch.range.last) ?: throw InvalidDrawingException("No drawing data")
            val compressed = fence.groupValues[1] == "compressed-json"
            val dataStart = fence.range.last + 1
            val dataEnd = text.indexOf("\n```", dataStart).takeIf { it >= 0 } ?: throw InvalidDrawingException("Unclosed drawing data")
            val data = text.substring(dataStart, dataEnd)
            val tail = text.substring(dataEnd + 4)

            val sceneJson = if (compressed) {
                val decompressed = LZString.decompressFromBase64(data.replace("\n", "").replace("\r", ""))
                    ?: throw InvalidDrawingException("Corrupt compressed data")
                decompressed
            } else {
                // The plugin cuts at the last "}" too, in case of trailing junk
                data.substring(0, data.lastIndexOf('}') + 1)
            }
            val scene = Scene.fromJson(json.parseToJsonElement(sceneJson).jsonObject)

            // Head: up to the data heading. Text section: from its heading to the first other section.
            val before = text.substring(0, drawingStart)
            val dataHead = dataHeading.find(before)
            val head: String
            var hasTextSection = false
            var middle: String
            var markdownTexts = emptyMap<String, String>()
            if (dataHead == null) {
                head = before
                middle = ""
            } else {
                val headEnd = dataHead.range.last + 1
                head = before.substring(0, headEnd)
                val rest = before.substring(headEnd)
                val textHead = textHeading.find(rest)
                if (textHead != null && rest.substring(0, textHead.range.first).isBlank()) {
                    hasTextSection = true
                    val bodyStart = textHead.range.last + 1
                    val end = textSectionEnd.find(rest, bodyStart)
                    val bodyEnd = end?.range?.first ?: rest.length
                    markdownTexts = parseTextBlocks(rest.substring(bodyStart, bodyEnd))
                    middle = rest.substring(bodyEnd)
                } else {
                    middle = rest
                }
            }

            val embedded = buildMap {
                embeddedLine.findAll(middle).forEach { put(it.groupValues[1], it.groupValues[2].substringBefore('|')) }
                embeddedUrl.findAll(middle).forEach { put(it.groupValues[1], it.groupValues[2]) }
            }

            // As in the plugin, the markdown text wins over the JSON text
            val elements = scene.elements.map { e ->
                val md = markdownTexts[e.id]
                if (e.isText && md != null) e.copy(markdownText = md) else e
            }
            return DrawingDocument(scene.copy(elements = elements), head, hasTextSection, middle, tail, compressed, embedded)
        }

        /** The texts of a drawing, in order, from the part of the file above its data. */
        fun texts(head: String): List<String> {
            val start = textHeading.find(head) ?: return emptyList()
            val from = start.range.last + 1
            val to = textSectionEnd.find(head, from)?.range?.first ?: head.length
            // The last block may have no line break after its id
            return parseTextBlocks(head.substring(from, to).trimEnd() + "\n").values.map { displayTextFromMarkdown(it).trim() }.filter { it.isNotEmpty() }
        }

        private fun parseTextBlocks(body: String): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            var position = 0
            for (m in textBlock.findAll(body)) {
                val raw = body.substring(position, m.range.first)
                out[m.groupValues[1]] = raw.trimStart('\n')
                position = m.range.last + 1
            }
            return out
        }
    }
}

class InvalidDrawingException(message: String) : Exception(message)

/** The text shown on canvas for an element whose markdown text holds links: Obsidian shows the alias or the link name. */
fun displayTextFromMarkdown(md: String): String =
    md.replace(Regex("""\[\[([^\]|]*)\|([^\]]*)]]""")) { it.groupValues[2] }
        .replace(Regex("""\[\[([^\]]*)]]""")) { it.groupValues[1].substringAfterLast('/') }

@Suppress("unused")
private fun Element.debugLabel() = "$type:$id"
