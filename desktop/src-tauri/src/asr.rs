extern crate tinyasr;

use crate::inject;
use crate::models::{apply_replacements, build_context_bias, DictRule, ModelStore};
use cpal::traits::{DeviceTrait, HostTrait, StreamTrait};
use cpal::SampleFormat;
use std::ffi::{c_char, c_double, c_float, c_int, c_void, CStr, CString};
use std::fs;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{mpsc, Arc};
use std::time::{Duration, Instant};
use tauri::{AppHandle, Emitter};

#[repr(C)]
struct TinyAsrModels { _priv: [u8; 0] }
#[repr(C)]
struct TinyAsrSession { _priv: [u8; 0] }
#[repr(C)]
struct TinylidModel { _priv: [u8; 0] }

extern "C" {
    fn tinyasr_load_file(
        asr_path: *const c_char,
        vad_path: *const c_char,
        err: *mut c_char,
        err_len: usize,
    ) -> *mut TinyAsrModels;
    fn tinyasr_set_para_file(
        m: *mut TinyAsrModels,
        para_path: *const c_char,
        err: *mut c_char,
        err_len: usize,
    ) -> c_int;
    fn tinyasr_set_threads(m: *mut TinyAsrModels, threads: u32);
    fn tinyasr_free(m: *mut TinyAsrModels);
    fn tinyasr_lang_count(m: *const TinyAsrModels) -> u32;
    fn tinyasr_lang(m: *const TinyAsrModels, i: u32) -> *const c_char;

    fn tinyasr_session_new(
        m: *const TinyAsrModels,
        lang: *const c_char,
        clock: Option<extern "C" fn() -> c_double>,
        beam: u32,
        low_cpu: c_int,
        err: *mut c_char,
        err_len: usize,
    ) -> *mut TinyAsrSession;
    fn tinyasr_session_set_context(
        s: *mut TinyAsrSession,
        title: *const c_char,
        description: *const c_char,
        caption: *const c_char,
        score: c_float,
    );
    fn tinyasr_session_push(s: *mut TinyAsrSession, pcm: *const c_float, n: usize) -> *const c_char;
    fn tinyasr_session_finish(s: *mut TinyAsrSession) -> *const c_char;
    fn tinyasr_session_free(s: *mut TinyAsrSession);

    fn tinylid_load(model: *const u8, len: usize) -> *mut TinylidModel;
    fn tinylid_set_vad(m: *mut TinylidModel, vad: *const u8, len: usize) -> i32;
    fn tinylid_set_threads(m: *mut TinylidModel, threads: u32);
    fn tinylid_detect(
        m: *const TinylidModel,
        audio: *const c_float,
        n: usize,
        candidates: *const c_char,
        lang_out: *mut c_char,
        lang_len: usize,
        p_out: *mut c_float,
    ) -> i32;
    fn tinylid_free(m: *mut TinylidModel);
}

static START_TIME: std::sync::OnceLock<Instant> = std::sync::OnceLock::new();

extern "C" fn mono_clock() -> c_double {
    START_TIME.get_or_init(Instant::now).elapsed().as_secs_f64()
}

pub enum AsrCommand {
    Start {
        model_id: String,
        lang: String,
        beam: u32,
        target: String, // "pad" or "global"
        rules: Vec<DictRule>,
        add_space: bool,
    },
    Unload,
}

pub struct AsrController {
    tx: mpsc::Sender<AsrCommand>,
    pub recording: Arc<AtomicBool>,
    pub cancel_flag: Arc<AtomicBool>,
}

