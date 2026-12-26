/* Tempo — Focus: the timer takeover. Faithful to the phone layout:
   dial with duration label, ±set controls, gamepad shortcut.
   Tapping the time opens a smooth wheel picker. */
window.renderFocus = function (root, api, params) {
  const store = api.store;
  const mode = (params && params.mode) === 'stopwatch' ? 'stopwatch' : 'timer';

  const style = document.createElement('style');
  style.textContent = `
    .fc-wrap { display: flex; flex-direction: column; align-items: center; justify-content: center; position: relative; min-height: calc(100vh - 230px); }
    .fc-topbar { display: flex; align-items: center; justify-content: center; width: 100%; margin-bottom: 30px; position: relative; min-height: 48px; }
    .fc-back { position: absolute; left: 0; top: 50%; transform: translateY(-50%); font-size: 12px; letter-spacing: 1.8px; text-transform: uppercase; color: var(--text-mid); font-weight: 500; padding: 12px 18px 12px 0; transition: color .15s var(--ease); }
    .fc-back:hover { color: var(--accent); }
    .fc-toggle { display: flex; gap: 4px; padding: 5px; border-radius: 15px; border: 1px solid var(--hairline); }
    .fc-toggle-btn { height: 40px; padding: 0 32px; border-radius: 11px; font-size: 11px; letter-spacing: 2px; text-transform: uppercase; font-weight: 500; color: var(--text-low); transition: all .22s var(--ease); }
    .fc-toggle-btn.active { background: var(--accent-soft); color: var(--accent); }
    .fc-dial-box { position: relative; width: 450px; height: 450px; }
    .fc-dial-box svg { width: 100%; height: 100%; display: block; }
    .fc-numeral-box { position: absolute; inset: 0; display: flex; flex-direction: column; align-items: center; justify-content: center; pointer-events: none; }
    .fc-dur-label { font-size: 16px; letter-spacing: 3px; color: var(--text-low); font-weight: 500; margin-bottom: 8px; }
    .fc-numeral { font-size: 88px; font-weight: 200; letter-spacing: -4px; line-height: 1; color: var(--text-hi); font-variant-numeric: tabular-nums; transition: color .3s var(--ease); }
    .fc-numeral.running { color: var(--accent); }
    .fc-numeral.pop { animation: fc-pop .45s var(--ease); }
    @keyframes fc-pop {
      0% { transform: scale(.92); opacity: .5; }
      60% { transform: scale(1.03); }
      100% { transform: scale(1); opacity: 1; }
    }
    .fc-sublabel { margin-top: 12px; font-size: 11px; letter-spacing: 2.6px; text-transform: uppercase; color: var(--text-low); font-weight: 500; }
    .fc-tap-hint { margin-top: 6px; font-size: 10px; letter-spacing: 1.8px; text-transform: uppercase; color: var(--text-low); opacity: 0; transition: opacity .2s; }
    .fc-dial-box:hover .fc-tap-hint { opacity: .7; }
    .fc-controls { display: flex; align-items: center; gap: 26px; margin-top: 26px; }
    .fc-round { width: 60px; height: 60px; border-radius: 50%; border: 1px solid var(--hairline); display: flex; align-items: center; justify-content: center; color: var(--text-mid); transition: all .18s var(--ease); background: var(--card); }
    .fc-round:hover { border-color: var(--text-low); color: var(--text-hi); background: var(--card-hi); }
    .fc-round svg { width: 24px; height: 24px; }
    .fc-play { width: 88px; height: 88px; border-radius: 50%; background: var(--accent); color: var(--on-accent); display: flex; align-items: center; justify-content: center; transition: transform .15s var(--ease), opacity .15s; }
    .fc-play:hover { transform: scale(1.05); }
    .fc-play:active { transform: scale(.96); }
    .fc-play svg { width: 34px; height: 34px; }
    .fc-add30 { margin-top: 22px; width: 380px; max-width: 70vw; height: 60px; border-radius: 18px; border: 1px solid var(--hairline); background: var(--card); color: var(--text-hi); font-size: 15px; font-weight: 500; letter-spacing: 2.4px; text-transform: uppercase; transition: all .18s var(--ease); }
    .fc-add30:hover { border-color: var(--accent); color: var(--accent); background: var(--accent-soft); }
    .fc-sets-card { margin-top: 22px; width: 540px; max-width: 80vw; display: flex; align-items: center; gap: 20px; padding: 20px 26px; }
    .fc-sets-label { font-size: 13px; letter-spacing: 2.6px; text-transform: uppercase; color: var(--text-low); font-weight: 500; }
    .fc-sets-num { margin-left: auto; font-size: 36px; font-weight: 250; letter-spacing: -1.5px; color: var(--text-hi); font-variant-numeric: tabular-nums; line-height: 1; }
    .fc-sets-num.pop { animation: fc-pop .4s var(--ease); }
    .fc-sets-reset { font-size: 13px; letter-spacing: 2.2px; text-transform: uppercase; color: var(--text-mid); font-weight: 500; transition: color .15s; }
    .fc-sets-reset:hover { color: var(--danger); }
    .fc-setbtns { margin-top: 14px; width: 540px; max-width: 80vw; display: flex; gap: 16px; }
    .fc-setbtn { flex: 1; height: 64px; border-radius: 18px; border: 1px solid var(--hairline); background: var(--card); color: var(--text-hi); font-size: 14px; font-weight: 500; letter-spacing: 2.4px; text-transform: uppercase; transition: all .18s var(--ease); }
    .fc-setbtn:hover { border-color: var(--text-low); background: var(--card-hi); }
    .fc-setbtn.plus { color: var(--accent); }
    .fc-setbtn.plus:hover { border-color: var(--accent); background: var(--accent-soft); }
    .fc-game-btn { margin-top: 18px; width: 50px; height: 50px; border-radius: 50%; border: 1px solid var(--hairline); background: var(--card); color: var(--text-mid); display: flex; align-items: center; justify-content: center; transition: all .18s var(--ease); }
    .fc-game-btn:hover { color: var(--accent); border-color: var(--accent); }
    .fc-game-btn svg { width: 24px; height: 24px; }
    .fc-done-flash { animation: fc-flash .6s ease; }
    @keyframes fc-flash {
      0% { opacity: 0; transform: scale(.9); }
      100% { opacity: 1; transform: scale(1); }
    }
  `;
  document.head.appendChild(style);
  api.onCleanup(() => style.remove());

  const wrap = document.createElement('div');
  wrap.className = 'fc-wrap';
  root.appendChild(wrap);

  /* ------------------------------------------------------ helpers */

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

  /* ------------------------------------------------------- dial svg */

  const DIAL_R = 232;
  const STROKE_W = 5;
  const TICK_COUNT = 60;

  function buildDial() {
    let ticks = '';
    for (let i = 0; i < TICK_COUNT; i++) {
      const a = (i / TICK_COUNT) * Math.PI * 2 - Math.PI / 2;
      const long = i % 5 === 0;
      const r1 = DIAL_R + 26;
      const r2 = long ? DIAL_R + 8 : DIAL_R + 15;
      const x1 = 260 + Math.cos(a) * r1, y1 = 260 + Math.sin(a) * r1;
      const x2 = 260 + Math.cos(a) * r2, y2 = 260 + Math.sin(a) * r2;
      ticks += `<line x1="${x1.toFixed(1)}" y1="${y1.toFixed(1)}" x2="${x2.toFixed(1)}" y2="${y2.toFixed(1)}"
        stroke="var(--hairline)" stroke-width="${long ? 3 : 1.6}" stroke-linecap="round" opacity="${long ? 1 : 0.55}"/>`;
    }
    return `
      <svg viewBox="0 0 520 520">
        <circle cx="260" cy="260" r="${DIAL_R}" fill="none" stroke="var(--hairline)" stroke-width="${STROKE_W}" opacity="0.3"/>
        <circle id="fc-progress" cx="260" cy="260" r="${DIAL_R}" fill="none"
          stroke="var(--accent)" stroke-width="${STROKE_W}" stroke-linecap="round"
          stroke-dasharray="${2 * Math.PI * DIAL_R}"
          stroke-dashoffset="0"
          transform="rotate(-90 260 260)" style="transition: stroke-dashoffset .12s linear"/>
        ${ticks}
      </svg>
    `;
  }

  /* --------------------------------------------------------- render */

  function renderBase() {
    wrap.innerHTML = `
      <div class="fc-topbar">
        <button class="fc-back" id="fc-exit">← Back To Dashboard</button>
        <div class="fc-toggle">
          <button class="fc-toggle-btn ${mode === 'timer' ? 'active' : ''}" data-mode="timer">Timer</button>
          <button class="fc-toggle-btn ${mode === 'stopwatch' ? 'active' : ''}" data-mode="stopwatch">Stopwatch</button>
        </div>
      </div>

      <div class="fc-dial-box" id="fc-dial">
        ${buildDial()}
        <div class="fc-numeral-box">
          <div class="fc-dur-label num" id="fc-dur-label">90S</div>
          <div class="fc-numeral num" id="fc-numeral">01:30</div>
          <div class="fc-sublabel" id="fc-sublabel">READY</div>
          ${mode === 'timer' ? '<div class="fc-tap-hint">Tap Time To Set</div>' : ''}
        </div>
      </div>

      <div class="fc-controls">
        <button class="fc-round" id="fc-reset" title="Reset">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M3 12a9 9 0 1 0 3-6.7"/><path d="M3 4v5h5"/></svg>
        </button>
        <button class="fc-play" id="fc-play">
          <svg viewBox="0 0 24 24" fill="currentColor" id="fc-play-icon"><path d="M8 5v14l11-7z"/></svg>
        </button>
      </div>

      <button class="fc-add30" id="fc-add30">+ 30 S</button>

      <div class="card fc-sets-card">
        <div class="fc-sets-label">Sets Done</div>
        <div class="fc-sets-num num" id="fc-sets-num">00</div>
        <button class="fc-sets-reset" id="fc-sets-reset">Reset</button>
      </div>

      <div class="fc-setbtns">
        <button class="fc-setbtn" id="fc-minus">− 1 Set</button>
        <button class="fc-setbtn plus" id="fc-plus">+ 1 Set</button>
      </div>

      <button class="fc-game-btn" id="fc-game" title="Synapse">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><rect x="2" y="7" width="20" height="12" rx="6"/><path d="M7 11v2M6 12h2"/><circle cx="16" cy="11.5" r="0.8" fill="currentColor"/><circle cx="18.4" cy="13.6" r="0.8" fill="currentColor"/></svg>
      </button>
    `;

    // mode toggle
    wrap.querySelectorAll('.fc-toggle-btn').forEach(b => {
      b.addEventListener('click', () => {
        api.audio.click();
        app.go('focus', { mode: b.dataset.mode });
      });
    });

    wrap.querySelector('#fc-exit').addEventListener('click', () => api.go('dashboard'));
    const onEsc = (e) => {
      if (e.key === 'Escape' && !document.querySelector('.dialog-scrim')) {
        api.go('dashboard');
      }
    };
    document.addEventListener('keydown', onEsc);
    api.onCleanup(() => document.removeEventListener('keydown', onEsc));
    wrap.querySelector('#fc-game').addEventListener('click', () => { api.audio.click(); api.go('synapse'); });

    wrap.querySelector('#fc-play').addEventListener('click', onPlayPause);
    wrap.querySelector('#fc-reset').addEventListener('click', () => {
      api.audio.click();
      TempoAudio.stopAlarm();
      if (mode === 'timer') RestTimer.reset();
      else Stopwatch.reset();
    });
    wrap.querySelector('#fc-add30').addEventListener('click', () => {
      api.audio.click();
      if (mode === 'timer') RestTimer.addTime(30000);
      else api.toast('Stopwatch Counts Up');
    });

    // sets controls
    wrap.querySelector('#fc-plus').addEventListener('click', () => {
      api.audio.success();
      store.addSetsToday(1);
      paintSets(true);
    });
    wrap.querySelector('#fc-minus').addEventListener('click', () => {
      api.audio.click();
      store.addSetsToday(-1);
      paintSets(true);
    });
    wrap.querySelector('#fc-sets-reset').addEventListener('click', () => {
      api.audio.error();
      store.resetSetsToday();
      paintSets(true);
    });

    // tap the dial to set the duration (timer mode, idle only)
    if (mode === 'timer') {
      wrap.querySelector('#fc-dial').addEventListener('click', () => {
        const rs = RestTimer.snapshot();
        if (rs.running || rs.paused) { api.toast('Pause First To Edit'); return; }
        api.audio.click();
        openTimePicker();
      });
    }

    paintSets(false);
  }

  function paintSets(pop) {
    const el = wrap.querySelector('#fc-sets-num');
    if (!el) return;
    const v = store.getSetsToday();
    el.textContent = String(v).padStart(2, '0');
    if (pop) {
      el.classList.remove('pop');
      void el.offsetWidth;
      el.classList.add('pop');
    }
  }

  function onPlayPause() {
    api.audio.click();
    TempoAudio.stopAlarm();
    const fresh = store.getSettings();
    if (mode === 'timer') {
      const rs = RestTimer.snapshot();
      if (rs.finished) { RestTimer.start(rs.durationMs || fresh.restSeconds * 1000); return; }
      if (!rs.active) { RestTimer.start((rs.durationMs || fresh.restSeconds * 1000)); return; }
      if (rs.paused) RestTimer.resume();
      else RestTimer.pause();
    } else {
      const sw = Stopwatch.snapshot();
      if (sw.running) Stopwatch.pause();
      else Stopwatch.start();
    }
  }

  /* ------------------------------------------------- live updates */

  let finishChimed = false;

  function update() {
    const numeral = wrap.querySelector('#fc-numeral');
    const sublabel = wrap.querySelector('#fc-sublabel');
    const durLabel = wrap.querySelector('#fc-dur-label');
    const progress = wrap.querySelector('#fc-progress');
    const playIcon = wrap.querySelector('#fc-play-icon');
    if (!numeral) return;

    const CIRC = 2 * Math.PI * DIAL_R;

    if (mode === 'timer') {
      let rs = RestTimer.snapshot();
      const fresh = store.getSettings();
      // Nothing loaded yet: arm the default rest so the dial is never empty.
      if (!rs.active && rs.remainingMs <= 0 && rs.durationMs <= 0) {
        RestTimer.arm(fresh.restSeconds * 1000);
        rs = RestTimer.snapshot();
      }
      numeral.textContent = fmtCountdown(rs.remainingMs);
      numeral.classList.toggle('running', rs.running);

      const durSec = Math.round((rs.durationMs || fresh.restSeconds * 1000) / 1000);
      if (durLabel) {
        durLabel.style.display = rs.active ? 'none' : '';
        durLabel.textContent = durSec + 'S';
      }

      const frac = rs.durationMs > 0 ? rs.remainingMs / rs.durationMs : 1;
      if (progress) {
        if (!rs.running) progress.style.transition = 'stroke-dashoffset .55s cubic-bezier(.22,1,.36,1)';
        else progress.style.transition = 'stroke-dashoffset .12s linear';
        progress.setAttribute('stroke-dashoffset', String(CIRC * (1 - frac)));
      }

      sublabel.textContent = rs.finished ? 'REST COMPLETE' : rs.paused ? 'PAUSED' : rs.running ? 'REMAINING' : 'READY';

      playIcon.innerHTML = rs.running
        ? '<rect x="7" y="5" width="3.5" height="14" rx="1"/><rect x="13.5" y="5" width="3.5" height="14" rx="1"/>'
        : '<path d="M8 5v14l11-7z"/>';

      if (rs.finished && !finishChimed) {
        finishChimed = true;
        TempoAudio.chime(store.getSettings().insistentAlarm);
        numeral.classList.add('fc-done-flash');
      }
      if (!rs.finished) finishChimed = false;
    } else {
      const sw = Stopwatch.snapshot();
      numeral.textContent = fmtStopwatch(sw.elapsedMs);
      numeral.classList.toggle('running', sw.running);
      if (durLabel) durLabel.style.display = 'none';
      sublabel.textContent = sw.running ? 'ELAPSED' : sw.elapsedMs > 0 ? 'PAUSED' : 'READY';
      if (progress) progress.setAttribute('stroke-dashoffset', '0');

      playIcon.innerHTML = sw.running
        ? '<rect x="7" y="5" width="3.5" height="14" rx="1"/><rect x="13.5" y="5" width="3.5" height="14" rx="1"/>'
        : '<path d="M8 5v14l11-7z"/>';
    }

    // sets count may have been auto-logged by app.js
    paintSets(false);
  }

  renderBase();

  const unsub1 = RestTimer.on(update);
  const unsub2 = Stopwatch.on(update);
  api.onCleanup(unsub1);
  api.onCleanup(unsub2);
  api.onCleanup(() => TempoAudio.stopAlarm());
  update();

  /* --------------------------------------------- wheel time picker */

  const ITEM_H = 60;

  function openTimePicker() {
    const rs = RestTimer.snapshot();
    const initSec = Math.round((rs.durationMs > 0 ? rs.durationMs : store.getSettings().restSeconds * 1000) / 1000);
    let mins = Math.floor(initSec / 60), secs = initSec % 60;

    const scrim = document.createElement('div');
    scrim.className = 'dialog-scrim';
    scrim.innerHTML = `
      <div class="dialog" style="max-width:520px">
        <div class="micro-label big" style="color:var(--text-hi);text-align:center">Set Timer</div>
        <div class="pk-preview num" id="pk-preview">01:30</div>
        <div class="pk-units"><div class="micro-label">Min</div><div class="micro-label">Sec</div></div>
        <div class="pk-wheels">
          <div class="wheel">
            <div class="wheel-scroll" id="pk-min"></div>
            <div class="wheel-band"></div>
          </div>
          <div class="pk-sep">:</div>
          <div class="wheel">
            <div class="wheel-scroll" id="pk-sec"></div>
            <div class="wheel-band"></div>
          </div>
        </div>
        <div class="row gap-12" style="margin-top:28px">
          <button class="accent-btn" id="pk-set" style="flex:1">Set</button>
          <button class="ghost-btn" id="pk-cancel">Cancel</button>
        </div>
      </div>
    `;
    document.body.appendChild(scrim);

    const minScroll = scrim.querySelector('#pk-min');
    const secScroll = scrim.querySelector('#pk-sec');
    const preview = scrim.querySelector('#pk-preview');

    function buildWheel(scrollEl, max) {
      let html = '<div class="wheel-pad"></div>';
      for (let i = 0; i <= max; i++) html += `<div class="wheel-item num" data-v="${i}">${String(i).padStart(2, '0')}</div>`;
      html += '<div class="wheel-pad"></div>';
      scrollEl.innerHTML = html;
    }
    buildWheel(minScroll, 59);
    buildWheel(secScroll, 59);

    function markSel(scrollEl, v) {
      scrollEl.querySelectorAll('.wheel-item').forEach(it => {
        it.classList.toggle('sel', +it.dataset.v === v);
      });
    }

    // initial position (instant)
    minScroll.scrollTop = mins * ITEM_H;
    secScroll.scrollTop = secs * ITEM_H;
    markSel(minScroll, mins);
    markSel(secScroll, secs);

    function refreshPreview() {
      preview.textContent = String(mins).padStart(2, '0') + ':' + String(secs).padStart(2, '0');
    }
    refreshPreview();

    function wire(scrollEl, setVal) {
      let settle = null;
      scrollEl.addEventListener('scroll', () => {
        const v = Math.max(0, Math.min(59, Math.round(scrollEl.scrollTop / ITEM_H)));
        setVal(v);
        markSel(scrollEl, v);
        refreshPreview();
        clearTimeout(settle);
        settle = setTimeout(() => {
          // smooth snap correction if slightly off
          const target = v * ITEM_H;
          if (Math.abs(scrollEl.scrollTop - target) > 1) {
            scrollEl.scrollTo({ top: target, behavior: 'smooth' });
          }
        }, 120);
      }, { passive: true });
    }
    wire(minScroll, v => { mins = v; });
    wire(secScroll, v => { secs = v; });

    const close = () => scrim.remove();
    scrim.addEventListener('click', (e) => { if (e.target === scrim) close(); });
    scrim.querySelector('#pk-cancel').addEventListener('click', () => { api.audio.click(); close(); });

    scrim.querySelector('#pk-set').addEventListener('click', () => {
      const total = Math.max(5, mins * 60 + secs);
      api.audio.success();
      close();
      if (RestTimer.snapshot().active) RestTimer.reset();
      RestTimer.arm(total * 1000);
      store.setSettings({ restSeconds: total });
      // satisfying pop on the numeral + smooth ring draw
      const numeral = wrap.querySelector('#fc-numeral');
      if (numeral) {
        numeral.classList.remove('pop');
        void numeral.offsetWidth;
        numeral.classList.add('pop');
      }
      update();
    });

    const onKey = (e) => {
      if (e.key === 'Escape') { close(); document.removeEventListener('keydown', onKey); }
      if (e.key === 'Enter') { scrim.querySelector('#pk-set').click(); document.removeEventListener('keydown', onKey); }
    };
    document.addEventListener('keydown', onKey);
  }
};
