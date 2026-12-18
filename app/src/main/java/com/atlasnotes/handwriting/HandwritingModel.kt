package com.atlasnotes.handwriting

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** Solo se acepta el modelo latino con el diccionario y la versión probados. */
internal class HandwritingModel(val file: File) {
    constructor(context: Context) : this(File(context.filesDir, "latin-v5.onnx"))

    val present get() = file.isFile && file.length() == SIZE

    fun install(input: InputStream, checkActive: () -> Unit = {}) {
        val temp = File.createTempFile("latin-", ".pending", file.parentFile)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            temp.outputStream().use { out ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    checkActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    require(total <= SIZE)
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
                require(total == SIZE)
            }
            require(digest.digest().joinToString("") { "%02x".format(it) } == SHA256)
            checkActive()
            check(temp.renameTo(file))
        } finally {
            temp.delete()
        }
    }

    private companion object {
        const val SIZE = 7904513L
        const val SHA256 = "b20bd37c168a570f583afbc8cd7925603890efbcdc000a59e22c269d160b5f5a"
    }
}
