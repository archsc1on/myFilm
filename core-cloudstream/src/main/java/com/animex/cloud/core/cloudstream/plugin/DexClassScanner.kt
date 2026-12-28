package com.animex.cloud.core.cloudstream.plugin

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Reads class descriptors from classes*.dex without executing any plugin code.
 * Dalvik's DexFile API is deprecated on API 26+, and this keeps discovery allocation-bounded.
 */
internal object DexClassScanner {
    private val DEX_ENTRY = Regex("^classes\\d*\\.dex$")
    private const val MAX_DEX_BYTES = 16 * 1024 * 1024

    fun scan(pluginFile: File): List<String> {
        val classNames = LinkedHashSet<String>()
        ZipFile(pluginFile).use { zip ->
            val dexEntries = zip.entries().asSequence().filter { DEX_ENTRY.matches(it.name) }.toList()
            for (entry in dexEntries) {
                val bytes = zip.getInputStream(entry).use { readLimited(it) }
                classNames += descriptorsToClassNames(bytes)
            }
        }
        return classNames.toList()
    }

    private fun readLimited(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_DEX_BYTES) throw IOException("DEX entry exceeds size limit")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun descriptorsToClassNames(dex: ByteArray): List<String> {
        if (dex.size < 0x70 || String(dex, 0, 4, Charsets.US_ASCII) != "dex\n") return emptyList()
        val stringIdsSize = readInt(dex, 0x38)
        val stringIdsOff = readInt(dex, 0x3C)
        val typeIdsSize = readInt(dex, 0x40)
        val typeIdsOff = readInt(dex, 0x44)
        if (stringIdsSize <= 0 || typeIdsSize <= 0 || stringIdsOff < 0 || typeIdsOff < 0) return emptyList()
        if (stringIdsOff.toLong() + stringIdsSize.toLong() * 4 > dex.size) return emptyList()
        if (typeIdsOff.toLong() + typeIdsSize.toLong() * 4 > dex.size) return emptyList()

        val stringCache = HashMap<Int, String?>()
        fun stringAt(index: Int): String? {
            if (index !in 0 until stringIdsSize) return null
            return stringCache.getOrPut(index) {
                val dataOffset = readInt(dex, stringIdsOff + index * 4)
                if (dataOffset < 0 || dataOffset >= dex.size) return@getOrPut null
                val start = skipUleb128(dex, dataOffset)
                var end = start
                while (end < dex.size && dex[end].toInt() != 0) end++
                if (end >= dex.size) return@getOrPut null
                String(dex, start, end - start, Charsets.UTF_8)
            }
        }

        val result = ArrayList<String>(minOf(typeIdsSize, 4096))
        for (i in 0 until typeIdsSize) {
            val descriptor = stringAt(readInt(dex, typeIdsOff + i * 4)) ?: continue
            if (descriptor.length > 2 && descriptor[0] == 'L' && descriptor[descriptor.length - 1] == ';') {
                result += descriptor.substring(1, descriptor.length - 1).replace('/', '.')
            }
        }
        return result
    }

    private fun skipUleb128(bytes: ByteArray, start: Int): Int {
        var index = start
        var shift = 0
        while (index < bytes.size) {
            val current = bytes[index++].toInt() and 0xff
            if ((current and 0x80) == 0) break
            shift += 7
            if (shift > 35) break
        }
        return index
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xff) or
            ((bytes[offset + 1].toInt() and 0xff) shl 8) or
            ((bytes[offset + 2].toInt() and 0xff) shl 16) or
            ((bytes[offset + 3].toInt() and 0xff) shl 24)
}
