const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;
const { getCurrentWindow } = window.__TAURI__.window;

const APP_LANGS = [
  ["en", "English"],
  ["fa", "فارسی"],
  ["ar", "العربية"],
  ["tr", "Türkçe"],
  ["ru", "Русский"],
  ["es", "Español"],
  ["fr", "Français"],
  ["de", "Deutsch"],
];

const THEMES = [
  { id: "bento", name: "Bento Dock", descEn: "Floating pill dock & neon lime accent", descFa: "نوار کپسولی شناور و سبز نئونی", bg: "#0b0d12", card: "#161b24", accent: "#a3e635" },
  { id: "cockpit", name: "Cockpit", descEn: "Crisp engineering grid & amber accent", descFa: "طراحی مهندسی تیز و رنگ کهربایی", bg: "#090a0d", card: "#14171d", accent: "#f59e0b" },
  { id: "atelier", name: "Atelier", descEn: "Warm daylight paper & emerald accent", descFa: "تم روشن کاغذی و سبز زمردی", bg: "#f3efe6", card: "#ffffff", accent: "#0f766e" },
  { id: "original", name: "Original", descEn: "Midnight navy glass & electric blue", descFa: "سرمه‌ای شیشه‌ای با آبی الکتریک", bg: "#0b1020", card: "#151f38", accent: "#38bdf8" },
];

let state = null;
let wizardStep = 0;
let activeTab = 0; // 0=Home, 1=Models, 2=Settings
let modelFilter = "all";
let modelSearch = "";
let syncing = false;
let downloads = {};
let brainPct = {};
let padText = "";
let padPartial = "";
let statusMsg = "";

function isFa() { return state?.config?.app_lang === "fa"; }
function isRtl() { return ["fa", "ar"].includes(state?.config?.app_lang); }
function t(en, fa) { return isFa() ? fa : en; }

function applyChrome() {
  if (!state) return;
  document.body.dataset.theme = state.config.ui_style || "original";
  document.documentElement.dir = isRtl() ? "rtl" : "ltr";
  document.getElementById("tbLocalBadge").textContent = t("100% Local · Zero Telemetry", "۱۰۰٪ آفلاین · بدون ارسال داده");

  const activeModel = state.config.active_model_id || t("No Model", "بدون مدل");
  const brainReady = (state.brain || []).filter(b => b.installed).length;
  const recText = state.is_recording ? (state.recording_target === "global" ? "● ORB LIVE" : "● REC") : "Ready";
  document.getElementById("tbStatus").textContent = `${activeModel.toUpperCase()} · ${state.config.active_lang.toUpperCase()} · Brain ${brainReady}/3 · ${recText}`;

  const orbBtn = document.getElementById("btnTopOrb");
  orbBtn.classList.toggle("active", !!state.config.orb_visible);
  orbBtn.textContent = state.config.orb_visible ? t("● Orb ON", "● گوی فعال") : t("○ Orb", "○ گوی شناور");
}

function renderThemeCards() {
  return `<div class="theme-grid">${THEMES.map(th => {
    const sel = (state.config.ui_style || "original") === th.id;
    return `
      <div class="theme-card ${sel ? "selected" : ""}" data-theme-pick="${th.id}">
        <div class="theme-thumb" style="background:${th.bg}">
          <div style="position:absolute;top:10px;left:10px;right:10px;height:14px;border-radius:4px;background:${th.card};display:flex;align-items:center;padding:0 6px;">
            <span style="width:18px;height:5px;border-radius:3px;background:${th.accent};display:block;"></span>
          </div>
          <div style="position:absolute;top:30px;left:10px;width:44%;bottom:10px;border-radius:5px;background:${th.card};"></div>
          <div style="position:absolute;top:30px;right:10px;width:40%;bottom:10px;border-radius:5px;background:${th.card};border:1px solid ${th.accent}55;"></div>
        </div>
        <div style="font-weight:700;font-size:13.5px;color:${sel ? "var(--accent)" : "var(--text)"}">${th.name} ${sel ? "✓" : ""}</div>
        <div class="muted" style="font-size:11.5px">${isFa() ? th.descFa : th.descEn}</div>
      </div>`;
  }).join("")}</div>`;
}

