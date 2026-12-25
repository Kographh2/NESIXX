import http from "node:http";
import { createRequestHandler } from "./app.js";
import { loadConfig } from "./config.js";

const config = loadConfig();
const handler = createRequestHandler({ config });
const server = http.createServer(handler);

server.listen(config.port, () => {
  console.log(
    JSON.stringify({
      level: "info",
      msg: "NESIX Music API listening",
      port: config.port,
      domain: config.publicDomain,
      provider: "ytmusic-api",
      cache: "memory",
      defaultGl: config.defaultGl,
      defaultHl: config.defaultHl
    })
  );
});
