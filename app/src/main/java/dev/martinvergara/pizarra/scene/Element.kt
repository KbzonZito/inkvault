package dev.martinvergara.pizarra.scene

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

data class Vec(val x: Double, val y: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Double) = Vec(x * k, y * k)
    fun length() = kotlin.math.hypot(x, y)
}

object ElementType {
    const val RECTANGLE = "rectangle"
    const val ELLIPSE = "ellipse"
    const val DIAMOND = "diamond"
    const val LINE = "line"
    const val ARROW = "arrow"
    const val FREEDRAW = "freedraw"
    const val TEXT = "text"
    const val IMAGE = "image"

    /** Types Inkvault can draw and edit; anything else is kept as-is and drawn as a placeholder. */
    val editable = setOf(RECTANGLE, ELLIPSE, DIAMOND, LINE, ARROW, FREEDRAW, TEXT, IMAGE)
    val shapes = setOf(RECTANGLE, ELLIPSE, DIAMOND)
    val linear = setOf(LINE, ARROW)
}

object FontFamily {
    const val VIRGIL = 1
    const val HELVETICA = 2
    const val CASCADIA = 3
    const val EXCALIFONT = 5
    const val NUNITO = 6
    const val LILITA = 7
    const val COMIC_SHANNS = 8
    const val LIBERATION_SANS = 9
}

/** `roundness.type` values in Excalidraw. */
object RoundnessType {
    const val LEGACY = 1
    const val PROPORTIONAL = 2
    const val ADAPTIVE = 3
}

data class Roundness(val type: Int, val value: Double? = null)

data class BoundElement(val id: String, val type: String)

data class Binding(val elementId: String, val focus: Double, val gap: Double, val raw: JsonObject = JsonObject(emptyMap()))

/**
 * One Excalidraw element. Only the fields Inkvault understands are typed; [raw] keeps the
 * original JSON so that saving never drops fields added by newer versions of Excalidraw.
 */
