#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod asr;
mod inject;
mod models;

use asr::AsrController;
use models::{AppConfig, DictRule, FullStatePayload, ModelStore};
use std::sync::atomic::Ordering;
use std::sync::Mutex;
use tauri::menu::{Menu, MenuItem};
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{AppHandle, Emitter, Manager, State};

struct AppState {
    store: ModelStore,
    config: Mutex<AppConfig>,
    asr: AsrController,
    active_target: Mutex<String>,
}

impl AppState {
    fn snapshot(&self) -> FullStatePayload {
        let cfg = self.config.lock().unwrap().clone();
        let models = self.store.build_catalog(&cfg);
        let brain = self.store.brain_statuses();
        let updates_count = models.iter().filter(|m| m.has_update).count();
        let is_recording = self.asr.recording.load(Ordering::SeqCst);
        let recording_target = self.active_target.lock().unwrap().clone();
        FullStatePayload {
            config: cfg,
            models,
            brain,
            updates_count,
            is_recording,
            recording_target,
        }
    }
}

#[tauri::command]
fn get_state(state: State<'_, AppState>) -> FullStatePayload {
    state.snapshot()
}

#[tauri::command]
fn update_settings(
    app: AppHandle,
    state: State<'_, AppState>,
    app_lang: Option<String>,
    ui_style: Option<String>,
    onboarding_done: Option<bool>,
    active_model_id: Option<String>,
    active_lang: Option<String>,
    beam_width: Option<u32>,
    add_trailing_space: Option<bool>,
) -> FullStatePayload {
    {
        let mut cfg = state.config.lock().unwrap();
        if let Some(v) = app_lang { cfg.app_lang = v; }
        if let Some(v) = ui_style { cfg.ui_style = v; }
        if let Some(v) = onboarding_done { cfg.onboarding_done = v; }
        if let Some(v) = active_model_id { cfg.active_model_id = Some(v); }
        if let Some(v) = active_lang { cfg.active_lang = v; }
        if let Some(v) = beam_width { cfg.beam_width = v.clamp(1, 4); }
        if let Some(v) = add_trailing_space { cfg.add_trailing_space = v; }
        state.store.save_config(&cfg);
    }
    let snap = state.snapshot();
    let _ = app.emit("state-updated", &snap);
    snap
}

#[tauri::command]
fn add_dict_rule(app: AppHandle, state: State<'_, AppState>, from: String, to: String) -> FullStatePayload {
    let f = from.trim().to_string();
    let t = to.trim().to_string();
    if !f.is_empty() && !t.is_empty() {
        let mut cfg = state.config.lock().unwrap();
        cfg.dict_rules.retain(|r| !r.from.eq_ignore_ascii_case(&f));
        cfg.dict_rules.insert(0, DictRule { from: f, to: t });
        state.store.save_config(&cfg);
    }
    let snap = state.snapshot();
    let _ = app.emit("state-updated", &snap);
    snap
}

#[tauri::command]
fn remove_dict_rule(app: AppHandle, state: State<'_, AppState>, from: String) -> FullStatePayload {
    {
        let mut cfg = state.config.lock().unwrap();
        cfg.dict_rules.retain(|r| !r.from.eq_ignore_ascii_case(from.trim()));
        state.store.save_config(&cfg);
    }
    let snap = state.snapshot();
    let _ = app.emit("state-updated", &snap);
    snap
}

#[tauri::command]
fn sync_upstream_and_brain(app: AppHandle, force: bool) {
    std::thread::spawn(move || {
        let state = app.state::<AppState>();
        let mut cfg = state.config.lock().unwrap().clone();
        let app_emit = app.clone();
        let _ = app.emit("sync-status", serde_json::json!({ "syncing": true }));
        let res = state.store.sync_upstream_and_brain(&mut cfg, force, |bkey, pct| {
            let _ = app_emit.emit("brain-progress", serde_json::json!({ "key": bkey, "percent": pct }));
        });
        {
            let mut locked = state.config.lock().unwrap();
            *locked = cfg;
        }
        let snap = state.snapshot();
        let _ = app.emit("sync-status", serde_json::json!({
            "syncing": false,
            "ok": res.is_ok(),
            "error": res.err()
        }));
        let _ = app.emit("state-updated", &snap);
    });
}

#[tauri::command]
fn download_model(app: AppHandle, model_id: String) {
    std::thread::spawn(move || {
        let state = app.state::<AppState>();
        let mut cfg = state.config.lock().unwrap().clone();
        let app_emit = app.clone();
        let mid = model_id.clone();
        let res = state.store.download_model(&mut cfg, &model_id, |pct| {
            let _ = app_emit.emit("download-progress", serde_json::json!({ "modelId": mid, "percent": pct }));
        });
        {
            let mut locked = state.config.lock().unwrap();
            *locked = cfg;
        }
        if let Err(err) = res {
            let _ = app.emit("download-error", serde_json::json!({ "modelId": model_id, "error": err }));
        }
        let snap = state.snapshot();
        let _ = app.emit("state-updated", &snap);
    });
}

#[tauri::command]
fn delete_model(app: AppHandle, state: State<'_, AppState>, model_id: String) -> FullStatePayload {
    state.asr.unload();
    {
        let mut cfg = state.config.lock().unwrap();
        state.store.delete_model(&mut cfg, &model_id);
    }
    let snap = state.snapshot();
    let _ = app.emit("state-updated", &snap);
    snap
}

