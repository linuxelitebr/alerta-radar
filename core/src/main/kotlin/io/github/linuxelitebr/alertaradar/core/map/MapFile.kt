package io.github.linuxelitebr.alertaradar.core.map

import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Um mapa baixado. Só o índice fica na memória; cada célula é lida quando aparece na tela. */
class MapFile private constructor(
    private val file: RandomAccessFile,
    val code: String,
    val name: String,
    /** Dia dos dados do OpenStreetMap, AAAA-MM-DD. */
    val date: String,
    private val sides: Map<Int, Int>,
    private val keys: LongArray,
    private val offsets: LongArray,
) : Closeable {
    val levels: Set<Int> get() = sides.keys

    /** Lado das células do nível, em graus. */
    fun side(level: Int): Double = sides.getValue(level) * UNIT

    fun has(level: Int, column: Int, row: Int) = keys.binarySearch(key(level, column, row)) >= 0

    /** null se não há nada ali, ou se o arquivo está danificado naquele ponto. */
    fun read(level: Int, column: Int, row: Int): MapCell? {
        val index = keys.binarySearch(key(level, column, row))
        if (index < 0) return null
        val data = ByteArray((offsets[index + 1] - offsets[index]).toInt())
        return try {
            synchronized(file) {
                file.seek(offsets[index])
                file.readFully(data)
            }
            CellReader(inflate(data)).read(column, row, sides.getValue(level))
        } catch (_: IOException) {
            null
        } catch (_: DataFormatException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    override fun close() = file.close()

    companion object {
        const val UNIT = 1e-5
        private const val VERSION = 1
        private const val MAX_CELLS = 200_000
        private const val MAX_CELL_BYTES = 8 shl 20

        /** Falha com IOException se o arquivo não é um mapa, está incompleto ou é de uma versão futura. */
        fun open(path: File): MapFile {
            val file = RandomAccessFile(path, "r")
            try {
                // Sem buffer, cada campo do índice seria uma leitura do disco.
                val counted = Counted(path.inputStream().buffered())
                return DataInputStream(counted).use { input -> header(input, counted, file) }
            } catch (e: IOException) {
                file.close()
                throw e
            }
        }

        private fun header(input: DataInputStream, counted: Counted, file: RandomAccessFile): MapFile {
            val magic = ByteArray(4).also(input::readFully)
            if (String(magic, Charsets.US_ASCII) != "ARMP" || input.readUnsignedByte() != VERSION) {
                throw IOException("Não é um mapa desta versão")
            }
            val (code, name, date) = List(3) { String(ByteArray(input.readUnsignedShort()).also(input::readFully)) }
            val sides = (0 until input.readUnsignedByte()).associate { input.readUnsignedByte() to input.readInt() }
            val count = input.readInt()
            if (count !in 0..MAX_CELLS || sides.values.any { it <= 0 }) throw IOException("Índice inválido")
            val keys = LongArray(count)
            val offsets = LongArray(count + 1)
            for (i in 0 until count) {
                val level = input.readUnsignedByte()
                keys[i] = key(level, input.readShort().toInt(), input.readShort().toInt())
                val size = input.readInt()
                if (size !in 1..MAX_CELL_BYTES || level !in sides || (i > 0 && keys[i] <= keys[i - 1])) {
                    throw IOException("Índice inválido")
                }
                offsets[i + 1] = offsets[i] + size
            }
            val start = counted.count
            for (i in offsets.indices) offsets[i] += start
            if (offsets[count] != file.length()) throw IOException("Mapa incompleto")
            return MapFile(file, code, name, date, sides, keys, offsets)
        }

        private fun key(level: Int, column: Int, row: Int) =
            (level.toLong() shl 32) or ((column + 32_768).toLong() shl 16) or (row + 32_768).toLong()

        private fun inflate(data: ByteArray): ByteArray {
            val inflater = Inflater()
            try {
                inflater.setInput(data)
                var output = ByteArray(data.size * 3 + 64)
                var size = 0
                while (!inflater.finished()) {
                    if (size == output.size) {
                        if (size > MAX_CELL_BYTES) throw DataFormatException("Célula grande demais")
                        output = output.copyOf(size * 2)
                    }
                    val read = inflater.inflate(output, size, output.size - size)
                    if (read == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                        throw DataFormatException("Célula incompleta")
                    }
                    size += read
                }
                return output.copyOf(size)
            } finally {
                inflater.end()
            }
        }
    }

    /** Conta o que foi lido de fato pelo DataInputStream, apesar do buffer. */
    private class Counted(private val source: java.io.InputStream) : java.io.InputStream() {
        var count = 0L
            private set

        override fun read(): Int = source.read().also { if (it >= 0) count++ }
        override fun read(bytes: ByteArray, start: Int, length: Int): Int =
            source.read(bytes, start, length).also { if (it > 0) count += it }

        override fun close() = source.close()
    }
}

/** Uma célula já descompactada. Um varint malformado estoura o vetor, e quem chama trata. */
private class CellReader(private val data: ByteArray) {
    private var position = 0

    fun read(column: Int, row: Int, side: Int): MapCell {
        val longitude = column.toLong() * side
        val latitude = row.toLong() * side
        val originX = Mercator.x(longitude * MapFile.UNIT)
        val originY = Mercator.y(latitude * MapFile.UNIT)
        val unit = side * MapFile.UNIT / 360 / CELL_UNITS
        val names = List(size()) {
            val length = size()
            String(data, position, length).also { position += length }
        }

        fun name(index: Int) = if (index == 0) "" else names[index - 1]
        val lines = List(size()) {
            val kind = varint()
            val name = name(varint())
            val points = FloatArray(size() * 2)
            var x = longitude
            var y = latitude
            for (i in points.indices step 2) {
                x += signed()
                y += signed()
                points[i] = ((x - longitude) * MapFile.UNIT / 360 / unit).toFloat()
                points[i + 1] = ((Mercator.y(y * MapFile.UNIT) - originY) / unit).toFloat()
            }
            MapLine(kind, name.substringBefore('|', ""), name.substringAfter('|'), points)
        }
        val places = List(size()) {
            val rank = varint()
            val name = name(varint())
            val x = longitude + signed()
            val y = latitude + signed()
            MapPlace(rank, name, Mercator.x(x * MapFile.UNIT), Mercator.y(y * MapFile.UNIT))
        }
        return MapCell(originX, originY, unit, lines, places)
    }

    /** Uma quantidade. Cada item ocupa ao menos um byte, então mais que isso é arquivo danificado. */
    private fun size(): Int = varint().also {
        if (it < 0 || it > data.size - position) throw IndexOutOfBoundsException("Quantidade inválida")
    }

    private fun varint(): Int {
        var value = 0
        var shift = 0
        while (true) {
            val byte = data[position++].toInt()
            value = value or ((byte and 127) shl shift)
            if (byte >= 0) return value
            shift += 7
        }
    }

    private fun signed(): Int = varint().let { (it ushr 1) xor -(it and 1) }

    private companion object {
        const val CELL_UNITS = 1024.0
    }
}
