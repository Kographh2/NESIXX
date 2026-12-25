import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

/**
 * Env-driven configuration for NESIX Music API (Node.js + ytmusic-api 6.0.0).
 * No Redis required — pure in-memory TTL cache.
 */

function loadDotEnvIfPresent(targetEnv = process.env) {
  try {
    const dir = path.dirname(fileURLToPath(import.meta.url));
    const candidates = [path.resolve(dir, "../.env"), path.resolve(process.cwd(), ".env")];
    for (const filePath of candidates) {
      if (!fs.existsSync(filePath)) continue;
      const raw = fs.readFileSync(filePath, "utf8");
      for (const rawLine of raw.split(/\r?\n/)) {
        const line = rawLine.trim();
        if (!line || line.startsWith("#") || !line.includes("=")) continue;
        const eq = line.indexOf("=");
        const key = line.slice(0, eq).trim();
        const value = line
          .slice(eq + 1)
          .trim()
          .replace(/^['"]|['"]$/g, "");
        if (key && !(key in targetEnv)) {
          targetEnv[key] = value;
        }
      }
      break;
    }
  } catch {
    // Ignore unreadable .env files in restricted serverless environments
  }
}

const REGIONAL_CATEGORY_TEMPLATES = {
  ZZ: [
    { key: "recent", label: "Trending Now", query: "top hits viral songs", limit: 12 },
    { key: "anyar", label: "Top Pop Hits", query: "top pop hits", limit: 12 },
    { key: "gembira", label: "Upbeat Mood", query: "feel good upbeat songs", limit: 10 },
    { key: "charts", label: "Global Charts", query: "global top songs chart", limit: 12 },
    { key: "galau", label: "Chill & Ballads", query: "chill ballad songs", limit: 10 },
    { key: "baru", label: "New Releases", query: "new music releases", limit: 12 },
    { key: "tiktok", label: "Viral & Indie", query: "viral indie hits", limit: 12 },
    { key: "artists", label: "Popular Artists", query: "popular music artists hits", limit: 10 }
  ],
  ID: [
    { key: "recent", label: "Viral Indonesia", query: "lagu viral indonesia terbaru", limit: 12 },
    { key: "anyar", label: "Hits Pop Indonesia", query: "top hits pop indonesia", limit: 12 },
    { key: "gembira", label: "Mood Semangat", query: "lagu indonesia semangat ceria", limit: 10 },
    { key: "charts", label: "Tangga Lagu ID", query: "top 50 indonesia songs", limit: 12 },
    { key: "galau", label: "Galau & Santai", query: "lagu galau indonesia populer", limit: 10 },
    { key: "baru", label: "Rilis Terbaru", query: "lagu indonesia rilis baru", limit: 12 },
    { key: "tiktok", label: "Lagi Viral FYP", query: "lagu viral tiktok indonesia", limit: 12 },
    { key: "artists", label: "Artis Populer ID", query: "penyanyi pop indonesia terbaik", limit: 10 }
  ],
  US: [
    { key: "recent", label: "Viral in US", query: "viral hits usa songs", limit: 12 },
    { key: "anyar", label: "Pop Hits US", query: "top pop hits usa", limit: 12 },
    { key: "gembira", label: "Upbeat Mood", query: "feel good upbeat pop hits", limit: 10 },
    { key: "charts", label: "Top Charts US", query: "billboard hot 100 songs", limit: 12 },
    { key: "galau", label: "Chill & Sad", query: "chill sad pop songs", limit: 10 },
    { key: "baru", label: "New Releases", query: "new music releases pop", limit: 12 },
    { key: "tiktok", label: "Trending Viral", query: "viral tiktok trending songs", limit: 12 },
    { key: "artists", label: "Top Artists", query: "popular music artists hits", limit: 10 }
  ],
  MY: [
    { key: "recent", label: "Viral Malaysia", query: "lagu viral malaysia terbaru", limit: 12 },
    { key: "anyar", label: "Hits Melayu", query: "lagu melayu pop hits", limit: 12 },
    { key: "gembira", label: "Mood Ceria", query: "lagu ceria malaysia", limit: 10 },
    { key: "charts", label: "Carta Top MY", query: "top songs malaysia", limit: 12 },
    { key: "galau", label: "Jiwang & Santai", query: "lagu jiwang sedih malaysia", limit: 10 },
    { key: "baru", label: "Keluaran Baru", query: "lagu baru malaysia", limit: 12 },
    { key: "tiktok", label: "Trending TikTok MY", query: "lagu viral tiktok malaysia", limit: 12 },
    { key: "artists", label: "Artis Popular MY", query: "penyanyi malaysia popular", limit: 10 }
  ],
  JP: [
    { key: "recent", label: "Viral Japan", query: "japan viral hits jpop", limit: 12 },
    { key: "anyar", label: "J-Pop Hits", query: "top jpop songs japan", limit: 12 },
    { key: "gembira", label: "Upbeat J-Pop", query: "upbeat anime jpop songs", limit: 10 },
    { key: "charts", label: "Top Charts JP", query: "top 50 japan songs", limit: 12 },
    { key: "galau", label: "Ballad & Chill", query: "japanese ballad chill songs", limit: 10 },
    { key: "baru", label: "New Releases JP", query: "new jpop release", limit: 12 },
    { key: "tiktok", label: "Trending Viral JP", query: "tiktok viral japan songs", limit: 12 },
    { key: "artists", label: "Popular Artists JP", query: "popular japanese artists", limit: 10 }
  ],
  KR: [
    { key: "recent", label: "Viral Korea", query: "viral kpop songs korea", limit: 12 },
    { key: "anyar", label: "K-Pop Hits", query: "top kpop hits", limit: 12 },
    { key: "gembira", label: "Upbeat K-Pop", query: "upbeat dance kpop songs", limit: 10 },
    { key: "charts", label: "Top Charts KR", query: "melon top 100 korea songs", limit: 12 },
    { key: "galau", label: "K-Ballad & Chill", query: "korean ballad chill ost", limit: 10 },
    { key: "baru", label: "New Releases KR", query: "new kpop comeback", limit: 12 },
    { key: "tiktok", label: "Trending Viral KR", query: "tiktok viral kpop songs", limit: 12 },
    { key: "artists", label: "Popular Artists KR", query: "popular kpop artists", limit: 10 }
  ]
};

export function normalizeRegion(rawGl, fallback = "ZZ") {
  const cleaned = String(rawGl || "").trim().toUpperCase();
  if (cleaned === "GLOBAL") return "ZZ";
  return /^[A-Z]{2}$/.test(cleaned) ? cleaned : fallback;
}

export function normalizeLang(rawHl, fallback = "en") {
  const cleaned = String(rawHl || "").trim().toLowerCase();
  return /^[a-z]{2}(?:-[a-z]{2})?$/.test(cleaned) ? cleaned : fallback;
}

export function getHomeCategoriesForRegion(gl) {
  const region = normalizeRegion(gl, "ZZ");
  if (REGIONAL_CATEGORY_TEMPLATES[region]) {
    return REGIONAL_CATEGORY_TEMPLATES[region];
  }
  const regionNames = {
    GB: "UK",
    SG: "Singapore",
    PH: "Philippines",
    TH: "Thailand",
    VN: "Vietnam",
    AU: "Australia",
    IN: "India",
    BR: "Brazil",
    DE: "Germany",
    FR: "France",
    ES: "Spain",
    TR: "Turkey"
  };
  const label = regionNames[region] || region;
  return [
    { key: "recent", label: `Viral ${label}`, query: `viral hits songs ${label}`, limit: 12 },
    { key: "anyar", label: `Top Pop ${label}`, query: `top pop songs ${label}`, limit: 12 },
    { key: "gembira", label: "Upbeat Mood", query: `upbeat feel good songs ${label}`, limit: 10 },
    { key: "charts", label: `Top Charts ${label}`, query: `top 50 songs ${label}`, limit: 12 },
    { key: "galau", label: "Chill & Ballads", query: `chill ballad songs ${label}`, limit: 10 },
    { key: "baru", label: `New Releases ${label}`, query: `new music releases ${label}`, limit: 12 },
    { key: "tiktok", label: `Trending Viral ${label}`, query: `viral trending tiktok songs ${label}`, limit: 12 },
    { key: "artists", label: `Popular Artists ${label}`, query: `popular artists hits ${label}`, limit: 10 }
  ];
}

function parseIntEnv(value, fallback, min = 1, max = 86400) {
  const n = Number.parseInt(value, 10);
  if (!Number.isFinite(n)) return fallback;
  return Math.min(Math.max(n, min), max);
}

function parseOrigins(raw) {
  if (!raw || !raw.trim()) {
    return ["https://nesix.biz.id", "https://www.nesix.biz.id"];
  }
  return raw
    .split(",")
    .map((s) => s.trim())
    .filter((s) => s.length > 0 && s !== "*");
}

export function loadConfig(env = process.env) {
  if (env === process.env) {
    loadDotEnvIfPresent(env);
  }
  const defaultGl = normalizeRegion(env.NESIX_YTM_GL || "ZZ", "ZZ");
  const defaultHl = normalizeLang(env.NESIX_YTM_HL || "en", "en");
  return {
    version: "3.0.0",
    env: (env.NESIX_ENV || "production").trim(),
    logLevel: (env.NESIX_LOG_LEVEL || "info").trim().toLowerCase(),
    port: parseIntEnv(env.PORT, 3000, 1, 65535),
    publicDomain: (env.NESIX_PUBLIC_DOMAIN || "https://nesix.biz.id").trim(),
    allowedOrigins: parseOrigins(env.NESIX_ALLOWED_ORIGINS),
    defaultGl,
    defaultHl,
    ytmCookies: (env.NESIX_YTM_COOKIES || "").trim() || undefined,
    homeCacheTtlSec: parseIntEnv(env.NESIX_HOME_CACHE_TTL, 1800, 10, 86400),
    searchCacheTtlSec: parseIntEnv(env.NESIX_SEARCH_CACHE_TTL, 300, 10, 86400),
    chartsCacheTtlSec: parseIntEnv(env.NESIX_CHARTS_CACHE_TTL, 1800, 10, 86400),
    lyricsCacheTtlSec: parseIntEnv(env.NESIX_LYRICS_CACHE_TTL, 3600, 10, 86400),
    albumCacheTtlSec: parseIntEnv(env.NESIX_ALBUM_CACHE_TTL, 1800, 10, 86400),
    cacheMaxEntries: parseIntEnv(env.NESIX_CACHE_MAX_ENTRIES, 500, 20, 10000),
    providerTimeoutMs: parseIntEnv(env.NESIX_PROVIDER_TIMEOUT_MS, 12000, 1000, 60000),
    providerMaxRetries: parseIntEnv(env.NESIX_PROVIDER_MAX_RETRIES, 2, 0, 5),
    providerConcurrency: parseIntEnv(env.NESIX_PROVIDER_CONCURRENCY, 4, 1, 20),
    rateLimitRequests: parseIntEnv(env.NESIX_RATE_LIMIT_REQUESTS, 60, 5, 1000),
    rateLimitWindowSec: parseIntEnv(env.NESIX_RATE_LIMIT_WINDOW_SEC, 60, 5, 3600)
  };
}
