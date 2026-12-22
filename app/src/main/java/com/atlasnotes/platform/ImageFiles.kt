package com.atlasnotes.platform

import com.atlasnotes.core.pal.ImageCodec
import java.io.File

/** A picture on its way into a note: its bytes copied to a file of the note's own, checked and measured. */
class StoredImage(val file: File, val width: Int, val height: Int, /** Degrees its camera's EXIF data turns it. */ val turn: Int) {
    companion object {
        /**
         * What [read] gives, copied into [dir]; null, with nothing left behind, when it gives nothing or
         * it is not a picture. IO: a file picked from a cloud provider can take seconds to arrive.
         */
        fun copy(dir: File, codec: ImageCodec, read: () -> ByteArray?, turnOf: (String) -> Int = ImageDecoder::exifTurn): StoredImage? {
            var file: File? = null
            val stored = runCatching {
                val bytes = read() ?: return@runCatching null
                val f = File.createTempFile("img", null, dir).also { file = it }
                f.writeBytes(bytes)
                val size = codec.probeFile(f.path)
                if (size == null || size.width <= 0 || size.height <= 0) null
                else StoredImage(f, size.width, size.height, turnOf(f.path))
            }.getOrNull()
            if (stored == null) file?.delete()
            return stored
        }
    }
}
