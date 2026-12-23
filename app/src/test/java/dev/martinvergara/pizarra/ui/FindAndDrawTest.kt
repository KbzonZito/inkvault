package dev.martinvergara.pizarra.ui

import dev.martinvergara.pizarra.editor.EditorState
import dev.martinvergara.pizarra.editor.PenKind
import dev.martinvergara.pizarra.excalidraw.DrawingDocument
import dev.martinvergara.pizarra.excalidraw.DrawingInfo
import dev.martinvergara.pizarra.render.Contrast
import dev.martinvergara.pizarra.scene.Element
import dev.martinvergara.pizarra.scene.ElementType
import dev.martinvergara.pizarra.scene.Scene
import dev.martinvergara.pizarra.scene.Vec
import dev.martinvergara.pizarra.settings.AppSettings
import dev.martinvergara.pizarra.settings.FolderPaper
import dev.martinvergara.pizarra.settings.Look
import dev.martinvergara.pizarra.settings.Paper
import dev.martinvergara.pizarra.settings.Pattern
import dev.martinvergara.pizarra.settings.PenPreset
import dev.martinvergara.pizarra.settings.PenSet
import dev.martinvergara.pizarra.settings.SavedLook
import dev.martinvergara.pizarra.storage.DrawingRef
import dev.martinvergara.pizarra.storage.folderInVault
import dev.martinvergara.pizarra.storage.readDrawingHead
import dev.martinvergara.pizarra.ui.home.follow
import dev.martinvergara.pizarra.ui.home.searchDrawings
import dev.martinvergara.pizarra.ui.home.tagCounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FindAndDrawTest {
    private fun text(id: String, words: String) = Element(id = id, type = ElementType.TEXT, text = words, originalText = words)

    private fun file(vararg words: String, compressed: Boolean = true): String =
        DrawingDocument.newDocument(Scene(elements = words.mapIndexed { i, w -> text("elemen0$i", w) }), compressed).serialize()

    @Test fun wordsAreReadWithoutTheDrawingData() {
        for (compressed in listOf(true, false)) {
            val whole = file("Fotosíntesis\nde noche", "Ver [[Notas/Luz|la luz]]", compressed = compressed)
            val head = readDrawingHead(whole.byteInputStream())
            assertFalse("the heavy part is left out", "```" in head)
            assertEquals("Fotosíntesis\nde noche\nVer la luz", DrawingInfo.parse(head).text)
        }
        assertEquals("", DrawingInfo.parse(file()).text)
    }

    /** The heading may fall between two reads, whatever the length of the words before it. */
    @Test fun theDataHeadingIsFoundAnywhere() {
        for (n in 15_800..16_500 step 7) {
            val head = readDrawingHead(file("ñ" + "a".repeat(n)).byteInputStream())
            assertFalse("$n", "compressed-json" in head)
        }
    }

    @Test fun tagsInEveryWayObsidianWritesThem() {
        fun tags(front: String) = DrawingInfo.parse("---\n$front\n---\n# Excalidraw Data\n## Text Elements\n%%\n").tags
        assertEquals(listOf("work", "ideas/app"), tags("excalidraw-plugin: parsed\ntags: [excalidraw, work, \"ideas/app\"]"))
        assertEquals(listOf("work", "home"), tags("tags: work home"))
        assertEquals(listOf("work", "home"), tags("tags:\n  - work\n  - '#home'\n  - Work\nother: x"))
        assertEquals(emptyList<String>(), tags("excalidraw-plugin: parsed"))
        assertEquals(emptyList<String>(), tags("tags: [excalidraw]"))
    }

    private val plan = DrawingRef("1", "Plan de obra", "Casa", 10)
    private val cell = DrawingRef("2", "Célula", "Clases/Biología", 20)
    private val loose = DrawingRef("3", "Drawing 2026", "", 30)
    private val all = listOf(plan, cell, loose)
    private val infos = mapOf(
        "2" to DrawingInfo("Membrana\nNúcleo", listOf("bio/celular")),
        "3" to DrawingInfo("Una frase bastante larga para que haya que cortarla antes de llegar al presupuesto de la cocina", listOf("casa")),
    )

    private fun found(query: String, tag: String? = null) = searchDrawings(all, infos, query, tag).map { it.ref.uri }

    @Test fun searchLooksInsideAndIgnoresAccents() {
        assertEquals(listOf("2"), found("nucleo"))
        assertEquals(listOf("2"), found("CELULA membrana"))
        assertEquals("name first, then folder and tags", listOf("3", "1"), found("casa"))
        assertEquals(listOf("2"), found("#bio"))
        assertEquals(listOf("2"), found("", tag = "bio"))
        assertEquals(emptyList<String>(), found("nucleo", tag = "casa"))
        assertEquals(emptyList<String>(), found("nada"))
    }

    @Test fun theSnippetMarksTheWord() {
        val s = searchDrawings(all, infos, "PRESUPUESTO").single().snippet!!
        assertEquals("presupuesto", s.text.substring(s.match))
        assertTrue(s.text.startsWith("…"))
        assertNull("found by its name: nothing to show", searchDrawings(all, infos, "plan").single().snippet)
    }

    @Test fun tagsAreCounted() = assertEquals(listOf("bio/celular" to 1, "casa" to 1), tagCounts(all, infos))

    @Test fun foldersAreCountedFromTheVault() {
        assertEquals("Ideas/App", folderInVault("primary:Documents/Vault/Ideas/App/Plan.md", "primary:Documents/Vault"))
        assertEquals("", folderInVault("primary:Documents/Vault/Plan.md", "primary:Documents/Vault"))
        assertEquals("Vault", folderInVault("primary:Vault/Plan.md", "primary:"))
        assertNull(folderInVault("primary:Documents/Vault2/Plan.md", "primary:Documents/Vault"))
    }

    @Test fun penSetsKeepTheirPens() {
        val red = PenPreset(PenKind.Pen, "#e03131", 4.0)
        // The pens someone already had are the first set, and changes to them are not lost by switching
        val mine = AppSettings(penPresets = listOf(red))
        val diagrams = mine.withPenSet(1)
        assertEquals(PenSet.defaults[1].pens, diagrams.penPresets)
        assertEquals(listOf(red), diagrams.withPenSet(0).penPresets)
        val three = diagrams.addPenSet().renamePenSet(2, "a;b|c")
        assertEquals(2, three.penSet)
        assertEquals("abc", three.penSets[2].name)
        assertEquals(three.penSets, PenSet.decodeAll(PenSet.encodeAll(three.penSets)))
        val left = three.removePenSet(0)
        assertEquals(1, left.penSet)
        assertEquals(three.penPresets, left.penPresets)
        assertEquals(1, left.removePenSet(0).removePenSet(0).penSets.size)
    }

    @Test fun folderPapersAndLookNamesSurviveSaving() {
        val papers = mapOf("" to FolderPaper(Paper.Bone, Paper.Slate, Pattern.Lines), "Clases/Biología | 1" to FolderPaper(Paper.Mist, Paper.Blueprint, Pattern.Grid))
        assertEquals(papers, FolderPaper.decodeAll(FolderPaper.encodeAll(papers)))
        val s = AppSettings(folderPapers = papers)
        assertEquals(Paper.Slate, s.paper(true, ""))
        assertEquals(Paper.Night, s.paper(true, "Otra"))
        assertEquals(Pattern.Dots, s.pattern(null))
        for (l in listOf(SavedLook(Look.Notebook), SavedLook(Look.Notebook, "Clases"))) assertEquals(l, SavedLook.decode(l.encode()))
    }

    @Test fun pinsFollowDrawingsThatMove() {
        val s = AppSettings(pinned = setOf("1"), recent = listOf("2", "1")).follow(listOf(plan to plan.copy(uri = "9")))
        assertEquals(setOf("9"), s.pinned)
        assertEquals(listOf("2", "9"), s.recent)
    }

    @Test fun ruledLinesSnapOnlyWhenClose() {
        val o = Vec(0.0, 0.0)
        assertEquals(0.0, EditorState.ruled(o, Vec(100.0, 5.0)).y, 1e-9)
        val d = EditorState.ruled(o, Vec(-100.0, 96.0))
        assertEquals(-d.x, d.y, 1e-9)
        assertEquals(Vec(100.0, 40.0), EditorState.ruled(o, Vec(100.0, 40.0)))
    }

    /** Amber at 40 % over a dark paper used to look brown: now green is close to red, which is yellow. */
    @Test fun theHighlighterStaysYellowAtNight() {
        for (paper in Paper.nights) {
            val seen = Contrast.mix(paper.sheet, Contrast.glow(0xFFFAB005.toInt()), 0.5)
            val r = (seen shr 16) and 0xFF; val g = (seen shr 8) and 0xFF
            assertTrue("$paper", g > r * 0.85)
            assertTrue("$paper text over it", Contrast.ratio(seen, paper.text) >= 2.0)
        }
    }
}
