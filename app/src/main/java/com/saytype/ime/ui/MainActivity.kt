package com.saytype.ime.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.saytype.ime.R
import com.saytype.ime.models.BrainAsset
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

    private data class DownloadState(
        val percent: Int,
        val stage: ModelRepository.DownloadStage
    )

    private enum class ModelFilter { ALL, INSTALLED, UPDATES }

    private lateinit var repo: ModelRepository
    private lateinit var replacementRepo: ReplacementRepository
    private lateinit var rootContainer: FrameLayout

    private var palette: ThemePalette = SayTypeTheme.palette(UiStyle.ORIGINAL)
    private var inOnboarding: Boolean = false
    private var onboardingStep: Int = 0
    private var activeTab: Int = 0
    private var modelFilter: ModelFilter = ModelFilter.ALL
    private var modelSearchQuery: String = ""
    private var showAllOnboardingModels: Boolean = false
    private var isSyncingUpstream: Boolean = false
    private var checkingAppUpdate: Boolean = false

    private val downloadStates = mutableMapOf<String, DownloadState>()
    private val brainDownloadPct = mutableMapOf<BrainAsset, Int>()

    private val appLanguages = listOf(
        "en" to "English",
        "fa" to "فارسی",
        "ar" to "العربية",
        "tr" to "Türkçe",
        "ru" to "Русский",
        "es" to "Español",
        "fr" to "Français",
        "de" to "Deutsch"
    )

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { renderScreen() }

    private val density: Float get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = ModelRepository(applicationContext)
        replacementRepo = ReplacementRepository(applicationContext)

        if (savedInstanceState != null) {
            inOnboarding = savedInstanceState.getBoolean(STATE_IN_ONBOARDING, !repo.isOnboardingDone())
            onboardingStep = savedInstanceState.getInt(STATE_ONBOARDING_STEP, 0)
            activeTab = savedInstanceState.getInt(STATE_ACTIVE_TAB, 0)
        } else {
            inOnboarding = !repo.isOnboardingDone()
            onboardingStep = 0
            activeTab = 0
        }

        rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }
        setContentView(rootContainer)

        renderScreen()
        triggerUpstreamSync(force = !repo.isAllBrainReady())
    }

    override fun onResume() {
        super.onResume()
        if (!inOnboarding && activeTab == 0) {
            renderScreen()
            if (!repo.isAllBrainReady() && !isSyncingUpstream) {
                triggerUpstreamSync(force = true)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_IN_ONBOARDING, inOnboarding)
        outState.putInt(STATE_ONBOARDING_STEP, onboardingStep)
        outState.putInt(STATE_ACTIVE_TAB, activeTab)
    }

    private fun applySystemBars() {
        try {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.imeBg
            val ctrl = WindowCompat.getInsetsController(window, window.decorView)
            ctrl.isAppearanceLightStatusBars = palette.isLight
            ctrl.isAppearanceLightNavigationBars = palette.isLight
        } catch (_: Exception) {
        }
    }

    private fun renderScreen() {
        palette = SayTypeTheme.palette(repo.getUiStyle())
        applySystemBars()
        rootContainer.removeAllViews()
        rootContainer.setBackgroundColor(palette.bg)

        try {
            if (inOnboarding) {
                rootContainer.addView(buildOnboardingRoot())
            } else {
                rootContainer.addView(buildMainAppRoot())
            }
        } catch (t: Throwable) {
            val box = ScrollView(this).apply { setPadding(dp(16), dp(24), dp(16), dp(24)) }
            box.addView(TextView(this).apply {
                text = "UI Error: ${t.javaClass.simpleName}: ${t.message}\n\n${t.stackTraceToString().take(900)}"
                setTextColor(palette.danger)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            })
            rootContainer.addView(box)
        }
    }

    private fun buildOnboardingRoot(): View {
        val labelTf = if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setPadding(dp(16), dp(14), dp(16), dp(16))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        topBar.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(8) }
        })
        topBar.addView(TextView(this).apply {
            text = "SayType"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTypeface(labelTf, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        topBar.addView(TextView(this).apply {
            text = V3Strings.badgeLocal(this@MainActivity)
            setTextColor(palette.success)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            setTypeface(labelTf, Typeface.BOLD)
            background = rectBg(palette.successSoft, palette.success, dpF(12f))
            setPadding(dp(9), dp(4), dp(9), dp(4))
        })
        root.addView(topBar)

        val stepBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(14)
                bottomMargin = dp(14)
            }
        }
        val stepTitles = listOf(
            V3Strings.stepLang(this),
            V3Strings.stepInterface(this),
            V3Strings.stepModels(this)
        )
        stepTitles.forEachIndexed { idx, title ->
            val isCurrent = idx == onboardingStep
            val isDone = idx < onboardingStep
            val pill = TextView(this).apply {
                text = if (isDone) "✓ $title" else "${idx + 1}. $title"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(labelTf, Typeface.BOLD)
                setPadding(dp(12), dp(6), dp(12), dp(6))
                setTextColor(
                    when {
                        isCurrent -> palette.onAccent
                        isDone -> palette.success
                        else -> palette.textSecondary
                    }
                )
                background = rectBg(
                    when {
                        isCurrent -> palette.accent
                        isDone -> palette.successSoft
                        else -> palette.surface
                    },
                    if (isCurrent) 0 else palette.border,
                    if (palette.style == UiStyle.COCKPIT) dpF(4f) else dpF(16f)
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(4)
                    marginEnd = dp(4)
                }
                setOnClickListener {
                    onboardingStep = idx
                    renderScreen()
                    if (onboardingStep == 2 && !repo.isAllBrainReady() && !isSyncingUpstream) {
                        triggerUpstreamSync(force = true)
                    }
                }
            }
            stepBar.addView(pill)
        }
        root.addView(stepBar)

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, dp(4), 0, dp(16))
        }

        when (onboardingStep) {
            0 -> buildOnboardingStepLanguage(content)
            1 -> buildOnboardingStepInterface(content)
            else -> buildOnboardingStepModels(content)
        }

        scroll.addView(content)
        root.addView(scroll)

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }

        val allBrainReady = repo.isAllBrainReady()
        val brainReadyCount = BrainAsset.entries.count { repo.isBrainAssetInstalled(it) }

        val leftBtn = TextView(this).apply {
            text = if (onboardingStep == 0) V3Strings.btnSkip(this@MainActivity) else V3Strings.btnBack(this@MainActivity)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(labelTf, Typeface.BOLD)
            background = rectBg(palette.surface, palette.border, dpF(palette.keyRadiusDp))
            setPadding(dp(16), dp(10), dp(16), dp(10))
            setOnClickListener {
                if (onboardingStep == 0) {
                    if (repo.isAllBrainReady()) {
                        repo.setOnboardingDone(true)
                        inOnboarding = false
                        renderScreen()
                    } else {
                        onboardingStep = 2
                        renderScreen()
                        if (!isSyncingUpstream) triggerUpstreamSync(force = true)
                    }
                } else {
                    onboardingStep--
                    renderScreen()
                }
            }
        }
        bottomBar.addView(leftBtn)
        bottomBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })

        val rightBtn = TextView(this).apply {
            text = when {
                onboardingStep < 2 -> V3Strings.btnContinue(this@MainActivity)
                allBrainReady -> V3Strings.btnFinish(this@MainActivity)
                isSyncingUpstream -> V3Strings.pick(
                    this@MainActivity,
                    "Downloading cores ($brainReadyCount/3)...",
                    "دانلود اجباری هسته‌ها ($brainReadyCount/3)..."
                )
                else -> V3Strings.pick(
                    this@MainActivity,
                    "Download Required Cores ($brainReadyCount/3)",
                    "دانلود هسته‌های اجباری ($brainReadyCount/3)"
                )
            }
            val blocked = onboardingStep == 2 && !allBrainReady && isSyncingUpstream
            setTextColor(if (blocked) palette.textSecondary else palette.onAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(labelTf, Typeface.BOLD)
            background = rectBg(
                if (blocked) palette.surfaceElevated else palette.accent,
                if (blocked) palette.border else 0,
                if (palette.style == UiStyle.COCKPIT) dpF(4f) else dpF(20f)
            )
            setPadding(dp(18), dp(11), dp(18), dp(11))
            setOnClickListener {
                if (onboardingStep < 2) {
                    onboardingStep++
                    renderScreen()
                    if (onboardingStep == 2 && !repo.isAllBrainReady() && !isSyncingUpstream) {
                        triggerUpstreamSync(force = true)
                    }
                } else if (repo.isAllBrainReady()) {
                    repo.setOnboardingDone(true)
                    inOnboarding = false
                    renderScreen()
                } else if (!isSyncingUpstream) {
                    triggerUpstreamSync(force = true)
                }
            }
        }
        bottomBar.addView(rightBtn)
        root.addView(bottomBar)
        return root
    }

    private fun buildOnboardingStepLanguage(parent: LinearLayout) {
        parent.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(10)
                bottomMargin = dp(12)
            }
        })
        parent.addView(TextView(this).apply {
            text = V3Strings.welcomeTitle(this@MainActivity)
            gravity = Gravity.CENTER
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTypeface(null, Typeface.BOLD)
        })
        parent.addView(TextView(this).apply {
            text = V3Strings.welcomeSubtitle(this@MainActivity)
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(20)
            }
        })

        val currentTag = getCurrentAppLangTag()
        for (i in appLanguages.indices step 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            for (c in 0..1) {
                val item = appLanguages.getOrNull(i + c)
                if (item != null) {
                    val selected = currentTag == item.first
                    row.addView(TextView(this).apply {
                        text = if (selected) "${item.second}  ✓" else item.second
                        gravity = Gravity.CENTER
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                        setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                        setTextColor(if (selected) palette.onAccent else palette.textPrimary)
                        background = rectBg(
                            if (selected) palette.accent else palette.surface,
                            if (selected) 0 else palette.border,
                            dpF(palette.cardRadiusDp * 0.7f)
                        )
                        setPadding(dp(12), dp(14), dp(12), dp(14))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (c == 0) marginEnd = dp(8)
                        }
                        setOnClickListener { switchAppLanguageLive(item.first) }
                    })
                }
            }
            parent.addView(row)
        }
    }

    private fun buildOnboardingStepInterface(parent: LinearLayout) {
        parent.addView(TextView(this).apply {
            text = V3Strings.chooseUiTitle(this@MainActivity)
            gravity = Gravity.CENTER
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        })
        parent.addView(TextView(this).apply {
            text = V3Strings.chooseUiSubtitle(this@MainActivity)
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(16)
            }
        })
        parent.addView(buildFourThemeCardsGrid())
    }

    private fun buildOnboardingStepModels(parent: LinearLayout) {
        parent.addView(TextView(this).apply {
            text = V3Strings.setupModelsTitle(this@MainActivity)
            gravity = Gravity.CENTER
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            setTypeface(null, Typeface.BOLD)
        })
        parent.addView(TextView(this).apply {
            text = V3Strings.setupModelsSubtitle(this@MainActivity)
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
                bottomMargin = dp(14)
            }
        })

        parent.addView(buildBrainStatusCard())

        val modelsToShow = if (showAllOnboardingModels) {
            ModelCatalog.models
        } else {
            val installedIds = repo.getInstalledModels().map { it.id }.toSet()
            ModelCatalog.models.filter { it.id in setOf("fa", "en-fa", "ar", "tr-az", "en-ru-uk") || it.id in installedIds }
        }
        modelsToShow.forEach { spec ->
            parent.addView(buildModelCard(spec))
        }

        if (!showAllOnboardingModels && ModelCatalog.models.size > modelsToShow.size) {
            parent.addView(TextView(this).apply {
                text = V3Strings.pick(
                    this@MainActivity,
                    "Show all ${ModelCatalog.models.size} languages...",
                    "نمایش همه ${ModelCatalog.models.size} مدل زبانی..."
                )
                gravity = Gravity.CENTER
                setTextColor(palette.accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                setOnClickListener {
                    showAllOnboardingModels = true
                    renderScreen()
                }
            })
        }
    }

    private fun buildMainAppRoot(): View {
        val labelTf = if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(palette.imeBg)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        topBar.addView(ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(9) }
        })
        topBar.addView(TextView(this).apply {
            text = if (palette.style == UiStyle.COCKPIT) "SAYTYPE" else "SayType"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            setTypeface(labelTf, Typeface.BOLD)
        })
        topBar.addView(TextView(this).apply {
            text = "v${getAppVersionName()}"
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTypeface(labelTf, Typeface.BOLD)
            background = rectBg(
                palette.accentSoft,
                palette.accent,
                if (palette.style == UiStyle.COCKPIT) dpF(3f) else dpF(10f)
            )
            setPadding(dp(7), dp(2), dp(7), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
        })
        topBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })

        val updatesCount = repo.countAvailableModelUpdates()
        val activeId = repo.getActiveModelId()
        topBar.addView(TextView(this).apply {
            text = when {
                updatesCount > 0 -> "↑ $updatesCount"
                activeId != null -> activeId.uppercase(Locale.US)
                else -> "OFFLINE"
            }
            setTextColor(if (updatesCount > 0) palette.accent else palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(labelTf, Typeface.BOLD)
            background = rectBg(palette.surface, palette.border, dpF(palette.keyRadiusDp))
            setPadding(dp(9), dp(4), dp(9), dp(4))
            setOnClickListener {
                activeTab = 1
                renderScreen()
            }
        })
        wrapper.addView(topBar)

        wrapper.addView(View(this).apply {
            setBackgroundColor(if (palette.style == UiStyle.BENTO_DOCK) palette.accentSoft else palette.border)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        })

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val pageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(20))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        when (activeTab) {
            0 -> buildHomeTab(pageContainer)
            1 -> buildModelsTab(pageContainer)
            else -> buildSettingsTab(pageContainer)
        }

        scroll.addView(pageContainer)
        wrapper.addView(scroll)
        wrapper.addView(buildBottomNavBar())
        return wrapper
    }

    private fun buildBottomNavBar(): View {
        val labelTf = if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT
        val outer = FrameLayout(this).apply {
            setBackgroundColor(if (palette.style == UiStyle.BENTO_DOCK) palette.bg else palette.imeBg)
            val vPad = if (palette.style == UiStyle.BENTO_DOCK) dp(10) else dp(6)
            val hPad = if (palette.style == UiStyle.BENTO_DOCK) dp(18) else dp(10)
            setPadding(hPad, vPad, hPad, vPad)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            val dockR = when (palette.style) {
                UiStyle.BENTO_DOCK -> dpF(26f)
                UiStyle.COCKPIT -> dpF(4f)
                else -> dpF(16f)
            }
            background = rectBg(palette.surface, palette.border, dockR)
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val updates = repo.countAvailableModelUpdates()
        val tabs = listOf(
            Triple(0, "⌂  ${V3Strings.tabHome(this)}", false),
            Triple(1, "◈  ${V3Strings.tabModels(this)}${if (updates > 0) " ($updates)" else ""}", updates > 0),
            Triple(2, "⚙  ${V3Strings.tabSettings(this)}", false)
        )

        tabs.forEach { (idx, label, hasBadge) ->
            val selected = activeTab == idx
            val pillR = when (palette.style) {
                UiStyle.BENTO_DOCK -> dpF(20f)
                UiStyle.COCKPIT -> dpF(3f)
                else -> dpF(12f)
            }
            dock.addView(TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(labelTf, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(
                    when {
                        selected -> palette.onAccent
                        hasBadge -> palette.accent
                        else -> palette.textSecondary
                    }
                )
                background = if (selected) rectBg(palette.accent, 0, pillR) else null
                setPadding(dp(8), dp(10), dp(8), dp(10))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (activeTab != idx) {
                        activeTab = idx
                        renderScreen()
                    }
                }
            })
        }

        outer.addView(dock)
        return outer
    }

    private fun buildHomeTab(parent: LinearLayout) {
        if (!repo.isAllBrainReady()) {
            parent.addView(buildBrainStatusCard())
        }

        val micOk = hasMicPermission()
        val imeEnabled = isImeEnabled()
        val imeSelected = isImeSelected()
        val allSetupDone = micOk && imeEnabled && imeSelected

        val setupCard = makeCard()
        if (allSetupDone) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(this).apply {
                text = "●"
                setTextColor(palette.success)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(8) }
            })
            row.addView(TextView(this).apply {
                text = V3Strings.readyTitle(this@MainActivity)
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(null, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = V3Strings.badgeLocal(this@MainActivity)
                setTextColor(palette.success)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                background = rectBg(palette.successSoft, palette.success, dpF(10f))
                setPadding(dp(8), dp(3), dp(8), dp(3))
            })
            setupCard.addView(row)
        } else {
            setupCard.addView(sectionHeader(V3Strings.setupRequired(this)))
            setupCard.addView(setupActionRow(V3Strings.stepMic(this), micOk, V3Strings.allowBtn(this)) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            })
            setupCard.addView(setupActionRow(V3Strings.stepEnableIme(this), imeEnabled, V3Strings.enableBtn(this)) {
                try { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) } catch (_: Exception) {}
            })
            setupCard.addView(setupActionRow(V3Strings.stepSelectIme(this), imeSelected, V3Strings.selectBtn(this)) {
                try { (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker() } catch (_: Exception) {}
            })
        }
        parent.addView(setupCard)

        val statusCard = makeCard()
        val activeId = repo.getActiveModelId()
        val activeSpec = ModelCatalog.findById(activeId)
        val updatesCount = repo.countAvailableModelUpdates()
        val brainReadyCount = BrainAsset.entries.count { repo.isBrainAssetInstalled(it) }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        infoCol.addView(TextView(this).apply {
            text = activeSpec?.title ?: V3Strings.pick(this@MainActivity, "No Voice Model Installed", "مدل صوتی نصب نشده است")
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(null, Typeface.BOLD)
        })
        infoCol.addView(TextView(this).apply {
            val activeLangLabel = ModelCatalog.displayNameForLang(repo.getActiveLanguage())
            text = if (activeSpec != null) {
                "${V3Strings.pick(this@MainActivity, "Language", "زبان فعال")}: $activeLangLabel  •  Brain: $brainReadyCount/3"
            } else {
                V3Strings.pick(this@MainActivity, "Tap Models to download Persian or 38+ languages", "برای دانلود مدل فارسی یا ۳۸+ زبان دیگر به بخش مدل‌ها بروید")
            }
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(3) }
        })
        topRow.addView(infoCol)

        topRow.addView(TextView(this).apply {
            text = if (updatesCount > 0) "${V3Strings.btnUpdate(this@MainActivity)} ($updatesCount)" else V3Strings.tabModels(this@MainActivity)
            setTextColor(if (updatesCount > 0 || activeSpec == null) palette.onAccent else palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            background = if (updatesCount > 0 || activeSpec == null) {
                rectBg(palette.accent, 0, dpF(palette.keyRadiusDp))
            } else {
                rectBg(palette.accentSoft, palette.accent, dpF(palette.keyRadiusDp))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener {
                activeTab = 1
                renderScreen()
            }
        })
        statusCard.addView(topRow)
        parent.addView(statusCard)

        val testCard = makeCard()
        testCard.addView(sectionHeader(V3Strings.quickTestTitle(this)))
        testCard.addView(EditText(this).apply {
            hint = V3Strings.quickTestHint(this@MainActivity)
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
            background = rectBg(palette.bg, palette.border, dpF(palette.keyRadiusDp))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        })
        parent.addView(testCard)
    }

    private fun buildModelsTab(parent: LinearLayout) {
        parent.addView(buildBrainStatusCard())

        val searchInput = EditText(this).apply {
            hint = V3Strings.searchModelsHint(this@MainActivity)
            setText(modelSearchQuery)
            setSelection(modelSearchQuery.length)
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            isSingleLine = true
            background = rectBg(palette.surface, palette.border, dpF(palette.cardRadiusDp * 0.7f))
            setPadding(dp(14), dp(11), dp(14), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        parent.addView(searchInput)

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        val updatesCount = repo.countAvailableModelUpdates()
        val filters = listOf(
            ModelFilter.ALL to "${V3Strings.filterAll(this)} (${ModelCatalog.models.size})",
            ModelFilter.INSTALLED to "${V3Strings.filterInstalled(this)} (${repo.getInstalledModels().size})",
            ModelFilter.UPDATES to V3Strings.filterUpdates(this, updatesCount)
        )
        filters.forEach { (f, title) ->
            val selected = modelFilter == f
            filterRow.addView(TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) palette.onAccent else palette.textSecondary)
                background = rectBg(
                    if (selected) palette.accent else palette.surface,
                    if (selected) 0 else palette.border,
                    dpF(palette.keyRadiusDp)
                )
                setPadding(dp(11), dp(6), dp(11), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(7) }
                setOnClickListener {
                    modelFilter = f
                    renderScreen()
                }
            })
        }
        parent.addView(filterRow)

        val listHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        fun populateFilteredModels() {
            listHolder.removeAllViews()
            val q = modelSearchQuery.trim().lowercase(Locale.ROOT)
            val filtered = ModelCatalog.models.filter { spec ->
                val matchesFilter = when (modelFilter) {
                    ModelFilter.ALL -> true
                    ModelFilter.INSTALLED -> repo.isInstalled(spec.id)
                    ModelFilter.UPDATES -> repo.hasModelUpdate(spec.id)
                }
                val matchesSearch = q.isEmpty() ||
                    spec.id.lowercase(Locale.ROOT).contains(q) ||
                    spec.title.lowercase(Locale.ROOT).contains(q) ||
                    spec.subtitle.lowercase(Locale.ROOT).contains(q)
                matchesFilter && matchesSearch
            }
            if (filtered.isEmpty()) {
                listHolder.addView(TextView(this).apply {
                    text = V3Strings.pick(this@MainActivity, "No matching models found.", "مدلی با این فیلتر پیدا نشد.")
                    gravity = Gravity.CENTER
                    setTextColor(palette.textSecondary)
                    setPadding(dp(12), dp(24), dp(12), dp(24))
                })
            } else {
                filtered.forEach { spec -> listHolder.addView(buildModelCard(spec)) }
            }
        }
        populateFilteredModels()
        parent.addView(listHolder)

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                modelSearchQuery = s?.toString().orEmpty()
                populateFilteredModels()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun buildBrainStatusCard(): View {
        val allReady = repo.isAllBrainReady()
        val card = makeCard(strokeOverride = if (allReady) palette.border else palette.accent)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = V3Strings.brainCoreTitle(this@MainActivity)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        header.addView(TextView(this).apply {
            text = if (isSyncingUpstream) V3Strings.syncing(this@MainActivity) else V3Strings.btnSyncNow(this@MainActivity)
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(null, Typeface.BOLD)
            background = rectBg(palette.accentSoft, palette.accent, dpF(palette.keyRadiusDp))
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { triggerUpstreamSync(force = true) }
        })
        card.addView(header)

        if (!allReady) {
            card.addView(TextView(this).apply {
                text = V3Strings.pick(
                    this@MainActivity,
                    "All 3 core brain files are required and download automatically.",
                    "دانلود هر ۳ هسته مغز اجباری است و به‌صورت خودکار انجام می‌شود."
                )
                setTextColor(palette.accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            })
        }

        val pills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        BrainAsset.entries.forEach { asset ->
            val ok = repo.isBrainAssetInstalled(asset)
            val pct = brainDownloadPct[asset]
            pills.addView(TextView(this).apply {
                text = when {
                    pct != null && pct in 0..99 -> "${asset.label} $pct%"
                    ok -> "${asset.label} ✓"
                    isSyncingUpstream -> "${asset.label} ..."
                    else -> "${asset.label} !"
                }
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, Typeface.BOLD)
                setTextColor(if (ok) palette.success else palette.accent)
                background = rectBg(
                    if (ok) palette.successSoft else palette.bg,
                    if (ok) palette.success else palette.border,
                    dpF(palette.keyRadiusDp)
                )
                setPadding(dp(6), dp(6), dp(6), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(5)
                }
            })
        }
        card.addView(pills)
        return card
    }

    private fun buildModelCard(spec: ModelSpec): View {
        val installed = repo.isInstalled(spec.id)
        val isActive = installed && repo.getActiveModelId() == spec.id
        val hasUpdate = installed && repo.hasModelUpdate(spec.id)
        val dlState = downloadStates[spec.id]

        val card = makeCard(strokeOverride = if (isActive) palette.accent else palette.border)
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val info = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        }
        info.addView(TextView(this).apply {
            text = spec.title
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTypeface(null, Typeface.BOLD)
        })
        info.addView(TextView(this).apply {
            text = spec.subtitle
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        })
        info.addView(TextView(this).apply {
            val sizeText = String.format(Locale.US, "%.1f MB", spec.sizeMb)
            text = if (hasUpdate) "$sizeText  •  ${V3Strings.updateAvailableHint(this@MainActivity)}" else sizeText
            setTextColor(if (hasUpdate) palette.accent else palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(3) }
        })
        topRow.addView(info)

        if (dlState != null) {
            topRow.addView(TextView(this).apply {
                text = "${dlState.percent}%"
                setTextColor(palette.accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
            })
        } else {
            if (hasUpdate) {
                topRow.addView(TextView(this).apply {
                    text = V3Strings.btnUpdate(this@MainActivity)
                    setTextColor(palette.onAccent)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTypeface(null, Typeface.BOLD)
                    background = rectBg(palette.accent, 0, dpF(palette.keyRadiusDp))
                    setPadding(dp(12), dp(7), dp(12), dp(7))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(6) }
                    setOnClickListener { startModelDownload(spec) }
                })
            }

            topRow.addView(TextView(this).apply {
                text = when {
                    isActive -> V3Strings.btnActive(this@MainActivity)
                    installed -> V3Strings.btnUse(this@MainActivity)
                    else -> V3Strings.btnDownload(this@MainActivity)
                }
                setTextColor(
                    when {
                        isActive -> palette.success
                        installed -> palette.accent
                        else -> palette.onAccent
                    }
                )
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, Typeface.BOLD)
                background = when {
                    isActive -> rectBg(palette.successSoft, palette.success, dpF(palette.keyRadiusDp))
                    installed -> rectBg(palette.accentSoft, palette.accent, dpF(palette.keyRadiusDp))
                    else -> rectBg(palette.accent, 0, dpF(palette.keyRadiusDp))
                }
                setPadding(dp(12), dp(7), dp(12), dp(7))
                setOnClickListener {
                    if (installed) {
                        repo.setActiveModelId(spec.id)
                        renderScreen()
                    } else {
                        startModelDownload(spec)
                    }
                }
            })

            if (installed) {
                topRow.addView(ImageButton(this).apply {
                    setImageResource(R.drawable.ic_delete)
                    setColorFilter(palette.danger)
                    background = rectBg(palette.dangerSoft, 0, dpF(palette.keyRadiusDp))
                    setPadding(dp(7), dp(7), dp(7), dp(7))
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginStart = dp(6) }
                    setOnClickListener {
                        repo.deleteModel(spec.id)
                        renderScreen()
                    }
                })
            }
        }
        card.addView(topRow)

        if (dlState != null) {
            card.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = dlState.percent
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(8)
                ).apply { topMargin = dp(8) }
            })
        }

        if (isActive && spec.languages.isNotEmpty()) {
            val activeLang = repo.getActiveLanguage()
            val hsv = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(10) }
            }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val langOptions = spec.languages.map { it.code to it.nativeName }.toMutableList()
            if (spec.languages.size > 1) langOptions.add("auto" to getString(R.string.lang_auto))

            langOptions.forEach { (code, label) ->
                val selected = activeLang.equals(code, ignoreCase = true)
                row.addView(TextView(this).apply {
                    text = label
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                    setTextColor(if (selected) palette.onAccent else palette.textSecondary)
                    background = rectBg(
                        if (selected) palette.accent else palette.bg,
                        if (selected) 0 else palette.border,
                        dpF(palette.keyRadiusDp)
                    )
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = dp(6) }
                    setOnClickListener {
                        repo.setActiveLanguage(code)
                        renderScreen()
                    }
                })
            }
            hsv.addView(row)
            card.addView(hsv)
        }

        return card
    }

    private fun buildSettingsTab(parent: LinearLayout) {
        val uiCard = makeCard()
        uiCard.addView(sectionHeader(V3Strings.secAppearance(this)))

        uiCard.addView(TextView(this).apply {
            text = V3Strings.appLanguageLabel(this@MainActivity)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
        })
        val currentTag = getCurrentAppLangTag()
        val langScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
        }
        val langRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        appLanguages.forEach { (code, name) ->
            val selected = currentTag == code
            langRow.addView(TextView(this).apply {
                text = name
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) palette.onAccent else palette.textPrimary)
                background = rectBg(
                    if (selected) palette.accent else palette.bg,
                    if (selected) 0 else palette.border,
                    dpF(palette.keyRadiusDp)
                )
                setPadding(dp(12), dp(7), dp(12), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(6) }
                setOnClickListener { switchAppLanguageLive(code) }
            })
        }
        langScroll.addView(langRow)
        uiCard.addView(langScroll)

        uiCard.addView(buildFourThemeCardsGrid())

        uiCard.addView(TextView(this).apply {
            text = V3Strings.kbHeightTitle(this@MainActivity)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12); bottomMargin = dp(6) }
        })
        val currentHeight = repo.getKeyboardHeight()
        val heightRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        KeyboardHeightPreset.entries.forEach { preset ->
            val selected = preset == currentHeight
            heightRow.addView(TextView(this).apply {
                text = V3Strings.kbHeightLabel(this@MainActivity, preset)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) palette.onAccent else palette.textPrimary)
                background = rectBg(
                    if (selected) palette.accent else palette.bg,
                    if (selected) 0 else palette.border,
                    dpF(palette.keyRadiusDp)
                )
                setPadding(dp(6), dp(8), dp(6), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(5)
                }
                setOnClickListener {
                    repo.setKeyboardHeight(preset)
                    renderScreen()
                }
            })
        }
        uiCard.addView(heightRow)
        parent.addView(uiCard)

        val behaviorCard = makeCard()
        behaviorCard.addView(sectionHeader(V3Strings.secBehavior(this)))
        behaviorCard.addView(toggleRow(V3Strings.optDefaultText(this), repo.getDefaultTextMode()) {
            repo.setDefaultTextMode(it)
        })
        behaviorCard.addView(toggleRow(V3Strings.optAutoStart(this), repo.getAutoStartOnOpen()) {
            repo.setAutoStartOnOpen(it)
        })
        behaviorCard.addView(toggleRow(V3Strings.optAutoReturn(this), repo.getAutoReturnToPrevIme()) {
            repo.setAutoReturnToPrevIme(it)
        })
        behaviorCard.addView(toggleRow(V3Strings.optHaptics(this), repo.getHapticsEnabled()) {
            repo.setHapticsEnabled(it)
        })

        behaviorCard.addView(TextView(this).apply {
            text = V3Strings.optBeam(this@MainActivity)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
        })
        val currentBeam = repo.getBeamWidth()
        val beamRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(1 to "Fast (1)", 2 to "Balanced (2)", 4 to "Best (4)").forEach { (b, lbl) ->
            val selected = currentBeam == b
            beamRow.addView(TextView(this).apply {
                text = lbl
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) palette.onAccent else palette.textPrimary)
                background = rectBg(
                    if (selected) palette.accent else palette.bg,
                    if (selected) 0 else palette.border,
                    dpF(palette.keyRadiusDp)
                )
                setPadding(dp(8), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    repo.setBeamWidth(b)
                    renderScreen()
                }
            })
        }
        behaviorCard.addView(beamRow)
        parent.addView(behaviorCard)

        val dictCard = makeCard()
        dictCard.addView(sectionHeader(V3Strings.secDictionary(this)))
        val addRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(8) }
        }
        val etFrom = EditText(this).apply {
            hint = V3Strings.dictFromHint(this@MainActivity)
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isSingleLine = true
            background = rectBg(palette.bg, palette.border, dpF(palette.keyRadiusDp))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        val etTo = EditText(this).apply {
            hint = V3Strings.dictToHint(this@MainActivity)
            setHintTextColor(palette.textSecondary)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            isSingleLine = true
            background = rectBg(palette.bg, palette.border, dpF(palette.keyRadiusDp))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        val btnAddRule = TextView(this).apply {
            text = V3Strings.btnAdd(this@MainActivity)
            setTextColor(palette.onAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            background = rectBg(palette.accent, 0, dpF(palette.keyRadiusDp))
            setPadding(dp(12), dp(9), dp(12), dp(9))
            setOnClickListener {
                val f = etFrom.text.toString().trim()
                val t = etTo.text.toString().trim()
                if (f.isNotEmpty() && t.isNotEmpty()) {
                    replacementRepo.addRule(f, t)
                    renderScreen()
                }
            }
        }
        addRow.addView(etFrom)
        addRow.addView(etTo)
        addRow.addView(btnAddRule)
        dictCard.addView(addRow)

        replacementRepo.getRules().forEach { rule ->
            val rRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rectBg(palette.bg, palette.border, dpF(palette.keyRadiusDp))
                setPadding(dp(10), dp(7), dp(8), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
            }
            rRow.addView(TextView(this).apply {
                text = "${rule.from}  →  ${rule.to}"
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            rRow.addView(TextView(this).apply {
                text = "✕"
                setTextColor(palette.danger)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                setOnClickListener {
                    replacementRepo.removeRule(rule.from)
                    renderScreen()
                }
            })
            dictCard.addView(rRow)
        }
        parent.addView(dictCard)

        val aboutCard = makeCard()
        aboutCard.addView(sectionHeader(V3Strings.secAbout(this)))

        aboutCard.addView(fullWidthActionButton(
            if (checkingAppUpdate) V3Strings.syncing(this) else "${V3Strings.btnCheckAppUpdate(this)} (v${getAppVersionName()})",
            accentStyle = false
        ) { checkForAppUpdates() })

        aboutCard.addView(fullWidthActionButton(V3Strings.btnReplayWizard(this), accentStyle = false) {
            inOnboarding = true
            onboardingStep = 0
            renderScreen()
        })

        aboutCard.addView(fullWidthActionButton(V3Strings.btnStarGithub(this), accentStyle = true) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/CyberRhythm/SayType")))
        })
        parent.addView(aboutCard)
    }

    private fun buildFourThemeCardsGrid(): View {
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val activeStyle = repo.getUiStyle()
        val styles = UiStyle.entries

        for (i in styles.indices step 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }
            for (c in 0..1) {
                val st = styles.getOrNull(i + c) ?: continue
                val selected = st == activeStyle
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = rectBg(
                        palette.bg,
                        if (selected) palette.accent else palette.border,
                        dpF(palette.cardRadiusDp * 0.8f),
                        strokeDp = if (selected) 2f else 1f
                    )
                    setPadding(dp(8), dp(8), dp(8), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c == 0) marginEnd = dp(8)
                    }
                    setOnClickListener {
                        if (repo.getUiStyle() != st) {
                            repo.setUiStyle(st)
                            renderScreen()
                        }
                    }
                }
                card.addView(MiniThemePreviewView(this, st).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(70)
                    )
                })
                card.addView(TextView(this).apply {
                    text = if (selected) "${st.displayName}  ✓" else st.displayName
                    setTextColor(if (selected) palette.accent else palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    setTypeface(null, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(7) }
                })
                card.addView(TextView(this).apply {
                    text = V3Strings.uiDesc(this@MainActivity, st)
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    maxLines = 2
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(2) }
                })
                row.addView(card)
            }
            container.addView(row)
        }
        return container
    }

    private fun makeCard(strokeOverride: Int = palette.border): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rectBg(palette.surface, strokeOverride, dpF(palette.cardRadiusDp))
        setPadding(dp(14), dp(14), dp(14), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun sectionHeader(title: String): TextView = TextView(this).apply {
        text = title
        setTextColor(palette.textPrimary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTypeface(if (palette.useMonospaceLabels) Typeface.MONOSPACE else Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun setupActionRow(label: String, done: Boolean, actionText: String, onClick: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        row.addView(TextView(this).apply {
            text = label
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(TextView(this).apply {
            text = if (done) V3Strings.doneBadge(this@MainActivity) else actionText
            setTextColor(if (done) palette.success else palette.onAccent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTypeface(null, Typeface.BOLD)
            background = if (done) {
                rectBg(palette.successSoft, palette.success, dpF(palette.keyRadiusDp))
            } else {
                rectBg(palette.accent, 0, dpF(palette.keyRadiusDp))
            }
            setPadding(dp(12), dp(7), dp(12), dp(7))
            if (!done) setOnClickListener { onClick() }
        })
        return row
    }

    private fun toggleRow(label: String, checked: Boolean, onChanged: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        row.addView(TextView(this).apply {
            text = label
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(10)
            }
        })
        row.addView(SwitchCompat(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        })
        return row
    }

    private fun fullWidthActionButton(textLabel: String, accentStyle: Boolean, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = textLabel
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (accentStyle) palette.onAccent else palette.textPrimary)
            background = if (accentStyle) {
                rectBg(palette.accent, 0, dpF(palette.keyRadiusDp))
            } else {
                rectBg(palette.bg, palette.border, dpF(palette.keyRadiusDp))
            }
            setPadding(dp(14), dp(11), dp(14), dp(11))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            setOnClickListener { onClick() }
        }

    private fun rectBg(fill: Int, stroke: Int, radiusPx: Float, strokeDp: Float = 1f) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radiusPx
        setColor(fill)
        if (stroke != 0) setStroke((strokeDp * density).toInt().coerceAtLeast(1), stroke)
    }

    private fun triggerUpstreamSync(force: Boolean) {
        if (isSyncingUpstream) return
        isSyncingUpstream = true
        renderScreen()
        lifecycleScope.launch {
            repo.syncUpstreamAndBrain(force = force) { asset, pct ->
                runOnUiThread {
                    brainDownloadPct[asset] = pct
                    if ((inOnboarding && onboardingStep == 2) || (!inOnboarding && (activeTab == 0 || activeTab == 1))) {
                        renderScreen()
                    }
                }
            }
            brainDownloadPct.clear()
            isSyncingUpstream = false
            renderScreen()
        }
    }

    private fun startModelDownload(spec: ModelSpec) {
        if (downloadStates.containsKey(spec.id)) return
        downloadStates[spec.id] = DownloadState(0, ModelRepository.DownloadStage.DOWNLOADING)
        renderScreen()
        lifecycleScope.launch {
            val res = repo.downloadModel(spec) { pct, stage ->
                runOnUiThread {
                    downloadStates[spec.id] = DownloadState(pct, stage)
                    renderScreen()
                }
            }
            downloadStates.remove(spec.id)
            if (res.isSuccess) {
                repo.setActiveModelId(spec.id)
            } else {
                Toast.makeText(
                    this@MainActivity,
                    res.exceptionOrNull()?.message ?: "Download failed",
                    Toast.LENGTH_LONG
                ).show()
            }
            renderScreen()
        }
    }

    private fun checkForAppUpdates() {
        if (checkingAppUpdate) return
        checkingAppUpdate = true
        renderScreen()
        lifecycleScope.launch {
            val latestTag = withContext(Dispatchers.IO) {
                try {
                    val conn = (URL("https://api.github.com/repos/CyberRhythm/SayType/releases/latest").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10_000
                        readTimeout = 10_000
                        setRequestProperty("User-Agent", "SayType-Android/3.0")
                    }
                    try {
                        if (conn.responseCode in 200..299) {
                            JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).optString("tag_name", "")
                        } else ""
                    } finally {
                        conn.disconnect()
                    }
                } catch (_: Exception) {
                    ""
                }
            }
            checkingAppUpdate = false
            renderScreen()

            val current = getAppVersionName()
            if (latestTag.isNotEmpty() && VersionUtils.isNewerVersion(latestTag, current)) {
                Toast.makeText(
                    this@MainActivity,
                    V3Strings.pick(this@MainActivity, "New version $latestTag available!", "نسخه جدید $latestTag منتشر شده!"),
                    Toast.LENGTH_LONG
                ).show()
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/CyberRhythm/SayType/releases/latest")))
            } else {
                Toast.makeText(
                    this@MainActivity,
                    V3Strings.pick(this@MainActivity, "You're up to date (v$current)", "برنامه به‌روز است (v$current)"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun getCurrentAppLangTag(): String {
        val tags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (tags.isNotEmpty()) return tags.substringBefore(",").substringBefore("-").lowercase(Locale.US)
        return resources.configuration.locales[0]?.language?.lowercase(Locale.US) ?: "en"
    }

    private fun switchAppLanguageLive(tag: String) {
        if (getCurrentAppLangTag() == tag) return
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun isImeEnabled(): Boolean = try {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (imm?.enabledInputMethodList?.any { it.packageName == packageName } == true) {
            true
        } else {
            val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_INPUT_METHODS) ?: ""
            enabled.contains(packageName)
        }
    } catch (_: Exception) {
        false
    }

    private fun isImeSelected(): Boolean = try {
        val current = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        current.contains(packageName)
    } catch (_: Exception) {
        false
    }

    private fun getAppVersionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "3.0.0"
    } catch (_: Exception) {
        "3.0.0"
    }

    private fun dp(v: Int): Int = (v * density).toInt()
    private fun dpF(v: Float): Float = v * density

    companion object {
        private const val STATE_IN_ONBOARDING = "st_in_onboarding"
        private const val STATE_ONBOARDING_STEP = "st_onboarding_step"
        private const val STATE_ACTIVE_TAB = "st_active_tab"
    }
}