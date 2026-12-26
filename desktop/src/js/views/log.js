/* Tempo — Log screen: year calendar + month detail + workout editor. */
window.renderLog = function (root, api) {
  const store = api.store;

  let viewYear = new Date().getFullYear();
  let selectedMonth = new Date().getMonth();   // 0-11
  let editing = null;                          // {date, entry} while the dialog is open

  const style = document.createElement('style');
  style.textContent = `
    .log-wrap { display: grid; grid-template-columns: 1.6fr 1fr; gap: 28px; align-items: start; }
    .log-head { display: flex; align-items: baseline; gap: 20px; margin-bottom: 30px; }
    .log-year-nav { display: flex; align-items: center; gap: 10px; }
    .log-year-btn { width: 38px; height: 38px; border-radius: 10px; display: flex; align-items: center; justify-content: center; color: var(--text-mid); transition: background .15s, color .15s; }
    .log-year-btn:hover { background: var(--card-hi); color: var(--text-hi); }
    .log-year-btn svg { width: 20px; height: 20px; }
    .log-year-val { font-size: 36px; font-weight: 250; letter-spacing: -1px; font-variant-numeric: tabular-nums; min-width: 96px; }
    .log-months-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 22px; }
    .log-mini { padding: 24px; cursor: pointer; transition: border-color .18s var(--ease); }
    .log-mini:hover { border-color: var(--text-low); }
    .log-mini.selected { border-color: var(--accent); }
    .log-mini-head { font-size: 13px; letter-spacing: 2.6px; text-transform: uppercase; color: var(--text-mid); margin-bottom: 16px; font-weight: 500; }
    .log-mini.selected .log-mini-head { color: var(--accent); }
    .log-grid { display: grid; grid-template-columns: repeat(7, 1fr); gap: 3px; }
    .log-dow { font-size: 10px; letter-spacing: 1.2px; text-transform: uppercase; color: var(--text-low); text-align: center; padding: 5px 0; font-weight: 500; }
    .log-day { height: 36px; display: flex; flex-direction: column; align-items: center; justify-content: center; font-size: 13px; color: var(--text-mid); border-radius: 10px; position: relative; font-variant-numeric: tabular-nums; }
    .log-day.empty { visibility: hidden; }
    .log-day.trained { color: var(--text-hi); }
    .log-day.today { box-shadow: inset 0 0 0 1.5px #3A4049; }
    .log-day.trained.today { box-shadow: inset 0 0 0 1.5px var(--accent); }
    .log-dot { width: 4.5px; height: 4.5px; border-radius: 50%; background: var(--accent); position: absolute; bottom: 3px; }
    .log-detail { position: sticky; top: 0; }
    .log-totals { display: flex; gap: 36px; margin: 18px 0 22px; }
    .log-total-val { font-size: 42px; font-weight: 250; letter-spacing: -1.5px; font-variant-numeric: tabular-nums; color: var(--text-hi); line-height: 1.1; }
    .log-entry { display: flex; align-items: center; gap: 16px; padding: 16px 0; border-bottom: 1px solid var(--hairline); }
    .log-entry:last-child { border-bottom: none; }
    .log-entry-day { font-size: 12px; letter-spacing: 1.8px; text-transform: uppercase; color: var(--text-low); font-weight: 500; width: 64px; flex-shrink: 0; }
    .log-entry-name { flex: 1; font-size: 17px; color: var(--text-hi); }
    .log-entry-meta { font-size: 14px; color: var(--text-mid); font-variant-numeric: tabular-nums; white-space: nowrap; }
    .log-entry-edit { opacity: 0; transition: opacity .15s; cursor: pointer; color: var(--text-low); padding: 6px; }
    .log-entry-edit:hover { color: var(--text-hi); }
    .log-entry:hover .log-entry-edit { opacity: 1; }
    .log-entry-edit svg { width: 16px; height: 16px; display: block; }
    .log-quiet { text-align: center; padding: 48px 20px; color: var(--text-low); font-size: 15px; letter-spacing: 0.2px; }
    .log-daygroup-label { font-size: 11px; letter-spacing: 2.2px; text-transform: uppercase; color: var(--text-low); margin: 20px 0 6px; font-weight: 500; }
    .log-form { display: flex; flex-direction: column; gap: 16px; margin: 24px 0; }
    .log-form-row { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
    .log-label { font-size: 11px; letter-spacing: 2.2px; text-transform: uppercase; color: var(--text-low); margin-bottom: 8px; font-weight: 500; display: block; }
    @media (max-width: 1180px) { .log-wrap { grid-template-columns: 1fr; } .log-detail { position: static; } }
  `;
  document.head.appendChild(style);
  api.onCleanup(() => style.remove());

  const DOW = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
  const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

  function fmtDay(d) { return String(d).padStart(2, '0'); }

  function monthMatrix(year, month) {
    // Monday-first grid, always 6 rows.
    const first = new Date(year, month, 1);
    let startDow = (first.getDay() + 6) % 7; // 0 = Monday
    const daysInMonth = new Date(year, month + 1, 0).getDate();
    const cells = [];
    for (let i = 0; i < startDow; i++) cells.push(null);
    for (let d = 1; d <= daysInMonth; d++) cells.push(d);
    while (cells.length < 42) cells.push(null);
    return cells;
  }

  function render() {
    root.innerHTML = '';

    const logs = store.getLogs();
    const now = new Date();
    const todayStr = now.getFullYear() + '-' + fmtDay(now.getMonth() + 1) + '-' + fmtDay(now.getDate());

    /* -------- header */
    const head = document.createElement('div');
    head.className = 'log-head';
    head.innerHTML = `
      <div class="micro-label big" style="letter-spacing:4.5px;color:var(--text-hi)">LOG</div>
      <div class="log-year-nav">
        <button class="log-year-btn" id="log-prev" aria-label="Previous year">
          <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"><path d="M10 3L5 8l5 5"/></svg>
        </button>
        <div class="log-year-val num">${viewYear}</div>
        <button class="log-year-btn" id="log-next" aria-label="Next year">
          <svg viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"><path d="M6 3l5 5-5 5"/></svg>
        </button>
      </div>
      <div class="micro-label" id="log-summary" style="margin-left:auto"></div>
    `;
    root.appendChild(head);

    /* -------- layout */
    const wrap = document.createElement('div');
    wrap.className = 'log-wrap';
    root.appendChild(wrap);

    const monthsGrid = document.createElement('div');
    monthsGrid.className = 'log-months-grid';
    wrap.appendChild(monthsGrid);

    const detail = document.createElement('div');
    detail.className = 'log-detail';
    wrap.appendChild(detail);

    /* -------- twelve mini-months */
    let yearCount = 0;
    Object.keys(logs).forEach(k => {
      if (k.startsWith(viewYear + '-')) yearCount++;
    });
    head.querySelector('#log-summary').textContent =
      yearCount === 0 ? 'No sessions logged' :
      yearCount === 1 ? '1 session this year' : yearCount + ' sessions this year';

    for (let m = 0; m < 12; m++) {
      const mini = document.createElement('div');
      mini.className = 'card log-mini' + (m === selectedMonth ? ' selected' : '');

      const monthStr = String(m + 1).padStart(2, '0');
      let trained = 0;

      let html = `<div class="log-mini-head">${MONTHS[m].slice(0, 3)}</div><div class="log-grid">`;
      DOW.forEach(d => { html += `<div class="log-dow">${d[0]}</div>`; });
      monthMatrix(viewYear, m).forEach(d => {
        if (d === null) { html += `<div class="log-day empty">.</div>`; return; }
        const key = viewYear + '-' + monthStr + '-' + fmtDay(d);
        const has = logs[key] && logs[key].sets > 0;
        if (has) trained++;
        const isToday = key === todayStr;
        html += `<div class="log-day${has ? ' trained' : ''}${isToday ? ' today' : ''}">${d}${has ? '<div class="log-dot"></div>' : ''}</div>`;
      });
      html += '</div>';
      mini.innerHTML = html;

      mini.addEventListener('click', () => { selectedMonth = m; render(); api.audio.click(); });
      monthsGrid.appendChild(mini);
    }

    /* -------- month detail panel */
    renderDetail(detail, logs, viewYear, selectedMonth, todayStr);
  }

  function renderDetail(container, logs, year, month, todayStr) {
    const monthStr = String(month + 1).padStart(2, '0');
    const prefix = year + '-' + monthStr;

    const days = Object.keys(logs)
      .filter(k => k.startsWith(prefix))
      .sort();

    let totalSets = 0, totalMin = 0;
    days.forEach(k => { totalSets += logs[k].sets || 0; totalMin += logs[k].minutes || 0; });

    container.innerHTML = `
      <div class="card">
        <div class="row-between">
          <div class="micro-label big" style="color:var(--text-hi)">${MONTHS[month]} ${year}</div>
          <button class="text-action" id="log-add">+ Log Workout</button>
        </div>
        <div class="log-totals">
          <div><div class="log-total-val num">${days.length}</div><div class="micro-label">Sessions</div></div>
          <div><div class="log-total-val num">${totalSets}</div><div class="micro-label">Sets</div></div>
          <div><div class="log-total-val num">${totalMin}</div><div class="micro-label">Minutes</div></div>
        </div>
        <div class="hairline"></div>
        <div id="log-entries"></div>
      </div>
    `;

    const entriesBox = container.querySelector('#log-entries');

    if (days.length === 0) {
      entriesBox.innerHTML = `<div class="log-quiet">A Quiet Month So Far.<br>Nothing Here Guilt-Trips You.</div>`;
    } else {
      days.forEach(k => {
        const rec = logs[k];
        const dayNum = parseInt(k.slice(8), 10);
        const label = MONTHS[month].slice(0, 3) + ' ' + fmtDay(dayNum);
        rec.entries.forEach(e => {
          const row = document.createElement('div');
          row.className = 'log-entry';
          row.innerHTML = `
            <div class="log-entry-day num">${label}</div>
            <div class="log-entry-name">${escapeHtml(e.name || 'Workout')}</div>
            <div class="log-entry-meta">${e.sets ? e.sets + ' sets' : ''}${e.reps ? ' × ' + e.reps : ''}${e.weight ? ' · ' + e.weight + ' kg' : ''}</div>
            <div class="log-entry-edit" title="Edit">
              <svg viewBox="0 0 14 14" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round"><path d="M9.5 2.5l2 2L5 11H3V9z"/></svg>
            </div>
          `;
          row.querySelector('.log-entry-edit').addEventListener('click', (ev) => {
            ev.stopPropagation();
            openEditor(k, e);
          });
          entriesBox.appendChild(row);
        });
      });
    }

    container.querySelector('#log-add').addEventListener('click', () => openEditor(todayStr, null));
  }

  /* ------------------------------------------------------------ editor */

  function openEditor(date, entry) {
    editing = { date, entry };
    const isEdit = !!entry;

    const scrim = document.createElement('div');
    scrim.className = 'dialog-scrim';
    scrim.innerHTML = `
      <div class="dialog">
        <div class="micro-label big" style="color:var(--text-hi)">${isEdit ? 'Edit Entry' : 'Log Workout'}</div>
        <div class="log-form">
          <div>
            <label class="log-label">Date</label>
            <input class="field" type="date" id="ed-date" value="${date}">
          </div>
          <div>
            <label class="log-label">Exercise</label>
            <input class="field" type="text" id="ed-name" placeholder="Bench press" value="${escapeHtml(entry ? entry.name || '' : '')}">
          </div>
          <div class="log-form-row">
            <div>
              <label class="log-label">Sets</label>
              <input class="field num" type="number" min="0" id="ed-sets" value="${entry ? entry.sets || 0 : 3}">
            </div>
            <div>
              <label class="log-label">Reps</label>
              <input class="field num" type="number" min="0" id="ed-reps" value="${entry ? entry.reps || 0 : 8}">
            </div>
          </div>
          <div class="log-form-row">
            <div>
              <label class="log-label">Weight (kg)</label>
              <input class="field num" type="number" min="0" step="0.5" id="ed-weight" value="${entry ? entry.weight || 0 : 0}">
            </div>
            <div>
              <label class="log-label">Minutes</label>
              <input class="field num" type="number" min="0" id="ed-minutes" value="${entry ? entry.minutes || 0 : 0}">
            </div>
          </div>
        </div>
        <div class="row" style="gap:10px">
          <button class="accent-btn small" id="ed-save" style="flex:1">Save</button>
          ${isEdit ? '<button class="ghost-btn small" id="ed-delete">Delete</button>' : ''}
          <button class="ghost-btn small" id="ed-cancel">Cancel</button>
        </div>
      </div>
    `;
    document.body.appendChild(scrim);

    const close = () => { scrim.remove(); editing = null; };

    scrim.addEventListener('click', (e) => { if (e.target === scrim) close(); });
    scrim.querySelector('#ed-cancel').addEventListener('click', close);
    scrim.querySelector('#ed-save').addEventListener('click', () => {
      const newDate = scrim.querySelector('#ed-date').value || date;
      const payload = {
        name: scrim.querySelector('#ed-name').value.trim() || 'Workout',
        sets: parseInt(scrim.querySelector('#ed-sets').value, 10) || 0,
        reps: parseInt(scrim.querySelector('#ed-reps').value, 10) || 0,
        weight: parseFloat(scrim.querySelector('#ed-weight').value) || 0,
        minutes: parseInt(scrim.querySelector('#ed-minutes').value, 10) || 0
      };
      if (isEdit) {
        // If the date changed, move the entry.
        if (newDate !== date) {
          store.deleteEntry(date, entry.id);
          store.addEntry(newDate, payload);
        } else {
          store.updateEntry(date, { id: entry.id, ...payload });
        }
      } else {
        store.addEntry(newDate, payload);
      }
      api.audio.success();
      close();
      render();
    });

    const delBtn = scrim.querySelector('#ed-delete');
    if (delBtn) {
      delBtn.addEventListener('click', () => {
        store.deleteEntry(date, entry.id);
        api.audio.error();
        close();
        render();
      });
    }
  }

  function escapeHtml(s) {
    return String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }

  /* -------- year nav (wired after first render) */
  const origRender = render;
  render = function () {
    origRender();
    const prev = root.querySelector('#log-prev');
    const next = root.querySelector('#log-next');
    if (prev) prev.addEventListener('click', () => { viewYear--; render(); api.audio.click(); });
    if (next) next.addEventListener('click', () => { viewYear++; render(); api.audio.click(); });
  };

  render();
};