function renderBrainCard() {
  return `
    <div class="card">
      <div class="card-title">
        <span>${t("Auto-Sync Core Brain (Silero VAD + TinyLID + TinyPar)", "مغز هسته (دانلود و آپدیت خودکار)")}</span>
        <button class="btn btn-soft" id="btnSyncNow">${syncing ? t("Syncing...", "در حال بررسی...") : t("Sync Now", "همگام‌سازی")}</button>
      </div>
      <div class="brain-row">
        ${(state.brain || []).map(b => {
          const p = brainPct[b.key];
          const lbl = (p !== undefined && p < 100) ? `${b.label} ${p}%` : (b.installed ? `${b.label} ✓` : `${b.label} ...`);
          return `<div class="brain-pill ${b.installed ? "ok" : ""}">${lbl}</div>`;
        }).join("")}
      </div>
    </div>`;
}

function renderModelCard(m) {
  const isActive = m.installed && state.config.active_model_id === m.id;
  const pct = downloads[m.id];
  return `
    <div class="card ${isActive ? "active-border" : ""}">
      <div class="row-between">
        <div>
          <div style="font-weight:700;font-size:14.5px">${m.title}</div>
          <div class="muted">${m.subtitle}</div>
          <div class="muted" style="margin-top:3px;color:${m.has_update ? "var(--accent)" : "var(--muted)"}">
            ${m.size_mb.toFixed(1)} MB ${m.has_update ? " · " + t("Update available on tinyasr", "نسخه جدیدتر در مخزن اصلی موجود است") : ""}
          </div>
        </div>
        <div class="row">
          ${pct !== undefined
            ? `<span style="color:var(--accent);font-weight:700">${pct}%</span>`
            : `
              ${m.has_update ? `<button class="btn btn-accent" data-dl="${m.id}">${t("Update", "آپدیت")}</button>` : ""}
              ${isActive
                ? `<button class="btn btn-success">${t("Active ✓", "فعال ✓")}</button>`
                : (m.installed
                    ? `<button class="btn btn-soft" data-use="${m.id}">${t("Use", "انتخاب")}</button>`
                    : `<button class="btn btn-accent" data-dl="${m.id}">${t("Download", "دانلود")}</button>`)}
              ${m.installed ? `<button class="btn btn-danger" data-del="${m.id}">✕</button>` : ""}
            `
          }
        </div>
      </div>
      ${pct !== undefined ? `<div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>` : ""}
      ${isActive && m.languages.length ? `
        <div class="row" style="margin-top:10px">
          ${m.languages.map(l => `<button class="chip ${state.config.active_lang === l.code ? "active" : ""}" data-lang="${l.code}">${l.native_name}</button>`).join("")}
          ${m.languages.length > 1 ? `<button class="chip ${state.config.active_lang === "auto" ? "active" : ""}" data-lang="auto">${t("Auto (TinyLID)", "خودکار (TinyLID)")}</button>` : ""}
        </div>
      ` : ""}
    </div>`;
}

