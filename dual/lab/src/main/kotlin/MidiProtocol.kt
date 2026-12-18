package com.atlasnotes.duallab

import java.util.zip.CRC32

// Protocolo DUAL-MIDI-1, igual que dual/lab/midi/proto.rs.
// SysEx F0 7D <7 bits> F7 · tipo · secuencia (BE) · datos · CRC-32 (BE).
internal val MIDI_HELLO = "DUAL-MIDI-1".toByteArray()
internal const val MIDI_MAX_PAYLOAD = 1024
private const val MAX_BODY = 1 + (MIDI_MAX_PAYLOAD + 7 + 6) / 7 * 8

internal class MidiPacket(val kind: Char, val seq: Int, val payload: ByteArray) {
    fun encode(): ByteArray {
        require(payload.size <= MIDI_MAX_PAYLOAD)
        val raw = ByteArray(3 + payload.size + 4)
        raw[0] = kind.code.toByte()
        raw[1] = (seq ushr 8).toByte()
        raw[2] = seq.toByte()
        payload.copyInto(raw, 3)
        val crc = CRC32().apply { update(raw, 0, 3 + payload.size) }.value
        for (i in 0 until 4) raw[raw.size - 4 + i] = (crc ushr (24 - 8 * i)).toByte()
        return byteArrayOf(0xF0.toByte(), 0x7D) + pack7(raw) + byteArrayOf(0xF7.toByte())
    }
}

internal fun pack7(raw: ByteArray): ByteArray {
    val out = java.io.ByteArrayOutputStream(raw.size / 7 * 8 + 8)
    var start = 0
    while (start < raw.size) {
        val end = minOf(start + 7, raw.size)
        var high = 0
        for (i in start until end) high = high or ((raw[i].toInt() ushr 7 and 1) shl (i - start))
        out.write(high)
        for (i in start until end) out.write(raw[i].toInt() and 0x7F)
        start = end
    }
    return out.toByteArray()
}

internal fun unpack7(data: ByteArray, from: Int, to: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream((to - from) * 7 / 8)
    var pos = from
    while (pos < to) {
        val high = data[pos].toInt()
        val count = minOf(7, to - pos - 1)
        if (count == 0 || high ushr count != 0) return null
        for (i in 1..count) {
            val b = data[pos + i].toInt()
            if (b < 0 || b > 0x7F) return null
            out.write(b or ((high ushr (i - 1) and 1) shl 7))
        }
        pos += count + 1
    }
    return out.toByteArray()
}

internal class MidiDamaged(message: String) : IllegalArgumentException(message)

/** Reconstruye SysEx troceados en cualquier punto. */
internal class MidiParser {
    private val body = ByteArray(MAX_BODY + 1)
    private var length = 0
    private var inside = false
    private var overflow = false

    fun feed(bytes: ByteArray, offset: Int, count: Int, onPacket: (MidiPacket) -> Unit) {
        for (k in offset until offset + count) {
            val b = bytes[k].toInt() and 0xFF
            when {
                b == 0xF0 -> { inside = true; overflow = false; length = 0 }
                b == 0xF7 -> if (inside) {
                    inside = false
                    if (overflow) throw MidiDamaged("SysEx demasiado largo")
                    if (length > 0 && body[0] == 0x7D.toByte()) onPacket(decode())
                }
                b >= 0xF8 -> {}
                b >= 0x80 -> inside = false
                inside -> if (length <= MAX_BODY) body[length++] = b.toByte() else overflow = true
            }
        }
    }

    private fun decode(): MidiPacket {
        val raw = unpack7(body, 1, length) ?: throw MidiDamaged("SysEx mal codificado")
        if (raw.size < 7) throw MidiDamaged("Paquete corto")
        val n = raw.size - 4
        val crc = CRC32().apply { update(raw, 0, n) }.value
        for (i in 0 until 4) if (raw[n + i] != (crc ushr (24 - 8 * i)).toByte()) throw MidiDamaged("CRC incorrecto")
        val seq = (raw[1].toInt() and 0xFF shl 8) or (raw[2].toInt() and 0xFF)
        return MidiPacket(Char(raw[0].toInt() and 0xFF), seq, raw.copyOfRange(3, n))
    }
}

/** Lógica de la tablet: responde al PC. Sin estado de documento. */
internal class MidiPeer(private val closing: () -> Boolean, private val received: (Long) -> Unit) {
    private var bytes = 0L
    fun handle(p: MidiPacket): MidiPacket? = when (p.kind) {
        'S' -> MidiPacket('l', p.seq, MIDI_HELLO)
        'D' -> {
            bytes += p.payload.size
            received(bytes)
            MidiPacket('d', p.seq, p.payload)
        }
        'H' -> MidiPacket(if (closing()) 'c' else 'h', p.seq, ByteArray(0))
        else -> null
    }
}
