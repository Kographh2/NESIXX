import { URL } from "node:url";
import { loadConfig } from "./config.js";
import { ApiError, NotFoundError, RateLimitError } from "./errors.js";
import { makeErrorEnvelope } from "./normalizer.js";
import { YTMusicApiProvider } from "./provider.js";
import { SlidingWindowRateLimiter } from "./rateLimiter.js";
import { NesixMusicService } from "./service.js";

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    "X-Frame-Options": "DENY",
    "Referrer-Policy": "no-referrer",
    ...extraHeaders
  });
  res.end(body);
}

function getClientIp(req) {
  const forwarded = req.headers["x-forwarded-for"];
  if (typeof forwarded === "string" && forwarded.trim()) {
    return forwarded.split(",")[0].trim();
  }
  return req.socket?.remoteAddress || "unknown";
}

function resolveCorsHeaders(req, config) {
  const origin = req.headers.origin;
  if (!origin || typeof origin !== "string") {
    return {};
  }
  if (config.allowedOrigins.includes(origin)) {
    return {
      "Access-Control-Allow-Origin": origin,
      "Access-Control-Allow-Methods": "GET, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Accept",
      "Access-Control-Max-Age": "600",
      Vary: "Origin"
    };
  }
  return {};
}

export function createRequestHandler({ config = loadConfig(), service, rateLimiter } = {}) {
  const activeService = service || new NesixMusicService(config, new YTMusicApiProvider(config));
  const activeLimiter =
    rateLimiter ||
    new SlidingWindowRateLimiter({
      maxRequests: config.rateLimitRequests,
      windowSec: config.rateLimitWindowSec
    });

  return async function handleRequest(req, res) {
    const startedAt = Date.now();
    const corsHeaders = resolveCorsHeaders(req, config);

    if (req.method === "OPTIONS") {
      res.writeHead(204, corsHeaders);
      res.end();
      return;
    }

    if (req.method !== "GET" && req.method !== "HEAD") {
      sendJson(res, 405, makeErrorEnvelope("METHOD_NOT_ALLOWED", "Only GET requests are supported."), corsHeaders);
      return;
    }

    const host = req.headers.host || "nesix.biz.id";
    const parsedUrl = new URL(req.url || "/", `https://${host}`);
    const pathname = parsedUrl.pathname.replace(/\/+$/, "") || "/";
    const query = parsedUrl.searchParams;

    try {
      // Rate limit all endpoints except health
      if (pathname !== "/api/v1/health" && pathname !== "/") {
        const ip = getClientIp(req);
        const rl = activeLimiter.check(ip);
        if (!rl.allowed) {
          throw new RateLimitError(`Rate limit exceeded. Retry in ${rl.retryAfterSec}s.`);
        }
      }

      if (pathname === "/" || pathname === "/api/v1/health") {
        sendJson(res, 200, activeService.health(), corsHeaders);
        return;
      }

      if (pathname === "/api/v1/search") {
        const payload = await activeService.searchSongs(
          query.get("q"),
          query.get("limit") || "12",
          query.get("gl") || query.get("region"),
          query.get("hl") || query.get("lang")
        );
        sendJson(res, 200, payload, corsHeaders);
        return;
      }

      if (pathname === "/api/v1/home") {
        const refresh = ["true", "1", "yes"].includes(String(query.get("refresh") || "").toLowerCase());
        const payload = await activeService.getHome({
          gl: query.get("gl") || query.get("region"),
          hl: query.get("hl") || query.get("lang"),
          refresh
        });
        sendJson(res, 200, payload, corsHeaders);
        return;
      }

      if (pathname === "/api/v1/charts") {
        const payload = await activeService.getCharts(
          query.get("country") || query.get("gl") || query.get("region"),
          query.get("hl") || query.get("lang")
        );
        sendJson(res, 200, payload, corsHeaders);
        return;
      }

      const lyricsMatch = pathname.match(/^\/api\/v1\/lyrics\/([^/]+)$/);
      if (lyricsMatch) {
        const payload = await activeService.getLyrics(
          decodeURIComponent(lyricsMatch[1]),
          query.get("gl") || query.get("region"),
          query.get("hl") || query.get("lang")
        );
        sendJson(res, 200, payload, corsHeaders);
        return;
      }

      const albumMatch = pathname.match(/^\/api\/v1\/album\/([^/]+)$/);
      if (albumMatch) {
        const payload = await activeService.getAlbum(
          decodeURIComponent(albumMatch[1]),
          query.get("gl") || query.get("region"),
          query.get("hl") || query.get("lang")
        );
        sendJson(res, 200, payload, corsHeaders);
        return;
      }

      throw new NotFoundError(`Endpoint not found: ${pathname}`);
    } catch (err) {
      if (err instanceof ApiError) {
        sendJson(res, err.statusCode, makeErrorEnvelope(err.code, err.message), corsHeaders);
      } else {
        // Never leak internal stack traces or credentials to clients
        sendJson(
          res,
          500,
          makeErrorEnvelope("INTERNAL_ERROR", "An unexpected error occurred while handling the request."),
          corsHeaders
        );
      }
    } finally {
      if (config.logLevel === "debug") {
        const durationMs = Date.now() - startedAt;
        console.log(JSON.stringify({ level: "debug", method: req.method, path: pathname, durationMs }));
      }
    }
  };
}
