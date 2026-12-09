/**
 * NPT Browser Standalone HTTP API Server (Port 5001)
 * Uses built-in Node.js 'http' module — zero external npm packages or MongoDB required.
 */
const http = require("http");

const PORT = Number(process.env.PORT || 5001);

function sendJson(res, statusCode, payload, extraHeaders = {}) {
  const body = JSON.stringify(payload);
  res.writeHead(statusCode, {
    "Content-Type": "application/json; charset=utf-8",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, PUT, PATCH, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type, Accept, Authorization",
    ...extraHeaders,
  });
  res.end(body);
}

const server = http.createServer((req, res) => {
  if (req.method === "OPTIONS") {
    res.writeHead(204, {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, PUT, PATCH, DELETE, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Accept, Authorization",
    });
    return res.end();
  }

  const parsedUrl = new URL(req.url || "/", `http://${req.headers.host || "localhost"}`);
  const pathname = parsedUrl.pathname;

  if (pathname === "/api/time") {
    if (req.method !== "GET") {
      return sendJson(res, 405, { error: "Method Not Allowed" }, { Allow: "GET" });
    }
    return sendJson(res, 200, {
      time: new Date().toLocaleTimeString("vi-VN"),
      iso: new Date().toISOString(),
      server: "NPT Browser Standalone API",
    });
  }

  if (pathname === "/api/students") {
    if (req.method !== "GET") {
      return sendJson(res, 405, { error: "Method Not Allowed" }, { Allow: "GET" });
    }
    return sendJson(res, 200, [
      { id: 1, name: "Nguyễn Văn A", project: "NPT Browser Space Edition" },
      { id: 2, name: "Trần Văn B", project: "IIS & HTTP Client Lab" },
    ]);
  }

  if (pathname === "/api/message") {
    if (req.method !== "POST") {
      return sendJson(res, 405, { error: "Method Not Allowed" }, { Allow: "POST" });
    }
    let raw = "";
    req.setEncoding("utf8");
    req.on("data", (chunk) => {
      raw += chunk;
    });
    req.on("end", () => {
      let body;
      try {
        body = raw ? JSON.parse(raw) : {};
      } catch (e) {
        return sendJson(res, 400, { error: "Invalid JSON body" });
      }
      const message = body?.message;
      if (typeof message !== "string" || message.trim().length === 0) {
        return sendJson(res, 400, { error: "message must be a non-empty string" });
      }
      const trimmed = message.trim();
      return sendJson(res, 200, {
        message: trimmed,
        length: trimmed.length,
        receivedAt: new Date().toISOString(),
      });
    });
    return;
  }

  return sendJson(res, 404, {
    error: "Not Found",
    path: pathname,
  });
});

server.listen(PORT, "0.0.0.0", () => {
  console.log(`NPT Browser API Server listening on http://localhost:${PORT}`);
});
