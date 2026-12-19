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
  const reply = page.getByRole("button", { name: "Reply" });
  const question = page.getByRole("textbox", { name: "Question" });
  await question.fill("Compare that with the same period last year.");
  await reply.click();
  await expect(page.getByText("Metric · inherited")).toBeVisible();
  await expect(page.locator("svg").getByText("Previous year")).toBeVisible();
  await page.getByRole("button", { name: "Table" }).click();
  await expect(page.locator("tbody tr")).toHaveCount(12);
  const amounts = [
    600, 500, 300, 200, 300, 240.5, 300, 350, 400, 450, 500, 550,
  ];
  for (const [i, amount] of amounts.entries()) {
    const row = page.locator("tbody tr").nth(i);
    await expect(row).toContainText(
      (i < 6 ? "2026" : "2025") + "-" + String(6 + (i % 6)).padStart(2, "0"),
    );
    await expect(row).toContainText("₹" + amount.toFixed(2));
  }
  await page.reload();
  await expect(page.locator("summary")).toHaveCount(1);
  await expect(page.getByText("Metric · inherited")).toBeVisible();
  await page
    .getByRole("textbox", { name: "Question" })
    .fill(
      "Which five categories had the highest return rate in Maharashtra for the last six completed months?",
    );
  await reply.click();
  await expect(page.getByText("PLANNING", { exact: true })).toBeVisible();
  await page.reload();
  await expect(
    page.getByRole("img", { name: /Category return/ }).locator("svg"),
  ).toBeVisible();
  await page
    .getByRole("textbox", { name: "Question" })
    .fill("Cancel this query");
  await reply.click();
  await page.getByRole("button", { name: "Stop" }).click();
  await expect(page.getByText("CANCELLED", { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.getByText("CANCELLED", { exact: true })).toBeVisible();
  await page
    .getByRole("textbox", { name: "Question" })
    .fill("How do late refunds affect net revenue?");
  await reply.click();
  await expect(page.getByText("DEFINITION", { exact: true })).toBeVisible();
  await page.reload();
  await expect(page.getByText(/original order month/)).toBeVisible();
  await expect(page.getByText(/Definition v1 · F003/)).toBeVisible();
  await expect(page.getByRole("button", { name: "SQL" })).toHaveCount(0);
  const original = page.url();
  await page.getByText("+ New conversation").click();
  await question.fill("Compare that with the same period last year.");
  await analyze.click();
  await expect(page.getByText("CLARIFICATION", { exact: true })).toBeVisible();
  await question.fill("Top five categories by return rate");
  await reply.click();
  await expect(
    page.getByText("Which calendar period should I use?"),
  ).toBeVisible();
  await page.reload();
  await question.fill("June 2026");
  await reply.click();
  await expect(page.getByText("Top categories · inherited")).toBeVisible();
  await expect(page.getByText("COMPLETED", { exact: true })).toBeVisible();
  await page.goto(original);
  await question.fill("Karnataka instead");
  await reply.click();
  await expect(page.getByText("Shipping state · requested")).toBeVisible();
  await expect(page.getByText("Karnataka", { exact: true })).toBeVisible();
  await expect(
    page.getByText("Category unit return rate", { exact: true }).first(),
  ).toBeVisible();
  await expect(
    page.getByText("2026-06-01 through 2026-11-30", { exact: true }),
  ).toBeVisible();
  console.log("Browser workspace checks passed");
} finally {
  await browser.close();
}
