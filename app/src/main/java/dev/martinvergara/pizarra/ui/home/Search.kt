package dev.martinvergara.pizarra.ui.home

import dev.martinvergara.pizarra.excalidraw.DrawingInfo
import dev.martinvergara.pizarra.excalidraw.fold
import dev.martinvergara.pizarra.storage.DrawingRef
import java.text.Normalizer

/** The words of a drawing around what was searched, and where that is in them. */
data class Snippet(val text: String, val match: IntRange)

data class Hit(val ref: DrawingRef, val snippet: Snippet? = null)

private fun ready(s: String) = fold(Normalizer.normalize(s, Normalizer.Form.NFC))

/**
 * Drawings that have every word of [query] in their name, folder, tags or inside. Accents and
 * capitals do not matter. A word like `#idea` looks only at tags, as does [tag].
 */
fun searchDrawings(drawings: List<DrawingRef>, infos: Map<String, DrawingInfo>, query: String, tag: String? = null): List<Hit> {
    val all = ready(query).split(Regex("\\s+")).filter { it.isNotEmpty() && it != "#" }
    val tagWords = all.filter { it.startsWith("#") }.map { it.drop(1) }
    val words = all.filter { !it.startsWith("#") }
    val hits = ArrayList<Pair<Int, Hit>>()
    for (ref in drawings) {
        val info = infos[ref.uri]
        val tags = info?.tags.orEmpty().map(::fold)
        if (tag != null && !hasTag(tags, fold(tag))) continue
        if (tagWords.any { w -> tags.none { it.startsWith(w) } }) continue
        val name = ready(ref.name)
        val folder = ready(ref.folder)
        var rank = 0
        var inside: String? = null
        val found = words.all { w ->
            when {
                w in name -> true
                w in folder || tags.any { w in it } -> { rank = maxOf(rank, 2); true }
                info != null && w in info.folded -> { rank = 3; if (inside == null) inside = w; true }
                else -> false
            }
        }
        if (!found) continue
        if (rank == 0 && words.isNotEmpty() && !name.startsWith(words[0])) rank = 1
        hits.add(rank to Hit(ref, inside?.let { snippet(info!!, it) }))
    }
    // The likeliest go first, nearest to the field
    return hits.sortedWith(compareBy<Pair<Int, Hit>> { it.first }.thenByDescending { it.second.ref.lastModified }).map { it.second }
}

/** A tag also stands for the ones under it: `work` has `work/plans`. */
private fun hasTag(tags: List<String>, tag: String) = tags.any { it == tag || it.startsWith("$tag/") }

private fun snippet(info: DrawingInfo, word: String): Snippet {
    val at = info.folded.indexOf(word)
    var from = (at - 28).coerceAtLeast(0)
    // Starts at a whole word
    if (from > 0) from = info.text.indexOfAny(charArrayOf(' ', '\n'), from).let { if (it in 0 until at) it + 1 else at }
    val to = (at + word.length + 60).coerceAtMost(info.text.length)
    val before = if (from > 0) "…" else ""
    val start = at - from + before.length
    return Snippet(before + info.text.substring(from, to).replace('\n', ' ') + if (to < info.text.length) "…" else "", start until start + word.length)
}

/** Every tag with how many drawings have it, the most used first. */
fun tagCounts(drawings: List<DrawingRef>, infos: Map<String, DrawingInfo>): List<Pair<String, Int>> =
    drawings.flatMap { infos[it.uri]?.tags.orEmpty() }.groupBy { it.lowercase() }.values
        .map { it.first() to it.size }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
