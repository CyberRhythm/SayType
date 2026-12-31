package com.saytype.ime.ui

import android.content.Context

object V3Strings {
    private fun isFa(ctx: Context): Boolean =
        ctx.resources.configuration.locales[0]?.language == "fa"

    private fun isAr(ctx: Context): Boolean =
        ctx.resources.configuration.locales[0]?.language == "ar"

    fun pick(ctx: Context, en: String, fa: String, ar: String? = null): String = when {
        isFa(ctx) -> fa
        isAr(ctx) && ar != null -> ar
        else -> en
    }

    fun tabHome(ctx: Context) = pick(ctx, "Home", "خانه", "الرئيسية")
    fun tabModels(ctx: Context) = pick(ctx, "Models", "مدل‌ها", "النماذج")
    fun tabSettings(ctx: Context) = pick(ctx, "Settings", "تنظیمات", "الإعدادات")

    fun badgeLocal(ctx: Context) = pick(ctx, "100% Local · Zero Telemetry", "۱۰۰٪ آفلاین · بدون ارسال داده", "محلي 100% · بدون تتبع")
    fun stepLang(ctx: Context) = pick(ctx, "Language", "زبان", "اللغة")
    fun stepInterface(ctx: Context) = pick(ctx, "Interface", "ظاهر", "الواجهة")
    fun stepModels(ctx: Context) = pick(ctx, "Models", "مدل‌ها", "النماذج")

    fun welcomeTitle(ctx: Context) = pick(ctx, "Welcome to SayType", "به SayType خوش آمدید", "مرحباً بك في SayType")
    fun welcomeSubtitle(ctx: Context) = pick(
        ctx,
        "100% offline multilingual voice & text keyboard. Choose your language to begin.",
        "کیبورد صوتی و متنی ۱۰۰٪ آفلاین و خصوصی. برای شروع زبان برنامه را انتخاب کنید.",
        "لوحة مفاتيح صوتية ونصية محلية 100%. اختر لغتك للبدء."
    )

    fun chooseUiTitle(ctx: Context) = pick(ctx, "Choose Your Interface", "معماری رابط کاربری را انتخاب کنید", "اختر تصميم الواجهة")
    fun chooseUiSubtitle(ctx: Context) = pick(
        ctx,
        "Changes both the app and your keyboard live. Switch anytime in Settings.",
        "هم ظاهر برنامه و هم کیبورد شما زنده تغییر می‌کند. هر زمان از تنظیمات قابل تغییر است.",
        "يغير التطبيق ولوحة المفاتيح مباشرة. يمكنك التبديل لاحقاً من الإعدادات."
    )

    fun setupModelsTitle(ctx: Context) = pick(ctx, "Core Brain & Voice Model", "مغز هسته و مدل صوتی", "النواة والنماذج الصوتية")
    fun setupModelsSubtitle(ctx: Context) = pick(
        ctx,
        "Core brain files auto-sync with tinyasr. Download or update your preferred language pack.",
        "فایل‌های مغز هسته خودکار با tinyasr همگام می‌شوند. مدل زبانی دلخواه را دانلود یا آپدیت کنید.",
        "تتم مزامنة ملفات النواة تلقائياً. حمّل أو حدّث حزمة اللغة المفضلة."
    )

    fun btnSkip(ctx: Context) = pick(ctx, "Skip setup", "رد کردن", "تخطي")
    fun btnBack(ctx: Context) = pick(ctx, "← Back", "بازگشت →", "رجوع →")
    fun btnContinue(ctx: Context) = pick(ctx, "Continue →", "ادامه ←", "متابعة ←")
    fun btnFinish(ctx: Context) = pick(ctx, "Get Started ✓", "شروع استفاده ✓", "ابدأ الآن ✓")

    fun uiDesc(ctx: Context, style: UiStyle): String = when (style) {
        UiStyle.BENTO_DOCK -> pick(ctx, "Floating pill dock, dark obsidian cards, neon lime accent.", "نوار کپسولی شناور، کارت‌های ذغالی و رنگ سبز نئونی.")
        UiStyle.COCKPIT -> pick(ctx, "Crisp engineering edges, monospace labels, warm amber accent.", "لبه‌های تیز مهندسی، تایپوگرافی دقیق و رنگ کهربایی.")
        UiStyle.ATELIER -> pick(ctx, "Warm daylight paper canvas, tactile white keys, emerald accent.", "پس‌زمینه روشن و گرم کاغذی، کلیدهای سفید و سبز زمردی.")
        UiStyle.ORIGINAL -> pick(ctx, "Classic midnight navy glass with electric sky-blue glow.", "سرمه‌ای عمیق شیشه‌ای با هاله آبی الکتریک کلاسیک.")
    }

