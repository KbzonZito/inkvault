package dev.martinvergara.pizarra.excalidraw

import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExcalidrawFormatTest {
    private fun resource(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test
    fun lzStringMatchesTheJavaScriptLibrary() {
        val vectors = Json.parseToJsonElement(resource("lzstring.json")) as JsonArray
        for (v in vectors) {
            val input = v.jsonObject["input"]!!.jsonPrimitive.content
            val output = v.jsonObject["output"]!!.jsonPrimitive.content
            assertEquals("compress ${input.take(20)}", output, LZString.compressToBase64(input))
            assertEquals("decompress ${input.take(20)}", input, LZString.decompressFromBase64(output))
        }
    }

    @Test
    fun lzStringRoundTripsUnicode() {
        val s = "Ñandú 🦤 — \u0000 ￿" + "abc".repeat(1000)
        assertEquals(s, LZString.decompressFromBase64(LZString.compressToBase64(s)))
    }

    @Test
    fun parsesThePluginFormat() {
        val doc = DrawingDocument.parse(resource("sample.excalidraw.md"))
        assertTrue(doc.compressed)
        val els = doc.scene.elements
        assertEquals(9, els.size)
        assertEquals(8, doc.scene.visible.size)
        val rect = els.first { it.id == "rect0001" }
        assertEquals(ElementType.RECTANGLE, rect.type)
        assertEquals(200.0, rect.width, 0.0)
        assertEquals("hachure", rect.fillStyle)
        assertEquals(3, rect.roundness?.type)
        val arrow = els.first { it.id == "arrw0001" }
        assertEquals("rect0001", arrow.startBinding?.elementId)
        assertEquals(listOf(Vec(0.0, 0.0), Vec(90.0, 0.0)), arrow.points)
        val free = els.first { it.id == "free0001" }
        assertFalse(free.simulatePressure)
        assertEquals(4, free.pressures.size)
        // Markdown text wins and is kept with its link
        assertEquals("Ver [[Nota]]", els.first { it.id == "text0002" }.markdownText)
        assertEquals("Adjuntos/foto.png", doc.embeddedFiles["abc123def456"])
    }

    @Test
    fun roundTripKeepsEverythingItDoesNotOwn() {
        val original = resource("sample.excalidraw.md")
        val doc = DrawingDocument.parse(original)
        val written = doc.serialize()
        // Everything outside the drawing data is identical
        val head = original.substringBefore("```compressed-json")
        assertEquals(head, written.substringBefore("```compressed-json"))
        assertTrue(written.endsWith("```\n%%"))

        val again = DrawingDocument.parse(written)
        assertEquals(doc.scene.elements.map { it.id }, again.scene.elements.map { it.id })
        // Unknown fields and types survive
        val ellipse = again.scene.elements.first { it.id == "elli0001" }
        assertNotNull(ellipse.raw["customData"])
        val frame = again.scene.elements.first { it.id == "fram0001" }
        assertEquals("frame", frame.type)
        assertEquals("Marco", frame.raw["name"]!!.jsonPrimitive.content)
        assertEquals("light", again.scene.appState["theme"]!!.jsonPrimitive.content)
    }

    @Test
    fun editedTextIsWrittenToBothPlaces() {
        val doc = DrawingDocument.parse(resource("sample.excalidraw.md"))
        val scene = doc.scene.copy(elements = doc.scene.elements.map {
            if (it.id == "text0001") it.copy(text = "Chao", originalText = "Chao", markdownText = null).bumped() else it
        })
        val written = doc.withScene(scene).serialize()
        assertTrue(written.contains("Chao ^text0001\n\n"))
        assertTrue(written.contains("Ver [[Nota]] ^text0002\n\n"))
        val again = DrawingDocument.parse(written)
        assertEquals("Chao", again.scene.byId("text0001")!!.text)
    }

    @Test
    fun newDocumentHasThePluginHeaderAndReadableOption() {
        val text = Element(id = Element.newId(), type = ElementType.TEXT, text = "Hi", originalText = "Hi")
        val doc = DrawingDocument.newDocument(Scene(listOf(text)), compressed = false)
        val md = doc.serialize()
        assertTrue(md.startsWith("---\n\nexcalidraw-plugin: parsed\n"))
        assertTrue(md.contains("# Excalidraw Data\n\n## Text Elements\nHi ^${text.id}\n\n%%\n## Drawing\n```json\n{"))
        assertTrue(md.endsWith("}\n```\n%%"))
        val parsed = DrawingDocument.parse(md)
        assertFalse(parsed.compressed)
        assertEquals("Hi", parsed.scene.elements.single().text)
        val json = Json.parseToJsonElement(md.substringAfter("```json\n").substringBefore("\n```")) as JsonObject
        assertEquals("excalidraw", json["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun invalidIndicesAreDroppedSoExcalidrawRegeneratesThem() {
        val doc = DrawingDocument.parse(resource("sample.excalidraw.md"))
        val reordered = doc.scene.elements.reversed()
        val json = doc.scene.copy(elements = reordered).toJson("test")
        val indices = (json["elements"] as JsonArray).map { (it as JsonObject)["index"]?.jsonPrimitive?.content }
        // First keeps its index, the rest no longer ascend and lose it
        assertEquals("a8", indices.first())
        assertNull(indices[1])
    }

    @Test
    fun wholeNumbersAreWrittenLikeJavaScript() {
        val e = Element(id = "abcd1234", type = ElementType.RECTANGLE, x = 10.0, y = 2.5)
        val json = e.toJson()
        assertEquals("10", json["x"].toString())
        assertEquals("2.5", json["y"].toString())
    }

    @Test
    fun linkTextIsShownWithoutBrackets() {
        assertEquals("Ver Nota", displayTextFromMarkdown("Ver [[Nota]]"))
        assertEquals("Ver alias", displayTextFromMarkdown("Ver [[Carpeta/Nota|alias]]"))
    }
}