function renderOnboarding() {
  const steps = [
    t("1. Language", "۱. زبان"),
    t("2. Interface", "۲. ظاهر"),
    t("3. Models & Brain", "۳. مدل‌ها و مغز"),
  ];
  let body = "";
  if (wizardStep === 0) {
    body = `
      <div style="text-align:center;margin-top:18px">
        <img src="icon.png" style="width:64px;height:64px;border-radius:16px;margin-bottom:12px" onerror="this.style.display='none'" />
        <h1 style="font-size:24px;margin-bottom:8px">${t("Welcome to SayType Desktop", "به SayType دسکتاپ خوش آمدید")}</h1>
        <p class="muted">${t("100% offline multilingual voice dictation with Floating Orb. Choose your language to begin.", "تایپ صوتی ۱۰۰٪ آفلاین و خصوصی با گوی شناور. برای شروع زبان برنامه را انتخاب کنید.")}</p>
      </div>
      <div class="lang-grid">
        ${APP_LANGS.map(([code, name]) => `
          <div class="lang-tile ${state.config.app_lang === code ? "selected" : ""}" data-app-lang="${code}">
            ${name} ${state.config.app_lang === code ? "✓" : ""}
          </div>`).join("")}
      </div>`;
  } else if (wizardStep === 1) {
    body = `
      <div style="text-align:center;margin-top:8px">
        <h1 style="font-size:22px;margin-bottom:6px">${t("Choose Your Interface Architecture", "معماری رابط کاربری را انتخاب کنید")}</h1>
        <p class="muted">${t("Updates the top bar, app workspace, and Floating Orb live.", "نوار بالا، صفحه برنامه و گوی شناور همان لحظه تغییر می‌کنند.")}</p>
      </div>
      ${renderThemeCards()}`;
  } else {
    const featured = state.models.filter(m => ["fa", "en-fa", "ar", "tr-az", "en-ru-uk"].includes(m.id) || m.installed);
    body = `
      <div style="text-align:center;margin-bottom:14px">
        <h1 style="font-size:21px;margin-bottom:6px">${t("Core Brain & Voice Model", "مغز هسته و مدل صوتی")}</h1>
        <p class="muted">${t("Core brain files auto-sync. Download or update your language model once.", "فایل‌های مغز هسته خودکار همگام می‌شوند. مدل زبانی خود را یک‌بار دانلود یا آپدیت کنید.")}</p>
      </div>
      ${renderBrainCard()}
      ${featured.map(renderModelCard).join("")}`;
  }

  return `
    <div class="scroll-area">
      <div class="container">
        <div class="wizard-steps">
          ${steps.map((s, i) => `<div class="step-pill ${i === wizardStep ? "current" : (i < wizardStep ? "done" : "")}" data-step="${i}">${i < wizardStep ? "✓ " : ""}${s}</div>`).join("")}
        </div>
        ${body}
      </div>
    </div>
    <div class="wizard-footer">
      <button class="btn" id="btnWizLeft">${wizardStep === 0 ? t("Skip setup", "رد کردن") : t("← Back", "بازگشت →")}</button>
      <button class="btn btn-accent" id="btnWizRight">${wizardStep < 2 ? t("Continue →", "ادامه ←") : t("Get Started ✓", "شروع استفاده ✓")}</button>
    </div>`;
}

function renderHomeTab() {
  const activeSpec = state.models.find(m => m.id === state.config.active_model_id);
  const padRec = state.is_recording && state.recording_target === "pad";
  return `
    <div class="card">
      <div class="row-between">
        <div>
          <div style="font-weight:700;font-size:15.5px">${activeSpec ? activeSpec.title : t("No Voice Model Installed", "مدل صوتی نصب نشده است")}</div>
          <div class="muted" style="margin-top:3px">
            ${activeSpec
              ? `${t("Active Language", "زبان فعال")}: <b>${state.config.active_lang.toUpperCase()}</b> · ${t("Mode 2: Floating Orb types live in any app while your physical keyboard keeps working.", "روش دوم: گوی شناور در هر برنامه‌ای زنده تایپ می‌کند و کیبورد فیزیکی هم‌زمان فعال است.")}`
              : t("Open Models tab to download Persian or 38+ languages.", "برای دانلود مدل فارسی یا ۳۸+ زبان به بخش مدل‌ها بروید.")}
          </div>
        </div>
        <div class="row">
          <button class="btn ${state.config.orb_visible ? "btn-accent" : "btn-soft"}" id="btnHomeOrb">
            ${state.config.orb_visible ? t("Hide Floating Orb", "بستن گوی شناور") : t("Launch Floating Orb", "فعال‌سازی گوی شناور")}
          </button>
          <button class="btn" id="btnGoModels">${t("Models", "مدل‌ها")}${state.updates_count ? ` (${state.updates_count})` : ""}</button>
        </div>
      </div>
    </div>

    <div class="card pad-box">
      <div class="card-title">
        <span>${t("Mode 1 — Live Dictation Pad (Click & Speak)", "روش اول — کادر دیکته زنده (کلیک کنید و صحبت کنید)")}</span>
        <div class="row">
          <button class="btn ${padRec ? "btn-danger" : "btn-accent"}" id="btnPadMic">
            ${padRec ? t("■ Stop Listening", "■ توقف ضبط") : t("🎙 Start Dictating Here", "🎙 شروع تایپ صوتی اینجا")}
          </button>
          <button class="btn" id="btnPadCopy">${t("Copy", "کپی")}</button>
          <button class="btn" id="btnPadClear">${t("Clear", "پاک کردن")}</button>
        </div>
      </div>
      <div class="live-partial" id="livePartial">${padPartial || statusMsg}</div>
      <textarea class="pad-textarea ${padRec ? "recording" : ""}" id="padArea" placeholder="${t("Click here or press Start Dictating — everything you say types live right here...", "اینجا کلیک کنید یا دکمه شروع را بزنید؛ هر چه بگویید بلافاصله همین‌جا تایپ می‌شود...")}">${padText}</textarea>
    </div>`;
}

