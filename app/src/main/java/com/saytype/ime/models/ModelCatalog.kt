package com.saytype.ime.models

data class LanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val isRtl: Boolean = false
)

data class ModelSpec(
    val id: String,
    val fileNameGz: String,
    val title: String,
    val subtitle: String,
    val sizeMb: Float,
    val languages: List<LanguageOption>,
    val remoteSha: String? = null,
    val customDownloadUrl: String? = null
) {
    val fileNameUncompressed: String get() = "$id.tzf"
    val downloadUrl: String
        get() = customDownloadUrl
            ?: "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/$fileNameGz"
}

enum class BrainAsset(val fileNameGz: String, val fileNameRaw: String, val label: String) {
    VAD("silero_vad.onnx.gz", "silero_vad.onnx", "Silero VAD"),
    LID("tinylid.bin.gz", "tinylid.bin", "TinyLID"),
    PARA("tinypar.tpar.gz", "tinypar.tpar", "TinyPar");

    val downloadUrl: String
        get() = "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/$fileNameGz"
}

object ModelCatalog {

    private val knownLanguages: Map<String, List<LanguageOption>> = mapOf(
        "fa" to listOf(LanguageOption("fa", "فارسی", "Persian", isRtl = true)),
        "en" to listOf(LanguageOption("en", "English", "English")),
        "ar" to listOf(LanguageOption("ar", "العربية", "Arabic", isRtl = true)),
        "ru" to listOf(LanguageOption("ru", "Русский", "Russian")),
        "uk" to listOf(LanguageOption("uk", "Українська", "Ukrainian")),
        "tr" to listOf(LanguageOption("tr", "Türkçe", "Turkish")),
        "az" to listOf(LanguageOption("az", "Azərbaycanca", "Azerbaijani")),
        "es" to listOf(LanguageOption("es", "Español", "Spanish")),
        "it" to listOf(LanguageOption("it", "Italiano", "Italian")),
        "pt" to listOf(LanguageOption("pt", "Português", "Portuguese")),
        "fr" to listOf(LanguageOption("fr", "Français", "French")),
        "de" to listOf(LanguageOption("de", "Deutsch", "German")),
        "zh" to listOf(LanguageOption("zh", "中文", "Chinese")),
        "yue" to listOf(LanguageOption("yue", "粵語", "Cantonese")),
        "ja" to listOf(LanguageOption("ja", "日本語", "Japanese")),
        "ko" to listOf(LanguageOption("ko", "한국어", "Korean")),
        "hi" to listOf(LanguageOption("hi", "हिन्दी", "Hindi")),
        "mr" to listOf(LanguageOption("mr", "मराठी", "Marathi")),
        "ur" to listOf(LanguageOption("ur", "اردو", "Urdu", isRtl = true)),
        "id" to listOf(LanguageOption("id", "Indonesia", "Indonesian")),
        "ms" to listOf(LanguageOption("ms", "Melayu", "Malay")),
        "uz" to listOf(
            LanguageOption("uz-Latn", "Oʻzbek (Lotin)", "Uzbek"),
            LanguageOption("uz-Cyrl", "Ўзбек (Кирилл)", "Uzbek Cyrillic")
        ),
        "ku" to listOf(
            LanguageOption("ku-Sorani", "کوردی سۆرانی", "Kurdish Sorani", isRtl = true),
            LanguageOption("ku-Kurmanji", "Kurdî (Kurmancî)", "Kurdish Kurmanji")
        ),
        "tg" to listOf(LanguageOption("tg", "Тоҷикӣ", "Tajik")),
        "tk" to listOf(LanguageOption("tk", "Türkmençe", "Turkmen")),
        "kk" to listOf(LanguageOption("kk", "Қазақша", "Kazakh")),
        "ky" to listOf(LanguageOption("ky", "Кыргызча", "Kyrgyz")),
        "tt" to listOf(LanguageOption("tt", "Татарча", "Tatar")),
        "ba" to listOf(LanguageOption("ba", "Башҡортса", "Bashkir")),
        "he" to listOf(LanguageOption("he", "עברית", "Hebrew", isRtl = true)),
        "el" to listOf(LanguageOption("el", "Ελληνικά", "Greek")),
        "am" to listOf(LanguageOption("am", "አማርኛ", "Amharic")),
        "be" to listOf(LanguageOption("be", "Беларуская", "Belarusian")),
        "bn" to listOf(LanguageOption("bn", "বাংলা", "Bengali")),
        "gu" to listOf(LanguageOption("gu", "ગુજરાતી", "Gujarati")),
        "pa" to listOf(LanguageOption("pa", "ਪੰਜਾਬੀ", "Punjabi")),
        "si" to listOf(LanguageOption("si", "සිංහල", "Sinhala")),
        "or" to listOf(LanguageOption("or", "ଓଡ଼ିଆ", "Odia")),
        "as" to listOf(LanguageOption("as", "অসমীয়া", "Assamese")),
        "ta" to listOf(LanguageOption("ta", "தமிழ்", "Tamil")),
        "te" to listOf(LanguageOption("te", "తెలుగు", "Telugu")),
        "kn" to listOf(LanguageOption("kn", "ಕನ್ನಡ", "Kannada")),
        "ml" to listOf(LanguageOption("ml", "മലയാളം", "Malayalam")),
        "th" to listOf(LanguageOption("th", "ไทย", "Thai")),
        "lo" to listOf(LanguageOption("lo", "ລາວ", "Lao")),
        "vi" to listOf(LanguageOption("vi", "Tiếng Việt", "Vietnamese")),
        "my" to listOf(LanguageOption("my", "မြန်မာ", "Burmese")),
        "km" to listOf(LanguageOption("km", "ខ្មែរ", "Khmer")),
        "mn" to listOf(LanguageOption("mn", "Монгол", "Mongolian")),
        "ka" to listOf(LanguageOption("ka", "ქართული", "Georgian")),
        "hy" to listOf(LanguageOption("hy", "Հայերեն", "Armenian")),
        "pl" to listOf(LanguageOption("pl", "Polski", "Polish")),
        "cs" to listOf(LanguageOption("cs", "Čeština", "Czech")),
        "sk" to listOf(LanguageOption("sk", "Slovenčina", "Slovak")),
        "hu" to listOf(LanguageOption("hu", "Magyar", "Hungarian")),
        "fi" to listOf(LanguageOption("fi", "Suomi", "Finnish")),
        "et" to listOf(LanguageOption("et", "Eesti", "Estonian")),
        "lt" to listOf(LanguageOption("lt", "Lietuvių", "Lithuanian")),
        "lv" to listOf(LanguageOption("lv", "Latviešu", "Latvian")),
        "ro" to listOf(LanguageOption("ro", "Română", "Romanian")),
        "sq" to listOf(LanguageOption("sq", "Shqip", "Albanian")),
        "nl" to listOf(LanguageOption("nl", "Nederlands", "Dutch")),
        "sv" to listOf(LanguageOption("sv", "Svenska", "Swedish")),
        "no" to listOf(LanguageOption("no", "Norsk", "Norwegian")),
        "da" to listOf(LanguageOption("da", "Dansk", "Danish")),
        "is" to listOf(LanguageOption("is", "Íslenska", "Icelandic")),
        "af" to listOf(LanguageOption("af", "Afrikaans", "Afrikaans")),
        "bg" to listOf(LanguageOption("bg", "Български", "Bulgarian")),
        "sr" to listOf(LanguageOption("sr", "Српски", "Serbian")),
        "hr" to listOf(LanguageOption("hr", "Hrvatski", "Croatian")),
        "bs" to listOf(LanguageOption("bs", "Bosanski", "Bosnian")),
        "sl" to listOf(LanguageOption("sl", "Slovenščina", "Slovenian")),
        "mk" to listOf(LanguageOption("mk", "Македонски", "Macedonian"))
    )

