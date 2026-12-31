use flate2::read::GzDecoder;
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::fs::{self, File};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::time::{SystemTime, UNIX_EPOCH};

pub const UPSTREAM_MODELS_API: &str = "https://api.github.com/repos/dkaraush/tinyasr/contents/models";
pub const UPSTREAM_RAW_BASE: &str = "https://raw.githubusercontent.com/dkaraush/tinyasr/main/models";

pub const BRAIN_FILES: &[(&str, &str, &str)] = &[
    ("vad", "silero_vad.onnx.gz", "silero_vad.onnx"),
    ("lid", "tinylid.bin.gz", "tinylid.bin"),
    ("para", "tinypar.tpar.gz", "tinypar.tpar"),
];

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LanguageOption {
    pub code: String,
    pub native_name: String,
    pub english_name: String,
    pub is_rtl: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ModelSpec {
    pub id: String,
    pub file_name_gz: String,
    pub title: String,
    pub subtitle: String,
    pub size_mb: f32,
    pub languages: Vec<LanguageOption>,
    pub remote_sha: Option<String>,
    pub download_url: String,
    pub installed: bool,
    pub has_update: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct BrainStatus {
    pub key: String,
    pub label: String,
    pub installed: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct DictRule {
    pub from: String,
    pub to: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppConfig {
    pub app_lang: String,
    pub ui_style: String,
    pub onboarding_done: bool,
    pub active_model_id: Option<String>,
    pub active_lang: String,
    pub beam_width: u32,
    pub orb_visible: bool,
    pub add_trailing_space: bool,
    pub dict_rules: Vec<DictRule>,
    pub installed_model_shas: HashMap<String, String>,
    pub brain_local_shas: HashMap<String, String>,
    pub brain_remote_shas: HashMap<String, String>,
    pub last_sync_epoch: u64,
    pub cached_catalog: Vec<CachedModelEntry>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CachedModelEntry {
    pub id: String,
    pub size_mb: f32,
    pub sha: Option<String>,
    pub url: Option<String>,
}

impl Default for AppConfig {
    fn default() -> Self {
        Self {
            app_lang: "en".into(),
            ui_style: "original".into(),
            onboarding_done: false,
            active_model_id: None,
            active_lang: "fa".into(),
            beam_width: 4,
            orb_visible: false,
            add_trailing_space: true,
            dict_rules: Vec::new(),
            installed_model_shas: HashMap::new(),
            brain_local_shas: HashMap::new(),
            brain_remote_shas: HashMap::new(),
            last_sync_epoch: 0,
            cached_catalog: Vec::new(),
        }
    }
}

#[derive(Debug, Clone, Serialize)]
pub struct FullStatePayload {
    pub config: AppConfig,
    pub models: Vec<ModelSpec>,
    pub brain: Vec<BrainStatus>,
    pub updates_count: usize,
    pub is_recording: bool,
    pub recording_target: String,
}

pub struct ModelStore {
    pub data_dir: PathBuf,
    pub models_dir: PathBuf,
    pub config_path: PathBuf,
}

impl ModelStore {
    pub fn new(data_dir: PathBuf) -> Self {
        let models_dir = data_dir.join("models");
        let _ = fs::create_dir_all(&models_dir);
        let config_path = data_dir.join("config.json");
        Self {
            data_dir,
            models_dir,
            config_path,
        }
    }

    pub fn load_config(&self) -> AppConfig {
        if let Ok(raw) = fs::read_to_string(&self.config_path) {
            if let Ok(cfg) = serde_json::from_str::<AppConfig>(&raw) {
                return cfg;
            }
        }
        AppConfig::default()
    }

    pub fn save_config(&self, cfg: &AppConfig) {
        if let Ok(json) = serde_json::to_string_pretty(cfg) {
            let tmp = self.data_dir.join("config.json.tmp");
            if fs::write(&tmp, json).is_ok() {
                let _ = fs::rename(&tmp, &self.config_path);
            }
        }
    }

    pub fn model_path(&self, id: &str) -> PathBuf {
        self.models_dir.join(format!("{id}.tzf"))
    }

    pub fn brain_path(&self, key: &str) -> PathBuf {
        let raw = BRAIN_FILES
            .iter()
            .find(|(k, _, _)| *k == key)
            .map(|(_, _, r)| *r)
            .unwrap_or("silero_vad.onnx");
        self.models_dir.join(raw)
    }

    pub fn is_model_installed(&self, id: &str) -> bool {
        fs::metadata(self.model_path(id))
            .map(|m| m.len() > 1_000_000)
            .unwrap_or(false)
    }

    pub fn is_brain_installed(&self, key: &str) -> bool {
        fs::metadata(self.brain_path(key))
            .map(|m| m.len() > 50_000)
            .unwrap_or(false)
    }

    pub fn brain_statuses(&self) -> Vec<BrainStatus> {
        vec![
            BrainStatus { key: "vad".into(), label: "Silero VAD".into(), installed: self.is_brain_installed("vad") },
            BrainStatus { key: "lid".into(), label: "TinyLID".into(), installed: self.is_brain_installed("lid") },
            BrainStatus { key: "para".into(), label: "TinyPar".into(), installed: self.is_brain_installed("para") },
        ]
    }

    pub fn build_catalog(&self, cfg: &AppConfig) -> Vec<ModelSpec> {
        let mut map: HashMap<String, (f32, Option<String>, Option<String>)> = HashMap::new();
        for (id, mb) in builtin_defaults() {
            map.insert((*id).to_string(), (*mb, None, None));
        }
        for entry in &cfg.cached_catalog {
            map.insert(entry.id.clone(), (entry.size_mb, entry.sha.clone(), entry.url.clone()));
        }

        let priority = [
            "fa", "en-fa", "ar", "tr-az", "ku", "tg", "en-ru-uk", "fr-de", "en-es-it-pt", "zh", "ja", "ko",
        ];

        let mut list: Vec<ModelSpec> = map
            .into_iter()
            .map(|(id, (size_mb, sha, url))| {
                let installed = self.is_model_installed(&id);
                let has_update = if installed {
                    match (&sha, cfg.installed_model_shas.get(&id)) {
                        (Some(r), Some(l)) => !r.eq_ignore_ascii_case(l),
                        (Some(_), None) => true,
                        _ => false,
                    }
                } else {
                    false
                };
                build_spec(&id, size_mb, sha, url, installed, has_update)
            })
            .collect();

        list.sort_by(|a, b| {
            let pa = priority.iter().position(|p| *p == a.id).unwrap_or(1000);
            let pb = priority.iter().position(|p| *p == b.id).unwrap_or(1000);
            pa.cmp(&pb).then_with(|| a.title.cmp(&b.title))
        });
        list
    }

    pub fn sync_upstream_and_brain<F>(
        &self,
        cfg: &mut AppConfig,
        force: bool,
        mut on_progress: F,
    ) -> Result<(usize, usize), String>
    where
        F: FnMut(&str, u8),
    {
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let need_fetch = force || cfg.cached_catalog.is_empty() || now.saturating_sub(cfg.last_sync_epoch) > 6 * 3600;

        let client = reqwest::blocking::Client::builder()
            .user_agent("SayType-Desktop/3.0")
            .timeout(std::time::Duration::from_secs(30))
            .build()
            .map_err(|e| e.to_string())?;

        let mut brain_urls: HashMap<String, String> = HashMap::new();

        if need_fetch {
            let resp = client
                .get(UPSTREAM_MODELS_API)
                .header("Accept", "application/vnd.github+json")
                .send()
                .map_err(|e| e.to_string())?;
            if !resp.status().is_success() {
                return Err(format!("GitHub API HTTP {}", resp.status()));
            }
            let items: Vec<serde_json::Value> = resp.json().map_err(|e| e.to_string())?;
            let mut new_catalog = Vec::new();

            for item in items {
                let name = item["name"].as_str().unwrap_or("");
                let sha = item["sha"].as_str().map(|s| s.to_string());
                let size_bytes = item["size"].as_u64().unwrap_or(0);
                let dl_url = item["download_url"].as_str().map(|s| s.to_string());

                if let Some((bkey, _, _)) = BRAIN_FILES.iter().find(|(_, gz, _)| *gz == name) {
                    if let Some(s) = sha {
                        cfg.brain_remote_shas.insert((*bkey).to_string(), s);
                    }
                    if let Some(u) = dl_url {
                        brain_urls.insert((*bkey).to_string(), u);
                    }
                    continue;
                }

                if let Some(id) = name.strip_suffix(".tzf.gz") {
                    let mb = ((size_bytes as f64) / (1024.0 * 1024.0)).max(1.0) as f32;
                    new_catalog.push(CachedModelEntry {
                        id: id.to_string(),
                        size_mb: mb,
                        sha,
                        url: dl_url,
                    });
                }
            }

            if !new_catalog.is_empty() {
                cfg.cached_catalog = new_catalog;
                cfg.last_sync_epoch = now;
                self.save_config(cfg);
            }
        }

        let mut brain_updated = 0usize;
        for (bkey, gz_name, raw_name) in BRAIN_FILES {
            let remote_sha = cfg.brain_remote_shas.get(*bkey).cloned();
            let local_sha = cfg.brain_local_shas.get(*bkey).cloned();
            let need_dl = !self.is_brain_installed(bkey)
                || match (&remote_sha, &local_sha) {
                    (Some(r), Some(l)) => !r.eq_ignore_ascii_case(l),
                    (Some(_), None) => true,
                    _ => false,
                };

            if need_dl {
                let url = brain_urls
                    .get(*bkey)
                    .cloned()
                    .unwrap_or_else(|| format!("{UPSTREAM_RAW_BASE}/{gz_name}"));
                let target = self.models_dir.join(raw_name);
                if download_and_extract_gz(&client, &url, &target, 2_500_000, |pct| on_progress(bkey, pct)).is_ok() {
                    brain_updated += 1;
                    if let Some(s) = remote_sha {
                        cfg.brain_local_shas.insert((*bkey).to_string(), s);
                    }
                    self.save_config(cfg);
                }
            }
        }

        let catalog = self.build_catalog(cfg);
        let updates = catalog.iter().filter(|m| m.has_update).count();
        Ok((brain_updated, updates))
    }

    pub fn download_model<F>(&self, cfg: &mut AppConfig, model_id: &str, mut on_progress: F) -> Result<(), String>
    where
        F: FnMut(u8),
    {
        let catalog = self.build_catalog(cfg);
        let spec = catalog
            .into_iter()
            .find(|m| m.id == model_id)
            .ok_or_else(|| format!("Unknown model {model_id}"))?;

        let client = reqwest::blocking::Client::builder()
            .user_agent("SayType-Desktop/3.0")
            .timeout(std::time::Duration::from_secs(120))
            .build()
            .map_err(|e| e.to_string())?;

        let target = self.model_path(model_id);
        let fallback_bytes = (spec.size_mb as u64).saturating_mul(1024 * 1024);
        download_and_extract_gz(&client, &spec.download_url, &target, fallback_bytes, &mut on_progress)?;

        if let Some(sha) = spec.remote_sha {
            cfg.installed_model_shas.insert(model_id.to_string(), sha);
        }
        if cfg.active_model_id.is_none() {
            cfg.active_model_id = Some(model_id.to_string());
            if let Some(first_lang) = spec.languages.first() {
                cfg.active_lang = first_lang.code.clone();
            }
        }
        self.save_config(cfg);
        on_progress(100);
        Ok(())
    }

    pub fn delete_model(&self, cfg: &mut AppConfig, model_id: &str) {
        let _ = fs::remove_file(self.model_path(model_id));
        cfg.installed_model_shas.remove(model_id);
        if cfg.active_model_id.as_deref() == Some(model_id) {
            let next = self
                .build_catalog(cfg)
                .into_iter()
                .find(|m| m.installed && m.id != model_id)
                .map(|m| m.id);
            cfg.active_model_id = next;
        }
        self.save_config(cfg);
    }
}

fn download_and_extract_gz<F>(
    client: &reqwest::blocking::Client,
    url: &str,
    target: &Path,
    fallback_total: u64,
    mut on_progress: F,
) -> Result<(), String>
where
    F: FnMut(u8),
{
    let gz_tmp = target.with_extension("gz.tmp");
    let raw_tmp = target.with_extension("raw.tmp");

    on_progress(1);
    let mut resp = client.get(url).send().map_err(|e| e.to_string())?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status()));
    }
    let total = resp.content_length().unwrap_or(fallback_total).max(1);

    {
        let mut out = File::create(&gz_tmp).map_err(|e| e.to_string())?;
        let mut buf = [0u8; 64 * 1024];
        let mut downloaded = 0u64;
        let mut last_pct = 0u8;
        loop {
            let n = resp.read(&mut buf).map_err(|e| e.to_string())?;
            if n == 0 {
                break;
            }
            out.write_all(&buf[..n]).map_err(|e| e.to_string())?;
            downloaded += n as u64;
            let pct = ((downloaded * 90) / total).min(90) as u8;
            if pct != last_pct {
                last_pct = pct;
                on_progress(pct);
            }
        }
        out.flush().map_err(|e| e.to_string())?;
    }

    on_progress(93);
    {
        let gz_file = File::open(&gz_tmp).map_err(|e| e.to_string())?;
        let mut dec = GzDecoder::new(gz_file);
        let mut out = File::create(&raw_tmp).map_err(|e| e.to_string())?;
        let mut buf = [0u8; 64 * 1024];
        loop {
            let n = dec.read(&mut buf).map_err(|e| e.to_string())?;
            if n == 0 {
                break;
            }
            out.write_all(&buf[..n]).map_err(|e| e.to_string())?;
        }
        out.flush().map_err(|e| e.to_string())?;
    }
    let _ = fs::remove_file(&gz_tmp);

    if target.exists() {
        let _ = fs::remove_file(target);
    }
    fs::rename(&raw_tmp, target).map_err(|e| {
        let _ = fs::remove_file(&raw_tmp);
        e.to_string()
    })?;
    Ok(())
}

pub fn apply_replacements(text: &str, rules: &[DictRule]) -> String {
    let mut out = text.to_string();
    for r in rules {
        if !r.from.is_empty() && !r.to.is_empty() {
            out = out.replace(&r.from, &r.to);
        }
    }
    out
}

pub fn build_context_bias(rules: &[DictRule]) -> String {
    let mut out = String::new();
    for r in rules {
        if out.len() + r.to.len() + 2 > 1400 {
            break;
        }
        if !out.is_empty() {
            out.push_str(", ");
        }
        out.push_str(&r.to);
    }
    out
}

fn lang_lookup(code: &str) -> Vec<LanguageOption> {
    let opt = |c: &str, nat: &str, eng: &str, rtl: bool| LanguageOption {
        code: c.into(),
        native_name: nat.into(),
        english_name: eng.into(),
        is_rtl: rtl,
    };
    match code {
        "fa" => vec![opt("fa", "فارسی", "Persian", true)],
        "en" => vec![opt("en", "English", "English", false)],
        "ar" => vec![opt("ar", "العربية", "Arabic", true)],
        "ru" => vec![opt("ru", "Русский", "Russian", false)],
        "uk" => vec![opt("uk", "Українська", "Ukrainian", false)],
        "tr" => vec![opt("tr", "Türkçe", "Turkish", false)],
        "az" => vec![opt("az", "Azərbaycanca", "Azerbaijani", false)],
        "es" => vec![opt("es", "Español", "Spanish", false)],
        "it" => vec![opt("it", "Italiano", "Italian", false)],
        "pt" => vec![opt("pt", "Português", "Portuguese", false)],
        "fr" => vec![opt("fr", "Français", "French", false)],
        "de" => vec![opt("de", "Deutsch", "German", false)],
        "zh" => vec![opt("zh", "中文", "Chinese", false)],
        "yue" => vec![opt("yue", "粵語", "Cantonese", false)],
        "ja" => vec![opt("ja", "日本語", "Japanese", false)],
        "ko" => vec![opt("ko", "한국어", "Korean", false)],
        "hi" => vec![opt("hi", "हिन्दी", "Hindi", false)],
        "mr" => vec![opt("mr", "मराठी", "Marathi", false)],
        "ur" => vec![opt("ur", "اردو", "Urdu", true)],
        "id" => vec![opt("id", "Indonesia", "Indonesian", false)],
        "ms" => vec![opt("ms", "Melayu", "Malay", false)],
        "uz" => vec![
            opt("uz-Latn", "Oʻzbek (Lotin)", "Uzbek", false),
            opt("uz-Cyrl", "Ўзбек (Кирилл)", "Uzbek Cyrillic", false),
        ],
        "ku" => vec![
            opt("ku-Sorani", "کوردی سۆرانی", "Kurdish Sorani", true),
            opt("ku-Kurmanji", "Kurdî (Kurmancî)", "Kurdish Kurmanji", false),
        ],
        "tg" => vec![opt("tg", "Тоҷикӣ", "Tajik", false)],
        "tk" => vec![opt("tk", "Türkmençe", "Turkmen", false)],
        "kk" => vec![opt("kk", "Қазақша", "Kazakh", false)],
        "ky" => vec![opt("ky", "Кыргызча", "Kyrgyz", false)],
        "he" => vec![opt("he", "עברית", "Hebrew", true)],
        "el" => vec![opt("el", "Ελληνικά", "Greek", false)],
        "pl" => vec![opt("pl", "Polski", "Polish", false)],
        "cs" => vec![opt("cs", "Čeština", "Czech", false)],
        "sk" => vec![opt("sk", "Slovenčina", "Slovak", false)],
        "nl" => vec![opt("nl", "Nederlands", "Dutch", false)],
        "sv" => vec![opt("sv", "Svenska", "Swedish", false)],
        "no" => vec![opt("no", "Norsk", "Norwegian", false)],
        "da" => vec![opt("da", "Dansk", "Danish", false)],
        "vi" => vec![opt("vi", "Tiếng Việt", "Vietnamese", false)],
        "th" => vec![opt("th", "ไทย", "Thai", false)],
        _ => vec![opt(code, &code.to_uppercase(), &code.to_uppercase(), false)],
    }
}

fn build_spec(
    id: &str,
    size_mb: f32,
    remote_sha: Option<String>,
    url: Option<String>,
    installed: bool,
    has_update: bool,
) -> ModelSpec {
    let mut langs = Vec::new();
    for part in id.split('-').filter(|s| !s.is_empty()) {
        langs.extend(lang_lookup(&part.to_lowercase()));
    }
    let title = match id {
        "fa" => "Persian (Dedicated • High Accuracy)".to_string(),
        "en-fa" => "Persian & English (Bilingual)".to_string(),
        "ku" => "Kurdish (Sorani & Kurmanji)".to_string(),
        _ => langs.iter().map(|l| l.english_name.as_str()).collect::<Vec<_>>().join(", "),
    };
    let subtitle = langs.iter().map(|l| l.native_name.as_str()).collect::<Vec<_>>().join(" • ");
    ModelSpec {
        id: id.to_string(),
        file_name_gz: format!("{id}.tzf.gz"),
        title,
        subtitle,
        size_mb,
        languages: langs,
        remote_sha,
        download_url: url.unwrap_or_else(|| format!("{UPSTREAM_RAW_BASE}/{id}.tzf.gz")),
        installed,
        has_update,
    }
}

fn builtin_defaults() -> &'static [(&'static str, f32)] {
    &[
        ("fa", 34.16), ("en-fa", 28.72), ("ar", 29.84), ("tr-az", 29.86),
        ("ku", 35.08), ("tg", 35.04), ("en-ru-uk", 31.85), ("fr-de", 30.78),
        ("en-es-it-pt", 30.71), ("zh", 35.52), ("ja", 36.97), ("ko", 36.02),
        ("hi-mr-ur", 30.37), ("id-ms", 29.86), ("uz", 32.61), ("tk", 35.07),
        ("kk-ky", 36.02), ("tt-ba", 36.01), ("pl-cs-sk", 30.34), ("nl-sv-no-da-is-af", 36.50),
        ("hu-fi-et", 36.02), ("bg-sr-hr-bs-sl-mk", 35.09), ("ro-sq", 35.10), ("lt-lv", 35.10),
        ("el", 34.18), ("he", 36.05), ("ka-hy", 35.11), ("be", 35.07),
        ("vi", 35.09), ("th-lo", 35.10), ("yue", 37.89), ("bn", 34.17),
        ("gu-bn-pa-si-or-as", 36.52), ("ta-te-kn-ml", 36.95), ("my", 34.18), ("en-km", 28.73),
        ("mn", 35.01), ("am", 35.03),
    ]
}