function renderModelsTab() {
  const q = modelSearch.trim().toLowerCase();
  const filtered = state.models.filter(m => {
    const fOk = modelFilter === "all" || (modelFilter === "installed" && m.installed) || (modelFilter === "updates" && m.has_update);
    const qOk = !q || m.id.toLowerCase().includes(q) || m.title.toLowerCase().includes(q) || m.subtitle.toLowerCase().includes(q);
    return fOk && qOk;
  });

  return `
    ${renderBrainCard()}
    <div class="row" style="margin-bottom:12px">
      <input class="input" id="modelSearchInput" style="flex:1" placeholder="${t("Search 38+ languages...", "جست‌وجو بین ۳۸+ مدل زبانی...")}" value="${modelSearch.replace(/"/g, "&quot;")}" />
      <button class="chip ${modelFilter === "all" ? "active" : ""}" data-mfilter="all">${t("All", "همه")} (${state.models.length})</button>
      <button class="chip ${modelFilter === "installed" ? "active" : ""}" data-mfilter="installed">${t("Installed", "نصب‌شده")} (${state.models.filter(m => m.installed).length})</button>
      <button class="chip ${modelFilter === "updates" ? "active" : ""}" data-mfilter="updates">${t("Updates", "آپدیت‌ها")} (${state.updates_count})</button>
    </div>
    <div id="modelsList">
      ${filtered.length ? filtered.map(renderModelCard).join("") : `<div class="card muted" style="text-align:center">${t("No matching models found.", "مدلی پیدا نشد.")}</div>`}
    </div>`;
}

function renderSettingsTab() {
  return `
    <div class="card">
      <div class="card-title">${t("App Language & Interface", "زبان برنامه و رابط کاربری")}</div>
      <div class="row" style="margin-bottom:12px">
        ${APP_LANGS.map(([code, name]) => `<button class="chip ${state.config.app_lang === code ? "active" : ""}" data-app-lang="${code}">${name}</button>`).join("")}
      </div>
      ${renderThemeCards()}
    </div>

    <div class="card">
      <div class="card-title">${t("Recognition & Dictation", "تنظیمات تشخیص صدا و تایپ")}</div>
      <div class="row-between" style="margin-bottom:10px">
        <span>${t("Recognition Accuracy (Beam Width)", "دقت تشخیص صدا (Beam)")}</span>
        <div class="row">
          ${[[1, "Fast (1)"], [2, "Balanced (2)"], [4, "Best (4)"]].map(([b, lbl]) =>
            `<button class="chip ${state.config.beam_width === b ? "active" : ""}" data-beam="${b}">${lbl}</button>`
          ).join("")}
        </div>
      </div>
      <div class="row-between">
        <span>${t("Add space automatically after each spoken phrase", "افزودن خودکار فاصله بعد از هر جمله")}</span>
        <input type="checkbox" id="chkTrailingSpace" ${state.config.add_trailing_space ? "checked" : ""} />
      </div>
    </div>

    <div class="card">
      <div class="card-title">${t("Personal Dictionary & Context Biasing", "دیکشنری شخصی و بوست تشخیص اسامی")}</div>
      <div class="row" style="margin-bottom:10px">
        <input class="input" id="dictFrom" style="flex:1" placeholder="${t("Heard word", "کلمه اشتباه")}" />
        <input class="input" id="dictTo" style="flex:1" placeholder="${t("Replace with", "اصلاح به...")}" />
        <button class="btn btn-accent" id="btnAddDict">${t("Add", "افزودن")}</button>
      </div>
      ${(state.config.dict_rules || []).map(r => `
        <div class="row-between" style="padding:7px 10px;background:var(--bg);border:1px solid var(--border);border-radius:var(--radius-btn);margin-bottom:6px">
          <span>${r.from} → ${r.to}</span>
          <button class="btn btn-danger" style="padding:3px 9px" data-del-dict="${r.from.replace(/"/g, "&quot;")}">✕</button>
        </div>`).join("")}
    </div>

    <div class="card">
      <div class="card-title">${t("Updates & Setup", "آپدیت و راه‌اندازی")}</div>
      <div class="row">
        <button class="btn" id="btnCheckUpdate">${t("Check for App Update", "بررسی نسخه جدید")}</button>
        <button class="btn" id="btnReplayWiz">${t("Run Setup Wizard Again", "اجرای مجدد ویزارد")}</button>
      </div>
    </div>`;
}

