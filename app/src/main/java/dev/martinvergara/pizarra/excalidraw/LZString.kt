/*
 * Port of lz-string (https://github.com/pieroxy/lz-string)
 * Copyright (c) 2013 pieroxy. MIT License; see the licenses screen in the app.
 */
package dev.martinvergara.pizarra.excalidraw

/**
 * Port of lz-string 1.5 (MIT, Pieroxy) limited to the Base64 variant, which the Obsidian
 * Excalidraw plugin uses for the `compressed-json` block. Kotlin strings are UTF-16 like
 * JavaScript's, so char-by-char behaviour matches the original exactly.
 */
object LZString {
    private const val KEY_BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="
    private val reverseBase64 = IntArray(128) { -1 }.also { table ->
        KEY_BASE64.forEachIndexed { i, c -> table[c.code] = i }
    }

    fun compressToBase64(input: String): String {
        val res = compress(input, 6) { KEY_BASE64[it] }
        return when (res.length % 4) {
            1 -> "$res==="
            2 -> "$res=="
            3 -> "$res="
            else -> res
        }
    }

    /** Returns null when the data is corrupt, like the original. */
    fun decompressFromBase64(input: String): String? {
        if (input.isEmpty()) return null
        return decompress(input.length, 32) { index ->
            if (index >= input.length) 0 else input[index].code.let { if (it < 128) maxOf(reverseBase64[it], 0) else 0 }
        }
    }

    private fun compress(uncompressed: String, bitsPerChar: Int, getCharFromInt: (Int) -> Char): String {
        val dictionary = HashMap<String, Int>()
        val dictionaryToCreate = HashSet<String>()
        var w = ""
        var enlargeIn = 2
        var dictSize = 3
        var numBits = 2
        val data = StringBuilder()
        var dataVal = 0
        var dataPosition = 0

        fun writeBits(count: Int, initial: Int) {
            var value = initial
            repeat(count) {
                dataVal = (dataVal shl 1) or (value and 1)
                if (dataPosition == bitsPerChar - 1) {
                    dataPosition = 0
                    data.append(getCharFromInt(dataVal))
                    dataVal = 0
                } else {
                    dataPosition++
                }
                value = value shr 1
            }
        }

        fun emitW() {
            if (dictionaryToCreate.contains(w)) {
                val code = w[0].code
                if (code < 256) {
                    writeBits(numBits, 0)
                    writeBits(8, code)
                } else {
                    writeBits(numBits, 1)
                    writeBits(16, code)
                }
                enlargeIn--
                if (enlargeIn == 0) {
                    enlargeIn = 1 shl numBits
                    numBits++
                }
                dictionaryToCreate.remove(w)
            } else {
                writeBits(numBits, dictionary.getValue(w))
            }
            enlargeIn--
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
        }

        for (ch in uncompressed) {
            val c = ch.toString()
            if (!dictionary.containsKey(c)) {
                dictionary[c] = dictSize++
                dictionaryToCreate.add(c)
            }
            val wc = w + c
            if (dictionary.containsKey(wc)) {
                w = wc
            } else {
                emitW()
                dictionary[wc] = dictSize++
                w = c
            }
        }
        if (w.isNotEmpty()) emitW()

        // End of stream marker, then flush the last char
        writeBits(numBits, 2)
        while (true) {
            dataVal = dataVal shl 1
            if (dataPosition == bitsPerChar - 1) {
                data.append(getCharFromInt(dataVal))
                break
            } else {
                dataPosition++
            }
        }
        return data.toString()
    }

    private fun decompress(length: Int, resetValue: Int, getNextValue: (Int) -> Int): String? {
        val dictionary = ArrayList<String>()
        var enlargeIn = 4
        var dictSize = 4
        var numBits = 3
        val result = StringBuilder()
        var dataVal = getNextValue(0)
        var dataPosition = resetValue
        var dataIndex = 1

        fun readBits(n: Int): Int {
            var bits = 0
            val maxpower = 1 shl n
            var power = 1
            while (power != maxpower) {
                val resb = dataVal and dataPosition
                dataPosition = dataPosition shr 1
                if (dataPosition == 0) {
                    dataPosition = resetValue
                    dataVal = getNextValue(dataIndex++)
                }
                bits = bits or ((if (resb > 0) 1 else 0) * power)
                power = power shl 1
            }
            return bits
        }

        repeat(3) { dictionary.add(it.toString()) } // placeholders for codes 0..2
        val first = when (readBits(2)) {
            0 -> readBits(8).toChar().toString()
            1 -> readBits(16).toChar().toString()
            else -> return ""
        }
        dictionary.add(first)
        var w = first
        result.append(first)
        while (true) {
            if (dataIndex > length) return ""
            var c = readBits(numBits)
            when (c) {
                0 -> {
                    dictionary.add(readBits(8).toChar().toString()); dictSize++
                    c = dictSize - 1
                    enlargeIn--
                }
                1 -> {
                    dictionary.add(readBits(16).toChar().toString()); dictSize++
                    c = dictSize - 1
                    enlargeIn--
                }
                2 -> return result.toString()
            }
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
            val entry = when {
                c < dictionary.size && c >= 3 -> dictionary[c]
                c == dictSize -> w + w[0]
                else -> return null
            }
            result.append(entry)
            dictionary.add(w + entry[0]); dictSize++
            enlargeIn--
            w = entry
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
        }
    }
}
