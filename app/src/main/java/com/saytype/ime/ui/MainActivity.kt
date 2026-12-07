package com.saytype.ime.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.saytype.ime.R
import com.saytype.ime.models.ModelCatalog
import com.saytype.ime.models.ModelRepository
import com.saytype.ime.models.ModelSpec
import com.saytype.ime.models.ReplacementRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var repo: ModelRepository
    private lateinit var replacementRepo: ReplacementRepository
    private lateinit var adapter: ModelsAdapter

    private lateinit var btnStepMic: TextView
    private lateinit var btnStepEnable: TextView
    private lateinit var btnStepSelect: TextView
    private lateinit var tvStorageUsed: TextView
    private lateinit var tvCurrentAppLang: TextView
    private lateinit var tvDictCount: TextView
    private lateinit var tvAppVersion: TextView
    private lateinit var tvCheckUpdateLabel: TextView

    private val downloadStates = mutableMapOf<String, DownloadProgress>()
    private var checkingUpdates = false

    data class DownloadProgress(
        val percent: Int,
        val stage: ModelRepository.DownloadStage
    )

    data class ReleaseInfo(
        val tagName: String,
        val htmlUrl: String,
        val notes: String
    )

    private val appLanguages = listOf(
        "" to "System Default",
        "fa" to "فارسی",
        "en" to "English",
        "ar" to "العربية",
        "tr" to "Türkçe",
        "ru" to "Русский",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch"
    )

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            refreshSetupStatus()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        repo = ModelRepository(applicationContext)
        replacementRepo = ReplacementRepository(applicationContext)

        btnStepMic = findViewById(R.id.btnStepMic)
        btnStepEnable = findViewById(R.id.btnStepEnable)
        btnStepSelect = findViewById(R.id.btnStepSelect)
        tvStorageUsed = findViewById(R.id.tvStorageUsed)
        tvCurrentAppLang = findViewById(R.id.tvCurrentAppLang)
        tvDictCount = findViewById(R.id.tvDictCount)
        tvAppVersion = findViewById(R.id.tvAppVersion)
        tvCheckUpdateLabel = findViewById(R.id.tvCheckUpdateLabel)

        tvAppVersion.text = getString(R.string.version_label, getAppVersionName())

        btnStepMic.setOnClickListener {
            if (!hasMicPermission()) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        btnStepEnable.setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        btnStepSelect.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        findViewById<ImageButton>(R.id.btnTopLanguage).setOnClickListener {
            showAppLanguageDialog()
        }
        findViewById<View>(R.id.rowAppLang).setOnClickListener {
            showAppLanguageDialog()
        }

        findViewById<View>(R.id.rowCustomDict).setOnClickListener {
            showCustomDictionaryDialog()
        }

        findViewById<View>(R.id.tvRepoLink)?.setOnClickListener {
            openUrl(GITHUB_REPO_URL)
        }
        findViewById<View>(R.id.btnStarGithub).setOnClickListener {
            openUrl(GITHUB_REPO_URL)
        }
        findViewById<View>(R.id.btnCheckUpdate).setOnClickListener {
            checkForUpdates()
        }

        val swAutoStart = findViewById<MaterialSwitch>(R.id.swAutoStart)
        swAutoStart.isChecked = repo.getAutoStartOnOpen()
        swAutoStart.setOnCheckedChangeListener { _, isChecked ->
            repo.setAutoStartOnOpen(isChecked)
        }

        val swHaptics = findViewById<MaterialSwitch>(R.id.swHaptics)
        swHaptics.isChecked = repo.getHapticsEnabled()
        swHaptics.setOnCheckedChangeListener { _, isChecked ->
            repo.setHapticsEnabled(isChecked)
        }

        val swHighAccuracy = findViewById<MaterialSwitch>(R.id.swHighAccuracy)
        swHighAccuracy.isChecked = repo.getBeamWidth() >= 4
        swHighAccuracy.setOnCheckedChangeListener { _, isChecked ->
            repo.setBeamWidth(if (isChecked) 4 else 1)
        }

        val swDefaultTextMode = findViewById<MaterialSwitch>(R.id.swDefaultTextMode)
        swDefaultTextMode.isChecked = repo.getDefaultTextMode()
        swDefaultTextMode.setOnCheckedChangeListener { _, isChecked ->
            repo.setDefaultTextMode(isChecked)
        }

        val swAutoReturnIme = findViewById<MaterialSwitch>(R.id.swAutoReturnIme)
        swAutoReturnIme.isChecked = repo.getAutoReturnToPrevIme()
        swAutoReturnIme.setOnCheckedChangeListener { _, isChecked ->
            repo.setAutoReturnToPrevIme(isChecked)
        }

        findViewById<View>(R.id.rowVoiceEngine).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }

        val rvModels = findViewById<RecyclerView>(R.id.rvModels)
        rvModels.layoutManager = LinearLayoutManager(this)
        adapter = ModelsAdapter()
        rvModels.adapter = adapter

        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            refreshSetupStatus()
        }
    }

    private fun refreshAll() {
        refreshSetupStatus()
        refreshStorageLabel()
        refreshAppLanguageLabel()
        refreshDictCountLabel()
        adapter.notifyDataSetChanged()
    }

    private fun refreshDictCountLabel() {
        val count = replacementRepo.getRules().size
        tvDictCount.text = getString(R.string.dict_count, count)
    }

    private fun showCustomDictionaryDialog() {
        val rules = replacementRepo.getRules()
        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.pref_custom_dict)
            .setPositiveButton(R.string.dict_add) { _, _ ->
                showAddReplacementDialog()
            }
            .setNegativeButton(R.string.action_cancel, null)

        if (rules.isEmpty()) {
            builder.setMessage(R.string.dict_empty)
        } else {
            val labels = rules.map { "${it.from}  →  ${it.to}" }.toTypedArray()
            builder.setItems(labels) { _, which ->
                val chosen = rules[which]
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.btn_delete)
                    .setMessage(getString(R.string.dict_delete_confirm, chosen.from, chosen.to))
                    .setNegativeButton(R.string.action_cancel, null)
                    .setPositiveButton(R.string.btn_delete) { _, _ ->
                        replacementRepo.removeRule(chosen.from)
                        refreshDictCountLabel()
                        showCustomDictionaryDialog()
                    }
                    .show()
            }
        }
        builder.show()
    }

    private fun showAddReplacementDialog() {
        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * density).toInt(), pad, 0)
        }
        val etFrom = EditText(this).apply {
            hint = getString(R.string.dict_from_hint)
            isSingleLine = true
        }
        val etTo = EditText(this).apply {
            hint = getString(R.string.dict_to_hint)
            isSingleLine = true
        }
        container.addView(etFrom)
        container.addView(etTo)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dict_add)
            .setView(container)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.dict_save) { _, _ ->
                val f = etFrom.text.toString().trim()
                val t = etTo.text.toString().trim()
                if (f.isNotEmpty() && t.isNotEmpty()) {
                    replacementRepo.addRule(f, t)
                    refreshDictCountLabel()
                }
            }
            .show()
    }

    private fun getAppVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0)
            }
            info.versionName ?: "2.0.0"
        } catch (_: Exception) {
            "2.0.0"
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(this, url, Toast.LENGTH_SHORT).show()
        }
    }

    private fun checkForUpdates() {
        if (checkingUpdates) return
        checkingUpdates = true
        tvCheckUpdateLabel.text = getString(R.string.checking_update)

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { fetchLatestRelease() }
            checkingUpdates = false
            tvCheckUpdateLabel.text = getString(R.string.btn_check_update)

            val currentVersion = getAppVersionName()
            when {
                result == null -> {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.update_check_failed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                result.tagName.isEmpty() || !VersionUtils.isNewerVersion(result.tagName, currentVersion) -> {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.update_up_to_date, currentVersion),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                else -> {
                    val body = result.notes.trim().take(360)
                    val msg = if (body.isNotEmpty()) {
                        "${getString(R.string.update_available_msg)}\n\n$body"
                    } else {
                        getString(R.string.update_available_msg)
                    }
                    MaterialAlertDialogBuilder(this@MainActivity)
                        .setTitle(getString(R.string.update_available_title, result.tagName))
                        .setMessage(msg)
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.update_download_now) { _, _ ->
                            openUrl(result.htmlUrl.ifBlank { GITHUB_RELEASES_URL })
                        }
                        .show()
                }
            }
        }
    }

    private fun fetchLatestRelease(): ReleaseInfo? {
        return try {
            val conn = (URL(GITHUB_LATEST_API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "SayType-Android")
            }
            try {
                val code = conn.responseCode
                if (code == 404) {
                    return ReleaseInfo("", GITHUB_RELEASES_URL, "")
                }
                if (code !in 200..299) return null
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(raw)
                ReleaseInfo(
                    tagName = json.optString("tag_name", ""),
                    htmlUrl = json.optString("html_url", GITHUB_RELEASES_URL),
                    notes = json.optString("body", "")
                )
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun refreshSetupStatus() {
        val micOk = hasMicPermission()
        val imeEnabled = isImeEnabled()
        val imeSelected = isImeSelected()

        styleStepButton(btnStepMic, micOk, getString(R.string.action_grant))
        styleStepButton(btnStepEnable, imeEnabled, getString(R.string.action_open))
        styleStepButton(btnStepSelect, imeSelected, getString(R.string.action_switch))
    }

    private fun styleStepButton(btn: TextView, done: Boolean, actionLabel: String) {
        if (done) {
            btn.text = getString(R.string.status_done)
            btn.setTextColor(ContextCompat.getColor(this, R.color.vk_success))
            btn.setBackgroundColor(ContextCompat.getColor(this, R.color.vk_success_soft))
        } else {
            btn.text = actionLabel
            btn.setTextColor(ContextCompat.getColor(this, R.color.vk_accent))
            btn.background = ContextCompat.getDrawable(this, R.drawable.bg_lang_chip)
        }
    }

    private fun refreshStorageLabel() {
        val bytes = repo.getTotalStorageBytes()
        val mb = bytes / (1024.0 * 1024.0)
        val formatted = String.format(Locale.US, "%.1f MB", mb)
        tvStorageUsed.text = getString(R.string.storage_used, formatted)
    }

    private fun refreshAppLanguageLabel() {
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val matched = appLanguages.firstOrNull { it.first.isNotEmpty() && currentTags.startsWith(it.first) }
        tvCurrentAppLang.text = matched?.second ?: appLanguages.first().second
    }

    private fun showAppLanguageDialog() {
        val labels = appLanguages.map { it.second }.toTypedArray()
        val currentTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        val checked = appLanguages.indexOfFirst {
            it.first.isNotEmpty() && currentTags.startsWith(it.first)
        }.takeIf { it >= 0 } ?: 0

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.pref_app_lang)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val tag = appLanguages[which].first
                val locales = if (tag.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(tag)
                }
                AppCompatDelegate.setApplicationLocales(locales)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun isImeEnabled(): Boolean {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == packageName }
    }

    private fun isImeSelected(): Boolean {
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        return current?.startsWith("$packageName/") == true
    }

    private fun startDownload(spec: ModelSpec) {
        if (downloadStates.containsKey(spec.id)) return
        downloadStates[spec.id] = DownloadProgress(0, ModelRepository.DownloadStage.DOWNLOADING)
        adapter.notifyDataSetChanged()

        lifecycleScope.launch {
            val result = repo.downloadModel(spec) { pct, stage ->
                runOnUiThread {
                    downloadStates[spec.id] = DownloadProgress(pct, stage)
                    adapter.notifyDataSetChanged()
                }
            }
            downloadStates.remove(spec.id)
            if (result.isFailure) {
                val msg = result.exceptionOrNull()?.message ?: "Network error"
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.toast_download_failed, msg),
                    Toast.LENGTH_LONG
                ).show()
            }
            refreshStorageLabel()
            adapter.notifyDataSetChanged()
        }
    }

    private fun confirmDelete(spec: ModelSpec) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.confirm_delete_title)
            .setMessage(getString(R.string.confirm_delete_msg, spec.title))
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                repo.deleteModel(spec.id)
                refreshStorageLabel()
                adapter.notifyDataSetChanged()
            }
            .show()
    }

    inner class ModelsAdapter : RecyclerView.Adapter<ModelsAdapter.VH>() {

        private val items = ModelCatalog.models

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvTitle: TextView = view.findViewById(R.id.tvModelTitle)
            val tvSubtitle: TextView = view.findViewById(R.id.tvModelSubtitle)
            val tvSize: TextView = view.findViewById(R.id.tvModelSize)
            val btnAction: TextView = view.findViewById(R.id.btnModelAction)
            val btnDelete: ImageButton = view.findViewById(R.id.btnModelDelete)
            val progressBox: View = view.findViewById(R.id.progressBox)
            val progressBar: LinearProgressIndicator = view.findViewById(R.id.progressBar)
            val tvProgressLabel: TextView = view.findViewById(R.id.tvProgressLabel)
            val langPillsScroll: HorizontalScrollView = view.findViewById(R.id.langPillsScroll)
            val langPillsContainer: LinearLayout = view.findViewById(R.id.langPillsContainer)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_model, parent, false)
            return VH(v)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val spec = items[position]
            val installed = repo.isInstalled(spec.id)
            val activeModelId = repo.getActiveModelId()
            val isActive = installed && activeModelId == spec.id
            val dl = downloadStates[spec.id]

            holder.tvTitle.text = spec.title
            holder.tvSubtitle.text = spec.subtitle
            holder.tvSize.text = if (installed) {
                val diskMb = repo.getInstalledSizeBytes(spec.id) / (1024.0 * 1024.0)
                String.format(Locale.US, "%.1f MB", diskMb)
            } else {
                String.format(Locale.US, "%.1f MB", spec.sizeMb)
            }

            if (dl != null) {
                holder.progressBox.visibility = View.VISIBLE
                holder.progressBar.isIndeterminate = dl.stage == ModelRepository.DownloadStage.EXTRACTING
                holder.progressBar.progress = dl.percent
                holder.tvProgressLabel.text = if (dl.stage == ModelRepository.DownloadStage.EXTRACTING) {
                    getString(R.string.stage_extracting)
                } else {
                    getString(R.string.stage_downloading, dl.percent)
                }
                holder.btnAction.visibility = View.GONE
                holder.btnDelete.visibility = View.GONE
                holder.langPillsScroll.visibility = View.GONE
                return
            }

            holder.progressBox.visibility = View.GONE
            holder.btnAction.visibility = View.VISIBLE

            if (!installed) {
                holder.btnDelete.visibility = View.GONE
                holder.langPillsScroll.visibility = View.GONE
                holder.btnAction.text = getString(R.string.btn_download)
                holder.btnAction.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.vk_accent))
                holder.btnAction.background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_lang_chip)
                holder.btnAction.setOnClickListener { startDownload(spec) }
            } else {
                holder.btnDelete.visibility = View.VISIBLE
                holder.btnDelete.setOnClickListener { confirmDelete(spec) }

                if (isActive) {
                    holder.btnAction.text = getString(R.string.btn_active)
                    holder.btnAction.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.vk_success))
                    holder.btnAction.setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.vk_success_soft))
                    holder.btnAction.setOnClickListener(null)
                    bindLanguagePills(holder, spec)
                } else {
                    holder.btnAction.text = getString(R.string.btn_use)
                    holder.btnAction.setTextColor(ContextCompat.getColor(this@MainActivity, R.color.vk_text_primary))
                    holder.btnAction.background = ContextCompat.getDrawable(this@MainActivity, R.drawable.bg_key_secondary)
                    holder.btnAction.setOnClickListener {
                        repo.setActiveModelId(spec.id)
                        notifyDataSetChanged()
                    }
                    holder.langPillsScroll.visibility = View.GONE
                }
            }
        }

        private fun bindLanguagePills(holder: VH, spec: ModelSpec) {
            if (spec.languages.size <= 1) {
                holder.langPillsScroll.visibility = View.GONE
                return
            }
            holder.langPillsScroll.visibility = View.VISIBLE
            holder.langPillsContainer.removeAllViews()

            val activeLang = repo.getActiveLanguage()
            val density = resources.displayMetrics.density
            val choices = mutableListOf<Pair<String, String>>()
            spec.languages.forEach { choices.add(it.code to it.nativeName) }
            choices.add("auto" to getString(R.string.lang_auto))

            for ((code, label) in choices) {
                val selected = activeLang == code
                val pill = TextView(this@MainActivity).apply {
                    text = label
                    textSize = 12.5f
                    setPadding(
                        (12 * density).toInt(),
                        (5 * density).toInt(),
                        (12 * density).toInt(),
                        (5 * density).toInt()
                    )
                    background = ContextCompat.getDrawable(
                        this@MainActivity,
                        if (selected) R.drawable.bg_lang_chip else R.drawable.bg_key_secondary
                    )
                    setTextColor(
                        ContextCompat.getColor(
                            this@MainActivity,
                            if (selected) R.color.vk_accent else R.color.vk_text_secondary
                        )
                    )
                    setOnClickListener {
                        repo.setActiveLanguage(code)
                        notifyDataSetChanged()
                    }
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = (6 * density).toInt()
                }
                holder.langPillsContainer.addView(pill, lp)
            }
        }
    }

    companion object {
        private const val GITHUB_REPO_URL = "https://github.com/CyberRhythm/SayType"
        private const val GITHUB_RELEASES_URL = "https://github.com/CyberRhythm/SayType/releases/latest"
        private const val GITHUB_LATEST_API = "https://api.github.com/repos/CyberRhythm/SayType/releases/latest"
    }
}