    fun readyTitle(ctx: Context) = pick(ctx, "SayType is Ready", "SayType آماده استفاده است")
    fun setupRequired(ctx: Context) = pick(ctx, "Quick Setup", "راه‌اندازی سریع")
    fun stepMic(ctx: Context) = pick(ctx, "1. Microphone Permission", "۱. دسترسی میکروفون")
    fun stepEnableIme(ctx: Context) = pick(ctx, "2. Enable SayType Keyboard", "۲. فعال‌سازی کیبورد SayType")
    fun stepSelectIme(ctx: Context) = pick(ctx, "3. Select SayType Keyboard", "۳. انتخاب SayType به‌عنوان کیبورد")
    fun doneBadge(ctx: Context) = pick(ctx, "Done ✓", "انجام شد ✓")
    fun allowBtn(ctx: Context) = pick(ctx, "Allow", "اجازه")
    fun enableBtn(ctx: Context) = pick(ctx, "Enable", "فعال‌سازی")
    fun selectBtn(ctx: Context) = pick(ctx, "Select", "انتخاب")

    fun quickTestTitle(ctx: Context) = pick(ctx, "Live Quick Test", "تست زنده کیبورد")
    fun quickTestHint(ctx: Context) = pick(ctx, "Tap here to test voice dictation or the new Gboard-sized keyboard...", "اینجا لمس کنید و تایپ صوتی یا کیبورد جدید را امتحان کنید...")

    fun brainCoreTitle(ctx: Context) = pick(ctx, "Auto-Sync Core Brain", "مغز هسته (آپدیت خودکار)")
    fun btnSyncNow(ctx: Context) = pick(ctx, "Sync", "همگام‌سازی")
    fun syncing(ctx: Context) = pick(ctx, "Syncing...", "در حال بررسی...")
    fun searchModelsHint(ctx: Context) = pick(ctx, "Search 38+ languages...", "جست‌وجو بین ۳۸+ مدل زبانی...")
    fun filterAll(ctx: Context) = pick(ctx, "All", "همه")
    fun filterInstalled(ctx: Context) = pick(ctx, "Installed", "نصب‌شده")
    fun filterUpdates(ctx: Context, count: Int) = pick(ctx, "Updates ($count)", "آپدیت‌ها ($count)")

    fun btnDownload(ctx: Context) = pick(ctx, "Download", "دانلود")
    fun btnUpdate(ctx: Context) = pick(ctx, "Update", "آپدیت")
    fun btnActive(ctx: Context) = pick(ctx, "Active ✓", "فعال ✓")
    fun btnUse(ctx: Context) = pick(ctx, "Use", "انتخاب")
    fun updateAvailableHint(ctx: Context) = pick(ctx, "New version available on tinyasr", "نسخه جدیدتر در مخزن اصلی موجود است")

    fun secAppearance(ctx: Context) = pick(ctx, "Language & Interface", "زبان و رابط کاربری")
    fun appLanguageLabel(ctx: Context) = pick(ctx, "App Language", "زبان برنامه")
    fun kbHeightTitle(ctx: Context) = pick(ctx, "Keyboard Key Size (Gboard Style)", "اندازه و ارتفاع کلیدهای کیبورد")
    fun kbHeightLabel(ctx: Context, preset: KeyboardHeightPreset): String = when (preset) {
        KeyboardHeightPreset.COMPACT -> pick(ctx, "Compact", "کوچک")
        KeyboardHeightPreset.NORMAL -> pick(ctx, "Standard", "استاندارد")
        KeyboardHeightPreset.TALL -> pick(ctx, "Tall", "بزرگ")
        KeyboardHeightPreset.EXTRA_TALL -> pick(ctx, "Extra Tall", "خیلی بزرگ")
    }

    fun secBehavior(ctx: Context) = pick(ctx, "Voice & Keyboard Behavior", "تنظیمات صوت و کیبورد")
    fun optDefaultText(ctx: Context) = pick(ctx, "Open on Text Keyboard by default", "باز شدن پیش‌فرض روی کیبورد متنی")
    fun optAutoStart(ctx: Context) = pick(ctx, "Auto-start recording on Voice open", "شروع خودکار ضبط هنگام باز شدن ویس")
    fun optAutoReturn(ctx: Context) = pick(ctx, "Auto-return to previous keyboard after Send", "بازگشت خودکار به کیبورد قبلی بعد از ارسال")
    fun optHaptics(ctx: Context) = pick(ctx, "Haptic feedback on key press", "لرزش لمسی هنگام تایپ")
    fun optBeam(ctx: Context) = pick(ctx, "Recognition Accuracy (Beam Width)", "دقت تشخیص صدا (Beam)")

    fun secDictionary(ctx: Context) = pick(ctx, "Personal Dictionary & Context Biasing", "دیکشنری شخصی و بوست تشخیص اسامی")
    fun dictFromHint(ctx: Context) = pick(ctx, "Heard / typed word", "کلمه اشتباه یا میانبر")
    fun dictToHint(ctx: Context) = pick(ctx, "Replace with", "اصلاح به...")
    fun btnAdd(ctx: Context) = pick(ctx, "Add", "افزودن")

    fun secAbout(ctx: Context) = pick(ctx, "Updates & Setup", "آپدیت و اطلاعات برنامه")
    fun btnReplayWizard(ctx: Context) = pick(ctx, "Run Setup Wizard Again", "اجرای مجدد ویزارد راه‌اندازی")
    fun btnCheckAppUpdate(ctx: Context) = pick(ctx, "Check for App Update", "بررسی نسخه جدید برنامه")
    fun btnStarGithub(ctx: Context) = pick(ctx, "Star SayType on GitHub ⭐", "حمایت با ستاره در گیت‌هاب ⭐")
}