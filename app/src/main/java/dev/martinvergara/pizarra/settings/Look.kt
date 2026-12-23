package dev.martinvergara.pizarra.settings

/** The one color of the interface: a tone for day papers and a lighter one for night papers. */
enum class Ink(val day: Int, val night: Int) {
    Blue(0xFF27348B.toInt(), 0xFFA5B0FF.toInt()),
    Black(0xFF16181D.toInt(), 0xFFF1F2F5.toInt()),
    Green(0xFF0F5C4A.toInt(), 0xFF6FD0B4.toInt()),
    Crimson(0xFF8C1C3A.toInt(), 0xFFF59AB0.toInt()),
    Violet(0xFF5B2A9D.toInt(), 0xFFC4A4F7.toInt()),
    Copper(0xFF8A4B12.toInt(), 0xFFEDB27A.toInt()),
    /** Taken from the wallpaper (Android 12+); the tones here are the fallback. */
    System(0xFF27348B.toInt(), 0xFFA5B0FF.toInt()),
}

/**
 * What the interface and the canvas are made of. Papers only change what the app shows: they are
 * never written into a drawing.
 */
enum class Paper(
    val night: Boolean,
    val background: Int, val sheet: Int, val bar: Int,
    val text: Int, val muted: Int, val line: Int, val dot: Int,
    /** Text on top of the ink color. */
    val onInk: Int,
) {
    White(false, 0xFFF2F3F6.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFF14161F.toInt(), 0xFF5A5E6B.toInt(), 0xFFE1E3E9.toInt(), 0xFFC6C9D3.toInt(), 0xFFFFFFFF.toInt()),
    Bone(false, 0xFFEFEDE6.toInt(), 0xFFFAF9F5.toInt(), 0xFFFAF9F5.toInt(), 0xFF1B1A17.toInt(), 0xFF615D53.toInt(), 0xFFE0DCD0.toInt(), 0xFFC9C3B3.toInt(), 0xFFFFFFFF.toInt()),
    Mist(false, 0xFFDDE3E8.toInt(), 0xFFEDF1F4.toInt(), 0xFFEDF1F4.toInt(), 0xFF131A20.toInt(), 0xFF4C5862.toInt(), 0xFFCBD4DB.toInt(), 0xFFAEBAC4.toInt(), 0xFFFFFFFF.toInt()),
    Night(true, 0xFF101217.toInt(), 0xFF191C23.toInt(), 0xFF22262F.toInt(), 0xFFECEDF2.toInt(), 0xFFA0A5B3.toInt(), 0xFF2A2E38.toInt(), 0xFF3B404D.toInt(), 0xFF12141B.toInt()),
    Blueprint(true, 0xFF0A2757.toInt(), 0xFF0E3270.toInt(), 0xFF16407F.toInt(), 0xFFEEF4FF.toInt(), 0xFFB2C6EA.toInt(), 0xFF25498C.toInt(), 0xFF4C70B6.toInt(), 0xFF0A2350.toInt()),
    Slate(true, 0xFF14231F.toInt(), 0xFF1B2E29.toInt(), 0xFF25403A.toInt(), 0xFFEAF3EE.toInt(), 0xFFA3B8AF.toInt(), 0xFF2B433C.toInt(), 0xFF46645A.toInt(), 0xFF0F1D19.toInt());

    companion object {
        val days = entries.filter { !it.night }
        val nights = entries.filter { it.night }
    }
}

/** What is printed on the paper. */
enum class Pattern { Plain, Dots, Grid, Lines }

enum class Corners { Straight, Soft, Round }

/** Screen titles in the interface font, or in the handwriting of the drawings. */
enum class Titles { Clean, Hand }

enum class GalleryView { Featured, Grid, List }

/** How large the sheets of the gallery are; pinching steps through them. */
enum class GallerySize(val factor: Float) { Small(0.72f), Medium(1f), Large(1.55f) }

/** Where the drawing tools go on a tablet. */
enum class DockSide { Bottom, Side }

