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
        paraPath: String?,
        threads: Int,
        errOut: Array<String?>
    ): Long

    external fun nativeFreeModel(ptr: Long)
    external fun nativeGetChunkMs(ptr: Long): Int
    external fun nativeGetLanguages(ptr: Long): Array<String>
    external fun nativeSessionNew(
        modelPtr: Long,
        lang: String,
        beam: Int,
        errOut: Array<String?>
    ): Long

    external fun nativeSessionSetContext(
        sessionPtr: Long,
        title: String?,
        description: String?,
        caption: String?,
        score: Float
    )

    external fun nativeSessionPush(sessionPtr: Long, pcm: FloatArray, length: Int): ByteArray?
    external fun nativeSessionFinish(sessionPtr: Long): ByteArray?
    external fun nativeSessionLang(sessionPtr: Long): String?
    external fun nativeSessionFree(sessionPtr: Long)

    external fun nativeLidLoad(lidPath: String, vadPath: String?, threads: Int): Long
    external fun nativeLidDetect(lidPtr: Long, pcm: FloatArray, length: Int, candidates: String?): String?
    external fun nativeLidFree(lidPtr: Long)
}