function render() {
  if (!state) return;
  applyChrome();
  const root = document.getElementById("appRoot");

  if (!state.config.onboarding_done) {
    root.innerHTML = renderOnboarding();
  } else {
    const tabContent = activeTab === 0 ? renderHomeTab() : (activeTab === 1 ? renderModelsTab() : renderSettingsTab());
    root.innerHTML = `
      <div class="scroll-area"><div class="container">${tabContent}</div></div>
      <nav class="nav-wrap">
        <div class="nav-dock">
          <button class="nav-tab ${activeTab === 0 ? "active" : ""}" data-tab="0">⌂ ${t("Home", "خانه")}</button>
          <button class="nav-tab ${activeTab === 1 ? "active" : ""}" data-tab="1">◈ ${t("Models", "مدل‌ها")}${state.updates_count ? ` (${state.updates_count})` : ""}</button>
          <button class="nav-tab ${activeTab === 2 ? "active" : ""}" data-tab="2">⚙ ${t("Settings", "تنظیمات")}</button>
        </div>
      </nav>`;
  }
  bindEvents();
}

function bindEvents() {
  document.querySelectorAll("[data-app-lang]").forEach(el => {
    el.onclick = async () => { state = await invoke("update_settings", { appLang: el.dataset.appLang }); render(); };
  });
  document.querySelectorAll("[data-theme-pick]").forEach(el => {
    el.onclick = async () => { state = await invoke("update_settings", { uiStyle: el.dataset.themePick }); render(); };
  });
  document.querySelectorAll("[data-step]").forEach(el => {
    el.onclick = () => { wizardStep = Number(el.dataset.step); render(); };
  });
  document.querySelectorAll("[data-tab]").forEach(el => {
    el.onclick = () => { activeTab = Number(el.dataset.tab); render(); };
  });
  document.querySelectorAll("[data-dl]").forEach(el => {
    el.onclick = () => { downloads[el.dataset.dl] = 1; render(); invoke("download_model", { modelId: el.dataset.dl }); };
  });
  document.querySelectorAll("[data-use]").forEach(el => {
    el.onclick = async () => { state = await invoke("update_settings", { activeModelId: el.dataset.use }); render(); };
  });
  document.querySelectorAll("[data-del]").forEach(el => {
    el.onclick = async () => { state = await invoke("delete_model", { modelId: el.dataset.del }); render(); };
  });
  document.querySelectorAll("[data-lang]").forEach(el => {
    el.onclick = async () => { state = await invoke("update_settings", { activeLang: el.dataset.lang }); render(); };
  });
  document.querySelectorAll("[data-mfilter]").forEach(el => {
    el.onclick = () => { modelFilter = el.dataset.mfilter; render(); };
  });
  document.querySelectorAll("[data-beam]").forEach(el => {
    el.onclick = async () => { state = await invoke("update_settings", { beamWidth: Number(el.dataset.beam) }); render(); };
  });
  document.querySelectorAll("[data-del-dict]").forEach(el => {
    el.onclick = async () => { state = await invoke("remove_dict_rule", { from: el.dataset.delDict }); render(); };
  });

  const btnSync = document.getElementById("btnSyncNow");
  if (btnSync) btnSync.onclick = () => invoke("sync_upstream_and_brain", { force: true });

  const wizL = document.getElementById("btnWizLeft");
  if (wizL) wizL.onclick = async () => {
    if (wizardStep === 0) { state = await invoke("update_settings", { onboardingDone: true }); render(); }
    else { wizardStep--; render(); }
  };
  const wizR = document.getElementById("btnWizRight");
  if (wizR) wizR.onclick = async () => {
    if (wizardStep < 2) { wizardStep++; render(); }
    else { state = await invoke("update_settings", { onboardingDone: true }); render(); }
  };

  const homeOrb = document.getElementById("btnHomeOrb");
  if (homeOrb) homeOrb.onclick = async () => { state = await invoke("set_orb_visible", { visible: !state.config.orb_visible }); render(); };

  const goModels = document.getElementById("btnGoModels");
  if (goModels) goModels.onclick = () => { activeTab = 1; render(); };

  const padMic = document.getElementById("btnPadMic");
  if (padMic) padMic.onclick = () => invoke("toggle_dictation", { target: "pad" }).catch(e => { statusMsg = String(e); render(); });

  const padArea = document.getElementById("padArea");
  if (padArea) {
    padArea.oninput = () => { padText = padArea.value; };
    padArea.onclick = () => {
      if (!state.is_recording && state.config.active_model_id) {
        invoke("toggle_dictation", { target: "pad" }).catch(() => {});
      }
    };
  }
  const padCopy = document.getElementById("btnPadCopy");
  if (padCopy) padCopy.onclick = () => navigator.clipboard.writeText(padText);
  const padClear = document.getElementById("btnPadClear");
  if (padClear) padClear.onclick = () => { padText = ""; padPartial = ""; render(); };

  const search = document.getElementById("modelSearchInput");
  if (search) {
    search.oninput = () => {
      modelSearch = search.value;
      const pos = search.selectionStart;
      render();
      const s2 = document.getElementById("modelSearchInput");
      if (s2) { s2.focus(); s2.setSelectionRange(pos, pos); }
    };
  }

  const chkSpace = document.getElementById("chkTrailingSpace");
  if (chkSpace) chkSpace.onchange = async () => { state = await invoke("update_settings", { addTrailingSpace: chkSpace.checked }); };

  const addDict = document.getElementById("btnAddDict");
  if (addDict) addDict.onclick = async () => {
    const f = document.getElementById("dictFrom").value.trim();
    const to = document.getElementById("dictTo").value.trim();
    if (f && to) { state = await invoke("add_dict_rule", { from: f, to }); render(); }
  };

  const replay = document.getElementById("btnReplayWiz");
  if (replay) replay.onclick = async () => { wizardStep = 0; state = await invoke("update_settings", { onboardingDone: false }); render(); };

  const upd = document.getElementById("btnCheckUpdate");
  if (upd) upd.onclick = async () => {
    const res = await invoke("check_app_update");
    alert(res.ok ? `Current: v${res.current} | Latest: ${res.latest}` : `Update check failed: ${res.error}`);
  };
}

