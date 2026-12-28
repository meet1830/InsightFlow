import assert from "node:assert/strict";
import { chromium } from "playwright";
import { api } from "./common.ts";

const origin = "https://localhost:28443";
const browser = await chromium.launch(
  process.env.CHROME ? { channel: "chrome" } : {},
);
try {
  const context = await browser.newContext({
    baseURL: origin,
    ignoreHTTPSErrors: true,
  });
  const { request } = context;
  for (const endpoint of [
    "/admin/",
    "/realms/master/.well-known/openid-configuration",
    "/actuator/health",
  ]) {
    assert.equal((await request.get(endpoint)).status(), 404);
  }
  const page = await context.newPage();
  page.setDefaultTimeout(9000);
  await page.goto("/oauth2/authorization/keycloak");
  await page.getByRole("link", { name: "Register" }).click();
  const email = "trial" + Date.now() + "@example.test";
  await page.locator("#email").fill(email);
  await page.locator("#firstName").fill("Trial");
  await page.locator("#lastName").fill("Analyst");
  const password = crypto.randomUUID();
  await page.locator("#password").fill(password);
  await page.locator("#password-confirm").fill(password);
  await page.locator('form [type="submit"]').last().click();
  await page.waitForURL(origin + "/");
  const me = await (await request.get("/api/v1/me")).json();
  assert.equal(me.email, email);
  assert.ok(me.analyst && !me.administrator);
  const response = await request.post(api, {
    headers: { "X-CSRF-TOKEN": me.csrfToken },
    data: {
      question:
        "Count distinct orders with at least one item across all statuses.",
    },
  });
  assert.equal(response.status(), 202);
  const question = api + "/" + (await response.json()).id;
  const events = await request.get(question + "/versions/1/events", {
    timeout: 15000,
  });
  assert.match(events.headers()["content-type"], /^text\/event-stream/);
  assert.match(await events.text(), /COMPLETED/);
  assert.equal(
    (await (await request.get(question)).json()).rows[0][0],
    "25000",
  );
  await page.getByRole("button", { name: /Trial Analyst/ }).click();
  // React removes the logout query immediately after loading the landing page.
  await Promise.all([
    page.waitForURL(origin + "/?logout=done", { waitUntil: "commit" }),
    page.getByRole("button", { name: "Sign out" }).click(),
  ]);
  assert.equal((await request.get("/api/v1/me")).status(), 401);
  await page.goto("/oauth2/authorization/keycloak");
  await page.locator("#username").waitFor();
  console.log(
    "HTTPS registration, private endpoints, SSE, result and logout passed",
  );
} finally {
  await browser.close();
}
