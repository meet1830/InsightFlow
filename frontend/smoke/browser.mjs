import { chromium, expect } from "@playwright/test";
const browser = await chromium.launch({
  channel: process.env.BROWSER_CHANNEL || "chrome",
});
try {
  const page = await browser.newPage();
  const progress = [];
  const network = await page.context().newCDPSession(page);
  await network.send("Network.enable");
  network.on("Network.eventSourceMessageReceived", (event) => {
    progress.push(JSON.parse(event.data));
  });
  const events = [];
  page.on("response", (response) => {
    if (response.url().endsWith("/events")) events.push(response.status());
  });
  await page.goto(process.env.BASE_URL);
  await page.getByText("Sign in with Keycloak").click();
  await page.locator("#username").fill("alice");
  await page.locator("#password").fill(process.env.ALICE_PASSWORD);
  await page.locator("#kc-login").click();
  const analyze = page.getByRole("button", { name: "Analyze" });
  await page.getByRole("button", { name: /monthly net revenue/i }).click();
  await analyze.click();
  await expect(page.getByText("PLANNING", { exact: true })).toBeVisible();
  await expect(
    page.getByRole("img", { name: /Monthly net revenue/ }).locator("svg"),
  ).toBeVisible({ timeout: 15000 });
  expect(events).toContain(200);
  expect(
    progress
      .filter((event) => event.details.preview)
      .map((event) => event.received),
  ).toEqual([2, 4, 6]);
  expect(progress.at(-1).stage).toBe("COMPLETED");
  expect(
    progress.every(
      (event, index) => !index || event.sequence > progress[index - 1].sequence,
    ),
  ).toBe(true);
  await page.getByRole("button", { name: "Table" }).click();
  await expect(page.locator("tbody tr")).toHaveCount(6);
  await expect(page.getByText("₹240.50", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Sources" }).click();
  await expect(page.getByText(/Definition v1 · F003/)).toBeVisible();
  await page.getByRole("button", { name: "SQL" }).click();
  await expect(page.locator("pre")).toContainText("LIMIT ?");
  await page.reload();
  await expect(page.getByText("COMPLETED", { exact: true })).toBeVisible();
  await page
    .getByRole("textbox", { name: "Question" })
    .fill(
      "Which five categories had the highest return rate in Maharashtra for the last six completed months?",
    );
  await analyze.click();
  await expect(page.getByText("PLANNING", { exact: true })).toBeVisible();
  await page.reload();
  await expect(
    page.getByRole("img", { name: /Category return/ }).locator("svg"),
  ).toBeVisible();
  await page
    .getByRole("textbox", { name: "Question" })
    .fill("Cancel this query");
  await analyze.click();
  await page.getByRole("button", { name: "Stop" }).click();
  await expect(page.getByText("CANCELLED", { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.getByText("CANCELLED", { exact: true })).toBeVisible();
  await page
    .getByRole("textbox", { name: "Question" })
    .fill("How do late refunds affect net revenue?");
  await analyze.click();
  await expect(page.getByText("DEFINITION", { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.getByText(/original order month/)).toBeVisible();
  await expect(page.getByText(/Definition v1 · F003/)).toBeVisible();
  await expect(page.getByRole("button", { name: "SQL" })).toHaveCount(0);
  console.log("Browser workspace checks passed");
} finally {
  await browser.close();
}
