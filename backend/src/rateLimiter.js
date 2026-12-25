/**
 * Lightweight in-memory sliding window rate limiter per client IP.
 */
export class SlidingWindowRateLimiter {
  constructor({ maxRequests = 60, windowSec = 60, now = () => Date.now() } = {}) {
    this.maxRequests = maxRequests;
    this.windowMs = windowSec * 1000;
    this.now = now;
    this.buckets = new Map();
  }

  check(key) {
    const current = this.now();
    const cutoff = current - this.windowMs;
    const prev = this.buckets.get(key) || [];
    const active = prev.filter((ts) => ts > cutoff);

    if (active.length >= this.maxRequests) {
      this.buckets.set(key, active);
      const retryAfterSec = Math.max(1, Math.ceil((active[0] + this.windowMs - current) / 1000));
      return { allowed: false, remaining: 0, retryAfterSec };
    }

    active.push(current);
    this.buckets.set(key, active);

    // Opportunistic cleanup to keep memory bounded
    if (this.buckets.size > 2000) {
      for (const [k, list] of this.buckets.entries()) {
        if (list.length === 0 || list[list.length - 1] <= cutoff) {
          this.buckets.delete(k);
        }
      }
    }

    return {
      allowed: true,
      remaining: Math.max(0, this.maxRequests - active.length),
      retryAfterSec: 0
    };
  }
}