impl AsrController {
    pub fn spawn(app: AppHandle, data_dir: PathBuf) -> Self {
        let (tx, rx) = mpsc::channel::<AsrCommand>();
        let recording = Arc::new(AtomicBool::new(false));
        let cancel_flag = Arc::new(AtomicBool::new(false));

        let rec_clone = recording.clone();
        let cancel_clone = cancel_flag.clone();

        std::thread::Builder::new()
            .name("saytype-asr".into())
            .spawn(move || {
                let store = ModelStore::new(data_dir);
                let mut worker = AsrWorker::new(app, store, rec_clone, cancel_clone);
                while let Ok(cmd) = rx.recv() {
                    match cmd {
                        AsrCommand::Start {
                            model_id,
                            lang,
                            beam,
                            target,
                            rules,
                            add_space,
                        } => worker.run_session(model_id, lang, beam, target, rules, add_space),
                        AsrCommand::Unload => worker.unload_all(),
                    }
                }
                worker.unload_all();
            })
            .expect("failed to spawn ASR worker thread");

        Self {
            tx,
            recording,
            cancel_flag,
        }
    }

    pub fn start(
        &self,
        model_id: String,
        lang: String,
        beam: u32,
        target: String,
        rules: Vec<DictRule>,
        add_space: bool,
    ) -> Result<(), String> {
        if self.recording.compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst).is_err() {
            return Ok(());
        }
        self.cancel_flag.store(false, Ordering::SeqCst);
        self.tx
            .send(AsrCommand::Start {
                model_id,
                lang,
                beam,
                target,
                rules,
                add_space,
            })
            .map_err(|e| e.to_string())
    }

    pub fn stop(&self) {
        self.recording.store(false, Ordering::SeqCst);
    }

    pub fn cancel(&self) {
        self.cancel_flag.store(true, Ordering::SeqCst);
        self.recording.store(false, Ordering::SeqCst);
    }

    pub fn unload(&self) {
        self.cancel();
        let _ = self.tx.send(AsrCommand::Unload);
    }
}

struct AsrWorker {
    app: AppHandle,
    store: ModelStore,
    recording: Arc<AtomicBool>,
    cancel_flag: Arc<AtomicBool>,
    model_ptr: *mut TinyAsrModels,
    lid_ptr: *mut TinylidModel,
    loaded_model_id: Option<String>,
    loaded_langs: Vec<String>,
}

impl AsrWorker {
    fn new(
        app: AppHandle,
        store: ModelStore,
        recording: Arc<AtomicBool>,
        cancel_flag: Arc<AtomicBool>,
    ) -> Self {
        Self {
            app,
            store,
            recording,
            cancel_flag,
            model_ptr: std::ptr::null_mut(),
            lid_ptr: std::ptr::null_mut(),
            loaded_model_id: None,
            loaded_langs: Vec::new(),
        }
    }

    fn unload_all(&mut self) {
        unsafe {
            if !self.model_ptr.is_null() {
                tinyasr_free(self.model_ptr);
                self.model_ptr = std::ptr::null_mut();
            }
            if !self.lid_ptr.is_null() {
                tinylid_free(self.lid_ptr);
                self.lid_ptr = std::ptr::null_mut();
            }
        }
        self.loaded_model_id = None;
        self.loaded_langs.clear();
    }

