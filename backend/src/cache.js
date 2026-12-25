/**
 * Pure in-memory TTL cache with LRU-like eviction and SingleFlight deduplication.
 * No Redis required.
 */
export class MemoryTTLCache {
  constructor({ maxEntries = 500, now = () => Date.now() } = {}) {
    this.maxEntries = maxEntries;
    this.now = now;
    this.store = new Map();
    this.hits = 0;
    this.misses = 0;
  }

  get(key) {
    const entry = this.store.get(key);
    if (!entry) {
      this.misses += 1;
      return undefined;
    }
    if (this.now() >= entry.expiresAt) {
      this.store.delete(key);
      this.misses += 1;
      return undefined;
    }
    // Refresh insertion order for basic LRU eviction
    this.store.delete(key);
    this.store.set(key, entry);
    this.hits += 1;
    return entry.value;
  }

  set(key, value, ttlSec) {
    if (ttlSec <= 0) return;
    if (this.store.has(key)) {
      this.store.delete(key);
    } else if (this.store.size >= this.maxEntries) {
      const oldestKey = this.store.keys().next().value;
      if (oldestKey !== undefined) {
        this.store.delete(oldestKey);
      }
    }
    this.store.set(key, {
      value,
      expiresAt: this.now() + ttlSec * 1000
    });
  }

  invalidatePrefix(prefix) {
    let removed = 0;
    for (const key of Array.from(this.store.keys())) {
      if (key.startsWith(prefix)) {
        this.store.delete(key);
        removed += 1;
      }
    }
    return removed;
  }

  stats() {
    const now = this.now();
    for (const [k, v] of this.store.entries()) {
      if (now >= v.expiresAt) {
        this.store.delete(k);
      }
    }
    return {
      backend: "memory",
      entries: this.store.size,
      healthy: true,
      hits: this.hits,
      misses: this.misses
    };
  }
}

export class SingleFlight {
  constructor() {
    this.inflight = new Map();
  }

  async run(key, fn) {
    if (this.inflight.has(key)) {
      return this.inflight.get(key);
    }
    const promise = Promise.resolve()
      .then(fn)
      .finally(() => {
        this.inflight.delete(key);
      });
    this.inflight.set(key, promise);
    return promise;
  }
}