data class Element(
    val id: String,
    val type: String,
    val x: Double = 0.0,
    val y: Double = 0.0,
    val width: Double = 0.0,
    val height: Double = 0.0,
    val angle: Double = 0.0,
    val strokeColor: String = "#1e1e1e",
    val backgroundColor: String = "transparent",
    val fillStyle: String = "solid",
    val strokeWidth: Double = 2.0,
    val strokeStyle: String = "solid",
    val roughness: Double = 1.0,
    val opacity: Double = 100.0,
    val seed: Int = newSeed(),
    val version: Int = 1,
    val versionNonce: Int = newSeed(),
    val updated: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val locked: Boolean = false,
    val groupIds: List<String> = emptyList(),
    val roundness: Roundness? = null,
    val boundElements: List<BoundElement>? = null,
    // linear + freedraw
    val points: List<Vec> = emptyList(),
    val pressures: List<Float> = emptyList(),
    val simulatePressure: Boolean = true,
    val hasLastCommittedPoint: Boolean = true,
    val startArrowhead: String? = null,
    val endArrowhead: String? = null,
    val startBinding: Binding? = null,
    val endBinding: Binding? = null,
    /** Excalidraw's elbow arrows: only horizontal and vertical segments. */
    val elbowed: Boolean = false,
    // text
    val text: String = "",
    val originalText: String = "",
    val fontSize: Double = 20.0,
    val fontFamily: Int = FontFamily.EXCALIFONT,
    val textAlign: String = "left",
    val verticalAlign: String = "top",
    val containerId: String? = null,
    val lineHeight: Double = 1.25,
    val autoResize: Boolean = true,
    // image
    val fileId: String? = null,
    /** A note (`[[Note]]`) or web address the element links to. */
    val link: String? = null,
    /** Text as written in the markdown `## Text Elements` section (may hold [[links]]); null once edited here. */
    val markdownText: String? = null,
    val raw: JsonObject = JsonObject(emptyMap()),
) {
    val isText get() = type == ElementType.TEXT
    val isLinear get() = type in ElementType.linear
    val isFreedraw get() = type == ElementType.FREEDRAW
    val hasPoints get() = isLinear || isFreedraw

    /** New version after an edit: Excalidraw uses version/versionNonce to merge and to refresh caches. */
    fun bumped(): Element = copy(version = version + 1, versionNonce = newSeed(), updated = System.currentTimeMillis())

    /** Axis-aligned bounds of the unrotated element in scene coordinates. */
    fun localBounds(): Bounds {
        if (hasPoints && points.isNotEmpty()) {
            var minX = Double.MAX_VALUE; var minY = Double.MAX_VALUE
            var maxX = -Double.MAX_VALUE; var maxY = -Double.MAX_VALUE
            for (p in points) {
                minX = min(minX, p.x); minY = min(minY, p.y)
                maxX = max(maxX, p.x); maxY = max(maxY, p.y)
            }
            return Bounds(x + minX, y + minY, x + maxX, y + maxY)
        }
        return Bounds(x, y, x + width, y + height)
    }

    /** Rotation center, as Excalidraw computes it. */
    fun center(): Vec = localBounds().center

    companion object {
        fun newSeed(): Int = Random.nextInt(1, Int.MAX_VALUE)

        private val idAlphabet = ('0'..'9') + ('a'..'z') + ('A'..'Z')

        /** 8 alphanumeric characters, like the Obsidian plugin: its `^id` text blocks need exactly 8. */
        fun newId(): String = buildString { repeat(8) { append(idAlphabet.random()) } }

        fun fromJson(source: JsonObject): Element {
            val json = repairRoundness(source)
            val type = json.str("type") ?: "unknown"
            return Element(
                id = json.str("id") ?: newId(),
                type = type,
                x = json.dbl("x") ?: 0.0,
                y = json.dbl("y") ?: 0.0,
                width = json.dbl("width") ?: 0.0,
                height = json.dbl("height") ?: 0.0,
                angle = json.dbl("angle") ?: 0.0,
                strokeColor = json.str("strokeColor") ?: "#1e1e1e",
                backgroundColor = json.str("backgroundColor") ?: "transparent",
                fillStyle = json.str("fillStyle") ?: "solid",
                strokeWidth = json.dbl("strokeWidth") ?: 2.0,
                strokeStyle = json.str("strokeStyle") ?: "solid",
                roughness = json.dbl("roughness") ?: 1.0,
                opacity = json.dbl("opacity") ?: 100.0,
                seed = json.int("seed") ?: newSeed(),
                version = json.int("version") ?: 1,
                versionNonce = json.int("versionNonce") ?: 0,
                updated = json["updated"]?.jsonPrimitive?.longOrNull ?: 0L,
                isDeleted = json.bool("isDeleted") ?: false,
                locked = json.bool("locked") ?: false,
                groupIds = (json["groupIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList(),
                roundness = (json["roundness"] as? JsonObject)?.let { r ->
                    Roundness(r.int("type") ?: RoundnessType.PROPORTIONAL, r.dbl("value"))
                },
                boundElements = (json["boundElements"] as? JsonArray)?.mapNotNull { b ->
                    (b as? JsonObject)?.let { o -> BoundElement(o.str("id") ?: return@let null, o.str("type") ?: "arrow") }
                },
                points = (json["points"] as? JsonArray)?.mapNotNull { p ->
                    (p as? JsonArray)?.let { a ->
                        Vec(a.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: 0.0, a.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: 0.0)
                    }
                } ?: emptyList(),
                pressures = (json["pressures"] as? JsonArray)?.map { it.jsonPrimitive.doubleOrNull?.toFloat() ?: 0.5f } ?: emptyList(),
                simulatePressure = json.bool("simulatePressure") ?: true,
                hasLastCommittedPoint = json["lastCommittedPoint"].let { it != null && it !is JsonNull },
                startArrowhead = json.str("startArrowhead"),
                endArrowhead = if (json.containsKey("endArrowhead")) json.str("endArrowhead") else if (type == ElementType.ARROW) "arrow" else null,
                startBinding = (json["startBinding"] as? JsonObject)?.toBinding(),
                endBinding = (json["endBinding"] as? JsonObject)?.toBinding(),
                elbowed = json.bool("elbowed") ?: false,
                text = json.str("text") ?: "",
                originalText = json.str("originalText") ?: json.str("rawText") ?: json.str("text") ?: "",
                fontSize = json.dbl("fontSize") ?: 20.0,
                fontFamily = json.int("fontFamily") ?: FontFamily.VIRGIL,
                textAlign = json.str("textAlign") ?: "left",
                verticalAlign = json.str("verticalAlign") ?: "top",
                containerId = json.str("containerId"),
                lineHeight = json.dbl("lineHeight") ?: 1.25,
                autoResize = json.bool("autoResize") ?: true,
                fileId = json.str("fileId"),
                link = json.str("link")?.takeIf { it.isNotBlank() },
                raw = json,
            )
        }

        /**
         * Inkvault 0.1.0 wrote `roundness.type` over the element's `type` (a number) and left
         * `roundness` empty. Rounded rectangles used 3, rounded diamonds and lines 2.
         */
        private fun repairRoundness(json: JsonObject): JsonObject {
            val t = json["type"] as? JsonPrimitive ?: return json
            if (t.isString) return json
            val n = t.intOrNull ?: return json
            val hasPoints = json["points"] is JsonArray
            val fixed = when {
                n == RoundnessType.ADAPTIVE && !hasPoints -> ElementType.RECTANGLE
                hasPoints -> if ((json["endArrowhead"] as? JsonPrimitive)?.isString == true || (json["startArrowhead"] as? JsonPrimitive)?.isString == true || json.containsKey("elbowed")) ElementType.ARROW else ElementType.LINE
                else -> ElementType.DIAMOND
            }
            val out = LinkedHashMap<String, JsonElement>(json)
            out["type"] = JsonPrimitive(fixed)
            out["roundness"] = JsonObject(mapOf("type" to JsonPrimitive(n)))
            return JsonObject(out)
        }

        private fun JsonObject.toBinding(): Binding? {
            val id = str("elementId") ?: return null
            return Binding(id, dbl("focus") ?: 0.0, dbl("gap") ?: 0.0, this)
        }
    }

    fun toJson(): JsonObject {
        val out = LinkedHashMap<String, JsonElement>(raw)
        fun put(key: String, value: JsonElement) { out[key] = value }
        put("id", JsonPrimitive(id))
        put("type", JsonPrimitive(type))
        put("x", num(x)); put("y", num(y))
        put("width", num(width)); put("height", num(height))
        put("angle", num(angle))
        put("strokeColor", JsonPrimitive(strokeColor))
        put("backgroundColor", JsonPrimitive(backgroundColor))
        put("fillStyle", JsonPrimitive(fillStyle))
        put("strokeWidth", num(strokeWidth))
        put("strokeStyle", JsonPrimitive(strokeStyle))
        put("roughness", num(roughness))
        put("opacity", num(opacity))
        if (!out.containsKey("groupIds") || groupIds.isNotEmpty()) put("groupIds", JsonArray(groupIds.map { JsonPrimitive(it) }))
        if (!out.containsKey("frameId")) put("frameId", JsonNull)
        put("roundness", roundness?.let { r ->
            // Not buildMap { put(...) }: the local put above would win and overwrite the element's type
            JsonObject(listOfNotNull("type" to JsonPrimitive(r.type), r.value?.let { "value" to num(it) }).toMap())
        } ?: JsonNull)
        put("seed", JsonPrimitive(seed))
        put("version", JsonPrimitive(version))
        put("versionNonce", JsonPrimitive(versionNonce))
        put("isDeleted", JsonPrimitive(isDeleted))
        put("boundElements", boundElements?.let { list ->
            JsonArray(list.map { JsonObject(mapOf("id" to JsonPrimitive(it.id), "type" to JsonPrimitive(it.type))) })
        } ?: JsonNull)
        put("updated", JsonPrimitive(if (updated > 0) updated else System.currentTimeMillis()))
        put("link", link?.let { JsonPrimitive(it) } ?: JsonNull)
        put("locked", JsonPrimitive(locked))

        if (hasPoints) {
            put("points", JsonArray(points.map { JsonArray(listOf(num(it.x), num(it.y))) }))
        }
        if (isFreedraw) {
            put("pressures", JsonArray(pressures.map { num(it.toDouble()) }))
            put("simulatePressure", JsonPrimitive(simulatePressure))
            put("lastCommittedPoint", if (hasLastCommittedPoint && points.isNotEmpty()) {
                JsonArray(listOf(num(points.last().x), num(points.last().y)))
            } else JsonNull)
        }
        if (isLinear) {
            if (!out.containsKey("lastCommittedPoint")) put("lastCommittedPoint", JsonNull)
            put("startBinding", startBinding?.toJson() ?: JsonNull)
            put("endBinding", endBinding?.toJson() ?: JsonNull)
            put("startArrowhead", startArrowhead?.let { JsonPrimitive(it) } ?: JsonNull)
            put("endArrowhead", endArrowhead?.let { JsonPrimitive(it) } ?: JsonNull)
            if (type == ElementType.ARROW) put("elbowed", JsonPrimitive(elbowed))
        }
        if (isText) {
            put("text", JsonPrimitive(text))
            put("fontSize", num(fontSize))
            put("fontFamily", JsonPrimitive(fontFamily))
            put("textAlign", JsonPrimitive(textAlign))
            put("verticalAlign", JsonPrimitive(verticalAlign))
            put("containerId", containerId?.let { JsonPrimitive(it) } ?: JsonNull)
            put("originalText", JsonPrimitive(originalText))
            if (out.containsKey("rawText")) put("rawText", JsonPrimitive(originalText))
            put("autoResize", JsonPrimitive(autoResize))
            put("lineHeight", num(lineHeight))
        }
        if (type == ElementType.IMAGE && fileId != null) {
            put("fileId", JsonPrimitive(fileId))
            if (!out.containsKey("status")) put("status", JsonPrimitive("saved"))
            if (!out.containsKey("scale")) put("scale", JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(1))))
        }
        return JsonObject(out)
    }
}

