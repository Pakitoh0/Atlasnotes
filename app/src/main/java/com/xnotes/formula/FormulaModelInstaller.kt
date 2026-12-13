package com.xnotes.formula

import com.xnotes.formula.FormulaRecognizer.ModelFiles
import java.io.File
import java.io.InputStream

/** Keep the active directory readable during copying and validation. */
internal object FormulaModelInstaller {
    // Margen para TexTeller int8. El tokenizador se analiza completo en memoria.
    private const val TOKENIZER_LIMIT = 8L * 1024 * 1024
    private const val WEIGHT_LIMIT = 512L * 1024 * 1024
    private val publication = Any()
    private val ModelFiles.previous get() = File(dir.parentFile, dir.name + ".previous")

    // A restart between the two renames must restore the last working model.
    private fun recover(files: ModelFiles): Boolean =
        files.dir.exists() || !files.previous.exists() || files.previous.renameTo(files.dir)

    fun present(files: ModelFiles): Boolean = synchronized(publication) {
        recover(files) && files.all.all { it.isFile && it.length() > 0 }
    }

    fun remove(files: ModelFiles) = synchronized(publication) {
        if (files.previous.deleteRecursively()) files.all.forEach { it.delete() }
    }

    @Synchronized
    fun replace(
        files: ModelFiles,
        sources: List<() -> InputStream>,
        checkActive: () -> Unit,
        validate: (ModelFiles) -> Unit,
    ) {
        require(sources.size == files.all.size)
        checkActive()
        val staged = ModelFiles(File(files.dir.parentFile, files.dir.name + ".pending"))
        check(staged.dir.deleteRecursively() && staged.dir.mkdirs())
        try {
            val buffer = ByteArray(64 * 1024)
            for ((source, target) in sources.zip(staged.all)) {
                checkActive()
                val limit = if (target == staged.tokenizer) TOKENIZER_LIMIT else WEIGHT_LIMIT
                var total = 0L
                source().use { input ->
                    target.outputStream().use { output ->
                        while (true) {
                            checkActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= limit)
                            output.write(buffer, 0, count)
                        }
                    }
                }
                check(target.length() > 0)
            }
            checkActive()
            validate(staged)
            synchronized(publication) {
                checkActive()
                check(recover(files))
                check(files.previous.deleteRecursively())
                if (files.dir.exists()) check(files.dir.renameTo(files.previous))
                if (!staged.dir.renameTo(files.dir)) {
                    recover(files)
                    error("Model replacement failed")
                }
                files.previous.deleteRecursively()
            }
        } finally {
            staged.dir.deleteRecursively()
        }
    }
}
