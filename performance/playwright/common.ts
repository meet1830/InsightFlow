import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import assert from "node:assert/strict";
import type { Browser } from "playwright";

export const root = fileURLToPath(new URL("../../", import.meta.url));
export const origin = "http://localhost:28081";
export const api = "/api/v1/questions";
export const sleep = (ms: number) =>
  new Promise((resolve) => setTimeout(resolve, ms));
export function stack(args: string[], input?: string) {
  return execFileSync(root + "performance/stack", args, {
    input,
    encoding: "utf8",
    cwd: root,
  }).trim();
}
export function db(sql: string, database = "insightflow", args: string[] = []) {
  return stack(
    [
      "exec",
      "-T",
      "database",
      "psql",
      "-XqAt",
      "-U",
      "insightflow",
      "-d",
      database,
      "-v",
      "ON_ERROR_STOP=1",
      ...args,
    ],
    sql,
  );
}
export async function stub(mode = "") {
  const res = await fetch(
    "http://127.0.0.1:28082/" + (mode ? "mode/" + mode : ""),
    { method: mode ? "POST" : "GET" },
  );
  assert.ok(res.ok);
  return (await res.json()) as { calls: number; mode: string };
}
export async function login(browser: Browser, n: number, hosted = false) {
  const baseURL = hosted ? "https://localhost:28443" : origin;
  const context = await browser.newContext({
    baseURL,
    ignoreHTTPSErrors: hosted,
    viewport: { width: 1600, height: 1000 },
  });
  const page = await context.newPage();
  const email = "load" + n + "@example.test";
  await page.goto("/oauth2/authorization/keycloak");
  await page.locator("#username").fill(email);
  await page.locator("#password").fill("demo-only");
  await Promise.all([
    page.waitForURL(baseURL + "/"),
    page.locator("#kc-login").click(),
  ]);
  const res = await context.request.get("/api/v1/me");
  assert.equal(res.status(), 200);
  const me = await res.json();
  assert.equal(me.email, email);
  assert.ok(me.analyst);
  const session = (await context.cookies(baseURL)).find(
    (c) => c.name === "SESSION",
  );
  assert.ok(session);
  if (hosted) assert.ok(session.secure && session.httpOnly);
  return {
    context,
    page,
    email,
    session: session.value,
    headers: { "X-CSRF-TOKEN": me.csrfToken },
  };
}
