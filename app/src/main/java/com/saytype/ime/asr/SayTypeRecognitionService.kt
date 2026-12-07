package com.saytype.ime.asr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.saytype.ime.ime.KeyboardLayouts
import com.saytype.ime.models.ModelCatalog
import com.saytype.ime.models.ModelRepository
import com.saytype.ime.models.ReplacementEngine
import com.saytype.ime.models.ReplacementRepository

class SayTypeRecognitionService : RecognitionService(), AsrEngine.Listener {

    private lateinit var repo: ModelRepository
    private lateinit var replacementRepo: ReplacementRepository
    private lateinit var engine: AsrEngine
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var activeCallback: Callback? = null
    @Volatile private var isCancelled = false
    private val committedText = StringBuilder()
    private var latestPartial = ""

    override fun onCreate() {
        super.onCreate()
        repo = ModelRepository(applicationContext)
        replacementRepo = ReplacementRepository(applicationContext)
        engine = AsrEngine(repo)
        engine.setListener(this)
    }

    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        if (listener == null) return

        val micOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!micOk) {
            safeError(listener, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
            return
        }

        val modelId = repo.getActiveModelId()
        if (modelId == null || !repo.isInstalled(modelId)) {
            safeError(listener, SpeechRecognizer.ERROR_CLIENT)
            return
        }

        isCancelled = false
        activeCallback = listener
        committedText.setLength(0)
        latestPartial = ""

        val requestedLang = KeyboardLayouts.normalizeLocaleToLangCode(
            recognizerIntent?.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE)
        )
        val spec = ModelCatalog.models.firstOrNull { it.id == modelId }
        val langToUse = if (requestedLang != null && spec?.languages?.any { it.code == requestedLang } == true) {
            requestedLang
        } else {
            repo.getActiveLanguage()
        }

        engine.startRecording(modelId, langToUse)
    }

    override fun onStopListening(listener: Callback?) {
        engine.stopRecording()
    }

    override fun onCancel(listener: Callback?) {
        isCancelled = true
        activeCallback = null
        engine.stopRecording()
    }

    override fun onDestroy() {
        isCancelled = true
        activeCallback = null
        engine.setListener(null)
        engine.release()
        super.onDestroy()
    }

    override fun onModelLoading(modelId: String) = Unit
    override fun onModelReady(modelId: String, languages: List<String>) = Unit
    override fun onLanguageDetected(lang: String) = Unit

    override fun onRecordingStarted() {
        mainHandler.post {
            val cb = activeCallback ?: return@post
            try {
                cb.readyForSpeech(Bundle())
                cb.beginningOfSpeech()
            } catch (_: RemoteException) {
            }
        }
    }

    override fun onAudioLevel(level: Float) {
        mainHandler.post {
            val cb = activeCallback ?: return@post
            try {
                val rmsDb = -2f + (level.coerceIn(0f, 1f) * 12f)
                cb.rmsChanged(rmsDb)
            } catch (_: RemoteException) {
            }
        }
    }

    override fun onPartialText(openText: String, tailText: String) {
        mainHandler.post {
            val cb = activeCallback ?: return@post
            latestPartial = listOf(openText.trim(), tailText.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            val combined = buildCombinedText()
            if (combined.isNotEmpty()) {
                val bundle = Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(combined))
                }
                try {
                    cb.partialResults(bundle)
                } catch (_: RemoteException) {
                }
            }
        }
    }

    override fun onCommitText(text: String) {
        mainHandler.post {
            val cleaned = text.trim()
            if (cleaned.isNotEmpty()) {
                if (committedText.isNotEmpty()) committedText.append(' ')
                committedText.append(cleaned)
            }
            latestPartial = ""
            val cb = activeCallback ?: return@post
            val combined = buildCombinedText()
            if (combined.isNotEmpty()) {
                val bundle = Bundle().apply {
                    putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(combined))
                }
                try {
                    cb.partialResults(bundle)
                } catch (_: RemoteException) {
                }
            }
        }
    }

    override fun onRecordingStopped() {
        mainHandler.post {
            val cb = activeCallback
            activeCallback = null
            if (cb == null || isCancelled) return@post

            val finalResult = ReplacementEngine.applyToText(buildCombinedText(), replacementRepo.getRules())
            try {
                cb.endOfSpeech()
                if (finalResult.isNotEmpty()) {
                    val bundle = Bundle().apply {
                        putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, arrayListOf(finalResult))
                        putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, floatArrayOf(0.95f))
                    }
                    cb.results(bundle)
                } else {
                    cb.error(SpeechRecognizer.ERROR_NO_MATCH)
                }
            } catch (_: RemoteException) {
            }
        }
    }

    override fun onError(message: String) {
        mainHandler.post {
            val cb = activeCallback
            activeCallback = null
            if (cb != null && !isCancelled) {
                safeError(cb, SpeechRecognizer.ERROR_AUDIO)
            }
        }
    }

    private fun buildCombinedText(): String {
        return listOf(committedText.toString().trim(), latestPartial.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .trim()
    }

    private fun safeError(cb: Callback, code: Int) {
        try {
            cb.error(code)
        } catch (_: RemoteException) {
        }
    }
}