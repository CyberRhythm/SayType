package com.saytype.ime.asr

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.saytype.ime.models.ModelRepository
import org.json.JSONArray
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min
import kotlin.math.sqrt

class AsrEngine(private val repo: ModelRepository) {

    interface Listener {
        fun onModelLoading(modelId: String)
        fun onModelReady(modelId: String, languages: List<String>)
        fun onRecordingStarted()
        fun onRecordingStopped()
        fun onAudioLevel(level: Float)
        fun onCommitText(text: String)
        fun onPartialText(openText: String, tailText: String)
        fun onLanguageDetected(lang: String)
        fun onError(message: String)
    }

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SayType-ASR").apply { priority = Thread.MAX_PRIORITY }
    }

    @Volatile
    private var modelPtr: Long = 0L

    @Volatile
    private var loadedModelId: String? = null

    @Volatile
    private var loadedLanguages: List<String> = emptyList()

    @Volatile
    private var pinnedBigCores: Int = 0

    @Volatile
    private var listener: Listener? = null

    private val isRecording = AtomicBoolean(false)
    private var audioThread: Thread? = null

    fun setListener(l: Listener?) {
        listener = l
    }

    fun isListening(): Boolean = isRecording.get()

    fun getLoadedModelId(): String? = loadedModelId

    fun preloadModel(modelId: String) {
        worker.execute {
            ensureModelLoadedLocked(modelId)
        }
    }

    fun unloadModel() {
        stopRecording()
        worker.execute {
            if (modelPtr != 0L) {
                TinyAsrNative.nativeFreeModel(modelPtr)
                modelPtr = 0L
                loadedModelId = null
                loadedLanguages = emptyList()
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(modelId: String, languageCode: String) {
        if (!isRecording.compareAndSet(false, true)) return

        worker.execute {
            if (!ensureModelLoadedLocked(modelId)) {
                isRecording.set(false)
                return@execute
            }

            val langsArg = if (languageCode == "auto" || languageCode.isBlank()) {
                null
            } else {
                languageCode
            }
            val startLang = if (languageCode == "auto" || languageCode.isBlank()) {
                loadedLanguages.firstOrNull()
            } else {
                languageCode
            }
            val beam = repo.getBeamWidth()
            val sessionPtr = TinyAsrNative.nativeSessionNew(modelPtr, langsArg, startLang, beam)
            if (sessionPtr == 0L) {
                isRecording.set(false)
                listener?.onError("Could not initialize speech session")
                return@execute
            }

            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
                TinyAsrNative.nativeSessionFree(sessionPtr)
                isRecording.set(false)
                listener?.onError("Microphone buffer error")
                return@execute
            }

            val recorder = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf * 2, sampleRate / 2 * 2)
                )
            } catch (e: Exception) {
                TinyAsrNative.nativeSessionFree(sessionPtr)
                isRecording.set(false)
                listener?.onError(e.message ?: "Microphone error")
                return@execute
            }

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                TinyAsrNative.nativeSessionFree(sessionPtr)
                isRecording.set(false)
                listener?.onError("Microphone unavailable")
                return@execute
            }

            try {
                recorder.startRecording()
                listener?.onRecordingStarted()

                val chunkSamples = 1600 // 100ms at 16kHz for smooth UI & low latency
                val shortBuf = ShortArray(chunkSamples)
                val floatBuf = FloatArray(chunkSamples)
                var activeLang = startLang ?: "en"

                while (isRecording.get()) {
                    val read = recorder.read(shortBuf, 0, shortBuf.size)
                    if (read > 0) {
                        var sumSq = 0.0
                        for (i in 0 until read) {
                            val v = shortBuf[i] / 32768.0f
                            floatBuf[i] = v
                            sumSq += (v * v).toDouble()
                        }
                        val rms = sqrt(sumSq / read).toFloat()
                        val normalized = min(1f, rms * 6.5f)
                        listener?.onAudioLevel(normalized)

                        val rawJson = TinyAsrNative.nativeSessionPush(sessionPtr, floatBuf, read)
                        if (rawJson != null && rawJson.isNotEmpty()) {
                            activeLang = dispatchEvents(rawJson, activeLang)
                        }
                    } else if (read < 0) {
                        break
                    }
                }

                try {
                    recorder.stop()
                } catch (_: Exception) {
                }
                recorder.release()

                val finalJson = TinyAsrNative.nativeSessionFinish(sessionPtr)
                if (finalJson != null && finalJson.isNotEmpty()) {
                    dispatchEvents(finalJson, activeLang)
                }
            } catch (e: Exception) {
                try {
                    recorder.release()
                } catch (_: Exception) {
                }
                listener?.onError(e.message ?: "Recording failed")
            } finally {
                TinyAsrNative.nativeSessionFree(sessionPtr)
                isRecording.set(false)
                listener?.onAudioLevel(0f)
                listener?.onRecordingStopped()
            }
        }
    }

    fun stopRecording() {
        isRecording.set(false)
    }

    fun release() {
        stopRecording()
        worker.execute {
            if (modelPtr != 0L) {
                TinyAsrNative.nativeFreeModel(modelPtr)
                modelPtr = 0L
                loadedModelId = null
            }
        }
        worker.shutdown()
    }

    private fun ensureModelLoadedLocked(modelId: String): Boolean {
        if (modelPtr != 0L && loadedModelId == modelId) {
            return true
        }
        if (modelPtr != 0L) {
            TinyAsrNative.nativeFreeModel(modelPtr)
            modelPtr = 0L
            loadedModelId = null
            loadedLanguages = emptyList()
        }

        val modelFile = repo.getModelFile(modelId)
        if (!modelFile.exists()) {
            listener?.onError("Model not installed")
            return false
        }

        listener?.onModelLoading(modelId)
        val vadFile = try {
            repo.ensureVadExtracted()
        } catch (e: Exception) {
            listener?.onError("VAD extract error: ${e.message}")
            return false
        }

        if (pinnedBigCores == 0) {
            pinnedBigCores = TinyAsrNative.nativePinToBigCores()
        }
        val threads = when {
            pinnedBigCores in 1..4 -> pinnedBigCores
            pinnedBigCores > 4 -> 4
            else -> 2
        }

        val errOut = arrayOfNulls<String>(1)
        val ptr = TinyAsrNative.nativeLoadFromFiles(
            modelFile.absolutePath,
            vadFile.absolutePath,
            threads,
            errOut
        )
        if (ptr == 0L) {
            listener?.onError(errOut[0] ?: "Failed to load model")
            return false
        }

        modelPtr = ptr
        loadedModelId = modelId
        loadedLanguages = TinyAsrNative.nativeGetLanguages(ptr).toList()
        listener?.onModelReady(modelId, loadedLanguages)
        return true
    }

    private fun dispatchEvents(rawBytes: ByteArray, currentLang: String): String {
        var lang = currentLang
        val jsonStr = String(rawBytes, StandardCharsets.UTF_8).trim()
        if (jsonStr.isEmpty() || jsonStr == "[]") return lang

        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                when (obj.optString("type")) {
                    "language" -> {
                        val newLang = obj.optString("lang")
                        if (newLang.isNotEmpty()) {
                            lang = newLang
                            listener?.onLanguageDetected(newLang)
                        }
                    }
                    "commit" -> {
                        val text = joinWords(obj.optJSONArray("words"), lang)
                        if (text.isNotEmpty()) {
                            listener?.onCommitText(text)
                        }
                    }
                    "partial" -> {
                        val open = joinWords(obj.optJSONArray("open"), lang)
                        val tail = joinWords(obj.optJSONArray("tail"), lang)
                        listener?.onPartialText(open, tail)
                    }
                }
            }
        } catch (_: Exception) {
        }
        return lang
    }

    private fun joinWords(words: JSONArray?, lang: String): String {
        if (words == null || words.length() == 0) return ""
        val isCjk = lang.startsWith("zh", ignoreCase = true)
        val sb = StringBuilder()
        for (i in 0 until words.length()) {
            val w = words.optJSONObject(i)?.optString("text")?.trim().orEmpty()
            if (w.isEmpty()) continue
            if (sb.isNotEmpty() && !isCjk && !isLeadingPunct(w)) {
                sb.append(' ')
            }
            sb.append(w)
        }
        return sb.toString()
    }

    private fun isLeadingPunct(w: String): Boolean {
        if (w.length != 1) return false
        return when (w[0]) {
            '.', ',', '!', '?', '؟', '،', '؛', ':', ';' -> true
            else -> false
        }
    }
}