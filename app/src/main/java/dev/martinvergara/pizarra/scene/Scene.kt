package dev.martinvergara.pizarra.scene

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The drawing: elements in z-order (first is at the back), plus Excalidraw's appState and
 * files, kept as JSON so nothing is lost on save.
 */
data class Scene(
    val elements: List<Element> = emptyList(),
    val appState: JsonObject = defaultAppState,
    val files: JsonObject = JsonObject(emptyMap()),
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    val visible: List<Element> get() = elements.filter { !it.isDeleted }

    fun byId(id: String): Element? = elements.firstOrNull { it.id == id }

    fun bounds(): Bounds? = visible.map { rotatedBounds(it) }.reduceOrNull { a, b -> a.union(b) }

    fun toJson(source: String): JsonObject {
        val out = LinkedHashMap<String, JsonElement>()
        out["type"] = JsonPrimitive("excalidraw")
        out["version"] = JsonPrimitive(2)
        out["source"] = raw["source"] ?: JsonPrimitive(source)
        out["elements"] = JsonArray(withValidIndices().map { it.toJson() })
        out["appState"] = appState
        out["files"] = files
        raw.forEach { (k, v) -> if (k !in out) out[k] = v }
        return JsonObject(out)
    }

    /**
     * Excalidraw orders elements by fractional `index` strings. Where ours no longer ascend
     * (after reordering, or new elements), drop them so Excalidraw regenerates them on load.
     */
    private fun withValidIndices(): List<Element> {
        var previous: String? = null
        return elements.map { element ->
            val index = element.raw.str("index")
            if (index != null && (previous == null || index > previous!!)) {
                previous = index
                element
            } else if (index == null) {
                element
            } else {
                element.copy(raw = JsonObject(element.raw - "index"))
            }
        }
    }

    companion object {
        val defaultAppState = JsonObject(
            mapOf(
                "gridSize" to JsonPrimitive(20),
                "viewBackgroundColor" to JsonPrimitive("#ffffff"),
            ),
        )

        fun fromJson(json: JsonObject): Scene {
            val elements = (json["elements"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(Element::fromJson) } ?: emptyList()
            return Scene(
                elements = elements,
                appState = json["appState"] as? JsonObject ?: defaultAppState,
                files = json["files"] as? JsonObject ?: JsonObject(emptyMap()),
                raw = JsonObject(json - "elements" - "appState" - "files"),
            )
        }
    }
}
