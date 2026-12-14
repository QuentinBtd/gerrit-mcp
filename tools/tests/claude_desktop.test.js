"use strict";

const assert = require("node:assert");
const { spawn } = require("node:child_process");
const http = require("node:http");
const path = require("node:path");
const readline = require("node:readline");
const { test } = require("node:test");

const BRIDGE = path.join(
  __dirname,
  "../../src/main/resources/claude-desktop/server/index.js",
);

/** Runs the bridge against `gerritUrl`, sends `messages`, returns the lines it answers. */
async function run(gerritUrl, messages, expected) {
  const child = spawn(process.execPath, [BRIDGE], {
    env: {
      GERRIT_URL: gerritUrl,
      GERRIT_USERNAME: "jdoe",
      GERRIT_HTTP_PASSWORD: "fake-password",
    },
    stdio: ["pipe", "pipe", "inherit"],
  });
  const lines = readline.createInterface({ input: child.stdout })[
    Symbol.asyncIterator
  ]();
  const replies = [];
  for (const message of messages) {
    child.stdin.write(JSON.stringify(message) + "\n");
    // One at a time, so that the order of the requests seen by the server is known.
    if (message.id !== undefined) {
      replies.push(JSON.parse((await lines.next()).value));
    }
  }
  child.stdin.end();
  assert.strictEqual(replies.length, expected);
  return replies;
}

function serve(handler) {
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      let body = "";
      req.on("data", (chunk) => (body += chunk));
      req.on("end", () => handler(req, JSON.parse(body), res));
    });
    server.listen(0, "127.0.0.1", () =>
      resolve({ server, url: `http://127.0.0.1:${server.address().port}` }),
    );
  });
}

test("relays requests with the user's credentials and the negotiated version", async () => {
  const seen = [];
  const { server, url } = await serve((req, body, res) => {
    seen.push({ url: req.url, headers: req.headers, body });
    if (body.id === undefined) {
      res.writeHead(202).end();
      return;
    }
    res.writeHead(200, { "Content-Type": "Application/JSON; charset=utf-8" });
    res.end(
      JSON.stringify({
        jsonrpc: "2.0",
        id: body.id,
        result: { protocolVersion: "2025-06-18" },
      }),
    );
  });
  try {
    const replies = await run(
      url + "/gerrit/",
      [
        { jsonrpc: "2.0", id: 1, method: "initialize" },
        { jsonrpc: "2.0", method: "notifications/initialized" },
        { jsonrpc: "2.0", id: 2, method: "tools/list" },
      ],
      2,
    );
    assert.deepStrictEqual(
      replies.map((r) => r.id),
      [1, 2],
    );
    assert.strictEqual(seen.length, 3);
    for (const request of seen) {
      assert.strictEqual(request.url, "/gerrit/a/plugins/mcp/mcp");
      assert.strictEqual(
        request.headers.authorization,
        "Basic " + Buffer.from("jdoe:fake-password").toString("base64"),
      );
      assert.strictEqual(request.headers["content-type"], "application/json");
      assert.strictEqual(
        request.headers.accept,
        "application/json, text/event-stream",
      );
    }
    assert.strictEqual(seen[0].headers["mcp-protocol-version"], undefined);
    assert.strictEqual(seen[2].headers["mcp-protocol-version"], "2025-06-18");
  } finally {
    server.close();
  }
});

test("turns an HTTP refusal into a JSON-RPC error", async () => {
  const { server, url } = await serve((req, body, res) => {
    res.writeHead(401, { "Content-Type": "text/plain" });
    res.end("Authentication required\n");
  });
  try {
    const [reply] = await run(
      url,
      [{ jsonrpc: "2.0", id: 7, method: "tools/list" }],
      1,
    );
    assert.strictEqual(reply.id, 7);
    assert.strictEqual(
      reply.error.message,
      "Gerrit answered HTTP 401: Authentication required",
    );
  } finally {
    server.close();
  }
});

test("turns JSON that is not a JSON-RPC reply into a JSON-RPC error", async () => {
  const { server, url } = await serve((req, body, res) => {
    res.writeHead(429, { "Content-Type": "application/json" });
    res.end('{"message":"rate limited"}');
  });
  try {
    const [reply] = await run(
      url,
      [{ jsonrpc: "2.0", id: 7, method: "tools/list" }],
      1,
    );
    assert.strictEqual(reply.id, 7);
    assert.match(reply.error.message, /^Gerrit answered HTTP 429/);
  } finally {
    server.close();
  }
});

test("turns a malformed JSON-RPC error into a well-formed one", async () => {
  const { server, url } = await serve((req, body, res) => {
    res.writeHead(401, { "Content-Type": "application/json" });
    res.end(JSON.stringify({ jsonrpc: "2.0", id: body.id, error: "denied" }));
  });
  try {
    const [reply] = await run(
      url,
      [{ jsonrpc: "2.0", id: 7, method: "tools/list" }],
      1,
    );
    assert.strictEqual(reply.error.code, -32000);
    assert.match(reply.error.message, /^Gerrit answered HTTP 401/);
  } finally {
    server.close();
  }
});

test("answers the request when the reply carries no id", async () => {
  const { server, url } = await serve((req, body, res) => {
    res.writeHead(400, { "Content-Type": "application/json" });
    res.end('{"jsonrpc":"2.0","error":{"code":-32700,"message":"Parse error"}}');
  });
  try {
    const [reply] = await run(
      url,
      [{ jsonrpc: "2.0", id: 7, method: "tools/list" }],
      1,
    );
    assert.strictEqual(reply.id, 7);
    assert.match(reply.error.message, /^Gerrit answered HTTP 400.*Parse error/);
  } finally {
    server.close();
  }
});

test("never sends the password over plain http to another host", async () => {
  const [reply] = await run(
    "http://gerrit.invalid",
    [{ jsonrpc: "2.0", id: 1, method: "initialize" }],
    1,
  );
  assert.strictEqual(reply.error.message, "The Gerrit URL must use https");
});
