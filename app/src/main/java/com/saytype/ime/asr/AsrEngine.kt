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
import java.util.concurrent.atomic.AtomicLong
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
        fun onReplaceText(text: String) {}
    }

    private val worker = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SayType-ASR").apply { priority = Thread.MAX_PRIORITY }
    }

    @Volatile private var modelPtr: Long = 0L
    @Volatile private var lidPtr: Long = 0L
    @Volatile private var loadedModelId: String? = null
    @Volatile private var loadedParaStamp: Long = 0L
    @Volatile private var loadedLanguages: List<String> = emptyList()
    @Volatile private var pinnedBigCores: Int = 0
    @Volatile private var listener: Listener? = null

    private val isRecording = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)
    private val sessionSeq = AtomicLong(0L)

    fun setListener(l: Listener?) { listener = l }
    fun isListening(): Boolean = isRecording.get()
    fun getLoadedModelId(): String? = loadedModelId

    fun preloadModel(modelId: String) {
        worker.execute { ensureModelLoadedLocked(modelId) }
    }

    fun unloadModel() {
        cancelRecording()
        worker.execute {
            if (modelPtr != 0L) {
                TinyAsrNative.nativeFreeModel(modelPtr)
                modelPtr = 0L
                loadedModelId = null
                loadedLanguages = emptyList()
                loadedParaStamp = 0L
            }
            if (lidPtr != 0L) {
                TinyAsrNative.nativeLidFree(lidPtr)
                lidPtr = 0L
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun startRecording(modelId: String, languageCode: String, contextBiasText: String = "") {
        if (!isRecording.compareAndSet(false, true)) return
        cancelRequested.set(false)
        val mySeq = sessionSeq.incrementAndGet()

        worker.execute {
            if (cancelRequested.get() || sessionSeq.get() != mySeq) {
                isRecording.set(false)
                return@execute
            }

            if (!ensureModelLoadedLocked(modelId)) {
                isRecording.set(false)
                return@execute
            }

            val sampleRate = 16000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) {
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
                isRecording.set(false)
                listener?.onError(e.message ?: "Microphone error")
                return@execute
            }

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                isRecording.set(false)
                listener?.onError("Microphone unavailable")
                return@execute
            }

            val beam = repo.getBeamWidth()
            val wantAuto = (languageCode.equals("auto", ignoreCase = true) || languageCode.isBlank()) &&
                loadedLanguages.size > 1
            val canUseLid = wantAuto && ensureLidLoadedLocked()

            var sessionPtr = 0L
            var activeLang = resolveExactLanguage(languageCode)

            try {
                if (!canUseLid) {
                    val errOut = arrayOfNulls<String>(1)
                    sessionPtr = TinyAsrNative.nativeSessionNew(modelPtr, activeLang, beam, errOut)
                    if (sessionPtr == 0L) {
                        recorder.release()
                        isRecording.set(false)
                        listener?.onError(errOut[0] ?: "Could not initialize speech session")
                        return@execute
                    }
                    applyContextIfPresent(sessionPtr, contextBiasText)
                }

                recorder.startRecording()
                if (isSessionAlive(mySeq)) listener?.onRecordingStarted()

                val chunkSamples = 1600
                val shortBuf = ShortArray(chunkSamples)
                val floatBuf = FloatArray(chunkSamples)
                val lidBuffer = ArrayList<FloatArray>()
                var lidSamples = 0
                var speechChunks = 0
                val candidatesCsv = loadedLanguages.joinToString(",")

                while (isRecording.get() && !cancelRequested.get() && sessionSeq.get() == mySeq) {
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
                        if (isSessionAlive(mySeq)) listener?.onAudioLevel(normalized)

                        if (sessionPtr == 0L) {
                            lidBuffer.add(floatBuf.copyOf(read))
                            lidSamples += read
                            if (rms > 0.015f) speechChunks++

                            val readyToDetect = (speechChunks >= 6 && lidSamples >= 16_000) || lidSamples >= 35_200
                            if (readyToDetect) {
                                val flat = flattenAudio(lidBuffer, lidSamples)
                                val detected = TinyAsrNative.nativeLidDetect(lidPtr, flat, flat.size, candidatesCsv)
                                activeLang = resolveExactLanguage(detected)
                                if (isSessionAlive(mySeq)) listener?.onLanguageDetected(activeLang)
                                val errOut = arrayOfNulls<String>(1)
                                sessionPtr = TinyAsrNative.nativeSessionNew(modelPtr, activeLang, beam, errOut)
                                if (sessionPtr == 0L) throw IllegalStateException(errOut[0] ?: "Session init failed")
                                applyContextIfPresent(sessionPtr, contextBiasText)
                                val replayJson = TinyAsrNative.nativeSessionPush(sessionPtr, flat, flat.size)
                                if (replayJson != null && replayJson.isNotEmpty() && isSessionAlive(mySeq)) {
                                    dispatchEvents(replayJson, activeLang, mySeq)
                                }
                                lidBuffer.clear()
                                lidSamples = 0
                            }
                        } else {
                            val rawJson = TinyAsrNative.nativeSessionPush(sessionPtr, floatBuf, read)
                            if (rawJson != null && rawJson.isNotEmpty() && isSessionAlive(mySeq)) {
                                dispatchEvents(rawJson, activeLang, mySeq)
                            }
                        }
                    } else if (read < 0) break
                }

                try { recorder.stop() } catch (_: Exception) {}
                recorder.release()

                if (!cancelRequested.get() && sessionSeq.get() == mySeq) {
                    if (sessionPtr == 0L && lidSamples > 0) {
                        val flat = flattenAudio(lidBuffer, lidSamples)
                        val detected = if (lidPtr != 0L) {
                            TinyAsrNative.nativeLidDetect(lidPtr, flat, flat.size, candidatesCsv)
                        } else null
                        activeLang = resolveExactLanguage(detected)
                        val errOut = arrayOfNulls<String>(1)
                        sessionPtr = TinyAsrNative.nativeSessionNew(modelPtr, activeLang, beam, errOut)
                        if (sessionPtr != 0L) {
                            applyContextIfPresent(sessionPtr, contextBiasText)
                            val replayJson = TinyAsrNative.nativeSessionPush(sessionPtr, flat, flat.size)
                            if (replayJson != null && replayJson.isNotEmpty() && isSessionAlive(mySeq)) {
                                dispatchEvents(replayJson, activeLang, mySeq)
                            }
                        }
                    }
                    if (sessionPtr != 0L) {
                        val finalJson = TinyAsrNative.nativeSessionFinish(sessionPtr)
                        if (finalJson != null && finalJson.isNotEmpty() && isSessionAlive(mySeq)) {
                            dispatchEvents(finalJson, activeLang, mySeq)
                        }
                    }
                }
            } catch (e: Exception) {
                try { recorder.release() } catch (_: Exception) {}
                if (isSessionAlive(mySeq)) listener?.onError(e.message ?: "Recording failed")
            } finally {
                if (sessionPtr != 0L) TinyAsrNative.nativeSessionFree(sessionPtr)
                isRecording.set(false)
                if (sessionSeq.get() == mySeq) {
                    listener?.onAudioLevel(0f)
                    listener?.onRecordingStopped()
                }
            }
        }
    }

    fun stopRecording() { isRecording.set(false) }

    fun cancelRecording() {
        cancelRequested.set(true)
        isRecording.set(false)
        sessionSeq.incrementAndGet()
        listener?.onAudioLevel(0f)
        listener?.onRecordingStopped()
    }

    fun release() {
        cancelRecording()
        worker.execute {
            if (modelPtr != 0L) {
                TinyAsrNative.nativeFreeModel(modelPtr)
                modelPtr = 0L
                loadedModelId = null
            }
            if (lidPtr != 0L) {
                TinyAsrNative.nativeLidFree(lidPtr)
                lidPtr = 0L
            }
        }
        worker.shutdown()
    }

    private fun isSessionAlive(mySeq: Long): Boolean =
        !cancelRequested.get() && sessionSeq.get() == mySeq

    private fun applyContextIfPresent(sessionPtr: Long, contextBiasText: String) {
        val clean = contextBiasText.trim()
        if (clean.isNotEmpty()) {
            TinyAsrNative.nativeSessionSetContext(sessionPtr, null, clean, null, 1.5f)
        }
    }

    private fun resolveExactLanguage(requested: String?): String {
        val langs = loadedLanguages
        if (langs.isEmpty()) return requested?.takeIf { it.isNotBlank() && it != "auto" } ?: "fa"
        if (!requested.isNullOrBlank() && !requested.equals("auto", ignoreCase = true)) {
            langs.firstOrNull { it.equals(requested, ignoreCase = true) }?.let { return it }
            val base = requested.substringBefore("-")
            langs.firstOrNull { it.substringBefore("-").equals(base, ignoreCase = true) }?.let { return it }
        }
        return langs.first()
    }

    private fun flattenAudio(chunks: List<FloatArray>, total: Int): FloatArray {
        val out = FloatArray(total)
        var offset = 0
        for (c in chunks) {
            System.arraycopy(c, 0, out, offset, c.size)
            offset += c.size
        }
        return out
    }

    private fun ensureLidLoadedLocked(): Boolean {
        if (lidPtr != 0L) return true
        val lidFile = repo.getLidFile()
        if (!lidFile.exists() || lidFile.length() < 100_000L) return false
        val vadPath = repo.getVadFile().takeIf { it.exists() }?.absolutePath
        lidPtr = TinyAsrNative.nativeLidLoad(lidFile.absolutePath, vadPath, computeThreadCount())
        return lidPtr != 0L
    }

    private fun computeThreadCount(): Int {
        if (pinnedBigCores == 0) pinnedBigCores = TinyAsrNative.nativePinToBigCores()
        return when {
            pinnedBigCores in 1..4 -> pinnedBigCores
            pinnedBigCores > 4 -> 4
            else -> 2
        }
    }

    private fun ensureModelLoadedLocked(modelId: String): Boolean {
        val paraFile = repo.getParaFile().takeIf { it.exists() && it.length() > 50_000L }
        val paraStamp = paraFile?.lastModified() ?: 0L
        if (modelPtr != 0L && loadedModelId == modelId && loadedParaStamp == paraStamp) return true

        if (modelPtr != 0L) {
            TinyAsrNative.nativeFreeModel(modelPtr)
            modelPtr = 0L
            loadedModelId = null
            loadedLanguages = emptyList()
            loadedParaStamp = 0L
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

        val errOut = arrayOfNulls<String>(1)
        val ptr = TinyAsrNative.nativeLoadFromFiles(
            modelFile.absolutePath, vadFile.absolutePath, paraFile?.absolutePath, computeThreadCount(), errOut
        )
        if (ptr == 0L) {
            listener?.onError(errOut[0] ?: "Failed to load model")
            return false
        }

        modelPtr = ptr
        loadedModelId = modelId
        loadedParaStamp = paraStamp
        loadedLanguages = TinyAsrNative.nativeGetLanguages(ptr).toList()
        listener?.onModelReady(modelId, loadedLanguages)
        return true
    }

    private fun dispatchEvents(rawBytes: ByteArray, lang: String, mySeq: Long) {
        if (!isSessionAlive(mySeq)) return
        val jsonStr = String(rawBytes, StandardCharsets.UTF_8).trim()
        if (jsonStr.isEmpty() || jsonStr == "[]") return
        try {
            val arr = JSONArray(jsonStr)
            for (i in 0 until arr.length()) {
                if (!isSessionAlive(mySeq)) return
                val obj = arr.optJSONObject(i) ?: continue
                when (obj.optString("type")) {
                    "commit" -> {
                        val text = joinWords(obj.optJSONArray("words"), lang)
                        if (text.isNotEmpty()) listener?.onCommitText(text)
                    }
                    "replace" -> {
                        val text = joinWords(obj.optJSONArray("words"), lang)
                        if (text.isNotEmpty()) listener?.onReplaceText(text)
                    }
                    "partial" -> {
                        val open = joinWords(obj.optJSONArray("open"), lang)
                        val tail = joinWords(obj.optJSONArray("tail"), lang)
                        listener?.onPartialText(open, tail)
                    }
                }
            }
        } catch (_: Exception) {}
    }

    private fun joinWords(words: JSONArray?, lang: String): String {
        if (words == null || words.length() == 0) return ""
        val isCjk = lang.startsWith("zh", true) || lang.startsWith("ja", true) || lang.startsWith("yue", true)
        val sb = StringBuilder()
        for (i in 0 until words.length()) {
            val obj = words.optJSONObject(i) ?: continue
            val raw = obj.optString("text")
            if (raw.isEmpty()) continue
            val join = obj.optBoolean("join", false)
            if (raw == "\n" || raw == "\n\n") {
                sb.append(raw)
                continue
            }
            val w = raw.trim()
            if (w.isEmpty()) continue
            val prevEndsNewline = sb.isNotEmpty() && sb[sb.length - 1] == '\n'
            if (sb.isNotEmpty() && !prevEndsNewline && !join && !isCjk && !isLeadingPunct(w)) sb.append(' ')
            sb.append(w)
        }
        return sb.toString()
    }

    private fun isLeadingPunct(w: String): Boolean =
        w.length == 1 && w[0] in charArrayOf('.', ',', '!', '?', '؟', '،', '؛', ':', ';')
}