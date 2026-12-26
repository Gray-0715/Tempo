/* Tempo — timer engines (rest countdown + stopwatch). Timestamp-based so they
   survive tab throttling. 10 Hz UI updates, decoupled from the state store. */
(function () {
  'use strict';

  /* ---------------------------------------------------------- RestTimer */

  const RestTimer = {
    _durationMs: 0,
    _endsAt: 0,          // epoch ms when countdown completes (running)
    _remainingMs: 0,     // authoritative when paused/ready
    _running: false,
    _paused: false,
    _finished: false,
    _interval: null,
    _listeners: new Set(),

    on(fn) { this._listeners.add(fn); return () => this._listeners.delete(fn); },
    _emit() { this._listeners.forEach(fn => fn(this.snapshot())); },

    snapshot() {
      return {
        durationMs: this._durationMs,
        remainingMs: this.remainingMs(),
        running: this._running,
        paused: this._paused,
        finished: this._finished,
        active: this._running || this._paused || this._finished
      };
    },

    remainingMs() {
      if (this._finished) return 0;
      if (this._running) return Math.max(0, this._endsAt - Date.now());
      return this._remainingMs;
    },

    /** Load a duration without starting the countdown. */
    arm(durationMs) {
      if (this._running || this._paused) return;
      this._durationMs = durationMs;
      this._remainingMs = durationMs;
      this._finished = false;
      this._emit();
    },

    start(durationMs) {
      this._durationMs = durationMs;
      this._endsAt = Date.now() + durationMs;
      this._remainingMs = durationMs;
      this._running = true;
      this._paused = false;
      this._finished = false;
      this._tick();
      this._emit();
    },

    pause() {
      if (!this._running) return;
      this._remainingMs = this.remainingMs();
      this._running = false;
      this._paused = true;
      this._clear();
      this._emit();
    },

    resume() {
      if (!this._paused) return;
      this._endsAt = Date.now() + this._remainingMs;
      this._running = true;
      this._paused = false;
      this._tick();
      this._emit();
    },

    reset() {
      this._running = false;
      this._paused = false;
      this._finished = false;
      this._remainingMs = this._durationMs;
      this._clear();
      this._emit();
    },

    addTime(deltaMs) {
      if (this._finished) {
        // Restart at the added amount instead of reviving a dead timer.
        this.start(Math.max(1000, deltaMs));
        return;
      }
      if (this._running) {
        this._endsAt += deltaMs;
        this._durationMs = Math.max(1000, this._durationMs + deltaMs);
      } else {
        this._remainingMs = Math.max(1000, this._remainingMs + deltaMs);
        this._durationMs = Math.max(1000, this._durationMs + deltaMs);
      }
      this._emit();
    },

    _tick() {
      this._clear();
      this._interval = setInterval(() => {
        if (this._running && this.remainingMs() <= 0) {
          this._running = false;
          this._finished = true;
          this._remainingMs = 0;
          this._clear();
          this._emit();
          return;
        }
        this._emit();
      }, 100);
    },

    _clear() {
      if (this._interval) { clearInterval(this._interval); this._interval = null; }
    }
  };

  /* --------------------------------------------------------- Stopwatch */

  const Stopwatch = {
    _startedAt: 0,
    _accumMs: 0,
    _running: false,
    _interval: null,
    _listeners: new Set(),

    on(fn) { this._listeners.add(fn); return () => this._listeners.delete(fn); },
    _emit() { this._listeners.forEach(fn => fn(this.snapshot())); },

    snapshot() {
      return { elapsedMs: this.elapsedMs(), running: this._running };
    },

    elapsedMs() {
      return this._accumMs + (this._running ? Date.now() - this._startedAt : 0);
    },

    start() {
      if (this._running) return;
      this._startedAt = Date.now();
      this._running = true;
      this._tick();
      this._emit();
    },

    pause() {
      if (!this._running) return;
      this._accumMs += Date.now() - this._startedAt;
      this._running = false;
      this._clear();
      this._emit();
    },

    reset() {
      this._running = false;
      this._accumMs = 0;
      this._clear();
      this._emit();
    },

    _tick() {
      this._clear();
      this._interval = setInterval(() => this._emit(), 100);
    },

    _clear() {
      if (this._interval) { clearInterval(this._interval); this._interval = null; }
    }
  };

  window.RestTimer = RestTimer;
  window.Stopwatch = Stopwatch;
})();
