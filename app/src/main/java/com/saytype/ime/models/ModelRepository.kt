package com.saytype.ime.models

import android.content.Context
import android.content.SharedPreferences
import com.saytype.ime.ui.KeyboardHeightPreset
import com.saytype.ime.ui.UiStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

class ModelRepository(private val context: Context) {

    data class SyncSummary(
        val totalModels: Int,
        val updatesAvailable: Int,
        val brainAssetsUpdated: Int,
        val allBrainReady: Boolean
    )

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        loadCachedCatalog()
    }

    val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    fun getVadFile(): File = File(modelsDir, BrainAsset.VAD.fileNameRaw)
    fun getLidFile(): File = File(modelsDir, BrainAsset.LID.fileNameRaw)
    fun getParaFile(): File = File(modelsDir, BrainAsset.PARA.fileNameRaw)
    fun getModelFile(modelId: String): File = File(modelsDir, "$modelId.tzf")

    fun isBrainAssetInstalled(asset: BrainAsset): Boolean {
        val f = File(modelsDir, asset.fileNameRaw)
        val minSize = when (asset) {
            BrainAsset.VAD -> 500_000L
            BrainAsset.LID -> 100_000L
            BrainAsset.PARA -> 50_000L
        }
        return f.exists() && f.length() > minSize
    }

    fun getMissingBrainAssets(): List<BrainAsset> =
        BrainAsset.entries.filter { !isBrainAssetInstalled(it) }

    fun isAllBrainReady(): Boolean = BrainAsset.entries.all { isBrainAssetInstalled(it) }

    fun getLastSyncTimestamp(): Long = prefs.getLong(KEY_LAST_SYNC_MS, 0L)

    fun isInstalled(modelId: String): Boolean {
        val f = getModelFile(modelId)
        return f.exists() && f.length() > 1_000_000L
    }

    fun getInstalledModels(): List<ModelSpec> =
        ModelCatalog.models.filter { isInstalled(it.id) }

    fun getInstalledModelSha(modelId: String): String? =
        prefs.getString("$KEY_INSTALLED_SHA_PREFIX$modelId", null)

    fun hasModelUpdate(modelId: String): Boolean {
        if (!isInstalled(modelId)) return false
        val remoteSha = ModelCatalog.findById(modelId)?.remoteSha ?: return false
        val localSha = getInstalledModelSha(modelId)
        return localSha == null || !localSha.equals(remoteSha, ignoreCase = true)
    }

    fun countAvailableModelUpdates(): Int =
        ModelCatalog.models.count { hasModelUpdate(it.id) }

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
        val valid = spec?.languages?.any { it.code.equals(savedLang, ignoreCase = true) } == true ||
            (savedLang == "auto" && (spec?.languages?.size ?: 0) > 1)
        if (!valid) {
            setActiveLanguage(spec?.languages?.firstOrNull()?.code ?: "fa")
        }
    }

    fun getActiveLanguage(): String = prefs.getString(KEY_ACTIVE_LANG, "fa") ?: "fa"
    fun setActiveLanguage(langCode: String) { prefs.edit().putString(KEY_ACTIVE_LANG, langCode).apply() }

    fun getAutoStartOnOpen(): Boolean = prefs.getBoolean(KEY_AUTO_START, false)
    fun setAutoStartOnOpen(enabled: Boolean) { prefs.edit().putBoolean(KEY_AUTO_START, enabled).apply() }

    fun getHapticsEnabled(): Boolean = prefs.getBoolean(KEY_HAPTICS, true)
    fun setHapticsEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply() }

    fun getBeamWidth(): Int = prefs.getInt(KEY_BEAM, 4)
    fun setBeamWidth(beam: Int) { prefs.edit().putInt(KEY_BEAM, beam.coerceIn(1, 4)).apply() }

    fun getDefaultTextMode(): Boolean = prefs.getBoolean(KEY_DEFAULT_TEXT_MODE, false)
    fun setDefaultTextMode(enabled: Boolean) { prefs.edit().putBoolean(KEY_DEFAULT_TEXT_MODE, enabled).apply() }

    fun getAutoReturnToPrevIme(): Boolean = prefs.getBoolean(KEY_AUTO_RETURN_IME, false)
    fun setAutoReturnToPrevIme(enabled: Boolean) { prefs.edit().putBoolean(KEY_AUTO_RETURN_IME, enabled).apply() }

    fun getTextKeyboardLang(): String = prefs.getString(KEY_TEXT_KB_LANG, "fa") ?: "fa"
    fun setTextKeyboardLang(lang: String) {
        prefs.edit().putString(KEY_TEXT_KB_LANG, if (lang == "en") "en" else "fa").apply()
    }

    fun getUiStyle(): UiStyle = UiStyle.fromId(prefs.getString(KEY_UI_STYLE, UiStyle.ORIGINAL.id))
    fun setUiStyle(style: UiStyle) { prefs.edit().putString(KEY_UI_STYLE, style.id).apply() }

    fun getKeyboardHeight(): KeyboardHeightPreset =
        KeyboardHeightPreset.fromId(prefs.getString(KEY_KB_HEIGHT, KeyboardHeightPreset.NORMAL.id))
    fun setKeyboardHeight(preset: KeyboardHeightPreset) {
        prefs.edit().putString(KEY_KB_HEIGHT, preset.id).apply()
    }

    fun isOnboardingDone(): Boolean = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
    fun setOnboardingDone(done: Boolean) { prefs.edit().putBoolean(KEY_ONBOARDING_DONE, done).apply() }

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
        if (outFile.exists() && outFile.length() > 500_000L) return outFile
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
        if (!tmp.renameTo(outFile)) throw IOException("Could not finalize VAD file")
        return outFile
    }

    private fun loadCachedCatalog() {
        val raw = prefs.getString(KEY_CACHED_CATALOG_JSON, null) ?: return
        try {
            val arr = JSONArray(raw)
            val specs = ArrayList<ModelSpec>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                val mb = obj.optDouble("sizeMb", 30.0).toFloat()
                val sha = obj.optString("sha", "").takeIf { it.isNotEmpty() }
                val url = obj.optString("url", "").takeIf { it.isNotEmpty() }
                specs.add(ModelCatalog.buildSpecFromId(id, mb, sha, url))
            }
            if (specs.isNotEmpty()) ModelCatalog.updateDynamicModels(specs)
        } catch (_: Exception) {
        }
    }

    suspend fun syncUpstreamAndBrain(
        force: Boolean = false,
        onBrainProgress: ((asset: BrainAsset, percent: Int) -> Unit)? = null
    ): Result<SyncSummary> = withContext(Dispatchers.IO) {
        // 1. Always extract bundled Silero VAD locally first so it is immediately available
        try {
            if (!isBrainAssetInstalled(BrainAsset.VAD)) {
                ensureVadExtracted()
            }
        } catch (_: Exception) {
        }

        val lastSync = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        val now = System.currentTimeMillis()
        val needApiFetch = force || (now - lastSync) > SYNC_COOLDOWN_MS || !prefs.contains(KEY_CACHED_CATALOG_JSON)

        val brainRemoteSha = mutableMapOf<BrainAsset, String>()
        val brainRemoteUrl = mutableMapOf<BrainAsset, String>()

        // 2. Fetch upstream catalog in isolated try/catch so API failures NEVER block mandatory brain downloads
        if (needApiFetch) {
            try {
                val conn = (URL(UPSTREAM_MODELS_API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "SayType-Android/3.0")
                }
                val raw = try {
                    val code = conn.responseCode
                    if (code !in 200..299) throw IOException("GitHub API HTTP $code")
                    conn.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    conn.disconnect()
                }

                val arr = JSONArray(raw)
                val parsedModels = mutableListOf<ModelSpec>()
                val cacheArr = JSONArray()

                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name", "")
                    val sha = obj.optString("sha", "")
                    val sizeBytes = obj.optLong("size", 0L)
                    val dlUrl = obj.optString("download_url", "").takeIf { it.isNotEmpty() }

                    val brainMatch = BrainAsset.entries.firstOrNull { it.fileNameGz == name }
                    if (brainMatch != null) {
                        if (sha.isNotEmpty()) {
                            brainRemoteSha[brainMatch] = sha
                            prefs.edit().putString("$KEY_BRAIN_REMOTE_SHA_PREFIX${brainMatch.name}", sha).apply()
                        }
                        if (dlUrl != null) brainRemoteUrl[brainMatch] = dlUrl
                        continue
                    }

                    if (name.endsWith(".tzf.gz")) {
                        val id = name.removeSuffix(".tzf.gz")
                        val mb = (sizeBytes / (1024.0 * 1024.0)).toFloat().coerceAtLeast(1f)
                        parsedModels.add(ModelCatalog.buildSpecFromId(id, mb, sha.takeIf { it.isNotEmpty() }, dlUrl))
                        cacheArr.put(JSONObject().apply {
                            put("id", id)
                            put("sizeMb", mb.toDouble())
                            put("sha", sha)
                            put("url", dlUrl ?: "")
                        })
                    }
                }

                if (parsedModels.isNotEmpty()) {
                    ModelCatalog.updateDynamicModels(parsedModels)
                    prefs.edit()
                        .putString(KEY_CACHED_CATALOG_JSON, cacheArr.toString())
                        .putLong(KEY_LAST_SYNC_MS, now)
                        .apply()
                }
            } catch (_: Exception) {
                // Fall back to cached remote SHAs and direct raw URLs for brain assets
                for (asset in BrainAsset.entries) {
                    prefs.getString("$KEY_BRAIN_REMOTE_SHA_PREFIX${asset.name}", null)?.let {
                        brainRemoteSha[asset] = it
                    }
                }
            }
        } else {
            for (asset in BrainAsset.entries) {
                prefs.getString("$KEY_BRAIN_REMOTE_SHA_PREFIX${asset.name}", null)?.let {
                    brainRemoteSha[asset] = it
                }
            }
        }

        // 3. Mandatory download of ALL 3 brain assets with up to 3 automatic retries each
        var brainUpdated = 0
        for (asset in BrainAsset.entries) {
            val target = File(modelsDir, asset.fileNameRaw)
            val remoteSha = brainRemoteSha[asset]
            val localSha = prefs.getString("$KEY_BRAIN_LOCAL_SHA_PREFIX${asset.name}", null)
            val missing = !isBrainAssetInstalled(asset)
            val needsUpdate = remoteSha != null && !remoteSha.equals(localSha, ignoreCase = true)

            if (missing || needsUpdate) {
                val urlStr = brainRemoteUrl[asset] ?: asset.downloadUrl
                var ok = false
                for (attempt in 1..3) {
                    onBrainProgress?.invoke(asset, if (attempt == 1) 1 else 5)
                    ok = downloadAndExtractGzAtomic(
                        urlStr = urlStr,
                        gzTmp = File(modelsDir, "${asset.fileNameGz}.tmp"),
                        rawTmp = File(modelsDir, "${asset.fileNameRaw}.tmp"),
                        target = target,
                        fallbackTotalBytes = 2_500_000L,
                        onProgress = { pct, _ -> onBrainProgress?.invoke(asset, pct) }
                    )
                    if (ok && isBrainAssetInstalled(asset)) break
                    if (attempt < 3) delay(1200L)
                }
                if (ok && isBrainAssetInstalled(asset)) {
                    brainUpdated++
                    onBrainProgress?.invoke(asset, 100)
                    if (remoteSha != null) {
                        prefs.edit().putString("$KEY_BRAIN_LOCAL_SHA_PREFIX${asset.name}", remoteSha).apply()
                    }
                }
            }
        }

        val allReady = isAllBrainReady()
        Result.success(
            SyncSummary(
                totalModels = ModelCatalog.models.size,
                updatesAvailable = countAvailableModelUpdates(),
                brainAssetsUpdated = brainUpdated,
                allBrainReady = allReady
            )
        )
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

            val ok = downloadAndExtractGzAtomic(
                urlStr = spec.downloadUrl,
                gzTmp = gzTmp,
                rawTmp = rawTmp,
                target = target,
                fallbackTotalBytes = (spec.sizeMb * 1024f * 1024f).toLong(),
                onProgress = onProgress
            )
            if (!ok) throw IOException("Download failed")

            val sha = spec.remoteSha ?: ModelCatalog.findById(spec.id)?.remoteSha
            if (!sha.isNullOrEmpty()) {
                prefs.edit().putString("$KEY_INSTALLED_SHA_PREFIX${spec.id}", sha).apply()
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

    private fun downloadAndExtractGzAtomic(
        urlStr: String,
        gzTmp: File,
        rawTmp: File,
        target: File,
        fallbackTotalBytes: Long,
        onProgress: (percent: Int, stage: DownloadStage) -> Unit
    ): Boolean {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 45_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "SayType-Android/3.0")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) throw IOException("HTTP $code")
                val totalBytes = conn.contentLengthLong.takeIf { it > 0 } ?: fallbackTotalBytes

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
            if (!rawTmp.renameTo(target)) throw IOException("Could not save file ${target.name}")
            true
        } catch (_: Exception) {
            gzTmp.delete()
            rawTmp.delete()
            false
        }
    }

    fun deleteModel(modelId: String): Boolean {
        val f = getModelFile(modelId)
        val deleted = if (f.exists()) f.delete() else true
        prefs.edit().remove("$KEY_INSTALLED_SHA_PREFIX$modelId").apply()
        if (prefs.getString(KEY_ACTIVE_MODEL, null) == modelId) {
            val next = getInstalledModels().firstOrNull()?.id
            prefs.edit().putString(KEY_ACTIVE_MODEL, next).apply()
        }
        return deleted
    }

    enum class DownloadStage { DOWNLOADING, EXTRACTING, DONE }

    companion object {
        private const val PREFS_NAME = "saytype_prefs"
        private const val UPSTREAM_MODELS_API = "https://api.github.com/repos/dkaraush/tinyasr/contents/models"
        private const val SYNC_COOLDOWN_MS = 6L * 60L * 60L * 1000L

        private const val KEY_DEFAULT_TEXT_MODE = "default_text_mode"
        private const val KEY_AUTO_RETURN_IME = "auto_return_prev_ime"
        private const val KEY_TEXT_KB_LANG = "text_kb_lang"
        private const val KEY_ACTIVE_MODEL = "active_model_id"
        private const val KEY_ACTIVE_LANG = "active_lang_code"
        private const val KEY_AUTO_START = "auto_start_recording"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_BEAM = "beam_width"
        private const val KEY_UI_STYLE = "ui_style_v3"
        private const val KEY_KB_HEIGHT = "keyboard_height_v3"
        private const val KEY_ONBOARDING_DONE = "onboarding_v3_done"

        private const val KEY_CACHED_CATALOG_JSON = "upstream_catalog_json"
        private const val KEY_LAST_SYNC_MS = "upstream_last_sync_ms"
        private const val KEY_INSTALLED_SHA_PREFIX = "model_sha_"
        private const val KEY_BRAIN_LOCAL_SHA_PREFIX = "brain_local_sha_"
        private const val KEY_BRAIN_REMOTE_SHA_PREFIX = "brain_remote_sha_"
    }
}