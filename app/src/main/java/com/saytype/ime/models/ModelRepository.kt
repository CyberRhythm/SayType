package com.saytype.ime.models

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

class ModelRepository(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    fun getVadFile(): File = File(modelsDir, "silero_vad.onnx")

    fun getModelFile(modelId: String): File = File(modelsDir, "$modelId.tzf")

    fun isInstalled(modelId: String): Boolean {
        val f = getModelFile(modelId)
        return f.exists() && f.length() > 1_000_000L
    }

    fun getInstalledModels(): List<ModelSpec> =
        ModelCatalog.models.filter { isInstalled(it.id) }

    fun getActiveModelId(): String? {
        val saved = prefs.getString(KEY_ACTIVE_MODEL, null)
        if (saved != null && isInstalled(saved)) return saved
        val first = getInstalledModels().firstOrNull()?.id
        if (first != null) setActiveModelId(first)
        return first
    }

    fun setActiveModelId(modelId: String) {
        prefs.edit().putString(KEY_ACTIVE_MODEL, modelId).apply()
        val spec = ModelCatalog.findById(modelId)
        val savedLang = getActiveLanguage()
        val valid = spec?.languages?.any { it.code == savedLang } == true || savedLang == "auto"
        if (!valid) {
            val defaultLang = spec?.languages?.firstOrNull()?.code ?: "auto"
            setActiveLanguage(defaultLang)
        }
    }

    fun getActiveLanguage(): String =
        prefs.getString(KEY_ACTIVE_LANG, "fa") ?: "fa"

    fun setActiveLanguage(langCode: String) {
        prefs.edit().putString(KEY_ACTIVE_LANG, langCode).apply()
    }

    fun getAutoStartOnOpen(): Boolean =
        prefs.getBoolean(KEY_AUTO_START, true)

    fun setAutoStartOnOpen(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_START, enabled).apply()
    }

    fun getHapticsEnabled(): Boolean =
        prefs.getBoolean(KEY_HAPTICS, true)

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()
    }

    fun getBeamWidth(): Int =
        prefs.getInt(KEY_BEAM, 4)

    fun setBeamWidth(beam: Int) {
        prefs.edit().putInt(KEY_BEAM, beam.coerceIn(1, 4)).apply()
    }

    fun getDefaultTextMode(): Boolean =
        prefs.getBoolean(KEY_DEFAULT_TEXT_MODE, false)

    fun setDefaultTextMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DEFAULT_TEXT_MODE, enabled).apply()
    }

    fun getAutoReturnToPrevIme(): Boolean =
        prefs.getBoolean(KEY_AUTO_RETURN_IME, false)

    fun setAutoReturnToPrevIme(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_RETURN_IME, enabled).apply()
    }

    fun getTextKeyboardLang(): String =
        prefs.getString(KEY_TEXT_KB_LANG, "fa") ?: "fa"

    fun setTextKeyboardLang(lang: String) {
        prefs.edit().putString(KEY_TEXT_KB_LANG, if (lang == "en") "en" else "fa").apply()
    }

    fun getInstalledSizeBytes(modelId: String): Long {
        val f = getModelFile(modelId)
        return if (f.exists()) f.length() else 0L
    }

    fun getTotalStorageBytes(): Long {
        var total = 0L
        modelsDir.listFiles()?.forEach { total += it.length() }
        return total
    }

    fun ensureVadExtracted(): File {
        val outFile = getVadFile()
        if (outFile.exists() && outFile.length() > 500_000L) {
            return outFile
        }
        val tmp = File(modelsDir, "silero_vad.onnx.tmp")
        context.assets.open("silero_vad.dat").use { raw ->
            GZIPInputStream(BufferedInputStream(raw)).use { gz ->
                FileOutputStream(tmp).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = gz.read(buf)
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                    }
                    fos.flush()
                }
            }
        }
        if (outFile.exists()) outFile.delete()
        if (!tmp.renameTo(outFile)) {
            throw IOException("Could not finalize VAD file")
        }
        return outFile
    }

    suspend fun downloadModel(
        spec: ModelSpec,
        onProgress: (percent: Int, stage: DownloadStage) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val gzTmp = File(modelsDir, "${spec.id}.tzf.gz.tmp")
        val rawTmp = File(modelsDir, "${spec.id}.tzf.tmp")
        val target = getModelFile(spec.id)
        try {
            ensureVadExtracted()
            onProgress(0, DownloadStage.DOWNLOADING)

            val url = URL(spec.downloadUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SayType-Android/0.1")
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0 }
                    ?: (spec.sizeMb * 1024f * 1024f).toLong()

                var downloaded = 0L
                var lastPct = -1
                BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                    FileOutputStream(gzTmp).use { fos ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            downloaded += n
                            val pct = ((downloaded * 90L) / totalBytes).toInt().coerceIn(0, 90)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct, DownloadStage.DOWNLOADING)
                            }
                        }
                        fos.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }

            onProgress(92, DownloadStage.EXTRACTING)
            GZIPInputStream(BufferedInputStream(FileInputStream(gzTmp), 64 * 1024)).use { gz ->
                FileOutputStream(rawTmp).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = gz.read(buf)
                        if (n <= 0) break
                        fos.write(buf, 0, n)
                    }
                    fos.flush()
                }
            }
            gzTmp.delete()

            if (target.exists()) target.delete()
            if (!rawTmp.renameTo(target)) {
                throw IOException("Could not save model file")
            }

            if (prefs.getString(KEY_ACTIVE_MODEL, null) == null) {
                setActiveModelId(spec.id)
            }
            onProgress(100, DownloadStage.DONE)
            Result.success(target)
        } catch (e: Exception) {
            gzTmp.delete()
            rawTmp.delete()
            Result.failure(e)
        }
    }

    fun deleteModel(modelId: String): Boolean {
        val f = getModelFile(modelId)
        val deleted = if (f.exists()) f.delete() else true
        if (prefs.getString(KEY_ACTIVE_MODEL, null) == modelId) {
            val next = getInstalledModels().firstOrNull()?.id
            prefs.edit().putString(KEY_ACTIVE_MODEL, next).apply()
        }
        return deleted
    }

    enum class DownloadStage {
        DOWNLOADING, EXTRACTING, DONE
    }

    companion object {
        private const val PREFS_NAME = "saytype_prefs"
        private const val KEY_DEFAULT_TEXT_MODE = "default_text_mode"
        private const val KEY_AUTO_RETURN_IME = "auto_return_prev_ime"
        private const val KEY_TEXT_KB_LANG = "text_kb_lang"
        private const val KEY_ACTIVE_MODEL = "active_model_id"
        private const val KEY_ACTIVE_LANG = "active_lang_code"
        private const val KEY_AUTO_START = "auto_start_recording"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_BEAM = "beam_width"
    }
}