import { MemoryTTLCache, SingleFlight } from "./cache.js";
import { getHomeCategoriesForRegion, normalizeLang, normalizeRegion } from "./config.js";
import { NotFoundError, ValidationError } from "./errors.js";
import { normalizeLyricsPayload } from "./lyricsParser.js";
import {
  PROVIDER_NAME,
  extractSongsFromHomeSections,
  makeEnvelope,
  normalizeAlbum,
  normalizeSongs
} from "./normalizer.js";

/**
 * Orchestrates caching, SingleFlight deduplication, global/optional-region home feeds,
 * charts, albums, search, and strict timed/plain lyrics normalization using ytmusic-api.
 */
export class NesixMusicService {
  constructor(config, provider, { cache = new MemoryTTLCache({ maxEntries: config.cacheMaxEntries }) } = {}) {
    this.config = config;
    this.provider = provider;
    this.cache = cache;
    this.singleFlight = new SingleFlight();
  }

  resolveRegion(gl, hl) {
    return {
      gl: normalizeRegion(gl, this.config.defaultGl),
      hl: normalizeLang(hl, this.config.defaultHl)
    };
  }

  health() {
    return makeEnvelope(
      {
        api: "ok",
        version: this.config.version,
        environment: this.config.env,
        domain: this.config.publicDomain,
        defaultRegion: this.config.defaultGl,
        provider: this.provider.health(),
        cache: this.cache.stats()
      },
      { provider: PROVIDER_NAME, cached: false }
    );
  }

  async searchSongs(rawQuery, rawLimit = 20, rawGl, rawHl) {
    const query = String(rawQuery || "").trim();
    if (!query) {
      throw new ValidationError("Query parameter 'q' is required.");
    }
    if (query.length > 120) {
      throw new ValidationError("Query parameter 'q' must be 120 characters or fewer.");
    }
    const parsedLimit = Number.parseInt(rawLimit, 10);
    const limit = Number.isFinite(parsedLimit) ? Math.min(Math.max(parsedLimit, 1), 50) : 20;
    const { gl, hl } = this.resolveRegion(rawGl, rawHl);

    const cacheKey = `search:${gl}:${hl}:${limit}:${query.toLowerCase()}`;
    const hit = this.cache.get(cacheKey);
    if (hit !== undefined) {
      return makeEnvelope(hit, { provider: PROVIDER_NAME, cached: true, ttlSeconds: this.config.searchCacheTtlSec });
    }

    const data = await this.singleFlight.run(cacheKey, async () => {
      const rawResults = await this.provider.searchSongs(query, gl, hl, limit);
      const items = normalizeSongs(rawResults, { limit });
      const payload = { query, limit, region: gl, language: hl, items };
      this.cache.set(cacheKey, payload, this.config.searchCacheTtlSec);
      return payload;
    });

    return makeEnvelope(data, { provider: PROVIDER_NAME, cached: false, ttlSeconds: this.config.searchCacheTtlSec });
  }

  async getHome({ gl: rawGl, hl: rawHl, refresh = false } = {}) {
    const { gl, hl } = this.resolveRegion(rawGl, rawHl);
    const cacheKey = `home:${gl}:${hl}`;

    if (!refresh) {
      const hit = this.cache.get(cacheKey);
      if (hit !== undefined) {
        return makeEnvelope(hit, { provider: PROVIDER_NAME, cached: true, ttlSeconds: this.config.homeCacheTtlSec });
      }
    }

    const data = await this.singleFlight.run(cacheKey, async () => {
      const templateCats = getHomeCategoriesForRegion(gl);
      const bucket = {
        recent: [],
        anyar: [],
        gembira: [],
        charts: [],
        galau: [],
        baru: [],
        tiktok: [],
        artists: []
      };

      // 1. Seed real sections from ytmusic-api getHomeSections()
      let liveSections = [];
      try {
        const rawSections = await this.provider.getHomeSections(gl, hl);
        liveSections = extractSongsFromHomeSections(rawSections, { limitPerSection: 12 });
      } catch {
        liveSections = [];
      }

      if (liveSections.length > 0) {
        bucket.recent = liveSections[0].items.slice(0, 12);
        const chartShelf = liveSections.find((s) => /chart|top|trend|viral|populer|tangga/i.test(s.title));
        if (chartShelf) {
          bucket.charts = chartShelf.items.slice(0, 12);
        }
      }

      // 2. Top up shelves in parallel while preserving live home sections first
      await Promise.all(
        templateCats.map(async (cat) => {
          const existing = bucket[cat.key] || [];
          if (existing.length >= 6) return;
          try {
            const raw = await this.provider.searchSongs(cat.query, gl, hl, cat.limit);
            const extra = normalizeSongs(raw, { limit: cat.limit });
            const seen = new Set(existing.map((s) => s.videoId));
            const merged = [...existing];
            for (const song of extra) {
              if (!seen.has(song.videoId)) {
                seen.add(song.videoId);
                merged.push(song);
              }
              if (merged.length >= cat.limit) break;
            }
            bucket[cat.key] = merged;
          } catch {
            bucket[cat.key] = existing;
          }
        })
      );

      const categoriesMeta = templateCats.map((cat) => ({
        key: cat.key,
        label: cat.label,
        count: (bucket[cat.key] || []).length
      }));

      const payload = {
        region: gl,
        language: hl,
        categories: categoriesMeta,
        recent: bucket.recent,
        anyar: bucket.anyar,
        gembira: bucket.gembira,
        charts: bucket.charts,
        galau: bucket.galau,
        baru: bucket.baru,
        tiktok: bucket.tiktok,
        artists: bucket.artists
      };

      const hasAnySongs = Object.values(bucket).some((arr) => arr.length > 0);
      if (hasAnySongs) {
        this.cache.set(cacheKey, payload, this.config.homeCacheTtlSec);
      }
      return payload;
    });

    return makeEnvelope(data, { provider: PROVIDER_NAME, cached: false, ttlSeconds: this.config.homeCacheTtlSec });
  }

