import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { Readable } from "node:stream";
import { MemoryTTLCache, SingleFlight } from "../src/cache.js";
import { loadConfig } from "../src/config.js";
import { detectLyricsFormat, normalizeLyricsPayload, parseLrcLines } from "../src/lyricsParser.js";
import { normalizeSong } from "../src/normalizer.js";
import { YTMusicApiProvider } from "../src/provider.js";
import { SlidingWindowRateLimiter } from "../src/rateLimiter.js";
import { NesixMusicService } from "../src/service.js";
import { createRequestHandler } from "../src/app.js";

function makeFakeProvider(overrides = {}) {
  const calls = { search: [], home: 0, lyrics: [], album: [] };
  return {
    calls,
    async searchSongs(query, gl, hl, limit) {
      calls.search.push({ query, gl, hl, limit });
      if (overrides.searchSongs) return overrides.searchSongs(query, gl, hl, limit);
      return [
        {
          videoId: `vid_${gl}_${calls.search.length}`,
          name: `Song ${query}`,
          artist: { name: "Alkateri", artistId: "UC123" },
          album: { name: "Berputar di Pukul Lima", albumId: "MPREb_123" },
          duration: 225,
          thumbnails: [
            { url: "https://img.example.test/small.jpg", width: 60, height: 60 },
            { url: "https://img.example.test/large.jpg", width: 1200, height: 1200 }
          ]
        },
        {
          name: "Missing videoId should be skipped"
        }
      ];
    },
    async getHomeSections(gl, hl) {
      calls.home += 1;
      if (overrides.getHomeSections) return overrides.getHomeSections(gl, hl);
      return [
        {
          title: `Top Charts ${gl}`,
          contents: [
            {
              videoId: `home_${gl}_1`,
              name: `Trending #1 ${gl}`,
              artist: { name: "Top Artist", artistId: "UC999" },
              duration: 198,
              thumbnails: [{ url: "https://img.example.test/home.jpg", width: 544, height: 544 }]
            }
          ]
        }
      ];
    },
    async getLyrics(videoId, gl, hl) {
      calls.lyrics.push({ videoId, gl, hl });
      if (overrides.getLyrics) return overrides.getLyrics(videoId, gl, hl);
      return { timedLyrics: null, plainLyrics: ["Baris pertama", "Baris kedua"], attribution: null };
    },
    async getAlbum(albumId, gl, hl) {
      calls.album.push({ albumId, gl, hl });
      if (overrides.getAlbum) return overrides.getAlbum(albumId, gl, hl);
      return {
        albumId,
        name: "Berputar di Pukul Lima",
        artist: { name: "Alkateri", artistId: "UC123" },
        year: 2024,
        thumbnails: [{ url: "https://img.example.test/alb.jpg", width: 1200, height: 1200 }],
        songs: [
          { videoId: "oBcEYTIkGao", name: "Berputar Berulang", artist: { name: "Alkateri" }, duration: 225 }
        ]
      };
    },
    health() {
      return { provider: "ytmusic-api", initialized: true, regionsCached: ["GLOBAL:en"], status: "ok" };
    }
  };
}

function invokeHandler(handler, { method = "GET", url = "/api/v1/health", headers = {} } = {}) {
  return new Promise((resolve) => {
    const req = Object.assign(Readable.from([]), {
      method,
      url,
      headers: { host: "nesix.biz.id", ...headers },
      socket: { remoteAddress: "127.0.0.1" }
    });
    const resHeaders = {};
    let statusCode = 200;
    const chunks = [];
    const res = {
      writeHead(code, hdrs = {}) {
        statusCode = code;
        Object.assign(resHeaders, hdrs);
      },
      end(body) {
        if (body) chunks.push(Buffer.isBuffer(body) ? body : Buffer.from(body));
        const text = Buffer.concat(chunks).toString("utf8");
        resolve({ statusCode, headers: resHeaders, text, json: text ? JSON.parse(text) : null });
      }
    };
    handler(req, res);
  });
}

describe("MemoryTTLCache & SingleFlight (no Redis)", () => {
  it("stores, expires, evicts LRU, and deduplicates concurrent requests", async () => {
    let now = 1000;
    const cache = new MemoryTTLCache({ maxEntries: 2, now: () => now });
    cache.set("a", 1, 10);
    cache.set("b", 2, 10);
    assert.equal(cache.get("a"), 1);
    cache.set("c", 3, 10);
    assert.equal(cache.get("b"), undefined);
    assert.equal(cache.get("c"), 3);
    now += 15000;
    assert.equal(cache.get("a"), undefined);

    const sf = new SingleFlight();
    let runs = 0;
    const [r1, r2] = await Promise.all([
      sf.run("same", async () => {
        runs += 1;
        await new Promise((r) => setTimeout(r, 20));
        return "ok";
      }),
      sf.run("same", async () => {
        runs += 1;
        return "bad";
      })
    ]);
    assert.equal(runs, 1);
    assert.equal(r1, "ok");
    assert.equal(r2, "ok");
  });

  it("enforces sliding window rate limits", () => {
    let now = 0;
    const rl = new SlidingWindowRateLimiter({ maxRequests: 2, windowSec: 60, now: () => now });
    assert.equal(rl.check("ip1").allowed, true);
    assert.equal(rl.check("ip1").allowed, true);
    assert.equal(rl.check("ip1").allowed, false);
    now += 61000;
    assert.equal(rl.check("ip1").allowed, true);
  });
});

