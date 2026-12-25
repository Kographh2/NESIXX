/**
 * Strict lyrics parser & format detector.
 * NEVER fabricates timestamps for plain text lyrics.
 */

const LINE_TS_REGEX = /\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]/g;
const WORD_TS_REGEX = /<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>([^<]+)/g;

function toMillis(minStr, secStr, fracStr = "") {
  const mins = Number.parseInt(minStr, 10) || 0;
  const secs = Number.parseInt(secStr, 10) || 0;
  let ms = 0;
  if (fracStr.length === 1) ms = (Number.parseInt(fracStr, 10) || 0) * 100;
  else if (fracStr.length === 2) ms = (Number.parseInt(fracStr, 10) || 0) * 10;
  else if (fracStr.length >= 3) ms = Number.parseInt(fracStr.slice(0, 3), 10) || 0;
  return mins * 60000 + secs * 1000 + ms;
}

export function detectLyricsFormat(rawText) {
  if (!rawText || !rawText.trim()) return "plain";
  const hasLine = /\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]/.test(rawText);
  const hasWord = /<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>([^<]+)/.test(rawText);
  if (hasLine && hasWord) return "word_timed";
  if (hasLine) return "line_timed";
  return "plain";
}

export function parseLrcLines(rawText, format = detectLyricsFormat(rawText)) {
  if (!rawText || !rawText.trim()) return [];
  if (format === "plain") {
    return rawText
      .split(/\r?\n/)
      .map((line) => line.trim())
      .filter((line) => line.length > 0)
      .map((text) => ({ timestampMs: null, endMs: null, text, words: [] }));
  }

  const parsed = [];
  for (const rawLine of rawText.split(/\r?\n/)) {
    const matches = Array.from(rawLine.matchAll(LINE_TS_REGEX));
    if (matches.length === 0) continue;
    const last = matches[matches.length - 1];
    const content = rawLine.slice(last.index + last[0].length).trim();

    const words = [];
    for (const wm of content.matchAll(WORD_TS_REGEX)) {
      const wordText = wm[4].trim();
      if (wordText) {
        words.push({
          startMs: toMillis(wm[1], wm[2], wm[3]),
          text: wordText
        });
      }
    }
    const cleanText = content.replace(WORD_TS_REGEX, "$4").trim();
    if (!cleanText) continue;

    for (const m of matches) {
      parsed.push({
        timestampMs: toMillis(m[1], m[2], m[3]),
        endMs: null,
        text: cleanText,
        words
      });
    }
  }
  return parsed.sort((a, b) => (a.timestampMs ?? Number.MAX_SAFE_INTEGER) - (b.timestampMs ?? Number.MAX_SAFE_INTEGER));
}

/**
 * Normalizes either:
 * - ytmusic-api getTimedLyrics() array: [{ text, startTime, endTime }, ...]
 * - ytmusic-api getLyrics() array: ["line 1", "line 2", ...]
 * - raw string (plain or LRC) from ytmusic-api getLyrics()
 */
export function normalizeLyricsPayload({ videoId, plainLyrics, timedLyrics, source = "ytmusic-api", attribution = null }) {
  if (Array.isArray(timedLyrics) && timedLyrics.length > 0) {
    const lines = timedLyrics
      .map((entry) => {
        const text = String(entry?.text ?? "").trim();
        const startRaw = entry?.startTime ?? entry?.timestampMs ?? entry?.start_time;
        const endRaw = entry?.endTime ?? entry?.endMs ?? entry?.end_time;
        const startMs = Number.isFinite(Number(startRaw)) ? Math.max(0, Math.round(Number(startRaw))) : null;
        const endMs = Number.isFinite(Number(endRaw)) ? Math.max(0, Math.round(Number(endRaw))) : null;
        return text ? { timestampMs: startMs, endMs, text, words: [] } : null;
      })
      .filter(Boolean);

    const hasRealTimestamps = lines.some((l) => l.timestampMs !== null);
    if (lines.length > 0 && hasRealTimestamps) {
      return {
        videoId,
        lyricsId: null,
        source,
        format: "line_timed",
        hasTimestamps: true,
        language: null,
        lyrics: lines.map((l) => l.text).join("\n"),
        lines,
        attribution
      };
    }
  }

  let rawText = "";
  if (Array.isArray(plainLyrics)) {
    rawText = plainLyrics.map((l) => String(l ?? "").trim()).filter(Boolean).join("\n");
  } else if (typeof plainLyrics === "string") {
    rawText = plainLyrics.trim();
  }

  if (!rawText) {
    return null;
  }

  const format = detectLyricsFormat(rawText);
  const lines = parseLrcLines(rawText, format);
  const hasTimestamps = format !== "plain" && lines.some((l) => l.timestampMs !== null);

  return {
    videoId,
    lyricsId: null,
    source,
    format: hasTimestamps ? format : "plain",
    hasTimestamps,
    language: null,
    lyrics: rawText,
    lines,
    attribution
  };
}
