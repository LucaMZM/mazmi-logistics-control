const assert = require("node:assert/strict");
const { chromium } = require("playwright");

const baseURL = "http://localhost:4200";

async function csrf(context) {
  const response = await context.request.get(baseURL + "/api/v1/auth/csrf");
  assert.equal(response.status(), 200);
  const cookie = (await context.cookies()).find((item) => item.name === "XSRF-TOKEN");
  assert(cookie, "CSRF cookie is required");
  return cookie.value;
}

async function main() {
  const browser = await chromium.launch();
  try {
    const context = await browser.newContext();
    const page = await context.newPage();
    await page.goto(baseURL + "/login");
    const login = await context.request.post(baseURL + "/api/v1/auth/login", {
      data: { email: "operator@mazmilogistics.test", password: "Demo2026!" },
      headers: { "X-XSRF-TOKEN": await csrf(context) },
    });
    assert.equal(login.status(), 200);
    const access = (await context.cookies()).find((item) => item.name === "mazmi_access");
    assert(access && access.httpOnly, "Expected HttpOnly access cookie");

    await page.evaluate(() => new Promise((resolve, reject) => {
      const socket = new WebSocket("ws://" + location.host + "/ws", ["v12.stomp"]);
      const timeout = setTimeout(() => reject(new Error("STOMP handshake timed out")), 10000);
      window.sessionSmokeClosed = new Promise((closed) => {
        socket.addEventListener("close", (event) => closed(event.code), { once: true });
      });
      socket.addEventListener("open", () => {
        socket.send("CONNECT\naccept-version:1.2\nhost:localhost\nheart-beat:0,0\n\n\0");
      });
      socket.addEventListener("message", (event) => {
        if (typeof event.data === "string" && event.data.startsWith("CONNECTED")) {
          clearTimeout(timeout);
          socket.send("SUBSCRIBE\nid:session-smoke\ndestination:/topic/dashboard\n\n\0");
          resolve();
        }
      });
      socket.addEventListener("error", () => {
        clearTimeout(timeout);
        reject(new Error("STOMP connection failed"));
      });
    }));

    assert.equal((await context.request.get(baseURL + "/api/v1/auth/me")).status(), 200);
    const logout = await context.request.post(baseURL + "/api/v1/auth/logout", {
      headers: { "X-XSRF-TOKEN": await csrf(context) },
    });
    assert.equal(logout.status(), 204);
    const replay = await fetch(baseURL + "/api/v1/auth/me", {
      headers: { Cookie: access.name + "=" + access.value },
    });
    assert.equal(replay.status, 401, "A copied token must not survive logout");
    const closed = await page.evaluate(() => Promise.race([
      window.sessionSmokeClosed,
      new Promise((_, reject) => setTimeout(() => reject(new Error("Revoked socket remained open")), 25000)),
    ]));
    assert.equal(closed, 1008, "Revoked WebSocket must close with policy violation");
    console.log("Session smoke: STOMP connected; logout revoked copied cookie and closed socket.");
  } finally {
    await browser.close();
  }
}

main().catch((error) => {
  console.error(error.message);
  process.exitCode = 1;
});
