package dev.martinvergara.pizarra.settings

import dev.martinvergara.pizarra.editor.PenKind
import dev.martinvergara.pizarra.render.Contrast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LookTest {
    @Test fun everyInkAndTextIsReadableOnEveryPaper() {
        for (paper in Paper.entries) {
            val surfaces = listOf(paper.background, paper.sheet, paper.bar)
            for (on in surfaces) {
                assertTrue("$paper text", Contrast.ratio(paper.text, on) >= 7)
                assertTrue("$paper muted", Contrast.ratio(paper.muted, on) >= 4.5)
            }
            for (ink in Ink.entries) {
                val color = if (paper.night) ink.night else ink.day
                for (on in surfaces) assertTrue("$ink on $paper", Contrast.ratio(color, on) >= 4.5)
                assertTrue("text on $ink, $paper", Contrast.ratio(paper.onInk, color) >= 4.5)
            }
        }
    }

    @Test fun anyWallpaperColorIsMadeReadable() {
        for (paper in Paper.entries) for (c in listOf(0xFFFFFF00, 0xFF808080, 0xFF0000FF, 0xFFFFFFFF, 0xFF000000)) {
            val on = listOf(paper.background, paper.sheet, paper.bar)
            val fixed = Contrast.ensure(c.toInt(), on, 4.5, paper.text)
            assertTrue("$paper", on.all { Contrast.ratio(fixed, it) >= 4.5 })
        }
    }

    @Test fun looksSurviveSaving() {
        for (look in listOf(Look.Classic, Look.Notebook, Look.Cyanotype, Look.Chalkboard)) assertEquals(look, Look.decode(look.encode()))
        assertNull(Look.decode("Blue|Night|White|Dots|Soft|Clean|System")) // papers swapped
        assertNull(Look.decode("nonsense"))
    }

    @Test fun releaseCandidateSettingsBecomeALook() {
        assertEquals(Ink.Blue, LookMigration.ink(null, null))
        assertEquals("wallpaper colors were the default", Ink.Blue, LookMigration.ink(true, "Teal"))
        assertEquals(Ink.Green, LookMigration.ink(false, "Teal"))
        assertEquals(Ink.Black, LookMigration.ink(false, "Graphite"))
        assertEquals(Pattern.Plain, LookMigration.pattern(false))
        assertEquals(Pattern.Dots, LookMigration.pattern(null))
    }

    @Test fun savedPensAreKept() {
        // Untouched old defaults become the new ones; a list someone edited stays as it is
        assertEquals(PenPreset.defaults, PenPreset.decodeList("p|#1e1e1e|1.0;p|#1971c2|1.0;p|#e03131|1.0;h|#fab005|4.0"))
        val mine = PenPreset.decodeList("p|#123456|2.0;h|#b2f2bb|4.0")
        assertEquals(listOf(PenPreset(PenKind.Pen, "#123456", 2.0), PenPreset(PenKind.Highlighter, "#b2f2bb", 4.0)), mine)
        assertEquals(mine, PenPreset.decodeList(mine.joinToString(";") { it.encode() }))
        assertEquals(PenKind.Pencil, PenPreset.decode(PenPreset(PenKind.Pencil, "#000000", 1.0).encode())!!.kind)
        assertEquals(PenPreset.defaults, PenPreset.decodeList(""))
    }
}