    fn ensure_model_loaded(&mut self, model_id: &str) -> Result<(), String> {
        if !self.model_ptr.is_null() && self.loaded_model_id.as_deref() == Some(model_id) {
            return Ok(());
        }
        if !self.model_ptr.is_null() {
            unsafe { tinyasr_free(self.model_ptr) };
            self.model_ptr = std::ptr::null_mut();
            self.loaded_model_id = None;
            self.loaded_langs.clear();
        }

        let asr_path = self.store.model_path(model_id);
        let vad_path = self.store.brain_path("vad");
        if !asr_path.exists() {
            return Err("Voice model is not downloaded yet.".into());
        }
        if !vad_path.exists() {
            return Err("Silero VAD brain file is missing. Click Sync in Models.".into());
        }

        let _ = self.app.emit("asr-state", serde_json::json!({ "status": "loading", "modelId": model_id }));

        let c_asr = CString::new(asr_path.to_string_lossy().as_ref()).map_err(|e| e.to_string())?;
        let c_vad = CString::new(vad_path.to_string_lossy().as_ref()).map_err(|e| e.to_string())?;
        let mut err_buf = [0 as c_char; 512];

        let ptr = unsafe { tinyasr_load_file(c_asr.as_ptr(), c_vad.as_ptr(), err_buf.as_mut_ptr(), err_buf.len()) };
        if ptr.is_null() {
            let msg = unsafe { CStr::from_ptr(err_buf.as_ptr()).to_string_lossy().into_owned() };
            return Err(if msg.is_empty() { "Failed to load tinyasr model".into() } else { msg });
        }

        let threads = std::thread::available_parallelism()
            .map(|n| n.get().clamp(2, 4) as u32)
            .unwrap_or(2);
        unsafe { tinyasr_set_threads(ptr, threads) };

        let para_path = self.store.brain_path("para");
        if para_path.exists() {
            if let Ok(c_para) = CString::new(para_path.to_string_lossy().as_ref()) {
                let mut p_err = [0 as c_char; 256];
                unsafe {
                    tinyasr_set_para_file(ptr, c_para.as_ptr(), p_err.as_mut_ptr(), p_err.len());
                }
            }
        }

        let mut langs = Vec::new();
        let count = unsafe { tinyasr_lang_count(ptr) };
        for i in 0..count {
            let lp = unsafe { tinyasr_lang(ptr, i) };
            if !lp.is_null() {
                if let Ok(s) = unsafe { CStr::from_ptr(lp) }.to_str() {
                    langs.push(s.to_string());
                }
            }
        }

        self.model_ptr = ptr;
        self.loaded_model_id = Some(model_id.to_string());
        self.loaded_langs = langs;
        Ok(())
    }

    fn ensure_lid_loaded(&mut self) -> bool {
        if !self.lid_ptr.is_null() {
            return true;
        }
        let lid_path = self.store.brain_path("lid");
        let Ok(lid_bytes) = fs::read(&lid_path) else {
            return false;
        };
        let ptr = unsafe { tinylid_load(lid_bytes.as_ptr(), lid_bytes.len()) };
        if ptr.is_null() {
            return false;
        }
        unsafe { tinylid_set_threads(ptr, 2) };
        if let Ok(vad_bytes) = fs::read(self.store.brain_path("vad")) {
            unsafe { tinylid_set_vad(ptr, vad_bytes.as_ptr(), vad_bytes.len()) };
        }
        self.lid_ptr = ptr;
        true
    }

    fn resolve_lang(&self, requested: &str) -> String {
        if !requested.is_empty() && !requested.eq_ignore_ascii_case("auto") {
            if let Some(exact) = self.loaded_langs.iter().find(|l| l.eq_ignore_ascii_case(requested)) {
                return exact.clone();
            }
            let base = requested.split('-').next().unwrap_or(requested);
            if let Some(matched) = self
                .loaded_langs
                .iter()
                .find(|l| l.split('-').next().unwrap_or("").eq_ignore_ascii_case(base))
            {
                return matched.clone();
            }
        }
        self.loaded_langs.first().cloned().unwrap_or_else(|| "fa".into())
    }

