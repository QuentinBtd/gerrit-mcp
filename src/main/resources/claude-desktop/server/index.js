#!/usr/bin/env node
// Relays MCP messages from stdio to the Gerrit mcp plugin over HTTP. No dependencies.
// Not a general MCP client: the plugin answers each POST with one JSON body, never a stream.
"use strict";

const readline = require("node:readline");

function endpoint(raw) {
  let url;
  try {
    url = new URL(raw);
  } catch {
    throw new Error("The Gerrit URL is not a valid URL");
  }
  const loopback = ["localhost", "127.0.0.1", "[::1]"].includes(url.hostname);
  // The HTTP password travels with every request: never send it in clear over a network.
  if (url.protocol !== "https:" && !(url.protocol === "http:" && loopback)) {
    throw new Error("The Gerrit URL must use https");
  }
  if (url.username || url.password) {
    throw new Error("The Gerrit URL must not contain credentials");
  }
  url.pathname = url.pathname.replace(/\/+$/, "") + "/a/plugins/mcp/mcp";
  url.search = "";
  url.hash = "";
  return url;
}

let url;
let misconfigured;
try {
  url = endpoint(process.env.GERRIT_URL || "");
  if (!process.env.GERRIT_USERNAME || !process.env.GERRIT_HTTP_PASSWORD) {
    throw new Error("The Gerrit username and HTTP password are required");
  }
} catch (e) {
  // Answer requests with the reason rather than exit: the client then shows it.
  misconfigured = e;
}

const headers = {
  "Content-Type": "application/json",
  Accept: "application/json, text/event-stream",
  Authorization:
    "Basic " +
    Buffer.from(
      `${process.env.GERRIT_USERNAME}:${process.env.GERRIT_HTTP_PASSWORD}`,
    ).toString("base64"),
};

async function relay(line) {
  let id;
  try {
    const message = JSON.parse(line);
    id = message.id;
    if (misconfigured) throw misconfigured;
    // A redirect would turn the POST into a GET, or carry it to another host: refuse it.
    const res = await fetch(url, {
      method: "POST",
      redirect: "error",
      headers,
      body: line,
    });
    const text = await res.text();
    if (id === undefined || id === null) return;
    const type = (res.headers.get("content-type") || "")
      .split(";")[0]
      .trim()
      .toLowerCase();
    const reply = type === "application/json" ? JSON.parse(text) : null;
    const error = reply && reply.error;
    // A proxy may answer JSON of its own, and Gerrit answers unreadable requests without
    // an id: only the JSON-RPC reply to this request may reach stdout.
    const valid =
      reply !== null &&
      typeof reply === "object" &&
      reply.jsonrpc === "2.0" &&
      reply.id === id &&
      ("result" in reply
        ? !("error" in reply)
        : error !== null &&
          typeof error === "object" &&
          Number.isInteger(error.code) &&
          typeof error.message === "string");
    if (!valid) {
      throw new Error(
        `Gerrit answered HTTP ${res.status}: ${text.trim().slice(0, 200)}`,
      );
    }
    if (message.method === "initialize" && reply.result) {
      headers["MCP-Protocol-Version"] = reply.result.protocolVersion;
    }
    // The text itself, not a copy: a JavaScript number would round a 64-bit id.
    process.stdout.write(text.replace(/[\r\n]+/g, " ").trim() + "\n");
  } catch (e) {
    const reason = e.cause ? `${e.message}: ${e.cause.message}` : e.message;
    if (id === undefined || id === null) {
      process.stderr.write(reason + "\n");
      return;
    }
    process.stdout.write(
      JSON.stringify({
        jsonrpc: "2.0",
        id,
        error: { code: -32000, message: reason },
      }) + "\n",
    );
  }
}

readline.createInterface({ input: process.stdin }).on("line", (line) => {
  if (line.trim()) relay(line);
});
