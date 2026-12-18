package com.atlasnotes.duallab

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream

private const val BLOCK = 16_384

// Una lectura USB corta solicitada por el consumidor puede descartar el resto de la transferencia.
internal class AccessoryInput(private val source: InputStream) {
    private val buffer = ByteArray(BLOCK)
    private var start = 0
    private var end = 0

    fun readExactly(target: ByteArray, length: Int) {
        require(length in 1..target.size)
        var copied = 0
        while (copied < length) {
            if (start == end) {
                end = source.read(buffer)
                if (end <= 0) throw EOFException()
                start = 0
            }
            val count = minOf(end - start, length - copied)
            buffer.copyInto(target, copied, start, start + count)
            start += count
            copied += count
        }
    }
}

// Protocolo de laboratorio acotado. Solo devuelve el patrón público verificado.
internal fun echo(input: InputStream, output: OutputStream, closing: () -> Boolean, completed: (Int) -> Unit) {
    val reader = AccessoryInput(input)
    val data = ByteArray(BLOCK)
    output.write("DUAL-LAB-1".toByteArray())
    output.flush()
    for (size in intArrayOf(1, 16_383, 16_384, 16_385, 65_536)) {
        var offset = 0
        while (offset < size) {
            val count = minOf(BLOCK, size - offset)
            reader.readExactly(data, count)
            for (i in 0 until count) {
                val pos = offset + i
                require(data[i] == (size + pos * 31 + (pos ushr 8)).toByte())
            }
            output.write(data, 0, count)
            output.flush()
            offset += count
        }
        completed(size)
    }
    // El PC mantiene la lectura activa hasta que se pulsa Cerrar o se retira el cable.
    while (true) {
        reader.readExactly(data, 1)
        require(data[0] == 0x55.toByte())
        if (closing()) {
            output.write(0x00)
            output.flush()
            return
        }
        output.write(0x55)
        output.flush()
    }
}