    fn run_session(
        &mut self,
        model_id: String,
        requested_lang: String,
        beam: u32,
        target: String,
        rules: Vec<DictRule>,
        add_space: bool,
    ) {
        if let Err(e) = self.ensure_model_loaded(&model_id) {
            self.recording.store(false, Ordering::SeqCst);
            let _ = self.app.emit("asr-error", e);
            let _ = self.app.emit("asr-state", serde_json::json!({ "status": "idle", "target": target }));
            return;
        }

        let (audio_tx, audio_rx) = mpsc::channel::<Vec<f32>>();
        let stream = match start_mic_stream(audio_tx) {
            Ok(s) => s,
            Err(e) => {
                self.recording.store(false, Ordering::SeqCst);
                let _ = self.app.emit("asr-error", e);
                let _ = self.app.emit("asr-state", serde_json::json!({ "status": "idle", "target": target }));
                return;
            }
        };

        let want_auto = (requested_lang.is_empty() || requested_lang.eq_ignore_ascii_case("auto"))
            && self.loaded_langs.len() > 1;
        let use_lid = want_auto && self.ensure_lid_loaded();
        let context_text = build_context_bias(&rules);

        let mut active_lang = self.resolve_lang(&requested_lang);
        let mut session_ptr: *mut TinyAsrSession = std::ptr::null_mut();

        if !use_lid {
            match open_session(self.model_ptr, &active_lang, beam, &context_text) {
                Ok(ptr) => session_ptr = ptr,
                Err(e) => {
                    drop(stream);
                    self.recording.store(false, Ordering::SeqCst);
                    let _ = self.app.emit("asr-error", e);
                    let _ = self.app.emit("asr-state", serde_json::json!({ "status": "idle", "target": target }));
                    return;
                }
            }
        }

        let _ = self.app.emit(
            "asr-state",
            serde_json::json!({ "status": "listening", "target": target, "lang": active_lang }),
        );

        let mut lid_buf: Vec<f32> = Vec::new();
        let mut speech_chunks = 0usize;
        let candidates_csv = self.loaded_langs.join(",");

        while self.recording.load(Ordering::SeqCst) && !self.cancel_flag.load(Ordering::SeqCst) {
            match audio_rx.recv_timeout(Duration::from_millis(80)) {
                Ok(mut chunk) if !chunk.is_empty() => {
                    while let Ok(more) = audio_rx.try_recv() {
                        chunk.extend_from_slice(&more);
                    }
                    let sum_sq: f64 = chunk.iter().map(|&v| (v as f64) * (v as f64)).sum();
                    let rms = (sum_sq / (chunk.len() as f64)).sqrt() as f32;
                    let level = (rms * 6.5).min(1.0);
                    let _ = self.app.emit("asr-level", level);

                    if session_ptr.is_null() {
                        lid_buf.extend_from_slice(&chunk);
                        if rms > 0.015 {
                            speech_chunks += 1;
                        }
                        if (speech_chunks >= 6 && lid_buf.len() >= 16_000) || lid_buf.len() >= 35_200 {
                            let detected = detect_language(self.lid_ptr, &lid_buf, &candidates_csv);
                            active_lang = self.resolve_lang(detected.as_deref().unwrap_or(""));
                            let _ = self.app.emit("asr-lang", &active_lang);
                            if let Ok(ptr) = open_session(self.model_ptr, &active_lang, beam, &context_text) {
                                session_ptr = ptr;
                                let raw = unsafe { tinyasr_session_push(session_ptr, lid_buf.as_ptr(), lid_buf.len()) };
                                self.handle_json(raw, &active_lang, &target, &rules, add_space);
                            }
                            lid_buf.clear();
                        }
                    } else {
                        let raw = unsafe { tinyasr_session_push(session_ptr, chunk.as_ptr(), chunk.len()) };
                        self.handle_json(raw, &active_lang, &target, &rules, add_space);
                    }
                }
                _ => {}
            }
        }

        drop(stream);

        if !self.cancel_flag.load(Ordering::SeqCst) {
            if session_ptr.is_null() && !lid_buf.is_empty() {
                let detected = detect_language(self.lid_ptr, &lid_buf, &candidates_csv);
                active_lang = self.resolve_lang(detected.as_deref().unwrap_or(""));
                if let Ok(ptr) = open_session(self.model_ptr, &active_lang, beam, &context_text) {
                    session_ptr = ptr;
                    let raw = unsafe { tinyasr_session_push(session_ptr, lid_buf.as_ptr(), lid_buf.len()) };
                    self.handle_json(raw, &active_lang, &target, &rules, add_space);
                }
            }
            if !session_ptr.is_null() {
                let raw = unsafe { tinyasr_session_finish(session_ptr) };
                self.handle_json(raw, &active_lang, &target, &rules, add_space);
            }
        }

        if !session_ptr.is_null() {
            unsafe { tinyasr_session_free(session_ptr) };
        }
        self.recording.store(false, Ordering::SeqCst);
        let _ = self.app.emit("asr-level", 0.0f32);
        let _ = self.app.emit("asr-state", serde_json::json!({ "status": "idle", "target": target }));
    }

