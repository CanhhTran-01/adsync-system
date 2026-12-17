export function scheduledSlot(entries, now) {
  const entry = entries.find(slot => slot.endAt > now);
  if (!entry) return {};
  if (entry.startAt > now) return { nextAt: entry.startAt };
  return { entry, nextAt: entry.endAt };
}

export class SchedulePlayback {
  #entries = [];
  #current;
  #timer;
  #rendering;
  #manual = false;

  constructor(signal, { play, clear, onError }) {
    this.signal = signal;
    this.play = play;
    this.clear = clear;
    this.onError = onError;
    signal.addEventListener("abort", () => {
      clearTimeout(this.#timer);
      this.#rendering?.abort();
    }, { once: true });
  }

  replace(entries) {
    this.#entries = entries;
    this.#current = undefined;
    this.#rendering?.abort();
    this.clear();
    this.#refresh();
  }

  async playManually(run) {
    this.#manual = true;
    this.#rendering?.abort();
    try {
      await run();
    } finally {
      this.#manual = false;
      this.#refresh();
    }
  }

  #refresh() {
    clearTimeout(this.#timer);
    if (this.signal.aborted) return;
    const now = Date.now();
    if (this.#manual) {
      if (this.#current?.endAt <= now) {
        this.#current = undefined;
        this.clear();
      }
      return;
    }
    const { entry, nextAt } = scheduledSlot(this.#entries, now);
    if (entry !== this.#current) {
      this.#current = entry;
      this.#rendering?.abort();
      this.clear();
      if (entry) this.#start(entry);
    }
    if (nextAt !== undefined) {
      this.#timer = setTimeout(() => this.#refresh(), Math.min(nextAt - now, 2147483647));
    }
  }

  #start(entry) {
    const rendering = new AbortController();
    this.#rendering = rendering;
    void this.play(entry, rendering.signal).catch(error => {
      if (!rendering.signal.aborted) this.onError(error);
    });
  }
}
