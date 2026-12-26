package dev.galeria.core.model.image

import java.io.Closeable
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.abs

/** Escribe un PNG fila a fila, con solo dos filas en memoria. */
class PngStreamEncoder(private val out: OutputStream, private val width: Int, private val height: Int, hasAlpha: Boolean) :
    PixelRowSink, Closeable {
    private val bpp = if (hasAlpha) 4 else 3
    private val deflater = Deflater(4)
    private val data = DeflaterOutputStream(IdatStream(), deflater, 32 * 1024)
    private var current = ByteArray(width * bpp)
    private var previous = ByteArray(width * bpp)
    private val sub = ByteArray(width * bpp + 1).also { it[0] = 1 }
    private val up = ByteArray(width * bpp + 1).also { it[0] = 2 }
    private var rows = 0

    init {
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        chunk("IHDR", int(width) + int(height) + byteArrayOf(8, if (hasAlpha) 6 else 2, 0, 0, 0))
        chunk("sRGB", byteArrayOf(0))
    }

    override fun writeRow(argb: IntArray) {
        check(rows < height) { "Sobran filas" }
        var i = 0
        for (x in 0 until width) {
            val p = argb[x]
            current[i++] = (p shr 16).toByte(); current[i++] = (p shr 8).toByte(); current[i++] = p.toByte()
            if (bpp == 4) current[i++] = (p ushr 24).toByte()
        }
        // Se elige por fila el filtro que deja valores más pequeños, que comprimen mejor.
        var subCost = 0L; var upCost = 0L
        for (k in current.indices) {
            val s = (current[k] - if (k >= bpp) current[k - bpp].toInt() else 0).toByte()
            val u = (current[k] - previous[k]).toByte()
            sub[k + 1] = s; up[k + 1] = u
            subCost += abs(s.toInt()); upCost += abs(u.toInt())
        }
        data.write(if (upCost < subCost) up else sub)
        val t = previous; previous = current; current = t
        rows++
    }

    override fun close() {
        try {
            check(rows == height) { "PNG incompleto: $rows de $height filas" }
            data.close()
            chunk("IEND", ByteArray(0))
            out.flush()
        } finally {
            deflater.end()
            out.close()
        }
    }

    private fun chunk(type: String, body: ByteArray, length: Int = body.size) {
        val name = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply { update(name); update(body, 0, length) }
        out.write(int(length)); out.write(name); out.write(body, 0, length); out.write(int(crc.value.toInt()))
    }

    private fun int(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    private inner class IdatStream : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len > 0) chunk("IDAT", if (off == 0) b else b.copyOfRange(off, off + len), len)
        }
    }
}
