package com.atlasnotes.duallab

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.util.concurrent.TimeUnit

class EchoTest {
    private val sizes = listOf(1, 16_383, 16_384, 16_385, 65_536)
    private val payload = ByteArrayOutputStream().apply {
        for (size in sizes) {
            for (position in 0 until size) write(size + position * 31 + position / 256)
        }
    }.toByteArray()

    @Test fun fragmentedReadsKeepEveryByteAndCloseOnlyOnRequest() {
        val wire = payload + byteArrayOf(0x55, 0x55)
        val expected = "DUAL-LAB-1".toByteArray() + payload + byteArrayOf(0x55, 0)
        for (limit in listOf(1, 63, 64, 511, 512, 1024, 4095, 16_383, 16_384)) {
            val input = object : ByteArrayInputStream(wire) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, minOf(len, limit))
            }
            val output = ByteArrayOutputStream()
            val completed = mutableListOf<Int>()
            var ticks = 0
            echo(input, output, { ++ticks == 2 }) { completed.add(it) }
            assertEquals(sizes, completed)
            assertArrayEquals("Fragmentos de $limit bytes", expected, output.toByteArray())
        }
    }

    @Test fun cutsAroundEveryBlockNeverConfirmAnIncompleteSample() {
        val ends = sizes.runningFold(0, Int::plus).drop(1)
        val boundaries = ends + (0..payload.size step 16_384)
        val cuts = boundaries.flatMap { listOf(it - 1, it, it + 1) }
            .filter { it in 0..payload.size }.distinct()
        for (cut in cuts) {
            val completed = mutableListOf<Int>()
            val input = ByteArrayInputStream(payload, 0, cut)
            assertThrows(EOFException::class.java) {
                echo(input, ByteArrayOutputStream(), { false }) { completed.add(it) }
            }
            assertEquals("Corte en $cut", sizes.take(ends.count { it <= cut }), completed)
        }
    }

    @Test fun corruptedFinalByteDoesNotCompleteLastSample() {
        payload[payload.lastIndex] = (payload.last().toInt() xor 1).toByte()
        val completed = mutableListOf<Int>()
        assertThrows(IllegalArgumentException::class.java) {
            echo(ByteArrayInputStream(payload), ByteArrayOutputStream(), { false }) { completed.add(it) }
        }
        assertEquals(sizes.dropLast(1), completed)
    }

    @Test fun badHeartbeatDoesNotAcknowledgeClosure() {
        val output = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) {
            echo(ByteArrayInputStream(payload + byteArrayOf(0)), output, { true }) {}
        }
        assertEquals("DUAL-LAB-1".length + payload.size, output.size())
    }

    @Test fun preservesSurplusAndRequestsWholeTransfers() {
        val transfers = ArrayDeque(listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5)))
        val reader = AccessoryInput(object : InputStream() {
            override fun read(): Int = error("Lectura de un byte")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                assertEquals(16_384, len)
                val block = transfers.removeFirst()
                block.copyInto(b, off)
                return block.size
            }
        })
        val target = ByteArray(4)
        reader.readExactly(target, 1)
        assertEquals(1, target[0].toInt())
        reader.readExactly(target, 4)
        assertArrayEquals(byteArrayOf(2, 3, 4, 5), target)
    }

    @Test fun rejectsTruncatedTransfer() {
        val reader = AccessoryInput(ByteArrayInputStream(byteArrayOf(1, 2)))
        assertThrows(EOFException::class.java) { reader.readExactly(ByteArray(3), 3) }
    }

    @Test fun rejectsUnknownPayloadWithoutReflectingIt() {
        val output = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) {
            echo(ByteArrayInputStream(byteArrayOf(99)), output, { false }) { fail() }
        }
        assertEquals("DUAL-LAB-1", output.toString("UTF-8"))
    }

    @Test fun disconnectBetweenMessages() {
        val output = ByteArrayOutputStream()
        val completed = mutableListOf<Int>()
        assertThrows(EOFException::class.java) {
            echo(ByteArrayInputStream(byteArrayOf(1)), output, { false }) { completed.add(it) }
        }
        assertEquals(listOf(1), completed)
    }

    @Test(timeout = 10000) fun rustHostOverPipes() {
        val host = System.getenv("DUAL_LAB_HOST")
        assumeTrue("Ejecutar con el binario de laboratorio", !host.isNullOrEmpty())
        val process = ProcessBuilder(host, "--stdio").redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val completed = mutableListOf<Int>()
            var ticks = 0
            echo(process.inputStream, process.outputStream, { ++ticks == 2 }) { completed.add(it) }
            assertEquals(listOf(1, 16_383, 16_384, 16_385, 65_536), completed)
            assertTrue(process.waitFor(2, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue())
        } finally {
            process.destroyForcibly()
        }
    }
}
