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
    val languages: List<LanguageOption>
) {
    val fileNameUncompressed: String get() = "$id.tzf"
    val downloadUrl: String
        get() = "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models/$fileNameGz"
}

object ModelCatalog {
    val models: List<ModelSpec> = listOf(
        ModelSpec(
            id = "en-fa",
            fileNameGz = "en-fa.tzf.gz",
            title = "Persian & English",
            subtitle = "فارسی • English",
            sizeMb = 28.7f,
            languages = listOf(
                LanguageOption("fa", "فارسی", "Persian", isRtl = true),
                LanguageOption("en", "English", "English")
            )
        ),
        ModelSpec(
            id = "en-ru-uk",
            fileNameGz = "en-ru-uk.tzf.gz",
            title = "English, Russian & Ukrainian",
            subtitle = "English • Русский • Українська",
            sizeMb = 31.9f,
            languages = listOf(
                LanguageOption("en", "English", "English"),
                LanguageOption("ru", "Русский", "Russian"),
                LanguageOption("uk", "Українська", "Ukrainian")
            )
        ),
        ModelSpec(
            id = "ar",
            fileNameGz = "ar.tzf.gz",
            title = "Arabic",
            subtitle = "العربية",
            sizeMb = 29.8f,
            languages = listOf(
                LanguageOption("ar", "العربية", "Arabic", isRtl = true)
            )
        ),
        ModelSpec(
            id = "tr-az",
            fileNameGz = "tr-az.tzf.gz",
            title = "Turkish & Azerbaijani",
            subtitle = "Türkçe • Azərbaycanca",
            sizeMb = 29.9f,
            languages = listOf(
                LanguageOption("tr", "Türkçe", "Turkish"),
                LanguageOption("az", "Azərbaycanca", "Azerbaijani")
            )
        ),
        ModelSpec(
            id = "en-es-it-pt",
            fileNameGz = "en-es-it-pt.tzf.gz",
            title = "Spanish, Italian & Portuguese",
            subtitle = "Español • Italiano • Português • English",
            sizeMb = 30.7f,
            languages = listOf(
                LanguageOption("es", "Español", "Spanish"),
                LanguageOption("it", "Italiano", "Italian"),
                LanguageOption("pt", "Português", "Portuguese"),
                LanguageOption("en", "English", "English")
            )
        ),
        ModelSpec(
            id = "fr-de",
            fileNameGz = "fr-de.tzf.gz",
            title = "French & German",
            subtitle = "Français • Deutsch",
            sizeMb = 30.8f,
            languages = listOf(
                LanguageOption("fr", "Français", "French"),
                LanguageOption("de", "Deutsch", "German")
            )
        ),
        ModelSpec(
            id = "zh",
            fileNameGz = "zh.tzf.gz",
            title = "Chinese",
            subtitle = "中文 (简体 / 繁體)",
            sizeMb = 35.5f,
            languages = listOf(
                LanguageOption("zh", "中文", "Chinese")
            )
        ),
        ModelSpec(
            id = "hi-mr-ur",
            fileNameGz = "hi-mr-ur.tzf.gz",
            title = "Hindi, Marathi & Urdu",
            subtitle = "हिन्दी • मराठी • اردو",
            sizeMb = 30.4f,
            languages = listOf(
                LanguageOption("hi", "हिन्दी", "Hindi"),
                LanguageOption("mr", "मराठी", "Marathi"),
                LanguageOption("ur", "اردو", "Urdu", isRtl = true)
            )
        ),
        ModelSpec(
            id = "id-ms",
            fileNameGz = "id-ms.tzf.gz",
            title = "Indonesian & Malay",
            subtitle = "Bahasa Indonesia • Melayu",
            sizeMb = 29.9f,
            languages = listOf(
                LanguageOption("id", "Indonesia", "Indonesian"),
                LanguageOption("ms", "Melayu", "Malay")
            )
        ),
        ModelSpec(
            id = "uz",
            fileNameGz = "uz.tzf.gz",
            title = "Uzbek",
            subtitle = "Oʻzbekcha",
            sizeMb = 32.6f,
            languages = listOf(
                LanguageOption("uz", "Oʻzbek", "Uzbek")
            )
        ),
        ModelSpec(
            id = "en-km",
            fileNameGz = "en-km.tzf.gz",
            title = "Khmer & English",
            subtitle = "ភាសាខ្មែរ • English",
            sizeMb = 28.7f,
            languages = listOf(
                LanguageOption("km", "ខ្មែរ", "Khmer"),
                LanguageOption("en", "English", "English")
            )
        )
    )

    fun findById(id: String?): ModelSpec? = models.firstOrNull { it.id == id }

    fun displayNameForLang(code: String?): String {
        if (code.isNullOrBlank() || code == "auto") return "Auto"
        val clean = code.lowercase()
        for (m in models) {
            m.languages.firstOrNull { it.code.equals(clean, ignoreCase = true) }?.let {
                return it.nativeName
            }
        }
        return clean.uppercase()
    }

    fun isRtlLanguage(code: String?): Boolean {
        val c = code?.lowercase() ?: return false
        return c == "fa" || c == "ar" || c == "ur"
    }
}