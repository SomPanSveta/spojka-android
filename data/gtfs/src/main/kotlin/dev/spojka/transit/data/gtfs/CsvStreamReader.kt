package dev.spojka.transit.data.gtfs

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Streaming RFC-4180 CSV parser that handles UTF-8 BOM, quoted fields with embedded commas/newlines,
 * and escaped double-quotes without loading the file into memory.
 */
class CsvStreamReader(
    private val reader: BufferedReader,
) : AutoCloseable {

    class Row(
        private val headerMap: Map<String, Int>,
        private val fields: List<String>,
    ) {
        operator fun get(column: String): String? {
            val idx = headerMap[column] ?: return null
            if (idx !in fields.indices) return null
            val value = fields[idx]
            return value.ifEmpty { null }
        }

        fun getOrEmpty(column: String): String = get(column).orEmpty()

        fun getTrimmed(column: String): String? = get(column)?.trim()?.ifEmpty { null }

        fun getInt(column: String, default: Int = 0): Int =
            getTrimmed(column)?.toIntOrNull() ?: default

        fun getDoubleOrNull(column: String): Double? =
            getTrimmed(column)?.toDoubleOrNull()

        fun rawFields(): List<String> = fields
    }

    val headers: List<String>
    private val headerMap: Map<String, Int>

    init {
        val rawHeaders = readRecord(initialCapacity = 16) ?: emptyList()
        headers = rawHeaders.mapIndexed { index, name ->
            val cleaned = if (index == 0) name.removePrefix(UTF8_BOM) else name
            cleaned.trim()
        }
        headerMap = buildMap(headers.size) {
            headers.forEachIndexed { idx, h ->
                if (h.isNotEmpty() && !containsKey(h)) {
                    put(h, idx)
                }
            }
        }
    }

    fun forEachRow(action: (Row) -> Unit) {
        val capacity = headers.size.coerceAtLeast(8)
        while (true) {
            val record = readRecord(initialCapacity = capacity) ?: break
            if (record.isEmpty() || (record.size == 1 && record[0].isBlank())) {
                continue
            }
            action(Row(headerMap, record))
        }
    }

    private fun readRecord(initialCapacity: Int): List<String>? {
        var ch = reader.read()
        if (ch == -1) return null

        val fields = ArrayList<String>(initialCapacity)
        val sb = StringBuilder(32)
        var inQuotes = false

        while (ch != -1) {
            val c = ch.toChar()
            if (inQuotes) {
                if (c == '"') {
                    reader.mark(1)
                    val next = reader.read()
                    if (next == '"'.code) {
                        sb.append('"')
                    } else {
                        inQuotes = false
                        if (next != -1) {
                            reader.reset()
                        }
                    }
                } else {
                    sb.append(c)
                }
            } else {
                when (c) {
                    '"' -> {
                        if (sb.isEmpty()) {
                            inQuotes = true
                        } else {
                            sb.append(c)
                        }
                    }
                    ',' -> {
                        fields.add(sb.toString())
                        sb.setLength(0)
                    }
                    '\r' -> {
                        reader.mark(1)
                        val next = reader.read()
                        if (next != '\n'.code && next != -1) {
                            reader.reset()
                        }
                        fields.add(sb.toString())
                        return fields
                    }
                    '\n' -> {
                        fields.add(sb.toString())
                        return fields
                    }
                    else -> sb.append(c)
                }
            }
            ch = reader.read()
        }

        fields.add(sb.toString())
        return fields
    }

    override fun close() {
        reader.close()
    }

    companion object {
        private const val UTF8_BOM = "\uFEFF"

        fun fromStream(inputStream: InputStream): CsvStreamReader =
            CsvStreamReader(BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8), 65_536))
    }
}