    private val priorityOrder = listOf(
        "fa", "en-fa", "ar", "tr-az", "ku", "tg", "en-ru-uk", "fr-de", "en-es-it-pt", "zh", "ja", "ko"
    )

    private val builtInDefaults: List<ModelSpec> = listOf(
        buildSpecFromId("fa", 34.16f, null, null, "Persian (Dedicated • High Accuracy)"),
        buildSpecFromId("en-fa", 28.72f, null, null, "Persian & English (Bilingual)"),
        buildSpecFromId("ar", 29.84f),
        buildSpecFromId("tr-az", 29.86f),
        buildSpecFromId("ku", 35.08f, null, null, "Kurdish (Sorani & Kurmanji)"),
        buildSpecFromId("tg", 35.04f),
        buildSpecFromId("en-ru-uk", 31.85f),
        buildSpecFromId("fr-de", 30.78f),
        buildSpecFromId("en-es-it-pt", 30.71f),
        buildSpecFromId("zh", 35.52f),
        buildSpecFromId("ja", 36.97f),
        buildSpecFromId("ko", 36.02f),
        buildSpecFromId("hi-mr-ur", 30.37f),
        buildSpecFromId("id-ms", 29.86f),
        buildSpecFromId("uz", 32.61f),
        buildSpecFromId("tk", 35.07f),
        buildSpecFromId("kk-ky", 36.02f),
        buildSpecFromId("tt-ba", 36.01f),
        buildSpecFromId("pl-cs-sk", 30.34f),
        buildSpecFromId("nl-sv-no-da-is-af", 36.50f),
        buildSpecFromId("hu-fi-et", 36.02f),
        buildSpecFromId("bg-sr-hr-bs-sl-mk", 35.09f),
        buildSpecFromId("ro-sq", 35.10f),
        buildSpecFromId("lt-lv", 35.10f),
        buildSpecFromId("el", 34.18f),
        buildSpecFromId("he", 36.05f),
        buildSpecFromId("ka-hy", 35.11f),
        buildSpecFromId("be", 35.07f),
        buildSpecFromId("vi", 35.09f),
        buildSpecFromId("th-lo", 35.10f),
        buildSpecFromId("yue", 37.89f),
        buildSpecFromId("bn", 34.17f),
        buildSpecFromId("gu-bn-pa-si-or-as", 36.52f),
        buildSpecFromId("ta-te-kn-ml", 36.95f),
        buildSpecFromId("my", 34.18f),
        buildSpecFromId("en-km", 28.73f),
        buildSpecFromId("mn", 35.01f),
        buildSpecFromId("am", 35.03f)
    )

