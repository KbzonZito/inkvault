package dev.martinvergara.pizarra.render

import dev.martinvergara.pizarra.scene.Element
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/** Compares the Kotlin ports against rough.js and perfect-freehand output (src/test/resources/shapes.json). */
class RoughParityTest {
    private val fixture = Json.parseToJsonElement(javaClass.classLoader!!.getResource("shapes.json")!!.readText()).jsonObject

    private val opNames = mapOf("move" to OpType.Move, "bcurveTo" to OpType.BCurveTo, "lineTo" to OpType.LineTo)
    private val setNames = mapOf("path" to OpSetType.Path, "fillPath" to OpSetType.FillPath, "fillSketch" to OpSetType.FillSketch)

    @Test
    fun shapesMatchRoughJs() {
        for (case in fixture["shapes"]!!.jsonArray) {
            val json = case.jsonObject["element"]!!.jsonObject
            val element = Element.fromJson(json)
            val expected = case.jsonObject["drawables"]!!.jsonArray
            val actual = ShapeBuilder.build(element).drawables
            for ((d, exp) in expected.withIndex()) {
                val expSets = exp.jsonObject["sets"]!!.jsonArray
                val actSets = actual[d].sets
                assertEquals("${element.id} set count", expSets.size, actSets.size)
                for ((s, expSet) in expSets.withIndex()) {
                    val so = expSet.jsonObject
                    assertEquals("${element.id} set $s type", setNames[so["type"]!!.jsonPrimitive.content], actSets[s].type)
                    val expOps = so["ops"]!!.jsonArray
                    assertEquals("${element.id} set $s op count", expOps.size, actSets[s].ops.size)
                    for ((i, op) in expOps.withIndex()) {
                        val o = op.jsonObject
                        val act = actSets[s].ops[i]
                        assertEquals("${element.id} op $i", opNames[o["op"]!!.jsonPrimitive.content], act.op)
                        val data = o["data"]!!.jsonArray.map { it.jsonPrimitive.double }
                        data.forEachIndexed { k, v -> assertEquals("${element.id} set $s op $i[$k]", v, act.data[k], 1e-6) }
                    }
                }
            }
        }
    }

    @Test
    fun freehandMatchesPerfectFreehand() {
        for (case in fixture["freehand"]!!.jsonArray) {
            val c = case.jsonObject
            val sim = c["sim"]!!.jsonPrimitive.content.toBoolean()
            val pts = c["points"]!!.jsonArray.map { p -> p.jsonArray.map { it.jsonPrimitive.double } }
            val pressures = c["pressures"]!!.jsonArray.map { it.jsonPrimitive.double }
            val input = pts.mapIndexed { i, p -> if (sim) doubleArrayOf(p[0], p[1]) else doubleArrayOf(p[0], p[1], pressures[i]) }
            val out = Freehand.getStroke(input, Freehand.excalidrawOptions(c["w"]!!.jsonPrimitive.double, sim, true))
            val expected = (c["outline"] as JsonArray).map { p -> p.jsonArray.map { it.jsonPrimitive.double } }
            assertEquals("outline size", expected.size, out.size)
            expected.forEachIndexed { i, p ->
                assertEquals("x$i", p[0], out[i][0], 1e-6)
                assertEquals("y$i", p[1], out[i][1], 1e-6)
            }
        }
    }

    @Suppress("unused")
    private fun JsonObject.d(key: String) = this[key]!!.jsonPrimitive.double
}
