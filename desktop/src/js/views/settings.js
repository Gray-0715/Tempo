/* Tempo — Settings: grouped, quiet, never more than one tap deep. */
window.renderSettings = function (root, api) {
  const store = api.store;
  let s = store.getSettings();

  const style = document.createElement('style');
  style.textContent = `
    .st-head { margin-bottom: 28px; }
    .st-title { font-size: 36px; font-weight: 350; letter-spacing: -1px; color: var(--text-hi); }
    .st-sub { color: var(--text-low); font-size: 12px; letter-spacing: 0.2px; margin-top: 5px; }
    .st-group { margin-bottom: 18px; }
    .st-row { display: flex; align-items: center; justify-content: space-between; padding: 20px 0; border-bottom: 1px solid var(--hairline); }
    .st-row:last-child { border-bottom: none; }
    .st-row-label { font-size: 17px; color: var(--text-hi); }
    .st-row-hint { font-size: 13px; color: var(--text-low); margin-top: 3px; letter-spacing: 0.2px; }
    .st-days { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 10px; }
    .st-day { width: 38px; height: 34px; border-radius: 10px; border: 1px solid var(--hairline); display: flex; align-items: center; justify-content: center; font-size: 10px; letter-spacing: 1px; text-transform: uppercase; color: var(--text-low); font-weight: 500; transition: all .18s var(--ease); }
    .st-day:hover { border-color: var(--text-low); color: var(--text-hi); }
    .st-day.on { background: var(--accent-soft); border-color: var(--accent); color: var(--accent); }
  `;
  document.head.appendChild(style);
  api.onCleanup(() => style.remove());

  const DAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

  function save(patch) {
    s = store.setSettings(patch);
    TempoAudio.setEnabled(s.soundEnabled);
  }

  function render() {
    root.innerHTML = `
      <div class="st-head">
        <div class="wordmark" style="letter-spacing:4.5px;color:var(--text-hi)">SETTINGS</div>
        <div class="st-title" style="margin-top:12px">Preferences</div>
        <div class="st-sub">Changes Save Instantly.</div>
      </div>

      <div class="card st-group">
        <div class="micro-label mb-12">Timer</div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Default Rest</div>
            <div class="st-row-hint">Duration Loaded When The Timer Opens</div>
          </div>
          <div class="stepper" id="st-rest"></div>
        </div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Insistent alarm</div>
            <div class="st-row-hint">Keep Chiming After Rest Completes Until Dismissed</div>
          </div>
          <div class="toggle ${s.insistentAlarm ? 'on' : ''}" id="st-alarm"></div>
        </div>
      </div>

      <div class="card st-group">
        <div class="micro-label mb-12">Feedback</div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Sound</div>
            <div class="st-row-hint">Chimes And Ticks</div>
          </div>
          <div class="toggle ${s.soundEnabled ? 'on' : ''}" id="st-sound"></div>
        </div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Haptic-Style Cues</div>
            <div class="st-row-hint">Visual Pulses That Mirror The Phone's Haptics</div>
          </div>
          <div class="toggle ${s.hapticsEnabled ? 'on' : ''}" id="st-haptics"></div>
        </div>
      </div>

      <div class="card st-group">
        <div class="micro-label mb-12">Goals</div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Weekly Target</div>
            <div class="st-row-hint">Workouts You Aim For Each Week</div>
          </div>
          <div class="stepper" id="st-weekly"></div>
        </div>
        <div style="padding-top:16px">
          <div class="st-row-label" style="margin-bottom:2px">Rest Days</div>
          <div class="st-row-hint">Days You Don't Plan To Train</div>
          <div class="st-days" id="st-days"></div>
        </div>
      </div>

      <div class="card st-group">
        <div class="micro-label mb-12">Appearance</div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Dynamic Accent</div>
            <div class="st-row-hint">Tint The Accent From Your System Wallpaper</div>
          </div>
          <div class="toggle ${s.dynamicAccent ? 'on' : ''}" id="st-dynamic"></div>
        </div>
      </div>

      <div class="card st-group">
        <div class="micro-label mb-12">About</div>
        <div class="st-row">
          <div>
            <div class="st-row-label">Tempo For Desktop</div>
            <div class="st-row-hint">v1.0.0 · the same app, bigger</div>
          </div>
          <div class="wordmark" style="color:var(--accent);letter-spacing:3px">TEMPO</div>
        </div>
      </div>
    `;

    /* ---- steppers */
    buildStepper(root.querySelector('#st-rest'), s.restSeconds, v => {
      save({ restSeconds: Math.max(5, Math.min(3600, v)) });
      render();
    }, 'sec');

    buildStepper(root.querySelector('#st-weekly'), s.weeklyGoal, v => {
      save({ weeklyGoal: Math.max(1, Math.min(14, v)) });
      render();
    }, '/wk');

    /* ---- toggles */
    root.querySelector('#st-sound').addEventListener('click', () => {
      save({ soundEnabled: !s.soundEnabled });
      TempoAudio.click();
      render();
    });
    root.querySelector('#st-alarm').addEventListener('click', () => {
      save({ insistentAlarm: !s.insistentAlarm });
      TempoAudio.click();
      render();
    });
    root.querySelector('#st-haptics').addEventListener('click', () => {
      save({ hapticsEnabled: !s.hapticsEnabled });
      TempoAudio.click();
      render();
    });
    root.querySelector('#st-dynamic').addEventListener('click', () => {
      save({ dynamicAccent: !s.dynamicAccent });
      TempoAudio.click();
      render();
    });

    /* ---- rest days */
    const daysBox = root.querySelector('#st-days');
    DAYS.forEach((d, i) => {
      const chip = document.createElement('button');
      chip.className = 'st-day' + (s.restDays.includes(i) ? ' on' : '');
      chip.textContent = d;
      chip.addEventListener('click', () => {
        api.audio.click();
        const set = new Set(s.restDays);
        set.has(i) ? set.delete(i) : set.add(i);
        save({ restDays: [...set].sort() });
        render();
      });
      daysBox.appendChild(chip);
    });
  }

  function buildStepper(el, value, onChange, unit) {
    if (!el) return;
    el.innerHTML = `
      <button class="stepper-btn">−</button>
      <div class="stepper-val num">${value}${unit ? '<span style="font-size:11px;color:var(--text-low);letter-spacing:1px;margin-left:3px">' + unit + '</span>' : ''}</div>
      <button class="stepper-btn">+</button>
    `;
    const btns = el.querySelectorAll('.stepper-btn');
    const step = unit === 'sec' ? (value >= 120 ? 30 : 15) : 1;
    btns[0].addEventListener('click', () => { api.audio.click(); onChange(value - step); });
    btns[1].addEventListener('click', () => { api.audio.click(); onChange(value + step); });
  }

  render();
};
