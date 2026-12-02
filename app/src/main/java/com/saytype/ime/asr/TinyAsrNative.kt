package com.saytype.ime.asr

object TinyAsrNative {
    init {
        System.loadLibrary("tinyasr_jni")
    }

    external fun nativeVersion(): Int
    external fun nativePinToBigCores(): Int
    external fun nativeLoadFromFiles(
        asrPath: String,
        vadPath: String,
        threads: Int,
        errOut: Array<String?>
    ): Long

    external fun nativeFreeModel(ptr: Long)
    external fun nativeGetChunkMs(ptr: Long): Int
    external fun nativeGetLanguages(ptr: Long): Array<String>
    external fun nativeSessionNew(
        modelPtr: Long,
        langs: String?,
        startLang: String?,
        beam: Int
    ): Long

    external fun nativeSessionPush(sessionPtr: Long, pcm: FloatArray, length: Int): ByteArray?
    external fun nativeSessionFinish(sessionPtr: Long): ByteArray?
    external fun nativeSessionLang(sessionPtr: Long): String?
    external fun nativeSessionFree(sessionPtr: Long)
}