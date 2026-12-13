package com.xnotes.dual

import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.util.Base64
import java.io.Closeable
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngineResult.HandshakeStatus
import javax.net.ssl.SSLEngineResult.Status
import javax.net.ssl.X509TrustManager

/** TLS sobre el socket Unix que crea adb reverse. La identidad se recibe fuera de banda. */
internal class DualChannel : Closeable {
    private val socket = LocalSocket()
    private val wire = ByteBuffer.allocate(65536)
    private val clear = ByteBuffer.allocate(65536)
    private val outgoing = ByteBuffer.allocate(65536)
    private lateinit var engine: javax.net.ssl.SSLEngine

    fun connect(pin: String) {
        socket.connect(LocalSocketAddress("atlasnotes-dual"))
        socket.soTimeout = 6000
        val trust = object : X509TrustManager {
            override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain: Array<X509Certificate>, auth: String) =
                throw CertificateException()
            override fun checkServerTrusted(chain: Array<X509Certificate>, auth: String) {
                val leaf = chain.singleOrNull() ?: throw CertificateException()
                leaf.checkValidity()
                val digest = MessageDigest.getInstance("SHA-256").digest(leaf.publicKey.encoded)
                val expected = Base64.decode(pin, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
                if (!MessageDigest.isEqual(digest, expected)) throw CertificateException()
            }
        }
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf(trust), null)
        engine = context.createSSLEngine().apply {
            useClientMode = true
            enabledProtocols = arrayOf("TLSv1.2")
            beginHandshake()
        }
        while (true) {
            when (engine.handshakeStatus) {
                HandshakeStatus.NEED_TASK -> engine.delegatedTask.run()
                HandshakeStatus.NEED_WRAP -> send(ByteBuffer.allocate(0))
                HandshakeStatus.NEED_UNWRAP -> receive()
                HandshakeStatus.NOT_HANDSHAKING, HandshakeStatus.FINISHED -> return
                else -> error("TLS")
            }
        }
    }

    private fun send(src: ByteBuffer) {
        outgoing.clear()
        val result = engine.wrap(src, outgoing)
        check(result.status == Status.OK && (result.bytesProduced() > 0 || !src.hasRemaining()))
        socket.outputStream.write(outgoing.array(), 0, outgoing.position())
    }

    private fun receive() {
        wire.flip()
        val result = engine.unwrap(wire, clear)
        wire.compact()
        when (result.status) {
            Status.BUFFER_UNDERFLOW -> {
                check(wire.hasRemaining())
                val n = socket.inputStream.read(wire.array(), wire.position(), wire.remaining())
                check(n > 0)
                wire.position(wire.position() + n)
            }
            Status.OK -> Unit
            else -> error("TLS")
        }
    }

    fun exchange(message: String): String {
        val bytes = message.toByteArray()
        require(bytes.size in 1..65536)
        val frame = ByteBuffer.allocate(4 + bytes.size)
        frame.putInt(bytes.size).put(bytes)
        frame.flip()
        while (frame.hasRemaining()) send(frame)
        while (clear.position() < 4) receive()
        val size = clear.getInt(0)
        require(size in 1..65532)
        while (clear.position() < size + 4) receive()
        val response = String(clear.array(), 4, size, Charsets.UTF_8)
        clear.flip()
        clear.position(size + 4)
        clear.compact()
        return response
    }

    override fun close() = socket.close()
}
