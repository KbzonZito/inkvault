package dev.martinvergara.pizarra.scene

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class RoundnessJsonTest {
    @Test fun roundnessDoesNotOverwriteType() {
        val e = Element(id = "a", type = ElementType.RECTANGLE, width = 10.0, height = 10.0, roundness = Roundness(RoundnessType.ADAPTIVE))
        val json = e.toJson()
        assertEquals(JsonPrimitive("rectangle"), json["type"])
        assertEquals(3, json["roundness"]!!.jsonObject["type"]!!.jsonPrimitive.int)
        assertEquals(e.roundness, Element.fromJson(json).roundness)
    }

    @Test fun repairsFilesWrittenBy010() {
        fun parse(s: String) = Element.fromJson(Json.parseToJsonElement(s) as JsonObject)
        val rect = parse("""{"id":"r","type":3,"x":0,"y":0,"width":10,"height":10,"roundness":{}}""")
        assertEquals(ElementType.RECTANGLE, rect.type)
        assertEquals(Roundness(3), rect.roundness)
        val diamond = parse("""{"id":"d","type":2,"x":0,"y":0,"width":10,"height":10,"roundness":{}}""")
        assertEquals(ElementType.DIAMOND, diamond.type)
        val arrow = parse("""{"id":"a","type":2,"points":[[0,0],[5,5]],"startArrowhead":null,"endArrowhead":"arrow","elbowed":false,"roundness":{}}""")
        assertEquals(ElementType.ARROW, arrow.type)
        val line = parse("""{"id":"l","type":2,"points":[[0,0],[5,5]],"startArrowhead":null,"endArrowhead":null,"roundness":{}}""")
        assertEquals(ElementType.LINE, line.type)
    }
}
