import { ProviderTimeoutError, ProviderUnavailableError } from "./errors.js";

class Semaphore {
  constructor(limit = 4) {
    this.limit = Math.max(1, limit);
    this.active = 0;
    this.queue = [];
  }

  async acquire() {
    if (this.active < this.limit) {
      this.active += 1;
      return;
    }
    await new Promise((resolve) => this.queue.push(resolve));
    this.active += 1;
  }

  release() {
    this.active = Math.max(0, this.active - 1);
    const next = this.queue.shift();
    if (next) next();
  }
}

function withTimeout(promise, timeoutMs, label) {
  let timer;
  return Promise.race([
    promise,
    new Promise((_, reject) => {
      timer = setTimeout(() => {
        reject(new ProviderTimeoutError(`${label} timed out after ${timeoutMs}ms.`));
      }, timeoutMs);
    })
  ]).finally(() => clearTimeout(timer));
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

/**
 * Wrapper around the npm `ytmusic-api` package (^6.0.0).
 *
 * Uses `initialize({ cookies, GL, HL, retry, timeout, cache })`,
 * `searchSongs(query, { limit })`, `searchArtists(query, { limit })`,
 * `getHomeSections()`, `getTimedLyrics(videoId)`, `getLyrics(videoId)`,
 * `getAlbum(albumId)`, and `getUpNexts(videoId)`.
 *
 * Strictly returns metadata, charts, albums, artist listings, and lyrics ONLY —
 * never exposes protected stream formats or external downloaders like yt-dlp.
 */
export class YTMusicApiProvider {
  constructor(
    config,
    {
      clientFactory = async () => {
        const mod = await import("ytmusic-api");
        const YTMusic = mod.default || mod.YTMusic;
        return new YTMusic();
      }
    } = {}
  ) {
    this.config = config;
    this.clientFactory = clientFactory;
    this.clients = new Map();
    this.initPromises = new Map();
    this.semaphore = new Semaphore(config.providerConcurrency);
  }

  clientKey(gl, hl) {
    const normGl = gl && gl !== "ZZ" ? gl : "GLOBAL";
    const normHl = hl || "en";
    return `${normGl}:${normHl}`;
  }

  async getClient(gl, hl) {
    const key = this.clientKey(gl, hl);
    if (this.clients.has(key)) {
      return this.clients.get(key);
    }
    if (this.initPromises.has(key)) {
      return this.initPromises.get(key);
    }
    const promise = (async () => {
      const client = await this.clientFactory();
      const opts = {
        HL: hl || "en",
        timeout: this.config.providerTimeoutMs,
        retry: { retries: this.config.providerMaxRetries, delay: 500 },
        cache: { ttl: 5 * 60 * 1000, size: 100 }
      };
      if (gl && gl !== "ZZ" && gl !== "GLOBAL") {
        opts.GL = gl;
      }
      if (this.config.ytmCookies) {
        opts.cookies = this.config.ytmCookies;
      }
      await withTimeout(client.initialize(opts), this.config.providerTimeoutMs, "ytmusic-api initialize");
      this.clients.set(key, client);
      return client;
    })().finally(() => {
      this.initPromises.delete(key);
    });
    this.initPromises.set(key, promise);
    return promise;
  }

  async execute(label, gl, hl, fn) {
    let lastError;
    for (let attempt = 0; attempt <= this.config.providerMaxRetries; attempt += 1) {
      await this.semaphore.acquire();
      try {
        const client = await this.getClient(gl, hl);
        return await withTimeout(fn(client), this.config.providerTimeoutMs, label);
      } catch (err) {
        lastError = err;
        const isTimeout = err instanceof ProviderTimeoutError;
        if (attempt < this.config.providerMaxRetries && !isTimeout) {
          await sleep(250 * Math.pow(2, attempt));
          continue;
        }
        if (isTimeout) throw err;
        throw new ProviderUnavailableError(`Unable to fetch ${label} from ytmusic-api.`);
      } finally {
        this.semaphore.release();
      }
    }
    throw lastError || new ProviderUnavailableError(`Unable to fetch ${label}.`);
  }

  async searchSongs(query, gl, hl, limit = 20) {
    return this.execute("searchSongs", gl, hl, (client) => client.searchSongs(query, { limit }));
  }

  async searchArtists(query, gl, hl, limit = 12) {
    return this.execute("searchArtists", gl, hl, async (client) => {
      if (typeof client.searchArtists !== "function") return [];
      return client.searchArtists(query, { limit });
    });
  }

  async getHomeSections(gl, hl) {
    return this.execute("getHomeSections", gl, hl, (client) => client.getHomeSections());
  }

  async getUpNexts(videoId, gl, hl) {
    return this.execute("getUpNexts", gl, hl, async (client) => {
      if (typeof client.getUpNexts !== "function") return [];
      return client.getUpNexts(videoId);
    });
  }

  async getLyrics(videoId, gl, hl) {
    return this.execute("getLyrics", gl, hl, async (client) => {
      let timedLyrics = null;
      if (typeof client.getTimedLyrics === "function") {
        try {
          timedLyrics = await client.getTimedLyrics(videoId);
        } catch {
          timedLyrics = null;
        }
      }
      if (Array.isArray(timedLyrics) && timedLyrics.length > 0) {
        return { timedLyrics, plainLyrics: null, attribution: null };
      }
      try {
        const plainLyrics = await client.getLyrics(videoId);
        return { timedLyrics: null, plainLyrics: plainLyrics || null, attribution: null };
      } catch {
        return { timedLyrics: null, plainLyrics: null, attribution: null };
      }
    });
  }

  async getAlbum(albumId, gl, hl) {
    return this.execute("getAlbum", gl, hl, (client) => client.getAlbum(albumId));
  }

  health() {
    return {
      provider: "ytmusic-api",
      initialized: this.clients.size > 0,
      regionsCached: Array.from(this.clients.keys()),
      status: "ok"
    };
  }
}