#[tauri::command]
fn toggle_dictation(app: AppHandle, state: State<'_, AppState>, target: String) -> Result<bool, String> {
    if state.asr.recording.load(Ordering::SeqCst) {
        state.asr.stop();
        return Ok(false);
    }
    let cfg = state.config.lock().unwrap().clone();
    let model_id = cfg
        .active_model_id
        .clone()
        .ok_or_else(|| "Please download a voice model first.".to_string())?;

    *state.active_target.lock().unwrap() = target.clone();
    state.asr.start(
        model_id,
        cfg.active_lang,
        cfg.beam_width,
        target,
        cfg.dict_rules,
        cfg.add_trailing_space,
    )?;
    let _ = app.emit("state-updated", state.snapshot());
    Ok(true)
}

#[tauri::command]
fn cancel_dictation(app: AppHandle, state: State<'_, AppState>) {
    state.asr.cancel();
    let _ = app.emit("state-updated", state.snapshot());
}

#[tauri::command]
fn set_orb_visible(app: AppHandle, state: State<'_, AppState>, visible: bool) -> FullStatePayload {
    if let Some(orb) = app.get_webview_window("orb") {
        if visible {
            inject::make_window_non_activating(&orb);
            let _ = orb.show();
            inject::make_window_non_activating(&orb);
        } else {
            let _ = orb.hide();
        }
    }
    {
        let mut cfg = state.config.lock().unwrap();
        cfg.orb_visible = visible;
        state.store.save_config(&cfg);
    }
    let snap = state.snapshot();
    let _ = app.emit("state-updated", &snap);
    snap
}

#[tauri::command]
fn show_main_window(app: AppHandle) {
    if let Some(win) = app.get_webview_window("main") {
        let _ = win.show();
        let _ = win.unminimize();
        let _ = win.set_focus();
    }
}

#[tauri::command]
fn check_app_update() -> serde_json::Value {
    let client = match reqwest::blocking::Client::builder()
        .user_agent("SayType-Desktop/3.0")
        .timeout(std::time::Duration::from_secs(10))
        .build()
    {
        Ok(c) => c,
        Err(e) => return serde_json::json!({ "ok": false, "error": e.to_string() }),
    };
    match client
        .get("https://api.github.com/repos/CyberRhythm/SayType/releases/latest")
        .send()
    {
        Ok(resp) if resp.status().is_success() => {
            if let Ok(v) = resp.json::<serde_json::Value>() {
                let tag = v["tag_name"].as_str().unwrap_or("").to_string();
                let url = v["html_url"]
                    .as_str()
                    .unwrap_or("https://github.com/CyberRhythm/SayType/releases/latest")
                    .to_string();
                return serde_json::json!({ "ok": true, "latest": tag, "current": "3.0.0", "url": url });
            }
            serde_json::json!({ "ok": false, "error": "Invalid JSON" })
        }
        Ok(resp) => serde_json::json!({ "ok": false, "error": format!("HTTP {}", resp.status()) }),
        Err(e) => serde_json::json!({ "ok": false, "error": e.to_string() }),
    }
}

fn main() {
    tauri::Builder::default()
        .setup(|app| {
            let data_dir = app
                .path()
                .app_data_dir()
                .unwrap_or_else(|_| std::env::temp_dir().join("saytype"));
            let store = ModelStore::new(data_dir.clone());
            let config = store.load_config();
            let orb_start = config.orb_visible;
            let asr = AsrController::spawn(app.handle().clone(), data_dir);

            app.manage(AppState {
                store,
                config: Mutex::new(config),
                asr,
                active_target: Mutex::new("pad".into()),
            });

            if let Some(orb) = app.get_webview_window("orb") {
                inject::make_window_non_activating(&orb);
                if orb_start {
                    let _ = orb.show();
                    inject::make_window_non_activating(&orb);
                }
            }

            // System Tray
            let show_i = MenuItem::with_id(app, "show", "Open SayType", true, None::<&str>)?;
            let orb_i = MenuItem::with_id(app, "toggle_orb", "Toggle Floating Orb", true, None::<&str>)?;
            let quit_i = MenuItem::with_id(app, "quit", "Quit", true, None::<&str>)?;
            let menu = Menu::with_items(app, &[&show_i, &orb_i, &quit_i])?;

            let mut tray_builder = TrayIconBuilder::new()
                .menu(&menu)
                .tooltip("SayType Desktop v3.0.0")
                .on_menu_event(|app, ev| match ev.id.as_ref() {
                    "show" => {
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                    }
                    "toggle_orb" => {
                        let st = app.state::<AppState>();
                        let cur = st.config.lock().unwrap().orb_visible;
                        let _ = set_orb_visible(app.clone(), st, !cur);
                    }
                    "quit" => {
                        app.exit(0);
                    }
                    _ => {}
                })
                .on_tray_icon_event(|tray, ev| {
                    if let TrayIconEvent::Click {
                        button: MouseButton::Left,
                        button_state: MouseButtonState::Up,
                        ..
                    } = ev
                    {
                        let app = tray.app_handle();
                        if let Some(w) = app.get_webview_window("main") {
                            let _ = w.show();
                            let _ = w.unminimize();
                            let _ = w.set_focus();
                        }
                    }
                });

            if let Some(icon) = app.default_window_icon() {
                tray_builder = tray_builder.icon(icon.clone());
            }
            let _ = tray_builder.build(app);

            // Auto-sync upstream models & 3 brain files silently on launch
            sync_upstream_and_brain(app.handle().clone(), false);

            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            get_state,
            update_settings,
            add_dict_rule,
            remove_dict_rule,
            sync_upstream_and_brain,
            download_model,
            delete_model,
            toggle_dictation,
            cancel_dictation,
            set_orb_visible,
            show_main_window,
            check_app_update
        ])
        .run(tauri::generate_context!())
        .expect("error while running SayType Desktop");
}