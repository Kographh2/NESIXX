/**
 * Consistent JSON envelope & ytmusic-api entity normalizers matching NESIX Android DTOs.
 */

export const PROVIDER_NAME = "ytmusic-api";

export function makeEnvelope(data, { provider = PROVIDER_NAME, cached = false, ttlSeconds = undefined } = {}) {
  const meta = { provider, cached };
  if (typeof ttlSeconds === "number") {
    meta.ttlSeconds = ttlSeconds;
  }
  return { status: "success", data, meta };
}

export function makeErrorEnvelope(code, message, { provider = PROVIDER_NAME } = {}) {
  return {
    status: "error",
    data: null,
    error: { code, message },
    meta: { provider, cached: false }
  };
}

function pickBestThumbnail(thumbnails) {
  if (!Array.isArray(thumbnails) || thumbnails.length === 0) return "";
  const sorted = [...thumbnails]
    .filter((t) => t && typeof t.url === "string" && t.url.trim().length > 0)
    .sort((a, b) => Number(b.width || 0) * Number(b.height || 0) - Number(a.width || 0) * Number(a.height || 0));
  return sorted[0]?.url || "";
}

function formatDurationSeconds(sec) {
  const n = Number(sec);
  if (!Number.isFinite(n) || n <= 0) return null;
  const total = Math.round(n);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  if (h > 0) return `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  return `${m}:${String(s).padStart(2, "0")}`;
}

function parseDurationString(raw) {
  if (!raw || typeof raw !== "string") return null;
  const parts = raw.trim().split(":").map((p) => Number.parseInt(p, 10));
  if (parts.some((n) => !Number.isFinite(n) || n < 0)) return null;
  if (parts.length === 2) return parts[0] * 60 + parts[1];
  if (parts.length === 3) return parts[0] * 3600 + parts[1] * 60 + parts[2];
  return null;
}

function normalizeArtists(item) {
  if (Array.isArray(item?.artists) && item.artists.length > 0) {
    return item.artists
      .map((a) => ({
        name: String(a?.name || "").trim(),
        id: a?.artistId || a?.id || null
      }))
      .filter((a) => a.name.length > 0);
  }
  if (item?.artist && typeof item.artist === "object" && item.artist.name) {
    return [
      {
        name: String(item.artist.name).trim(),
        id: item.artist.artistId || item.artist.id || null
      }
    ];
  }
  if (typeof item?.artist === "string" && item.artist.trim()) {
    return [{ name: item.artist.trim(), id: null }];
  }
  return [];
}

/**
 * Normalizes a `ytmusic-api` SongDetailed / VideoDetailed / Album song item.
 * Drops items without a valid videoId — never invents fake IDs.
 */
export function normalizeSong(item, { source = PROVIDER_NAME } = {}) {
  if (!item || typeof item !== "object") return null;
  const videoId = String(item.videoId || item.id || "").trim();
  if (!videoId) return null;

  const title = String(item.name || item.title || "").trim();
  if (!title) return null;

  const artists = normalizeArtists(item);
  const artistName = artists.length > 0 ? artists.map((a) => a.name).join(", ") : "";

  const albumObj =
    item.album && typeof item.album === "object"
      ? {
          name: item.album.name ? String(item.album.name).trim() : null,
          id: item.album.albumId || item.album.id || null
        }
      : typeof item.album === "string" && item.album.trim()
        ? { name: item.album.trim(), id: null }
        : null;

  let durationSeconds = null;
  let duration = null;
  if (typeof item.duration === "number" && item.duration > 0) {
    durationSeconds = Math.round(item.duration);
    duration = formatDurationSeconds(durationSeconds);
  } else if (typeof item.duration === "string" && item.duration.trim()) {
    duration = item.duration.trim();
    durationSeconds = parseDurationString(duration);
  } else if (typeof item.durationSeconds === "number" && item.durationSeconds > 0) {
    durationSeconds = Math.round(item.durationSeconds);
    duration = formatDurationSeconds(durationSeconds);
  }

  return {
    videoId,
    title,
    artist: artistName || "Unknown Artist",
    artists,
    album: albumObj,
    thumbnail: pickBestThumbnail(item.thumbnails),
    duration,
    durationSeconds,
    browseId: albumObj?.id || item.browseId || null,
    rank: item.rank || null,
    trend: item.trend || null,
    trackNumber: typeof item.trackNumber === "number" ? item.trackNumber : null,
    source
  };
}

export function normalizeSongs(items, { limit = 20, source = PROVIDER_NAME } = {}) {
  if (!Array.isArray(items)) return [];
  const seen = new Set();
  const out = [];
  for (const raw of items) {
    const norm = normalizeSong(raw, { source });
    if (!norm || seen.has(norm.videoId)) continue;
    seen.add(norm.videoId);
    out.push(norm);
    if (out.length >= limit) break;
  }
  return out;
}

export function normalizeAlbum(raw, fallbackBrowseId = "") {
  if (!raw || typeof raw !== "object") return null;
  const artists = normalizeArtists(raw);
  const tracks = normalizeSongs(raw.songs || raw.tracks || [], { limit: 150 });
  return {
    browseId: String(raw.albumId || raw.browseId || fallbackBrowseId).trim(),
    title: String(raw.name || raw.title || "").trim() || "Unknown Album",
    artist: artists.map((a) => a.name).join(", "),
    artists,
    thumbnail: pickBestThumbnail(raw.thumbnails),
    year: raw.year != null ? String(raw.year) : null,
    type: raw.type || "ALBUM",
    description: raw.description || null,
    trackCount: tracks.length,
    duration: typeof raw.duration === "string" ? raw.duration : null,
    tracks,
    source: PROVIDER_NAME
  };
}

export function extractSongsFromHomeSections(sections, { limitPerSection = 16 } = {}) {
  if (!Array.isArray(sections)) return [];
  const extracted = [];
  for (const section of sections) {
    const title = String(section?.title || "").trim();
    const contents = Array.isArray(section?.contents) ? section.contents : [];
    const items = normalizeSongs(contents, { limit: limitPerSection });
    if (items.length > 0) {
      extracted.push({ title: title || "Recommended", items });
    }
  }
  return extracted;
}
