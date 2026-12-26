/* Tempo — WebAudio sound engine. No audio files; everything is synthesized. */
(function () {
  'use strict';

  let ctx = null;
  let enabled = true;

  function ac() {
    if (!ctx) ctx = new (window.AudioContext || window.webkitAudioContext)();
    if (ctx.state === 'suspended') ctx.resume();
    return ctx;
  }

  function setEnabled(on) {
    enabled = !!on;
    if (!enabled) stopAlarm();
  }

  /** Short soft click for taps. */
  function click() {
    if (!enabled) return;
    const c = ac();
    const o = c.createOscillator();
    const g = c.createGain();
    o.type = 'sine';
    o.frequency.value = 880;
    g.gain.setValueAtTime(0.04, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.06);
    o.connect(g).connect(c.destination);
    o.start(); o.stop(c.currentTime + 0.07);
  }

  /** Two-tone success blip. */
  function success() {
    if (!enabled) return;
    const c = ac();
    [660, 880].forEach((f, i) => {
      const o = c.createOscillator();
      const g = c.createGain();
      const t = c.currentTime + i * 0.09;
      o.type = 'sine';
      o.frequency.value = f;
      g.gain.setValueAtTime(0.06, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.12);
      o.connect(g).connect(c.destination);
      o.start(t); o.stop(t + 0.13);
    });
  }

  /** Low buzz for mistakes. */
  function error() {
    if (!enabled) return;
    const c = ac();
    const o = c.createOscillator();
    const g = c.createGain();
    o.type = 'triangle';
    o.frequency.value = 180;
    g.gain.setValueAtTime(0.08, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.22);
    o.connect(g).connect(c.destination);
    o.start(); o.stop(c.currentTime + 0.24);
  }

  /** Quiet tick for countdown seconds (optional). */
  function tick() {
    if (!enabled) return;
    const c = ac();
    const o = c.createOscillator();
    const g = c.createGain();
    o.type = 'sine';
    o.frequency.value = 1200;
    g.gain.setValueAtTime(0.015, c.currentTime);
    g.gain.exponentialRampToValueAtTime(0.001, c.currentTime + 0.03);
    o.connect(g).connect(c.destination);
    o.start(); o.stop(c.currentTime + 0.04);
  }

  /**
   * Rest-complete chime: a soft three-note ascending arpeggio.
   * `insistent` repeats it every 2s until stopped (the alarm mode).
   */
  let alarmTimer = null;

  function chimeOnce() {
    if (!enabled) return;
    const c = ac();
    const notes = [523.25, 659.25, 783.99]; // C5 E5 G5
    notes.forEach((f, i) => {
      const o = c.createOscillator();
      const g = c.createGain();
      const t = c.currentTime + i * 0.18;
      o.type = 'sine';
      o.frequency.value = f;
      g.gain.setValueAtTime(0.1, t);
      g.gain.exponentialRampToValueAtTime(0.001, t + 0.7);
      o.connect(g).connect(c.destination);
      o.start(t); o.stop(t + 0.75);
    });
  }

  function chime(insistent) {
    if (!enabled) return;
    chimeOnce();
    if (insistent && !alarmTimer) {
      alarmTimer = setInterval(chimeOnce, 2400);
    }
  }

  function stopAlarm() {
    if (alarmTimer) { clearInterval(alarmTimer); alarmTimer = null; }
  }

  window.TempoAudio = { setEnabled, click, success, error, tick, chime, stopAlarm };
})();