  async getCharts(rawCountry, rawHl) {
    const { gl, hl } = this.resolveRegion(rawCountry, rawHl);
    const cacheKey = `charts:${gl}:${hl}`;
    const hit = this.cache.get(cacheKey);
    if (hit !== undefined) {
      return makeEnvelope(hit, { provider: PROVIDER_NAME, cached: true, ttlSeconds: this.config.chartsCacheTtlSec });
    }

    const data = await this.singleFlight.run(cacheKey, async () => {
      const categories = [];
      try {
        const rawSections = await this.provider.getHomeSections(gl, hl);
        const liveSections = extractSongsFromHomeSections(rawSections, { limitPerSection: 20 });
        for (const section of liveSections) {
          if (/chart|top|trend|viral|populer|tangga|hit/i.test(section.title)) {
            categories.push({ key: section.title.toLowerCase().replace(/[^a-z0-9]+/g, "_"), items: section.items });
          }
        }
      } catch {
        // Fallback below only uses real search results from ytmusic-api
      }

      if (categories.length === 0) {
        const chartCat = getHomeCategoriesForRegion(gl).find((c) => c.key === "charts");
        const viralCat = getHomeCategoriesForRegion(gl).find((c) => c.key === "tiktok");
        const [chartSongs, viralSongs] = await Promise.all([
          this.provider.searchSongs(chartCat.query, gl, hl, 20).then((r) => normalizeSongs(r, { limit: 20 })).catch(() => []),
          this.provider.searchSongs(viralCat.query, gl, hl, 20).then((r) => normalizeSongs(r, { limit: 20 })).catch(() => [])
        ]);
        if (chartSongs.length > 0) categories.push({ key: `top_${gl.toLowerCase()}`, items: chartSongs });
        if (viralSongs.length > 0) categories.push({ key: `viral_${gl.toLowerCase()}`, items: viralSongs });
      }

      const payload = { region: gl, language: hl, categories };
      if (categories.length > 0) {
        this.cache.set(cacheKey, payload, this.config.chartsCacheTtlSec);
      }
      return payload;
    });

    return makeEnvelope(data, { provider: PROVIDER_NAME, cached: false, ttlSeconds: this.config.chartsCacheTtlSec });
  }

  async getLyrics(rawVideoId, rawGl, rawHl) {
    const videoId = String(rawVideoId || "").trim();
    if (!videoId || !/^[A-Za-z0-9_-]{6,32}$/.test(videoId)) {
      throw new ValidationError("Invalid video ID.");
    }
    const { gl, hl } = this.resolveRegion(rawGl, rawHl);
    const cacheKey = `lyrics:${videoId}`;
    const hit = this.cache.get(cacheKey);
    if (hit !== undefined) {
      return makeEnvelope(hit, { provider: PROVIDER_NAME, cached: true, ttlSeconds: this.config.lyricsCacheTtlSec });
    }

    const data = await this.singleFlight.run(cacheKey, async () => {
      const raw = await this.provider.getLyrics(videoId, gl, hl);
      const normalized = normalizeLyricsPayload({
        videoId,
        plainLyrics: raw?.plainLyrics,
        timedLyrics: raw?.timedLyrics,
        attribution: raw?.attribution || null,
        source: PROVIDER_NAME
      });
      if (!normalized) {
        throw new NotFoundError("Lyrics are not available for this track.", "LYRICS_NOT_FOUND");
      }
      this.cache.set(cacheKey, normalized, this.config.lyricsCacheTtlSec);
      return normalized;
    });

    return makeEnvelope(data, { provider: PROVIDER_NAME, cached: false, ttlSeconds: this.config.lyricsCacheTtlSec });
  }

  async getAlbum(rawBrowseId, rawGl, rawHl) {
    const browseId = String(rawBrowseId || "").trim();
    if (!browseId || !/^[A-Za-z0-9_-]{6,64}$/.test(browseId)) {
      throw new ValidationError("Invalid album browse ID.");
    }
    const { gl, hl } = this.resolveRegion(rawGl, rawHl);
    const cacheKey = `album:${gl}:${browseId}`;
    const hit = this.cache.get(cacheKey);
    if (hit !== undefined) {
      return makeEnvelope(hit, { provider: PROVIDER_NAME, cached: true, ttlSeconds: this.config.albumCacheTtlSec });
    }

    const data = await this.singleFlight.run(cacheKey, async () => {
      const raw = await this.provider.getAlbum(browseId, gl, hl);
      const album = normalizeAlbum(raw, browseId);
      if (!album) {
        throw new NotFoundError("Album not found.", "ALBUM_NOT_FOUND");
      }
      this.cache.set(cacheKey, album, this.config.albumCacheTtlSec);
      return album;
    });

    return makeEnvelope(data, { provider: PROVIDER_NAME, cached: false, ttlSeconds: this.config.albumCacheTtlSec });
  }
}
