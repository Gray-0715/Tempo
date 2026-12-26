/* Tempo — Library: exercise reference. Cards, filters, quiet layout. */
window.renderLibrary = function (root, api) {
  const style = document.createElement('style');
  style.textContent = `
    .lib-head { margin-bottom: 30px; }
    .lib-title { font-size: 36px; font-weight: 350; letter-spacing: -1px; color: var(--text-hi); }
    .lib-sub { color: var(--text-low); font-size: 15px; letter-spacing: 0.3px; margin-top: 6px; }
    .lib-filters { display: flex; gap: 12px; flex-wrap: wrap; margin: 26px 0; }
    .lib-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(380px, 1fr)); gap: 22px; }
    .lib-card { cursor: pointer; transition: border-color .18s var(--ease), transform .18s var(--ease); }
    .lib-card:hover { border-color: var(--text-low); transform: translateY(-2px); }
    .lib-card-head { display: flex; align-items: flex-start; gap: 16px; margin-bottom: 16px; }
    .lib-icon { width: 52px; height: 52px; border-radius: 16px; background: var(--accent-soft); display: flex; align-items: center; justify-content: center; color: var(--accent); flex-shrink: 0; }
    .lib-icon svg { width: 26px; height: 26px; }
    .lib-name { font-size: 20px; font-weight: 500; letter-spacing: -0.3px; color: var(--text-hi); }
    .lib-muscle { font-size: 11px; letter-spacing: 2.2px; text-transform: uppercase; color: var(--text-low); margin-top: 4px; font-weight: 500; }
    .lib-desc { font-size: 15px; color: var(--text-mid); line-height: 1.7; }
    .lib-tags { display: flex; gap: 8px; margin-top: 18px; flex-wrap: wrap; }
    .lib-tag { font-size: 10px; letter-spacing: 1.4px; text-transform: uppercase; color: var(--text-low); padding: 6px 12px; border: 1px solid var(--hairline); border-radius: 9px; font-weight: 500; }
    .lib-empty { text-align: center; padding: 70px 20px; color: var(--text-low); }
  `;
  document.head.appendChild(style);
  api.onCleanup(() => style.remove());

  const EXERCISES = [
    { name: 'Barbell Bench Press', muscle: 'Chest', desc: 'The classic horizontal press. Feet planted, shoulder blades pinned, bar to mid-chest. The anchor of any push day.', tags: ['Compound', 'Barbell', 'Push'], icon: 'press' },
    { name: 'Back Squat', muscle: 'Legs', desc: 'The king of lower-body work. Brace hard, sit between your hips, drive the floor away. Everything else is accessory.', tags: ['Compound', 'Barbell', 'Legs'], icon: 'squat' },
    { name: 'Deadlift', muscle: 'Posterior chain', desc: 'One bar, one job: pick it up. Hips hinge, spine stays long, lats engaged before the pull. Respect the setup.', tags: ['Compound', 'Barbell', 'Pull'], icon: 'deadlift' },
    { name: 'Pull-Up', muscle: 'Back', desc: 'Bodyweight vertical pull. Full hang to chin over the bar. Add weight only when the bodyweight version is boring.', tags: ['Compound', 'Bodyweight', 'Pull'], icon: 'pullup' },
    { name: 'Overhead Press', muscle: 'Shoulders', desc: 'Strict press from the rack. Ribs down, glutes tight, bar finishes over the crown. No leg drive unless you call it a push press.', tags: ['Compound', 'Barbell', 'Push'], icon: 'press' },
    { name: 'Romanian Deadlift', muscle: 'Hamstrings', desc: 'A hinge, not a squat. Soft knees, hips travel back, bar grazes the thighs. Feel the hamstrings load and stretch.', tags: ['Compound', 'Barbell', 'Hinge'], icon: 'deadlift' },
    { name: 'Dumbbell Row', muscle: 'Back', desc: 'One hand on the bench, spine neutral, drive the elbow to the hip. The workhorse of unilateral pulling.', tags: ['Compound', 'Dumbbell', 'Pull'], icon: 'pullup' },
    { name: 'Incline Dumbbell Press', muscle: 'Upper chest', desc: 'Bench at 30 degrees. Elbows at 45, wrists stacked. The sweet spot between flat press and overhead work.', tags: ['Compound', 'Dumbbell', 'Push'], icon: 'press' },
    { name: 'Bulgarian Split Squat', muscle: 'Legs', desc: 'Rear foot elevated, front shin near vertical. Unilateral strength and balance in one humbling movement.', tags: ['Compound', 'Dumbbell', 'Legs'], icon: 'squat' },
    { name: 'Face Pull', muscle: 'Rear delts', desc: 'Cable at eye height, rope toward the forehead, external rotation at the end. Small movement, huge shoulder payoff.', tags: ['Isolation', 'Cable', 'Pull'], icon: 'pullup' },
    { name: 'Lat Pulldown', muscle: 'Back', desc: 'Seated vertical pull. Chest tall, elbows to the hips. The scalable cousin of the pull-up.', tags: ['Compound', 'Cable', 'Pull'], icon: 'pullup' },
    { name: 'Plank', muscle: 'Core', desc: 'Forearms down, ribs and pelvis stacked, glutes on. A moving plank is a rest — hold the line.', tags: ['Isolation', 'Bodyweight', 'Core'], icon: 'squat' }
  ];

  const FILTERS = ['All', 'Push', 'Pull', 'Legs', 'Core', 'Compound', 'Isolation'];
  let active = 'All';

  function render() {
    root.innerHTML = '';

    const head = document.createElement('div');
    head.className = 'lib-head';
    head.innerHTML = `
      <div class="wordmark" style="letter-spacing:5px;color:var(--text-hi)">LIBRARY</div>
      <div class="lib-title" style="margin-top:14px">Exercise Reference</div>
      <div class="lib-sub">Form Cues And Programming Notes. No Fluff.</div>
    `;
    root.appendChild(head);

    const filters = document.createElement('div');
    filters.className = 'lib-filters';
    FILTERS.forEach(f => {
      const chip = document.createElement('button');
      chip.className = 'chip' + (f === active ? ' active' : '');
      chip.textContent = f;
      chip.addEventListener('click', () => {
        api.audio.click();
        active = f;
        render();
      });
      filters.appendChild(chip);
    });
    root.appendChild(filters);

    const grid = document.createElement('div');
    grid.className = 'lib-grid';
    root.appendChild(grid);

    const items = active === 'All' ? EXERCISES : EXERCISES.filter(e => e.tags.includes(active));

    if (items.length === 0) {
      grid.innerHTML = `<div class="lib-empty">Nothing here yet.</div>`;
      return;
    }

    items.forEach(ex => {
      const card = document.createElement('div');
      card.className = 'card lib-card';
      card.innerHTML = `
        <div class="lib-card-head">
          <div class="lib-icon">
            ${iconSvg(ex.icon)}
          </div>
          <div>
            <div class="lib-name">${ex.name}</div>
            <div class="lib-muscle">${ex.muscle}</div>
          </div>
        </div>
        <div class="lib-desc">${ex.desc}</div>
        <div class="lib-tags">${ex.tags.map(t => `<span class="lib-tag">${t}</span>`).join('')}</div>
      `;
      grid.appendChild(card);
    });
  }

  function iconSvg(kind) {
    if (kind === 'press') return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M3 9v6"/><path d="M6 7v10"/><path d="M18 7v10"/><path d="M21 9v6"/><path d="M6 12h12"/></svg>';
    if (kind === 'squat') return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="5" r="2"/><path d="M12 7v5"/><path d="M8 20l4-5 4 5"/><path d="M7 12h10"/></svg>';
    if (kind === 'deadlift') return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="4" r="2"/><path d="M12 6v6"/><path d="M9 20l3-8 3 8"/><path d="M6 12h12"/></svg>';
    return '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M5 9v6"/><path d="M19 9v6"/><path d="M5 12h14"/><circle cx="9" cy="12" r="1.5"/><circle cx="15" cy="12" r="1.5"/></svg>';
  }

  render();
};