    fn handle_json(
        &self,
        raw: *const c_char,
        lang: &str,
        target: &str,
        rules: &[DictRule],
        add_space: bool,
    ) {
        if raw.is_null() || self.cancel_flag.load(Ordering::SeqCst) {
            return;
        }
        let Ok(s) = unsafe { CStr::from_ptr(raw) }.to_str() else {
            return;
        };
        let trimmed = s.trim();
        if trimmed.is_empty() || trimmed == "[]" {
            return;
        }
        let Ok(events) = serde_json::from_str::<Vec<serde_json::Value>>(trimmed) else {
            return;
        };

        for ev in events {
            match ev["type"].as_str().unwrap_or("") {
                "partial" => {
                    let open = join_words(ev["open"].as_array(), lang);
                    let tail = join_words(ev["tail"].as_array(), lang);
                    let _ = self.app.emit(
                        "asr-partial",
                        serde_json::json!({ "open": open, "tail": tail, "target": target }),
                    );
                }
                "commit" => {
                    let text = join_words(ev["words"].as_array(), lang);
                    if !text.is_empty() {
                        let processed = apply_replacements(&text, rules);
                        if target == "global" {
                            let to_type = if add_space && !processed.ends_with('\n') {
                                format!("{processed} ")
                            } else {
                                processed.clone()
                            };
                            inject::type_unicode_text(&to_type);
                        }
                        let _ = self.app.emit(
                            "asr-commit",
                            serde_json::json!({ "text": processed, "target": target }),
                        );
                    }
                }
                "replace" => {
                    let text = join_words(ev["words"].as_array(), lang);
                    if !text.is_empty() && target == "pad" {
                        let processed = apply_replacements(&text, rules);
                        let _ = self.app.emit(
                            "asr-replace",
                            serde_json::json!({ "text": processed, "target": target }),
                        );
                    }
                }
                _ => {}
            }
        }
    }
}

fn open_session(
    model_ptr: *const TinyAsrModels,
    lang: &str,
    beam: u32,
    context_text: &str,
) -> Result<*mut TinyAsrSession, String> {
    let c_lang = CString::new(lang).map_err(|e| e.to_string())?;
    let mut err_buf = [0 as c_char; 512];
    let ptr = unsafe {
        tinyasr_session_new(
            model_ptr,
            c_lang.as_ptr(),
            Some(mono_clock),
            beam,
            0,
            err_buf.as_mut_ptr(),
            err_buf.len(),
        )
    };
    if ptr.is_null() {
        let msg = unsafe { CStr::from_ptr(err_buf.as_ptr()).to_string_lossy().into_owned() };
        return Err(if msg.is_empty() { "Failed to start tinyasr session".into() } else { msg });
    }
    if !context_text.trim().is_empty() {
        if let Ok(c_ctx) = CString::new(context_text.trim()) {
            unsafe {
                tinyasr_session_set_context(ptr, std::ptr::null(), c_ctx.as_ptr(), std::ptr::null(), 1.5);
            }
        }
    }
    Ok(ptr)
}

fn detect_language(lid_ptr: *const TinylidModel, audio: &[f32], candidates: &str) -> Option<String> {
    if lid_ptr.is_null() || audio.is_empty() {
        return None;
    }
    let c_cand = CString::new(candidates).ok()?;
    let mut out = [0 as c_char; 32];
    let mut prob: c_float = 0.0;
    let rc = unsafe {
        tinylid_detect(
            lid_ptr,
            audio.as_ptr(),
            audio.len(),
            c_cand.as_ptr(),
            out.as_mut_ptr(),
            out.len(),
            &mut prob,
        )
    };
    if rc == 1 {
        let s = unsafe { CStr::from_ptr(out.as_ptr()) }.to_string_lossy().into_owned();
        if !s.is_empty() {
            return Some(s);
        }
    }
    None
}

