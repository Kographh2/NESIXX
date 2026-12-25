import { createRequestHandler } from "../src/app.js";
import { loadConfig } from "../src/config.js";

const config = loadConfig();
const handler = createRequestHandler({ config });

export default function vercelHandler(req, res) {
  return handler(req, res);
}
