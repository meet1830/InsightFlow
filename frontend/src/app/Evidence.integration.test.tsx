import { answer, ask, open } from "@/app/testing/conversationFixtures";
import "@testing-library/jest-dom/vitest";
import { cleanup, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
it("shows dependent evidence and asks before expanding scope", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare sales" },
      investigation: {
        stop: "CLARIFICATION",
        clarification: "Include other states?",
        following: [
          { ...answer, check: { purpose: "Compare refunds", dependsOn: 1 } },
        ],
      },
    }),
  );
  ask();
  expect(await screen.findByText("Include other states?")).toBeVisible();
  expect(screen.getByText("Check 1 · Compare sales")).toBeVisible();
  expect(screen.getByText("Check 2 · Compare refunds")).toBeVisible();
  expect(screen.getByText("Based on check 1")).toBeVisible();
  expect(screen.getAllByRole("table")).toHaveLength(2);
  expect(fetch).toHaveBeenCalledTimes(1);
});

it("links exact findings to saved cells and separates hypotheses from limits", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare sales" },
      investigation: {
        stop: "INSUFFICIENT",
        following: [
          { ...answer, check: { purpose: "Check volume", dependsOn: 1 } },
        ],
        findings: {
          measured: [
            {
              label: "value",
              current: {
                check: 2,
                row: 1,
                column: 1,
                value: "9007199254740993.01",
              },
            },
          ],
          hypothesis: "Could timing differences affect the comparison?",
          limitations: ["Marketing attribution is missing."],
        },
      },
    }),
  );
  ask();
  const link = await screen.findByRole("link", {
    name: /9007199254740993.01 · Check 2/,
  });
  expect(document.querySelector(link.getAttribute("href")!)).toHaveTextContent(
    "9007199254740993.01",
  );
  expect(screen.getByText("Hypothesis to test")).toBeVisible();
  expect(screen.getByText("Marketing attribution is missing.")).toBeVisible();
  expect(fetch).toHaveBeenCalledTimes(1);
});

it("shows the failed check separately from prior evidence", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare sales" },
      investigation: { stop: "VALIDATION_FAILED", following: [] },
    }),
  );
  ask();
  expect(await screen.findByText(/Check 2 failed.*incomplete/)).toBeVisible();
  expect(screen.getByRole("table")).toBeVisible();
});

it("links both dates of a comparison to different rows of the same measure", async () => {
  const { fetch } = open();
  const earlier = {
    check: 1,
    row: 1,
    column: 2,
    value: "550",
    period: "2025-11-01",
  };
  const current = { ...earlier, row: 2, value: "481", period: "2026-11-01" };
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare captures" },
      columns: [
        { label: "month", postgresType: "date" },
        { label: "captures", postgresType: "numeric" },
      ],
      rows: [
        [earlier.period, earlier.value],
        [current.period, current.value],
      ],
      investigation: {
        stop: "FINISH",
        following: [],
        findings: {
          measured: [
            { label: "captures", earlier, current, direction: "fell" },
          ],
          limitations: ["Attribution unavailable."],
        },
      },
    }),
  );
  ask();
  expect(await screen.findByText(/captures fell from/)).toBeVisible();
  for (const cell of [earlier, current]) {
    const link = screen.getByRole("link", { name: new RegExp(cell.period) });
    expect(link).toHaveAttribute("href", `#cell-1-1-${cell.row}-2`);
    expect(
      document.querySelector(link.getAttribute("href")!),
    ).toHaveTextContent(cell.value);
  }
});

it("distinguishes an invalid model review from missing evidence", async () => {
  const { fetch } = open();
  fetch.mockResolvedValueOnce(
    Response.json({
      ...answer,
      check: { purpose: "Compare orders" },
      investigation: { stop: "REVIEW_FAILED", following: [] },
    }),
  );
  ask();
  expect(await screen.findByText(/invalid review/)).toBeVisible();
  expect(screen.getByRole("table")).toBeVisible();
  expect(screen.queryByText(/Insufficient evidence/)).not.toBeInTheDocument();
});