    @Volatile
    private var dynamicModels: List<ModelSpec> = builtInDefaults

    val models: List<ModelSpec>
        get() = dynamicModels

    fun buildSpecFromId(
        id: String,
        sizeMb: Float,
        remoteSha: String? = null,
        downloadUrl: String? = null,
        titleOverride: String? = null
    ): ModelSpec {
        val parts = id.split("-").filter { it.isNotBlank() }
        val langs = mutableListOf<LanguageOption>()
        for (p in parts) {
            val mapped = knownLanguages[p.lowercase()]
            if (mapped != null) langs.addAll(mapped)
            else langs.add(LanguageOption(p.lowercase(), p.uppercase(), p.uppercase()))
        }
        val title = titleOverride ?: when (id) {
            "fa" -> "Persian (Dedicated • High Accuracy)"
            "en-fa" -> "Persian & English (Bilingual)"
            "ku" -> "Kurdish (Sorani & Kurmanji)"
            else -> langs.map { it.englishName }.distinct().joinToString(", ")
        }
        val subtitle = langs.map { it.nativeName }.distinct().joinToString(" • ")
        return ModelSpec(
            id = id,
            fileNameGz = "$id.tzf.gz",
            title = title,
            subtitle = subtitle,
            sizeMb = sizeMb,
            languages = langs,
            remoteSha = remoteSha,
            customDownloadUrl = downloadUrl
        )
    }

    fun updateDynamicModels(remoteList: List<ModelSpec>) {
        if (remoteList.isEmpty()) return
        val merged = linkedMapOf<String, ModelSpec>()
        for (spec in remoteList) merged[spec.id] = spec
        for (fallback in builtInDefaults) {
            if (!merged.containsKey(fallback.id)) merged[fallback.id] = fallback
        }
        dynamicModels = merged.values.sortedWith(
            compareBy<ModelSpec> { spec ->
                val p = priorityOrder.indexOf(spec.id)
                if (p >= 0) p else 1000
            }.thenBy { it.title }
        )
    }

    fun findById(id: String?): ModelSpec? = models.firstOrNull { it.id == id }

    fun displayNameForLang(code: String?): String {
        if (code.isNullOrBlank() || code.equals("auto", ignoreCase = true)) return "Auto"
        val clean = code.lowercase()
        for (m in models) {
            m.languages.firstOrNull { it.code.equals(clean, ignoreCase = true) }?.let { return it.nativeName }
        }
        val base = clean.substringBefore("-")
        knownLanguages[base]?.firstOrNull()?.let { return it.nativeName }
        return clean.uppercase()
    }

    fun isRtlLanguage(code: String?): Boolean {
        val c = code?.lowercase() ?: return false
        return c == "fa" || c == "ar" || c == "ur" || c == "he" || c == "ku-sorani"
    }
}