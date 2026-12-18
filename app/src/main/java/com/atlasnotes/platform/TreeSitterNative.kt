package com.atlasnotes.platform

/** The thin JNI surface over the vendored tree-sitter (see cpp/ts_jni.c). Stateless calls only. */
object TreeSitterNative {
    val loaded: Boolean = runCatching { System.loadLibrary("atlasnotes_ts") }.isSuccess

    @JvmStatic external fun nativeHighlight(lang: String, textUtf8: ByteArray, scm: ByteArray): IntArray?

    @JvmStatic external fun nativeCaptureNames(lang: String, scm: ByteArray): Array<String>?
}
