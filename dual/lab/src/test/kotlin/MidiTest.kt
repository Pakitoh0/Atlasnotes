package com.atlasnotes.duallab

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class MidiTest {
    @Test fun packRoundTrip() {
        for (len in 0 until 40) {
            val raw = ByteArray(len) { (it * 73 + 200).toByte() }
            val enc = pack7(raw)
            assertTrue(enc.all { it >= 0 })
            assertArrayEquals(raw, unpack7(enc, 0, enc.size))
        }
    }

    @Test fun anySplitKeepsPackets() {
        val a = MidiPacket('D', 7, ByteArray(1024) { (it * 31).toByte() })
        val b = MidiPacket('H', 65535, ByteArray(0))
        val stream = byteArrayOf(0x90.toByte(), 0x40, 0x7F) + a.encode() +
            byteArrayOf(0xF0.toByte(), 0x41, 0xF7.toByte()) + b.encode().let { it.copyOf(5) + byteArrayOf(0xF8.toByte()) + it.copyOfRange(5, it.size) }
        for (step in listOf(1, 3, 64, 1015, 4096)) {
            val parser = MidiParser()
            val got = mutableListOf<MidiPacket>()
            var pos = 0
            while (pos < stream.size) {
                val n = minOf(step, stream.size - pos)
                parser.feed(stream, pos, n) { got.add(it) }
                pos += n
            }
            assertEquals(listOf('D', 'H'), got.map { it.kind })
            assertEquals(65535, got[1].seq)
            assertArrayEquals(a.payload, got[0].payload)
        }
    }

    @Test fun damagedPacketIsRejected() {
        val wire = MidiPacket('D', 1, "hola".toByteArray()).encode()
        wire[6] = (wire[6].toInt() xor 1).toByte()
        assertThrows(MidiDamaged::class.java) { MidiParser().feed(wire, 0, wire.size) { fail() } }
    }

    @Test fun peerClosesOnlyWhenAsked() {
        var close = false
        val peer = MidiPeer({ close }) {}
        assertEquals('h', peer.handle(MidiPacket('H', 1, ByteArray(0)))!!.kind)
        close = true
        assertEquals('c', peer.handle(MidiPacket('H', 2, ByteArray(0)))!!.kind)
        assertNull(peer.handle(MidiPacket('x', 3, ByteArray(0))))
    }

    @Test(timeout = 60000) fun rustHostOverPipes() {
        val host = System.getenv("DUAL_MIDI_HOST")
        assumeTrue("Ejecutar con el binario dual-midi", !host.isNullOrEmpty())
        val process = ProcessBuilder(host, "--stdio").redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            var beats = 0
            val peer = MidiPeer({ ++beats >= 2 }) {}
            val parser = MidiParser()
            val out = process.outputStream
            val input = process.inputStream
            val buf = ByteArray(1015)  // tamaño máximo de MidiInputPort.send
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                parser.feed(buf, 0, n) { p ->
                    peer.handle(p)?.let { out.write(it.encode()); out.flush() }
                }
            }
            assertTrue(process.waitFor(5, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
        } finally {
            process.destroyForcibly()
        }
    }
}
