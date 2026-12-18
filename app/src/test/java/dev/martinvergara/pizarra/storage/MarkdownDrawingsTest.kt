package dev.martinvergara.pizarra.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class MarkdownDrawingsTest {
    @Test fun pluginFrontmatterIsADrawing() {
        assertTrue(isExcalidrawMarkdown("---\n\nexcalidraw-plugin: parsed\ntags: [excalidraw]\n\n---\n==⚠  Switch to EXCALIDRAW VIEW"))
        assertTrue(isExcalidrawMarkdown("\uFEFF---\r\ntags:\r\n  - diagram\r\naliases: [x]\r\nexcalidraw-plugin: raw\r\n---\r\n"))
        assertTrue(isExcalidrawMarkdown("---\nexcalidraw-plugin: parsed\n")) // cut off inside the frontmatter
    }

    @Test fun plainNotesAreNot() {
        assertFalse(isExcalidrawMarkdown("# Meeting\nexcalidraw-plugin: parsed"))
        assertFalse(isExcalidrawMarkdown("---\ntags: [daily]\n---\nexcalidraw-plugin: parsed in the body"))
        assertFalse(isExcalidrawMarkdown(""))
        assertFalse(isExcalidrawMarkdown("---\nmy-excalidraw-plugin-notes: yes\n---\n"))
    }

    @Test fun splitsNames() {
        assertEquals("Plan" to ".excalidraw.md", splitDrawingName("Plan.excalidraw.md"))
        assertEquals("Drawing 2026" to ".md", splitDrawingName("Drawing 2026.md"))
        assertEquals("v1.2 notes" to ".md", splitDrawingName("v1.2 notes.md"))
    }

    @Test fun convertsMomentFormats() {
        assertEquals("yyyy-MM-dd HH.mm.ss", DrawingStore.momentToJava("YYYY-MM-DD HH.mm.ss"))
        assertEquals("dd/MM/yy 'at' HH:mm", DrawingStore.momentToJava("DD/MM/YY [at] HH:mm"))
        SimpleDateFormat(DrawingStore.momentToJava("YYYYMMDD-HHmm Wo"), Locale.US) // letters without meaning stay literal
    }

    @Test fun readsPluginSettings() {
        val c = PluginConfig.parse("""{"folder":"Diagrams/","drawingFilenamePrefix":"Sketch ","drawingFilenameDateTime":"YYYY-MM-DD","useExcalidrawExtension":false,"other":1}""")!!
        assertEquals("Diagrams", c.folder)
        assertEquals(".md", c.extension)
        assertTrue(c.newName().matches(Regex("Sketch \\d{4}-\\d{2}-\\d{2}")))
        assertEquals(".excalidraw.md", PluginConfig.parse("{}")!!.extension)
        assertNull(PluginConfig.parse("not json"))
    }
}
