import assert from "node:assert/strict";
import { readFileSync, appendFileSync } from "node:fs";
import { getDocument, OPS } from "pdfjs-dist/legacy/build/pdf.mjs";
import type { Page } from "playwright";
import { api, sleep } from "./common.ts";

async function verifyPdf(path: string, question: string, large: boolean) {
  const loading = getDocument({
    data: new Uint8Array(readFileSync(path)),
    useSystemFonts: true,
  });
  const pdf = await loading.promise;
  try {
    const text = async (n: number) =>
      (await (await pdf.getPage(n)).getTextContent()).items
        .map((item) => ("str" in item ? item.str : ""))
        .join(" ");
    const first = await text(1);
    assert.ok(first.includes(question));
    if (!large) {
      let chart = false;
      for (let n = 1; n <= pdf.numPages; n++) {
        const operators = await (await pdf.getPage(n)).getOperatorList();
        if (operators.fnArray.includes(OPS.paintImageXObject)) chart = true;
      }
      assert.ok(chart, "Missing chart image in selected response");
    }
    assert.ok(
      (await text(pdf.numPages)).includes(large ? "Area10000" : "East") ||
        (!large && first.includes("East")),
    );
  } finally {
    await loading.destroy();
  }
}

export async function workspace(
  page: Page,
  user: number,
  out: string,
  start: number,
  warmup: number,
  measure: number,
  stress: boolean,
) {
  let reads = 0,
    writes = 0;
  page.on("request", (req) => {
    if (req.url().includes(api)) {
      if (req.method() !== "GET") writes++;
      else if (req.url().includes(api + "/")) reads++;
    }
  });
  await page.addInitScript(() => {
    (window as any).stalls = [];
    new PerformanceObserver((list) =>
      (window as any).stalls.push(...list.getEntries().map((e) => e.duration)),
    ).observe({ type: "longtask", buffered: true });
  });
  const from = start + warmup * 1000;
  const end = from + measure * 1000;
  const record = (op: string, t: number, value = Date.now() - t) => {
    if (t >= from && t < end)
      appendFileSync(
        out + "/browser.csv",
        [op, value, false, Date.now()].join(",") + "\n",
      );
  };
  let iteration = 0;
  while (Date.now() < end) {
    const n = stress ? 3 : 1 + (iteration++ % 2);
    const depth = [0, 5, 50, 1][n];
    const question = "load" + user + " sample " + n + " turn " + depth;
    await page.goto("/");
    const search = page.getByLabel("Search conversations");
    await search.waitFor();
    const t = Date.now();
    await search.fill(question);
    const button = page.getByRole("button", { name: question, exact: true });
    await button.waitFor();
    record("search", t);
    reads = 0;
    const open = Date.now();
    await button.click();
    await page
      .getByRole("table")
      .nth(depth - 1)
      .waitFor();
    await page.getByLabel("Reply to this answer").waitFor();
    record("open-" + depth, open);
    record("reads-" + depth, open, reads);
    await page.getByRole("button", { name: "Download PDF" }).last().click();
    const download = page.waitForEvent("download", { timeout: 90000 });
    const save = Date.now();
    await page.getByRole("button", { name: "Save PDF" }).click();
    const file = await download;
    const path = await file.path();
    record(stress ? "pdf-10000" : "pdf-chart", save);
    record(
      "max-stall",
      open,
      await page.evaluate(() => Math.max(0, ...(window as any).stalls)),
    );
    assert.equal(writes, 0);
    await verifyPdf(path, question, stress);
    await file.delete();
    await sleep(2000);
  }
}