async function init() {
  const win = getCurrentWindow();
  document.getElementById("btnMin").onclick = () => win.minimize();
  document.getElementById("btnMax").onclick = () => win.toggleMaximize();
  document.getElementById("btnClose").onclick = () => win.hide();
  document.getElementById("btnTopOrb").onclick = async () => {
    if (!state) return;
    state = await invoke("set_orb_visible", { visible: !state.config.orb_visible });
    render();
  };

  await listen("state-updated", e => { state = e.payload; render(); });
  await listen("sync-status", e => { syncing = !!e.payload.syncing; if (!syncing) brainPct = {}; render(); });
  await listen("brain-progress", e => { brainPct[e.payload.key] = e.payload.percent; render(); });
  await listen("download-progress", e => {
    downloads[e.payload.modelId] = e.payload.percent;
    if (e.payload.percent >= 100) delete downloads[e.payload.modelId];
    render();
  });
  await listen("download-error", e => { delete downloads[e.payload.modelId]; alert(e.payload.error); render(); });
  await listen("asr-state", e => {
    if (!state) return;
    state.is_recording = e.payload.status === "listening";
    if (e.payload.target) state.recording_target = e.payload.target;
    if (e.payload.status === "loading") statusMsg = t("Loading model...", "در حال بارگذاری مدل...");
    else if (e.payload.status === "idle") { padPartial = ""; statusMsg = ""; }
    render();
  });
  await listen("asr-partial", e => {
    if (e.payload.target !== "pad") return;
    padPartial = [e.payload.open, e.payload.tail].filter(Boolean).join(" ");
    const el = document.getElementById("livePartial");
    if (el) el.textContent = padPartial;
  });
  await listen("asr-commit", e => {
    if (e.payload.target !== "pad") return;
    const sep = padText && !padText.endsWith(" ") && !padText.endsWith("\n") ? " " : "";
    padText += sep + e.payload.text;
    padPartial = "";
    const ta = document.getElementById("padArea");
    if (ta) ta.value = padText;
    const lp = document.getElementById("livePartial");
    if (lp) lp.textContent = "";
  });
  await listen("asr-error", e => { statusMsg = String(e.payload); render(); });

  state = await invoke("get_state");
  render();
}

init();