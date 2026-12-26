/* Tempo — app core: persistent store, router, shared view API. */
(function () {
  'use strict';

  /* ------------------------------------------------------------- store */

  const STORE_KEY = 'tempo-desktop-v1';

  const DEFAULT_SETTINGS = {
    restSeconds: 90,
    soundEnabled: true,
    insistentAlarm: true,
    hapticsEnabled: true,
    dynamicAccent: false,
    weeklyGoal: 4,
    restDays: [0],            // 0 = Sunday
    scheduleImage: null,      // file:// URL
    sessionStartedAt: 0,      // epoch ms while a workout session is open
    synapseBest: null
  };

  function load() {
    try {
      const raw = localStorage.getItem(STORE_KEY);
      if (raw) return JSON.parse(raw);
    } catch (_) {}
    return { settings: { ...DEFAULT_SETTINGS }, logs: {} };
  }

  const db = load();
  db.settings = { ...DEFAULT_SETTINGS, ...(db.settings || {}) };
  db.logs = db.logs || {};

  function persist() {
    try { localStorage.setItem(STORE_KEY, JSON.stringify(db)); } catch (_) {}
  }

  function todayKey(d) {
    const dt = d || new Date();
    return dt.getFullYear() + '-' +
      String(dt.getMonth() + 1).padStart(2, '0') + '-' +
      String(dt.getDate()).padStart(2, '0');
  }

  const store = {
    getSettings: () => ({ ...db.settings }),
    setSettings(patch) {
      Object.assign(db.settings, patch);
      persist();
      return { ...db.settings };
    },

    getLogs: () => JSON.parse(JSON.stringify(db.logs)),

    /** returns the entry id */
    addEntry(date, entry) {
      const id = 'e' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6);
      const rec = db.logs[date] || { sets: 0, minutes: 0, entries: [] };
      rec.entries.push({ id, name: entry.name || 'Workout', sets: entry.sets || 0, reps: entry.reps || 0, weight: entry.weight || 0, minutes: entry.minutes || 0 });
      rec.sets = rec.entries.reduce((s, e) => s + (e.sets || 0), 0);
      rec.minutes = rec.entries.reduce((s, e) => s + (e.minutes || 0), 0);
      db.logs[date] = rec;
      persist();
      return id;
    },

    updateEntry(date, entry) {
      const rec = db.logs[date];
      if (!rec) return;
      const i = rec.entries.findIndex(e => e.id === entry.id);
      if (i === -1) return;
      rec.entries[i] = { ...rec.entries[i], ...entry };
      rec.sets = rec.entries.reduce((s, e) => s + (e.sets || 0), 0);
      rec.minutes = rec.entries.reduce((s, e) => s + (e.minutes || 0), 0);
      persist();
    },

    deleteEntry(date, id) {
      const rec = db.logs[date];
      if (!rec) return;
      rec.entries = rec.entries.filter(e => e.id !== id);
      rec.sets = rec.entries.reduce((s, e) => s + (e.sets || 0), 0);
      rec.minutes = rec.entries.reduce((s, e) => s + (e.minutes || 0), 0);
      if (rec.entries.length === 0) delete db.logs[date];
      persist();
    },

    /** Session counter: bump today's set count (floored at 0). */
    addSetsToday(n) {
      const k = todayKey();
      const rec = db.logs[k] || { sets: 0, minutes: 0, entries: [] };
      rec.sets = Math.max(0, rec.sets + n);
      if (!rec.entries.length) rec.entries.push({ id: 'auto', name: 'Session', sets: 0, reps: 0, weight: 0, minutes: 0 });
      rec.entries[0].sets = Math.max(0, rec.entries[0].sets + n);
      db.logs[k] = rec;
      persist();
    },

    getSetsToday() {
      const rec = db.logs[todayKey()];
      return rec ? rec.sets : 0;
    },

    /** Zero today's set count (SETS DONE > RESET on the timer screen). */
    resetSetsToday() {
      const k = todayKey();
      const rec = db.logs[k];
      if (!rec) return;
      rec.sets = 0;
      rec.entries.forEach(e => { e.sets = 0; });
      persist();
    }
  };

  /* ----------------------------------------------------------- toast */

  let toastTimer = null;

  function toast(msg) {
    let el = document.getElementById('toast');
    if (!el) {
      el = document.createElement('div');
      el.id = 'toast';
      document.body.appendChild(el);
    }
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 2200);
  }

  /* ---------------------------------------------------- image viewer */

  function openImageViewer(src) {
    const viewer = document.createElement('div');
    viewer.className = 'viewer';
    viewer.innerHTML = `
      <img class="viewer-img smooth" src="${src}" alt="Schedule">
      <div class="viewer-bar">
        <button class="viewer-btn" data-act="zoomOut" title="Zoom out">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="M8 11h6"/><path d="M20 20l-4-4"/></svg>
        </button>
        <button class="viewer-btn" data-act="zoomIn" title="Zoom in">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="11" cy="11" r="7"/><path d="M8 11h6"/><path d="M11 8v6"/><path d="M20 20l-4-4"/></svg>
        </button>
        <button class="viewer-btn" data-act="reset" title="Reset">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M3 12a9 9 0 1 0 3-6.7"/><path d="M3 4v5h5"/></svg>
        </button>
        <button class="viewer-btn" data-act="close" title="Close">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M6 6l12 12M18 6L6 18"/></svg>
        </button>
      </div>
      <div class="viewer-hint">Scroll To Zoom · Drag To Pan · Esc To Close</div>
    `;
    document.body.appendChild(viewer);

    const img = viewer.querySelector('.viewer-img');
    let scale = 1, tx = 0, ty = 0;
    let dragging = false, lastX = 0, lastY = 0;

    function apply(smooth) {
      img.classList.toggle('smooth', !!smooth);
      img.style.transform = `translate(${tx}px, ${ty}px) scale(${scale})`;
    }

    function zoomTo(next, cx, cy) {
      const rect = img.getBoundingClientRect();
      const ox = cx - rect.left - rect.width / 2;
      const oy = cy - rect.top - rect.height / 2;
      const applied = Math.max(0.4, Math.min(6, next));
      // keep the point under the cursor fixed
      const ratio = applied / scale;
      tx = ox - ratio * (ox - tx) + tx * (ratio - 1) / ratio * 0 + (tx - ox) * (ratio - 1) * -1;
      tx = ox * (1 - ratio) + tx * ratio;
      ty = oy * (1 - ratio) + ty * ratio;
      scale = applied;
      apply(true);
    }

    viewer.addEventListener('wheel', (e) => {
      e.preventDefault();
      const factor = e.deltaY < 0 ? 1.18 : 1 / 1.18;
      const rect = img.getBoundingClientRect();
      const cx = e.clientX, cy = e.clientY;
      const applied = Math.max(0.4, Math.min(6, scale * factor));
      const ratio = applied / scale;
      const ox = cx - rect.left - rect.width / 2;
      const oy = cy - rect.top - rect.height / 2;
      tx = ox * (1 - ratio) + tx * ratio;
      ty = oy * (1 - ratio) + ty * ratio;
      scale = applied;
      apply(false);
    }, { passive: false });

    img.addEventListener('pointerdown', (e) => {
      dragging = true;
      lastX = e.clientX; lastY = e.clientY;
      img.setPointerCapture(e.pointerId);
    });
    img.addEventListener('pointermove', (e) => {
      if (!dragging) return;
      tx += e.clientX - lastX;
      ty += e.clientY - lastY;
      lastX = e.clientX; lastY = e.clientY;
      apply(false);
    });
    img.addEventListener('pointerup', () => { dragging = false; });
    img.addEventListener('dblclick', (e) => {
      if (scale > 1.05) { scale = 1; tx = 0; ty = 0; apply(true); }
      else zoomTo(2.5, e.clientX, e.clientY);
    });

    viewer.querySelector('.viewer-bar').addEventListener('click', (e) => {
      const btn = e.target.closest('[data-act]');
      if (!btn) return;
      const r = img.getBoundingClientRect();
      const cx = r.left + r.width / 2, cy = r.top + r.height / 2;
      const act = btn.dataset.act;
      if (act === 'close') viewer.remove();
      else if (act === 'zoomIn') zoomTo(scale * 1.4, cx, cy);
      else if (act === 'zoomOut') zoomTo(scale / 1.4, cx, cy);
      else if (act === 'reset') { scale = 1; tx = 0; ty = 0; apply(true); }
    });

    viewer.addEventListener('click', (e) => { if (e.target === viewer) viewer.remove(); });

    const onKey = (e) => {
      if (e.key === 'Escape') { viewer.remove(); document.removeEventListener('keydown', onKey); }
    };
    document.addEventListener('keydown', onKey);
  }

  /* ------------------------------------------------------- auto set */

  // THE feature: when the rest timer runs out, one set is logged automatically.
  // And if a Synapse game is in progress, it is stopped and the timer screen
  // takes over — the workout always wins over the game.
  let sawFinished = false;
  RestTimer.on((s) => {
    if (s.finished && !sawFinished) {
      sawFinished = true;
      store.addSetsToday(1);
      toast('+1 Set · Auto-Logged');
      if (currentView === 'synapse') {
        go('focus', { mode: 'timer' });
      }
    }
    if (!s.finished) sawFinished = false;
  });

  /* ------------------------------------------------------------ router */

  const cleanups = [];
  let currentView = null;

  function onCleanup(fn) { cleanups.push(fn); }

  function runCleanups() {
    while (cleanups.length) {
      try { cleanups.pop()(); } catch (_) {}
    }
  }

  const viewRenderers = {};   // name -> fn(root, api)

  function registerView(name, fn) { viewRenderers[name] = fn; }

  function go(name, params) {
    if (!viewRenderers[name]) return;
    runCleanups();
    currentView = name;

    // nav highlight ('focus' keeps 'dashboard' lit)
    const navName = name === 'focus' ? 'dashboard' : name;
    document.querySelectorAll('.nav-btn').forEach(b => {
      b.classList.toggle('active', b.dataset.view === navName);
    });

    const main = document.getElementById('main');
    main.innerHTML = '';
    const root = document.createElement('div');
    root.className = 'view';
    main.appendChild(root);
    main.scrollTop = 0;

    viewRenderers[name](root, api, params);
    TempoAudio.click();
  }

  /* ----------------------------------------------------------- view api */

  const api = {
    store,
    go,
    onCleanup,
    toast,
    openImageViewer,
    audio: {
      click: () => TempoAudio.click(),
      success: () => TempoAudio.success(),
      error: () => TempoAudio.error(),
      tick: () => TempoAudio.tick()
    },
    settings: store.getSettings,
    setSettings: store.setSettings
  };

  /* ------------------------------------------------------------- shell */

  function boot() {
    // wire global view renderers into the router
    if (window.renderDashboard) registerView('dashboard', window.renderDashboard);
    if (window.renderFocus)    registerView('focus',    window.renderFocus);
    if (window.renderLog)      registerView('log',      window.renderLog);
    if (window.renderLibrary)  registerView('library',  window.renderLibrary);
    if (window.renderSynapse)  registerView('synapse',  window.renderSynapse);
    if (window.renderSettings) registerView('settings', window.renderSettings);
    // legacy name
    if (window.renderToday && !window.renderDashboard) registerView('dashboard', window.renderToday);

    TempoAudio.setEnabled(store.getSettings().soundEnabled);

    // sidebar
    document.querySelectorAll('.nav-btn').forEach(b => {
      b.addEventListener('click', () => go(b.dataset.view));
    });

    // titlebar
    const tempoWin = window.tempo || {};
    const btnMin = document.getElementById('btn-min');
    const btnMax = document.getElementById('btn-max');
    const btnClose = document.getElementById('btn-close');
    if (btnMin) btnMin.addEventListener('click', () => tempoWin.minimize && tempoWin.minimize());
    if (btnMax) btnMax.addEventListener('click', () => tempoWin.maximize && tempoWin.maximize());
    if (btnClose) btnClose.addEventListener('click', () => tempoWin.close && tempoWin.close());

    if (tempoWin.onMaximized) {
      tempoWin.onMaximized((maxed) => {
        const icon = document.getElementById('icon-max');
        if (!icon) return;
        icon.innerHTML = maxed
          ? '<rect x="1.5" y="3" width="7" height="7" rx="1" stroke="currentColor" stroke-width="1.2" fill="none"/><path d="M4 3V2.5A1 1 0 0 1 5 1.5h5.5a1 1 0 0 1 1 1V8a1 1 0 0 1-1 1H9" stroke="currentColor" stroke-width="1.2" fill="none"/>'
          : '<rect x="1.5" y="1.5" width="9" height="9" rx="1.5" stroke="currentColor" stroke-width="1.2" fill="none"/>';
      });
    }

    // global keyboard: F11 fullscreen
    document.addEventListener('keydown', (e) => {
      if (e.key === 'F11') {
        e.preventDefault();
        tempoWin.toggleFullscreen && tempoWin.toggleFullscreen();
      }
    });

    // boot to the requested view (#dashboard, #log, #library, #synapse, #settings, #focus)
    const hash = (location.hash || '').replace('#', '');
    const [view, sub] = hash.split(':');
    const v = view === 'today' ? 'dashboard' : view;
    if (v && viewRenderers[v]) {
      go(v, sub ? { mode: sub } : undefined);
    } else {
      go('dashboard');
    }
  }

  /* --------------------------------------------------------- exports */

  window.app = { boot, go, registerView, api, store, onCleanup, toast, openImageViewer };
})();
