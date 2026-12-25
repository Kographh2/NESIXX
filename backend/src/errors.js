export class ApiError extends Error {
  constructor(code, message, statusCode = 500) {
    super(message);
    this.name = this.constructor.name;
    this.code = code;
    this.statusCode = statusCode;
  }
}

export class ValidationError extends ApiError {
  constructor(message, code = "INVALID_INPUT") {
    super(code, message, 400);
  }
}

export class NotFoundError extends ApiError {
  constructor(message, code = "NOT_FOUND") {
    super(code, message, 404);
  }
}

export class RateLimitError extends ApiError {
  constructor(message = "Too many requests. Please slow down.") {
    super("RATE_LIMITED", message, 429);
  }
}

export class ProviderTimeoutError extends ApiError {
  constructor(message = "Music metadata provider timed out.") {
    super("PROVIDER_TIMEOUT", message, 504);
  }
}

export class ProviderUnavailableError extends ApiError {
  constructor(message = "Music metadata provider is temporarily unavailable.") {
    super("PROVIDER_UNAVAILABLE", message, 502);
  }
}
