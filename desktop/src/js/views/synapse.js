/* Tempo — Synapse: a Go/No-Go impulse-control game.
   One rule names the ONLY tappable stimulus. Everything else is a trap.
   Outcomes: hit / omission / false alarm / correct rejection.

   Robustness contract: game logic runs on wall-clock timers (NOT rAF), so the
   session always ends on time even if the window is occluded and Chromium
   throttles requestAnimationFrame to a standstill. */
window.renderSynapse = function (root, api) {
  const store = api.store;

  /* ---- palette (mirrors the Android StimColour enum; lime/red reserved) */
  const INK = '#07080A', CARD = '#111316', HAIRLINE = '#262A2F';
  const ACCENT = '#D8FF3E', DANGER = '#FF6B6B';
  const TEXT_HI = '#F2F4F7', TEXT_MID = '#9BA1AA', TEXT_LOW = '#5C636D';
  const STIM_COLOURS = [
    { name: 'cyan',   hex: '#2EE6FF' },
    { name: 'green',  hex: '#3DDC6B' },
    { name: 'purple', hex: '#B57BFF' },
    { name: 'pink',   hex: '#FF5FD2' },
    { name: 'white',  hex: '#FFFFFF' }
  ];
  const SHAPES = ['circle', 'square', 'triangle'];

  const DEFAULT_SESSION_MS = 60000;
  const RULE_SHIFT_MS = 15000;
  const LIFETIME_MIN = 1600, LIFETIME_MAX = 2400;

  /* ------------------------------------------------------------- state */
  let phase = 'intro';          // intro | play | results
  let rafId = null, logicId = null;
  let sessionStart = 0, endsAt = 0, lastTs = 0;
  let nextSpawnAt = 0, nextRuleShift = 0;
  let targets = [];
  let rule = null;              // {shape, colour, colourHex, hollow}
  let stats = freshStats();
  let ruleFlashUntil = 0;
  let effectRings = [];

  function freshStats() {
    return { hits: 0, omissions: 0, falseAlarms: 0, correctRejections: 0, rts: [] };
  }

  const style = document.createElement('style');
  style.textContent = `
    .syn-wrap { display: flex; flex-direction: column; height: calc(100vh - 44px - 100px); min-height: 560px; }
    .syn-hud { display: flex; align-items: center; gap: 24px; margin-bottom: 16px; }
    .syn-rule { font-size: 17px; font-weight: 500; letter-spacing: 1.6px; text-transform: uppercase; color: var(--text-hi); }
    .syn-rule em { font-style: normal; color: var(--accent); }
    .syn-tallies { display: flex; gap: 26px; margin-left: auto; }
    .syn-tally { text-align: center; }
    .syn-tally-v { font-size: 26px; font-weight: 250; font-variant-numeric: tabular-nums; color: var(--text-hi); line-height: 1.1; }
    .syn-tally-l { font-size: 9px; letter-spacing: 1.6px; text-transform: uppercase; color: var(--text-low); font-weight: 500; }
    .syn-rail { height: 4px; border-radius: 3px; background: var(--accent-rail); overflow: hidden; margin-bottom: 18px; }
    .syn-rail-fill { height: 100%; background: var(--accent); border-radius: 3px; }
    .syn-canvas-wrap { flex: 1; position: relative; border: 1px solid var(--hairline); border-radius: 26px; overflow: hidden; background: var(--card); }
    .syn-canvas-wrap.shake { animation: syn-shake .32s ease; border-color: var(--danger) !important; }
    @keyframes syn-shake {
      0%,100% { transform: translateX(0); }
      20% { transform: translateX(-8px); } 40% { transform: translateX(7px); }
      60% { transform: translateX(-4px); } 80% { transform: translateX(3px); }
    }
    .syn-canvas { display: block; width: 100%; height: 100%; cursor: crosshair; }
    .syn-ruleflash { position: absolute; inset: 0; display: flex; align-items: center; justify-content: center; background: rgba(7,8,10,.78); opacity: 0; pointer-events: none; transition: opacity .25s ease; }
    .syn-ruleflash.show { opacity: 1; }
    .syn-ruleflash span { font-size: 15px; letter-spacing: 4px; text-transform: uppercase; color: var(--accent); font-weight: 600; }
    /* persistent rule pill: what to tap, right where the action is */
    .syn-pill {
      position: absolute; left: 50%; bottom: 22px; transform: translateX(-50%);
      display: flex; align-items: center; gap: 16px;
      background: rgba(7, 8, 10, 0.88);
      border: 1px solid var(--hairline);
      border-radius: 18px; padding: 14px 26px;
      pointer-events: none;
      transition: transform .3s var(--ease), border-color .3s;
    }
    .syn-pill.pop { animation: syn-pillpop .5s var(--ease); }
    @keyframes syn-pillpop {
      0% { transform: translateX(-50%) scale(.85); border-color: var(--accent); }
      60% { transform: translateX(-50%) scale(1.06); border-color: var(--accent); }
      100% { transform: translateX(-50%) scale(1); }
    }
    .syn-pill canvas { width: 40px; height: 40px; display: block; }
    .syn-pill-txt { font-size: 14px; font-weight: 600; letter-spacing: 1.8px; text-transform: uppercase; color: var(--text-hi); white-space: nowrap; }
    .syn-pill-txt em { font-style: normal; color: var(--accent); }
    .syn-intro { max-width: 680px; margin: 8vh auto 0; text-align: center; }
    .syn-intro h1 { font-size: 56px; font-weight: 200; letter-spacing: -1.6px; margin: 20px 0 14px; }
    .syn-intro p { color: var(--text-mid); font-size: 17px; line-height: 1.75; margin-bottom: 12px; }
    .syn-intro .syn-best { margin: 30px 0 36px; }
    .syn-results { max-width: 720px; margin: 5vh auto 0; text-align: center; }
    .syn-big { font-size: 88px; font-weight: 200; letter-spacing: -4px; font-variant-numeric: tabular-nums; line-height: 1; }
    .syn-grid4 { display: grid; grid-template-columns: repeat(4, 1fr); gap: 18px; margin: 34px 0; }
    .syn-cell { padding: 24px 12px; }
    .syn-cell-v { font-size: 34px; font-weight: 250; font-variant-numeric: tabular-nums; }
    .syn-cell-l { font-size: 9px; letter-spacing: 1.6px; text-transform: uppercase; color: var(--text-low); margin-top: 8px; font-weight: 500; }
    .syn-pb { display: inline-block; padding: 7px 16px; border-radius: 10px; background: var(--accent-soft); color: var(--accent); font-size: 10px; letter-spacing: 2.4px; text-transform: uppercase; font-weight: 600; margin-bottom: 14px; }
  `;
  document.head.appendChild(style);
  api.onCleanup(() => style.remove());

  /* --------------------------------------------------------- utilities */

  function ruleSentence(r) {
    return (r.hollow ? 'hollow ' : 'solid ') + r.colour + ' ' + r.shape + 's';
  }

  function newRule() {
    const c = STIM_COLOURS[Math.floor(Math.random() * STIM_COLOURS.length)];
    return {
      shape: SHAPES[Math.floor(Math.random() * SHAPES.length)],
      colour: c.name,
      colourHex: c.hex,
      hollow: Math.random() < 0.5
    };
  }

  function isGo(t) {
    return t.shape === rule.shape && t.colour === rule.colour && t.hollow === rule.hollow;
  }

  function spawnTarget(w, h) {
    let t;
    if (Math.random() < 0.35 && rule) {
      t = { shape: rule.shape, colour: rule.colour, colourHex: rule.colourHex, hollow: rule.hollow };
    } else {
      const c = STIM_COLOURS[Math.floor(Math.random() * STIM_COLOURS.length)];
      t = {
        shape: SHAPES[Math.floor(Math.random() * SHAPES.length)],
        colour: c.name,
        colourHex: c.hex,
        hollow: Math.random() < 0.5
      };
    }
    const size = 24 + Math.random() * 68;   // 24-92px: varied sizes to train the aim
    t.x = size + Math.random() * (w - size * 2);
    t.y = size + Math.random() * (h - size * 2);
    t.size = size;
    t.vx = (Math.random() - 0.5) * 52;
    t.vy = (Math.random() - 0.5) * 52;
    t.rot = Math.random() * Math.PI * 2;
    t.vrot = (Math.random() - 0.5) * 0.8;
    t.born = Date.now();
    t.life = LIFETIME_MIN + Math.random() * (LIFETIME_MAX - LIFETIME_MIN);
    targets.push(t);
  }

  /* ---------------------------------------------------------- painting */

  function paintShape(c, shape, colourHex, hollow, x, y, size, rot, alpha) {
    c.save();
    c.translate(x, y);
    if (rot) c.rotate(rot);
    c.lineWidth = Math.max(3, size * 0.09);
    c.strokeStyle = colourHex;
    c.fillStyle = colourHex;
    c.globalAlpha = alpha === undefined ? 1 : alpha;

    if (shape === 'circle') {
      c.beginPath();
      c.arc(0, 0, size / 2, 0, Math.PI * 2);
      hollow ? c.stroke() : c.fill();
    } else if (shape === 'square') {
      hollow ? c.strokeRect(-size / 2, -size / 2, size, size) : c.fillRect(-size / 2, -size / 2, size, size);
    } else {
      c.beginPath();
      c.moveTo(0, -size / 2);
      c.lineTo(size / 2, size / 2);
      c.lineTo(-size / 2, size / 2);
      c.closePath();
      hollow ? c.stroke() : c.fill();
    }
    c.restore();
  }

  /* ------------------------------------------------------------ canvas */

  const wrap = document.createElement('div');
  wrap.className = 'syn-wrap';
  root.appendChild(wrap);

  let canvas = null, ctx = null, cw = 0, ch = 0;
  let resizeHandler = null;

  function setupCanvas() {
    if (!canvas || !canvas.parentElement) return;
    const rect = canvas.parentElement.getBoundingClientRect();
    const scale = window.devicePixelRatio || 1;
    cw = rect.width; ch = rect.height;
    canvas.width = cw * scale;
    canvas.height = ch * scale;
    ctx.setTransform(scale, 0, 0, scale, 0, 0);
  }

  function drawEffects(c, now) {
    effectRings = effectRings.filter(r => now - r.born < 500);
    effectRings.forEach(r => {
      const p = (now - r.born) / 500;
      c.beginPath();
      c.arc(r.x, r.y, 14 + p * 48, 0, Math.PI * 2);
      c.strokeStyle = r.color;
      c.globalAlpha = 0.85 * (1 - p);
      c.lineWidth = 4;
      c.stroke();
      c.globalAlpha = 1;
    });
  }

  /* --------------------------------------------- render loop (rAF only) */

  function renderFrame() {
    rafId = requestAnimationFrame(renderFrame);
    if (!ctx || phase !== 'play') return;

    const now = Date.now();
    const dt = Math.min(0.05, (now - lastTs) / 1000);
    lastTs = now;

    // physics here so visuals stay smooth even if logic ticks lag
    targets.forEach(t => {
      t.x += t.vx * dt;
      t.y += t.vy * dt;
      t.rot += t.vrot * dt;
      const r = t.size / 2;
      if (t.x < r || t.x > cw - r) { t.vx *= -1; t.x = Math.max(r, Math.min(cw - r, t.x)); }
      if (t.y < r || t.y > ch - r) { t.vy *= -1; t.y = Math.max(r, Math.min(ch - r, t.y)); }
    });

    ctx.fillStyle = CARD;
    ctx.fillRect(0, 0, cw, ch);
    targets.forEach(t => paintShape(ctx, t.shape, t.colourHex, t.hollow, t.x, t.y, t.size, t.rot));
    drawEffects(ctx, now);

    // rail
    const railFill = wrap.querySelector('.syn-rail-fill');
    if (railFill) {
      const remaining = Math.max(0, endsAt - Date.now());
      railFill.style.width = (remaining / DEFAULT_SESSION_MS * 100) + '%';
    }

    // rule flash overlay
    const flash = wrap.querySelector('.syn-ruleflash');
    if (flash) flash.classList.toggle('show', Date.now() < ruleFlashUntil);
  }

  /* ------------------------------------ logic tick (timers survive occlusion) */

  function logicTick() {
    if (phase !== 'play') return;
    const now = Date.now();
    const remaining = endsAt - now;

    // hard end — wall clock, cannot hang
    if (remaining <= 0) { endSession(); return; }

    // rule shift
    if (now >= nextRuleShift && remaining > 2500) {
      rule = newRule();
      nextRuleShift = now + RULE_SHIFT_MS;
      ruleFlashUntil = now + 900;
      updateRuleUI(true);
    }

    // spawn — fast cadence to keep the brain moving
    if (now >= nextSpawnAt) {
      const rect = canvas && canvas.parentElement ? canvas.parentElement.getBoundingClientRect() : null;
      if (rect && rect.width > 0) spawnTarget(rect.width, rect.height);
      nextSpawnAt = now + 230 + Math.random() * 330;
    }

    // expire targets — removed INSTANTLY (no ghost afterimage, ever)
    const alive = [];
    targets.forEach(t => {
      if (now - t.born > t.life) {
        if (isGo(t)) { stats.omissions++; updateTallies(); }
        else { stats.correctRejections++; }
      } else {
        alive.push(t);
      }
    });
    targets = alive;
  }

  /* --------------------------------------------------------- feedback */

  function onCanvasClick(e) {
    if (phase !== 'play') return;
    const rect = canvas.getBoundingClientRect();
    const x = e.clientX - rect.left, y = e.clientY - rect.top;

    for (let i = targets.length - 1; i >= 0; i--) {
      const t = targets[i];
      const dx = x - t.x, dy = y - t.y;
      if (dx * dx + dy * dy <= (t.size / 2 + 8) * (t.size / 2 + 8)) {
        // remove instantly — the expanding ring is the only feedback
        targets.splice(i, 1);
        if (isGo(t)) {
          stats.hits++;
          stats.rts.push(Date.now() - t.born);
          effectRings.push({ x: t.x, y: t.y, color: ACCENT, born: Date.now() });
          api.audio.success();
        } else {
          stats.falseAlarms++;
          effectRings.push({ x: t.x, y: t.y, color: DANGER, born: Date.now() });
          const canvasWrap = wrap.querySelector('.syn-canvas-wrap');
          if (canvasWrap) {
            canvasWrap.classList.remove('shake');
            void canvasWrap.offsetWidth;
            canvasWrap.classList.add('shake');
            setTimeout(() => canvasWrap.classList.remove('shake'), 380);
          }
          api.audio.error();
        }
        updateTallies();
        return;
      }
    }
  }

  /* ------------------------------------------------------------- HUD */

  function updateRuleUI(pop) {
    const el = wrap.querySelector('.syn-rule');
    if (el && rule) el.innerHTML = 'Tap — <em>' + ruleSentence(rule) + '</em>';

    // the pill: the actual target shape drawn right above the action area
    const pill = wrap.querySelector('.syn-pill');
    if (pill && rule) {
      const pc = pill.querySelector('canvas');
      const pctx = pc.getContext('2d');
      const s = (window.devicePixelRatio || 1) * 2;
      pc.width = 40 * s; pc.height = 40 * s;
      pctx.setTransform(s, 0, 0, s, 0, 0);
      pctx.clearRect(0, 0, 40, 40);
      paintShape(pctx, rule.shape, rule.colourHex, rule.hollow, 20, 20, 30, 0);
      pill.querySelector('.syn-pill-txt').innerHTML = 'Tap <em>' + ruleSentence(rule) + '</em>';
      if (pop) {
        pill.classList.remove('pop');
        void pill.offsetWidth;
        pill.classList.add('pop');
      }
    }
  }

  function updateTallies() {
    const h = wrap.querySelector('[data-tally="hits"]');
    const f = wrap.querySelector('[data-tally="fa"]');
    if (h) h.textContent = stats.hits;
    if (f) f.textContent = stats.falseAlarms;
  }

  /* ------------------------------------------------------- phase flow */

  function stopLoops() {
    if (rafId) cancelAnimationFrame(rafId);
    rafId = null;
    if (logicId) clearInterval(logicId);
    logicId = null;
  }

  function startSession() {
    phase = 'play';
    stats = freshStats();
    targets = [];
    effectRings = [];
    rule = newRule();
    sessionStart = Date.now();
    endsAt = sessionStart + DEFAULT_SESSION_MS;
    lastTs = sessionStart;
    nextSpawnAt = sessionStart + 300;
    nextRuleShift = sessionStart + RULE_SHIFT_MS;
    ruleFlashUntil = sessionStart + 1100;

    renderPlay();
    stopLoops();
    logicId = setInterval(logicTick, 100);   // wall clock — immune to rAF throttling
    rafId = requestAnimationFrame(renderFrame);
  }

  function endSession() {
    if (phase !== 'play') return;            // idempotent
    phase = 'results';
    stopLoops();
    targets = [];
    effectRings = [];

    try {
      const total = stats.hits + stats.omissions + stats.falseAlarms + stats.correctRejections;
      const accuracy = total > 0 ? Math.round((stats.hits + stats.correctRejections) / total * 100) : 0;
      const meanRt = stats.rts.length ? Math.round(stats.rts.reduce((a, b) => a + b, 0) / stats.rts.length) : 0;
      const score = Math.max(0, Math.round(stats.hits * 100 - stats.falseAlarms * 60 + accuracy * 2));

      const best = store.getSettings().synapseBest || null;
      const isPb = !best || score > best.score;
      if (isPb) store.setSettings({ synapseBest: { score, accuracy, meanRt } });

      api.audio.chime(false);
      renderResults({ accuracy, meanRt, score, isPb });
    } catch (err) {
      // never strand the player on a dead arena
      renderResults({ accuracy: 0, meanRt: 0, score: 0, isPb: false });
    }
  }

  /* ------------------------------------------------------------ views */

  function renderIntro() {
    phase = 'intro';
    wrap.innerHTML = '';
    const best = store.getSettings().synapseBest;
    const el = document.createElement('div');
    el.className = 'syn-intro';
    el.innerHTML = `
      <div class="micro-label big" style="color:var(--accent);letter-spacing:3px">Go / No-Go</div>
      <h1>Synapse</h1>
      <p>Train impulse control. One stimulus is the target — tap it before it fades.<br>
      Everything else is a trap: tap a trap and you score a false alarm.</p>
      <p style="color:var(--text-low);font-size:15px">The rule shifts every 15 seconds. The target shape floats at the bottom of the arena.</p>
      ${best ? `<div class="syn-best"><div class="syn-big num" style="color:var(--accent)">${best.score}</div>
        <div class="micro-label" style="margin-top:8px">Best Score · ${best.accuracy}% Accuracy</div></div>`
        : '<div style="height:38px"></div>'}
      <button class="accent-btn" id="syn-start">Start Session</button>
    `;
    wrap.appendChild(el);
    el.querySelector('#syn-start').addEventListener('click', () => { api.audio.click(); startSession(); });
  }

  function renderPlay() {
    wrap.innerHTML = `
      <div class="syn-hud">
        <div class="syn-rule"></div>
        <div class="syn-tallies">
          <div class="syn-tally"><div class="syn-tally-v num" data-tally="hits">0</div><div class="syn-tally-l">Hits</div></div>
          <div class="syn-tally"><div class="syn-tally-v num" data-tally="fa" style="color:var(--danger)">0</div><div class="syn-tally-l">False Alarms</div></div>
          <button class="text-action" id="syn-end" style="margin-left:12px">End</button>
        </div>
      </div>
      <div class="syn-rail"><div class="syn-rail-fill"></div></div>
      <div class="syn-canvas-wrap">
        <canvas class="syn-canvas"></canvas>
        <div class="syn-pill"><canvas></canvas><div class="syn-pill-txt"></div></div>
        <div class="syn-ruleflash"><span>Rule Shift</span></div>
      </div>
    `;
    canvas = wrap.querySelector('.syn-canvas');
    ctx = canvas.getContext('2d');
    setupCanvas();
    canvas.addEventListener('click', onCanvasClick);
    wrap.querySelector('#syn-end').addEventListener('click', () => { api.audio.click(); endSession(); });
    updateRuleUI(false);
    updateTallies();

    if (resizeHandler) window.removeEventListener('resize', resizeHandler);
    resizeHandler = () => setupCanvas();
    window.addEventListener('resize', resizeHandler);

    api.onCleanup(() => {
      if (resizeHandler) window.removeEventListener('resize', resizeHandler);
      resizeHandler = null;
      stopLoops();
    });
  }

  function renderResults(r) {
    wrap.innerHTML = '';
    const best = store.getSettings().synapseBest;
    const el = document.createElement('div');
    el.className = 'syn-results';
    el.innerHTML = `
      ${r.isPb ? '<div class="syn-pb">Personal Best</div>' : ''}
      <div class="micro-label" style="color:var(--text-low)">Session Accuracy</div>
      <div class="syn-big num" style="color:var(--accent)">${r.accuracy}%</div>
      <div class="syn-grid4">
        <div class="card syn-cell"><div class="syn-cell-v num" style="color:var(--accent)">${stats.hits}</div><div class="syn-cell-l">Hits</div></div>
        <div class="card syn-cell"><div class="syn-cell-v num">${stats.omissions}</div><div class="syn-cell-l">Omissions</div></div>
        <div class="card syn-cell"><div class="syn-cell-v num" style="color:var(--danger)">${stats.falseAlarms}</div><div class="syn-cell-l">False Alarms</div></div>
        <div class="card syn-cell"><div class="syn-cell-v num">${stats.correctRejections}</div><div class="syn-cell-l">Correct Rejections</div></div>
      </div>
      <div class="row" style="justify-content:center;gap:44px;margin-bottom:36px">
        <div><div class="syn-cell-v num">${r.meanRt} ms</div><div class="syn-cell-l">Mean Reaction</div></div>
        <div><div class="syn-cell-v num">${r.score}</div><div class="syn-cell-l">Score</div></div>
        <div><div class="syn-cell-v num">${best ? best.score : r.score}</div><div class="syn-cell-l">Best</div></div>
      </div>
      <div class="row" style="justify-content:center;gap:14px">
        <button class="accent-btn" id="syn-again">Run It Back</button>
        <button class="ghost-btn" id="syn-home">Back To Dashboard</button>
      </div>
    `;
    wrap.appendChild(el);
    el.querySelector('#syn-again').addEventListener('click', () => { api.audio.click(); startSession(); });
    el.querySelector('#syn-home').addEventListener('click', () => api.go('dashboard'));
  }

  /* -------------------------------------------------------- kick off */

  renderIntro();
};