/** Everything that makes a look, to switch it with one tap and to save your own. */
data class Look(
    val ink: Ink = Ink.Blue,
    val dayPaper: Paper = Paper.White,
    val nightPaper: Paper = Paper.Night,
    val pattern: Pattern = Pattern.Dots,
    val corners: Corners = Corners.Soft,
    val titles: Titles = Titles.Clean,
    val theme: ThemeMode = ThemeMode.System,
) {
    fun encode() = listOf(ink, dayPaper, nightPaper, pattern, corners, titles, theme).joinToString("|") { it.name }

    companion object {
        fun decode(s: String): Look? {
            val p = s.split('|')
            if (p.size != 7) return null
            return Look(
                Ink.entries.firstOrNull { it.name == p[0] } ?: return null,
                Paper.days.firstOrNull { it.name == p[1] } ?: return null,
                Paper.nights.firstOrNull { it.name == p[2] } ?: return null,
                Pattern.entries.firstOrNull { it.name == p[3] } ?: return null,
                Corners.entries.firstOrNull { it.name == p[4] } ?: return null,
                Titles.entries.firstOrNull { it.name == p[5] } ?: return null,
                ThemeMode.entries.firstOrNull { it.name == p[6] } ?: return null,
            )
        }

        val Classic = Look()
        val Notebook = Look(Ink.Crimson, Paper.Bone, Paper.Night, Pattern.Lines, Corners.Round, Titles.Hand)
        val Cyanotype = Look(Ink.Blue, Paper.White, Paper.Blueprint, Pattern.Grid, Corners.Straight, Titles.Clean, ThemeMode.Dark)
        val Chalkboard = Look(Ink.Copper, Paper.Bone, Paper.Slate, Pattern.Plain, Corners.Soft, Titles.Hand, ThemeMode.Dark)

        const val MAX_SAVED = 4
    }
}

/** Free text kept inside a list of settings: without the marks that separate its parts. */
internal fun plainName(s: String) = s.filter { it != ';' && it != '|' && !it.isISOControl() }.trim().take(32)

/** A look saved by the user; without a name it is called "Mine 1", "Mine 2"… */
data class SavedLook(val look: Look, val name: String = "") {
    fun encode() = look.encode() + if (name.isEmpty()) "" else "|" + plainName(name)

    companion object {
        fun decode(s: String): SavedLook? {
            val parts = s.split('|')
            val look = Look.decode(parts.take(7).joinToString("|")) ?: return null
            return SavedLook(look, parts.getOrNull(7).orEmpty())
        }
    }
}

/** The paper of one folder of the vault, instead of the general one. */
data class FolderPaper(val day: Paper, val night: Paper, val pattern: Pattern) {
    companion object {
        /** One folder per line: its path, a tab and the names. */
        fun encodeAll(all: Map<String, FolderPaper>) = all.entries.joinToString("\n") { (folder, p) -> "$folder\t${p.day.name}|${p.night.name}|${p.pattern.name}" }

        fun decodeAll(s: String?): Map<String, FolderPaper> = s.orEmpty().split('\n').mapNotNull { line ->
            val names = line.substringAfterLast('\t', "").split('|')
            if (names.size != 3) return@mapNotNull null
            line.substringBeforeLast('\t') to FolderPaper(
                Paper.days.firstOrNull { it.name == names[0] } ?: return@mapNotNull null,
                Paper.nights.firstOrNull { it.name == names[1] } ?: return@mapNotNull null,
                Pattern.entries.firstOrNull { it.name == names[2] } ?: return@mapNotNull null,
            )
        }.toMap()
    }
}

/** How a release candidate's settings become a look (see SettingsRepository.read). */
object LookMigration {
    /** Accents had to be chosen on purpose, with wallpaper colors off; otherwise start in blue ink. */
    fun ink(dynamicColor: Boolean?, accent: String?): Ink = if (dynamicColor != false) Ink.Blue else when (accent) {
        "Teal" -> Ink.Green
        "Crimson" -> Ink.Crimson
        "Amber" -> Ink.Copper
        "Violet" -> Ink.Violet
        "Graphite" -> Ink.Black
        else -> Ink.Blue
    }

    fun pattern(grid: Boolean?): Pattern = if (grid == false) Pattern.Plain else Pattern.Dots
}