describe("Lyrics parser (strict, zero fabricated timestamps)", () => {
  it("detects plain, line-timed, and word-timed formats", () => {
    assert.equal(detectLyricsFormat("Baris 1\nBaris 2"), "plain");
    assert.equal(detectLyricsFormat("[00:12.50]Halo"), "line_timed");
    assert.equal(detectLyricsFormat("[00:01.00]<00:01.00>Aku <00:01.50>kamu"), "word_timed");

    const plain = normalizeLyricsPayload({ videoId: "abc123", plainLyrics: ["Line A", "Line B"] });
    assert.equal(plain.format, "plain");
    assert.equal(plain.hasTimestamps, false);
    assert.equal(plain.source, "ytmusic-api");
    assert.ok(plain.lines.every((l) => l.timestampMs === null));

    const timed = normalizeLyricsPayload({
      videoId: "abc123",
      timedLyrics: [
        { text: "First", startTime: 1000, endTime: 3000 },
        { text: "Second", startTime: 3500, endTime: 6000 }
      ]
    });
    assert.equal(timed.format, "line_timed");
    assert.equal(timed.hasTimestamps, true);
    assert.equal(timed.lines[0].timestampMs, 1000);
    assert.equal(parseLrcLines("[01:02.30]Test")[0].timestampMs, 62300);
  });
});

describe("YTMusicApiProvider wrapper (ytmusic-api 6.0.0)", () => {
  it("initializes without forced GL when global and supports getTimedLyrics/getLyrics", async () => {
    const initOpts = [];
    const fakeClient = {
      async initialize(opts) {
        initOpts.push(opts);
        return this;
      },
      async searchSongs(q, opts) {
        return [{ videoId: "oBcEYTIkGao", name: q, artist: { name: "Alkateri" }, limitSeen: opts.limit }];
      },
      async getHomeSections() {
        return [];
      },
      async getTimedLyrics(vid) {
        if (vid === "timed_1") return [{ text: "Halo", startTime: 500, endTime: 1500 }];
        return null;
      },
      async getLyrics(vid) {
        if (vid === "missing_1") return null;
        return ["Line 1", "Line 2"];
      },
      async getAlbum(id) {
        return { albumId: id, name: "Album", songs: [] };
      }
    };
    const provider = new YTMusicApiProvider(loadConfig({}), { clientFactory: async () => fakeClient });
    const songs = await provider.searchSongs("alkateri", "ZZ", "en", 25);
    assert.equal(songs.length, 1);
    assert.equal(initOpts[0].GL, undefined);
    assert.equal(initOpts[0].HL, "en");

    const timed = await provider.getLyrics("timed_1", "ZZ", "en");
    assert.equal(timed.timedLyrics.length, 1);

    const plain = await provider.getLyrics("plain_1", "ZZ", "en");
    assert.equal(plain.plainLyrics.length, 2);

    const missing = await provider.getLyrics("missing_1", "ZZ", "en");
    assert.equal(missing.plainLyrics, null);
  });
});

describe("Normalizer & NesixMusicService (ytmusic-api)", () => {
  it("normalizes ytmusic-api SongDetailed shapes and picks largest thumbnail", () => {
    assert.equal(normalizeSong({ name: "No ID" }), null);
    const norm = normalizeSong({
      videoId: "oBcEYTIkGao",
      name: "Berputar Berulang",
      artists: [{ name: "Alkateri", artistId: "UCwW" }],
      duration: 225,
      thumbnails: [
        { url: "https://a/1.jpg", width: 120, height: 120 },
        { url: "https://a/2.jpg", width: 1200, height: 1200 }
      ]
    });
    assert.equal(norm.videoId, "oBcEYTIkGao");
    assert.equal(norm.artist, "Alkateri");
    assert.equal(norm.thumbnail, "https://a/2.jpg");
    assert.equal(norm.duration, "3:45");
    assert.equal(norm.source, "ytmusic-api");
  });

  it("handles global default home feed, CORS, and 404 LYRICS_NOT_FOUND", async () => {
    const config = loadConfig({});
    const provider = makeFakeProvider({
      async getLyrics(vid) {
        if (vid === "missing_id") return { timedLyrics: null, plainLyrics: null, attribution: null };
        return { timedLyrics: null, plainLyrics: ["Hello world"], attribution: null };
      }
    });
    const service = new NesixMusicService(config, provider);
    const handler = createRequestHandler({ config, service });

    const health = await invokeHandler(handler, {
      url: "/api/v1/health",
      headers: { origin: "https://nesix.biz.id" }
    });
    assert.equal(health.statusCode, 200);
    assert.equal(health.headers["Access-Control-Allow-Origin"], "https://nesix.biz.id");
    assert.equal(health.json.meta.provider, "ytmusic-api");
    assert.equal(health.json.data.defaultRegion, "ZZ");

    const home = await invokeHandler(handler, { url: "/api/v1/home" });
    assert.equal(home.statusCode, 200);
    assert.equal(home.json.data.region, "ZZ");
    assert.equal(home.json.data.recent[0].videoId, "home_ZZ_1");

    const search = await invokeHandler(handler, { url: "/api/v1/search?q=alkateri&limit=10" });
    assert.equal(search.statusCode, 200);
    assert.equal(search.json.data.items.length, 1);

    const notFoundLyrics = await invokeHandler(handler, { url: "/api/v1/lyrics/missing_id" });
    assert.equal(notFoundLyrics.statusCode, 404);
    assert.equal(notFoundLyrics.json.error.code, "LYRICS_NOT_FOUND");
  });
});
