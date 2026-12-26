import { answer, ask, open } from "@/app/testing/conversationFixtures";
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, screen } from "@testing-library/react";
import { afterEach, expect, it, vi } from "vitest";

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});
it.each([
  ["Use once", "USE_ONCE", false],
  ["Add to glossary", "ADD", false],
  ["Confirm replacement", "REPLACE", true],
] as const)(
  "reviews the evidence and submits only the version and decision for %s",
  async (label, decision, replace) => {
    const { fetch } = open();
    const result = {
      ...answer,
      clarificationPoints: ["Consider shipment time instead."],
      proposal: {
        term: "Latest",
        definition: "Placement time",
        previous: replace ? { definition: "Payment time" } : null,
      },
    };
    fetch
      .mockResolvedValueOnce(Response.json(result))
      .mockResolvedValueOnce(
        Response.json({ ...result, glossaryDecision: decision }),
      );
    ask();
    expect(
      await screen.findByText("Consider shipment time instead."),
    ).toBeVisible();
    expect(screen.getByText("<b>India time</b>")).toBeVisible();
    if (replace) expect(screen.getByText("Payment time")).toBeVisible();
    fireEvent.click(screen.getByRole("button", { name: label }));
    expect(
      await screen.findByText(
        decision === "USE_ONCE"
          ? "Used once. The shared glossary was unchanged."
          : "Saved to the shared glossary.",
      ),
    ).toBeVisible();
    expect(fetch).toHaveBeenLastCalledWith(
      "/api/v1/questions/saved/glossary",
      expect.objectContaining({
        method: "POST",
        body: JSON.stringify({ expectedVersion: 1, decision }),
      }),
    );
    expect(screen.queryByRole("button", { name: label })).toBeNull();
    expect(screen.getByRole("table")).toBeVisible();
  },
);

it("keeps the result visible on a conflict and hides actions on an old version", async () => {
  const { fetch } = open();
  const result = {
    ...answer,
    proposal: { term: "Latest", definition: "Placement time" },
  };
  fetch
    .mockResolvedValueOnce(Response.json(result))
    .mockResolvedValueOnce(
      Response.json({ detail: "Review the new wording." }, { status: 409 }),
    )
    .mockResolvedValueOnce(Response.json({ ...result, latestVersion: 2 }));
  ask();
  fireEvent.click(
    await screen.findByRole("button", { name: "Add to glossary" }),
  );
  expect(await screen.findByRole("alert")).toHaveTextContent(
    "Review the new wording.",
  );
  expect(screen.getByRole("table")).toBeVisible();
  ask();
  expect(await screen.findByText("Latest — Placement time")).toBeVisible();
  expect(screen.queryByRole("button", { name: "Add to glossary" })).toBeNull();
});