fn join_words(words: Option<&Vec<serde_json::Value>>, lang: &str) -> String {
    let Some(arr) = words else { return String::new() };
    let is_cjk = lang.starts_with("zh") || lang.starts_with("ja") || lang.starts_with("yue");
    let mut sb = String::new();
    for item in arr {
        let raw = item["text"].as_str().unwrap_or("");
        if raw.is_empty() {
            continue;
        }
        if raw == "\n" || raw == "\n\n" {
            sb.push_str(raw);
            continue;
        }
        let w = raw.trim();
        if w.is_empty() {
            continue;
        }
        let join = item["join"].as_bool().unwrap_or(false);
        let prev_nl = sb.ends_with('\n');
        let leading_punct = w.chars().count() == 1
            && matches!(
                w.chars().next().unwrap_or(' '),
                '.' | ',' | '!' | '?' | '؟' | '،' | '؛' | ':' | ';'
            );
        if !sb.is_empty() && !prev_nl && !join && !is_cjk && !leading_punct {
            sb.push(' ');
        }
        sb.push_str(w);
    }
    sb
}

fn start_mic_stream(tx: mpsc::Sender<Vec<f32>>) -> Result<cpal::Stream, String> {
    let host = cpal::default_host();
    let device = host
        .default_input_device()
        .ok_or_else(|| "No microphone device found".to_string())?;
    let config = device.default_input_config().map_err(|e| e.to_string())?;
    let channels = config.channels() as usize;
    let in_rate = config.sample_rate().0;
    let err_fn = |err| eprintln!("Microphone stream error: {err}");

    let stream = match config.sample_format() {
        SampleFormat::F32 => {
            let mut acc = Vec::with_capacity(4096);
            device
                .build_input_stream(
                    &config.into(),
                    move |data: &[f32], _| push_resampled(data, channels, in_rate, &mut acc, &tx),
                    err_fn,
                    None,
                )
                .map_err(|e| e.to_string())?
        }
        SampleFormat::I16 => {
            let mut acc = Vec::with_capacity(4096);
            device
                .build_input_stream(
                    &config.into(),
                    move |data: &[i16], _| {
                        let f: Vec<f32> = data.iter().map(|&s| s as f32 / 32768.0).collect();
                        push_resampled(&f, channels, in_rate, &mut acc, &tx);
                    },
                    err_fn,
                    None,
                )
                .map_err(|e| e.to_string())?
        }
        SampleFormat::U16 => {
            let mut acc = Vec::with_capacity(4096);
            device
                .build_input_stream(
                    &config.into(),
                    move |data: &[u16], _| {
                        let f: Vec<f32> = data.iter().map(|&s| (s as f32 - 32768.0) / 32768.0).collect();
                        push_resampled(&f, channels, in_rate, &mut acc, &tx);
                    },
                    err_fn,
                    None,
                )
                .map_err(|e| e.to_string())?
        }
        fmt => return Err(format!("Unsupported microphone format: {fmt:?}")),
    };

    stream.play().map_err(|e| e.to_string())?;
    Ok(stream)
}

fn push_resampled(
    interleaved: &[f32],
    channels: usize,
    in_rate: u32,
    acc: &mut Vec<f32>,
    tx: &mpsc::Sender<Vec<f32>>,
) {
    if channels == 0 || interleaved.is_empty() {
        return;
    }
    let frames = interleaved.len() / channels;
    let mut mono = Vec::with_capacity(frames);
    for i in 0..frames {
        let mut sum = 0.0f32;
        for c in 0..channels {
            sum += interleaved[i * channels + c];
        }
        mono.push(sum / (channels as f32));
    }

    if in_rate == 16_000 {
        acc.extend_from_slice(&mono);
    } else {
        let ratio = (in_rate as f64) / 16_000.0;
        let out_len = ((mono.len() as f64) / ratio).floor() as usize;
        for i in 0..out_len {
            let src_pos = (i as f64) * ratio;
            let idx = src_pos as usize;
            let frac = (src_pos - (idx as f64)) as f32;
            let s0 = mono[idx];
            let s1 = mono.get(idx + 1).copied().unwrap_or(s0);
            acc.push(s0 + (s1 - s0) * frac);
        }
    }

    while acc.len() >= 1600 {
        let chunk: Vec<f32> = acc.drain(..1600).collect();
        let _ = tx.send(chunk);
    }
}