private fun Binding.toJson(): JsonObject {
    val out = LinkedHashMap<String, JsonElement>(raw)
    out["elementId"] = JsonPrimitive(elementId)
    out["focus"] = num(focus)
    out["gap"] = num(gap)
    return JsonObject(out)
}

data class Bounds(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
    val width get() = maxX - minX
    val height get() = maxY - minY
    val center get() = Vec((minX + maxX) / 2, (minY + maxY) / 2)
    fun union(o: Bounds) = Bounds(min(minX, o.minX), min(minY, o.minY), max(maxX, o.maxX), max(maxY, o.maxY))
    fun contains(p: Vec, pad: Double = 0.0) = p.x >= minX - pad && p.x <= maxX + pad && p.y >= minY - pad && p.y <= maxY + pad
    fun intersects(o: Bounds) = minX <= o.maxX && maxX >= o.minX && minY <= o.maxY && maxY >= o.minY
    fun inflate(d: Double) = Bounds(minX - d, minY - d, maxX + d, maxY + d)
}

/** Whole numbers are written without ".0", like JavaScript's JSON.stringify. */
fun num(d: Double): JsonPrimitive =
    if (d.isFinite() && d == Math.floor(d) && kotlin.math.abs(d) < 1e15) JsonPrimitive(d.toLong()) else JsonPrimitive(if (d.isFinite()) d else 0.0)

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonObject.dbl(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

@Suppress("unused")
internal fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject ?: runCatching { jsonObject }.getOrNull()

@Suppress("unused")
internal fun JsonElement.arrOrNull(): JsonArray? = this as? JsonArray ?: runCatching { jsonArray }.getOrNull()
