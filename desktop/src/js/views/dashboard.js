/* Tempo — Dashboard: the home screen. */
window.renderDashboard = function (root, api) {
  const store = api.store;
  let settings = store.getSettings();

  const PRESETS = [30, 60, 90, 120, 180, 300];

  const style = document.createElement('style');
  style.textContent = `
    .td-head { display: flex; align-items: center; margin-bottom: 34px; }
    .td-status { display: flex; align-items: center; gap: 11px; margin: 18px 0 22px; }
    .td-status-val { font-size: 19px; letter-spacing: 0.5px; font-variant-numeric: tabular-nums; color: var(--accent); font-weight: 500; }
    .td-status-label { font-size: 12px; letter-spacing: 2.2px; text-transform: uppercase; color: var(--text-low); font-weight: 500; }
    .td-presets { display: flex; gap: 12px; flex-wrap: wrap; margin-top: 18px; }
    .td-img-card { position: relative; overflow: hidden; min-height: 220px; display: flex; align-items: center; justify-content: center; cursor: pointer; padding: 0; }
    .td-img-card img { width: 100%; height: auto; display: block; }
    .td-img-empty { text-align: center; color: var(--text-low); }
    .td-img-empty svg { width: 42px; height: 42px; margin-bottom: 14px; }
    .td-img-empty .micro-label { font-size: 13px; }
    .td-img-label { position: absolute; left: 24px; bottom: 20px; z-index: 2; background: rgba(7,8,10,.6); padding: 8px 14px; border-radius: 10px; backdrop-filter: blur(6px); }
    .td-img-edit {
      position: absolute; top: 16px; right: 16px; z-index: 3;
      width: 44px; height: 44px; border-radius: 13px;
      background: rgba(7,8,10,.72); border: 1px solid var(--hairline);
      display: flex; align-items: center; justify-content: center;
      color: var(--text-hi); transition: all .15s;
    }
    .td-img-edit:hover { background: var(--accent); color: var(--on-accent); border-color: var(--accent); }
    .td-img-edit svg { width: 18px; height: 18px; }
    .td-month-val { font-size: 52px; font-weight: 250; letter-spacing: -2px; color: var(--text-hi); font-variant-numeric: tabular-nums; line-height: 1.1; }
    .td-game-card { position: relative; overflow: hidden; cursor: pointer; }
    .td-game-card:hover { border-color: var(--accent); }
    .td-game-glow { position: absolute; right: -60px; top: -60px; width: 220px; height: 220px; border-radius: 50%; background: var(--accent-soft); filter: blur(10px); pointer-events: none; }
    .td-game-title { font-size: 30px; font-weight: 350; letter-spacing: -0.8px; color: var(--text-hi); margin-top: 12px; }
    .td-game-sub { color: var(--text-mid); font-size: 15px; margin-top: 6px; }
    .td-game-icon { width: 52px; height: 52px; border-radius: 16px; background: var(--accent-soft); display: flex; align-items: center; justify-content: center; color: var(--accent); }
    .td-game-icon svg { width: 26px; height: 26px; }
  `;
  document.head.appendChild(style);
  api.onCleanup(() => style.remove());

  function greeting(h) {
    if (h < 5) return 'Good Night';
    if (h < 12) return 'Good Morning';
    if (h < 17) return 'Good Afternoon';
    if (h < 21) return 'Good Evening';
    return 'Good Night';
  }

  function fullDate(d) {
    return d.toLocaleDateString('en-US', { weekday: 'long', month: 'long', day: 'numeric' });
  }

  function fmtPreset(s) {
    if (s < 60) return s + ' Sec';
    const m = Math.floor(s / 60);
    const r = s % 60;
    return r ? m + ' Min ' + r + ' Sec' : m + ' Min';
  }

  function fmtCountdown(ms) {
    const t = Math.max(0, Math.ceil(ms / 1000));
    const m = Math.floor(t / 60), s = t % 60;
    return String(m).padStart(2, '0') + ':' + String(s).padStart(2, '0');
  }

  function fmtStopwatch(ms) {
    const t = Math.floor(ms / 1000);
    const m = Math.floor(t / 60), s = t % 60;
    return String(m).padStart(2, '0') + ':' + String(s).padStart(2, '0');
  }

  function monthWorkouts() {
    const now = new Date();
    const prefix = now.getFullYear() + '-' + String(now.getMonth() + 1).padStart(2, '0');
    return Object.keys(store.getLogs()).filter(k => k.startsWith(prefix)).length;
  }

  /* ---------------------------------------------------------- render */

  root.innerHTML = '';

  // 1. wordmark row
  const top = document.createElement('div');
  top.className = 'td-head';
  top.innerHTML = `
    <div class="wordmark">TEMPO</div>
    <div style="flex:1"></div>
    <button class="icon-btn" id="td-settings" title="Settings">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="5" cy="12" r="1.6"/><circle cx="12" cy="12" r="1.6"/><circle cx="19" cy="12" r="1.6"/></svg>
    </button>
  `;
  root.appendChild(top);

  // 2. greeting
  const now = new Date();
  const greet = document.createElement('div');
  greet.innerHTML = `
    <div class="greeting">${greeting(now.getHours())}</div>
    <div class="sub-date">${fullDate(now)}</div>
  `;
  root.appendChild(greet);

  // 3. two-column layout
  const grid = document.createElement('div');
  grid.className = 'grid-2-wide';
  grid.style.marginTop = '34px';
  root.appendChild(grid);

  const left = document.createElement('div');
  left.className = 'col gap-24';
  grid.appendChild(left);

  const right = document.createElement('div');
  right.className = 'col gap-24';
  grid.appendChild(right);

  /* ---- schedule image card: click = view, pencil = change */
  const imgCard = document.createElement('div');
  imgCard.className = 'card td-img-card clickable';
  function paintImgCard() {
    imgCard.innerHTML = settings.scheduleImage
      ? `<img src="${settings.scheduleImage}" alt="Schedule">
         <div class="td-img-label micro-label" style="color:var(--text-hi)">Schedule</div>
         <button class="td-img-edit" id="td-img-edit" title="Change Image">
           <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z"/></svg>
         </button>`
      : `<div class="td-img-empty">
           <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"><rect x="3" y="3" width="18" height="18" rx="3"/><circle cx="8.5" cy="8.5" r="1.5"/><path d="M21 15l-5-5L5 21"/></svg>
           <div class="micro-label">Add Schedule Image</div>
         </div>`;
    const editBtn = imgCard.querySelector('#td-img-edit');
    if (editBtn) {
      editBtn.addEventListener('click', (e) => {
        e.stopPropagation();
        pickImage();
      });
    }
  }

  async function pickImage() {
    api.audio.click();
    const url = await window.tempo.pickImage();
    if (url) {
      store.setSettings({ scheduleImage: url });
      settings = store.getSettings();
      paintImgCard();
      api.toast('Schedule Image Set');
    }
  }

  paintImgCard();
  imgCard.addEventListener('click', () => {
    if (settings.scheduleImage) {
      api.audio.click();
      api.openImageViewer(settings.scheduleImage);
    } else {
      pickImage();
    }
  });
  left.appendChild(imgCard);

  /* ---- this month card */
  const monthCard = document.createElement('div');
  monthCard.className = 'card';
  monthCard.innerHTML = `
    <div class="row-between">
      <div>
        <div class="micro-label">This Month</div>
        <div class="td-month-val num" id="td-month-count">${monthWorkouts()}</div>
        <div class="micro-label" style="color:var(--text-low);margin-top:6px">Workouts Logged</div>
      </div>
      <button class="ghost-btn accent" id="td-view-log">View Log</button>
    </div>
  `;
  monthCard.querySelector('#td-view-log').addEventListener('click', () => api.go('log'));
  left.appendChild(monthCard);

  /* ---- timer card */
  const timerCard = document.createElement('div');
  timerCard.className = 'card';
  timerCard.innerHTML = `
    <div class="row-between">
      <div class="micro-label">Rest Timer</div>
      <button class="text-action" id="td-session-action">New Session</button>
    </div>
    <div class="td-status" id="td-live-status"></div>
    <div class="row gap-12">
      <button class="ghost-btn accent" style="flex:1" id="td-open-timer">Timer</button>
      <button class="ghost-btn" style="flex:1" id="td-open-stopwatch">Stopwatch</button>
    </div>
  `;
  timerCard.querySelector('#td-open-timer').addEventListener('click', () => {
    api.audio.click();
    app.go('focus', { mode: 'timer' });
  });
  timerCard.querySelector('#td-open-stopwatch').addEventListener('click', () => {
    api.audio.click();
    app.go('focus', { mode: 'stopwatch' });
  });
  right.appendChild(timerCard);

  /* ---- rest presets card */
  const presetCard = document.createElement('div');
  presetCard.className = 'card';
  presetCard.innerHTML = `
    <div class="micro-label">Rest Presets</div>
    <div class="td-presets" id="td-presets"></div>
  `;
  const presetBox = presetCard.querySelector('#td-presets');
  PRESETS.forEach(sec => {
    const chip = document.createElement('button');
    chip.className = 'chip' + (sec === settings.restSeconds ? ' active' : '');
    chip.textContent = fmtPreset(sec);
    chip.addEventListener('click', () => {
      api.audio.click();
      store.setSettings({ restSeconds: sec });
      settings = store.getSettings();
      RestTimer.start(sec * 1000);
      app.go('focus', { mode: 'timer' });
    });
    presetBox.appendChild(chip);
  });
  const customChip = document.createElement('button');
  customChip.className = 'chip';
  customChip.textContent = 'Custom';
  customChip.addEventListener('click', () => {
    api.audio.click();
    app.go('focus', { mode: 'timer' });
  });
  presetBox.appendChild(customChip);
  right.appendChild(presetCard);

  /* ---- Synapse game card (replaces the old set counter) */
  const best = settings.synapseBest;
  const gameCard = document.createElement('div');
  gameCard.className = 'card td-game-card clickable';
  gameCard.innerHTML = `
    <div class="td-game-glow"></div>
    <div class="row-between">
      <div class="td-game-icon">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="2" y="7" width="20" height="12" rx="6"/><path d="M7 11v2M6 12h2"/><circle cx="16" cy="11.5" r="0.8" fill="currentColor"/><circle cx="18.4" cy="13.6" r="0.8" fill="currentColor"/></svg>
      </div>
      ${best ? `<div class="chip active num">Best ${best.score}</div>` : ''}
    </div>
    <div class="td-game-title">Synapse</div>
    <div class="td-game-sub">Go / No-Go impulse training. Tap only the target.</div>
    <button class="accent-btn small" style="margin-top:20px">Play Synapse</button>
  `;
  gameCard.addEventListener('click', () => {
    api.audio.click();
    api.go('synapse');
  });
  right.appendChild(gameCard);

  /* ---- media strip */
  const mediaCard = document.createElement('div');
  mediaCard.className = 'card';
  mediaCard.innerHTML = `
    <div class="row-between">
      <div class="micro-label">Media</div>
      <div class="micro-label" style="color:var(--text-low)">Spotify-Ready</div>
    </div>
    <div class="row gap-12" style="margin-top:18px">
      <button class="ghost-btn small" style="flex:1" data-media="prev">Previous</button>
      <button class="ghost-btn small accent" style="flex:1" data-media="playPause">Play / Pause</button>
      <button class="ghost-btn small" style="flex:1" data-media="next">Next</button>
    </div>
  `;
  mediaCard.querySelectorAll('[data-media]').forEach(b => {
    b.addEventListener('click', () => {
      api.audio.click();
      window.tempo.mediaKey(b.dataset.media);
    });
  });
  right.appendChild(mediaCard);

  /* ---- live status */
  const liveStatus = document.getElementById('td-live-status');

  function renderLiveStatus() {
    if (!liveStatus) return;
    const rs = RestTimer.snapshot();
    const sw = Stopwatch.snapshot();

    if (rs.active) {
      const running = rs.running && !rs.finished;
      liveStatus.innerHTML = `
        <div class="playing-dot ${running ? 'live' : ''}"></div>
        <div class="td-status-val num" style="color:${running ? 'var(--accent)' : 'var(--text-hi)'}">${fmtCountdown(rs.remainingMs)}</div>
        <div class="td-status-label" style="color:${running ? 'var(--accent)' : 'var(--text-low)'}">${
          rs.finished ? 'Done' : rs.paused ? 'Paused' : 'Running'
        }</div>
      `;
    } else if (sw.running || sw.elapsedMs > 0) {
      liveStatus.innerHTML = `
        <div class="playing-dot ${sw.running ? 'live' : ''}"></div>
        <div class="td-status-val num" style="color:${sw.running ? 'var(--accent)' : 'var(--text-hi)'}">${fmtStopwatch(sw.elapsedMs)}</div>
        <div class="td-status-label" style="color:${sw.running ? 'var(--accent)' : 'var(--text-low)'}">Stopwatch${sw.running ? '' : ' Paused'}</div>
      `;
    } else {
      liveStatus.innerHTML = `
        <div class="playing-dot"></div>
        <div class="td-status-label">Ready · ${fmtPreset(settings.restSeconds)}</div>
      `;
    }
  }
  renderLiveStatus();

  const unsub1 = RestTimer.on(renderLiveStatus);
  const unsub2 = Stopwatch.on(renderLiveStatus);
  api.onCleanup(unsub1);
  api.onCleanup(unsub2);

  /* ---- session button */
  const sessionBtn = document.getElementById('td-session-action');
  function paintSessionBtn() {
    const startedAt = store.getSettings().sessionStartedAt || 0;
    if (sessionBtn) sessionBtn.textContent = startedAt > 0 ? 'Finish Workout' : 'New Session';
  }
  paintSessionBtn();
  sessionBtn?.addEventListener('click', () => {
    const startedAt = store.getSettings().sessionStartedAt || 0;
    if (startedAt > 0) {
      const minutes = Math.max(0, Math.round((Date.now() - startedAt) / 60000));
      const k = (function todayKey() {
        const d = new Date();
        return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
      })();
      const rec = store.getLogs()[k];
      if (rec && rec.entries.length) {
        const first = rec.entries[0];
        store.updateEntry(k, { id: first.id, minutes: (first.minutes || 0) + minutes });
      }
      store.setSettings({ sessionStartedAt: 0 });
      api.audio.success();
      api.toast('Workout Logged · ' + minutes + ' Min');
    } else {
      store.setSettings({ sessionStartedAt: Date.now() });
      api.audio.click();
      api.toast('Session Started');
    }
    paintSessionBtn();
  });

  document.getElementById('td-settings')?.addEventListener('click', () => api.go('settings'));
};
