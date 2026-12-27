import { open, answer } from "@/app/testing/conversationFixtures";
import { WelcomeScreen } from "@/app/layout/WelcomeScreen";
import { starters } from "@/features/exploration/portfolio";
import "@testing-library/jest-dom/vitest";
import { cleanup, fireEvent, screen, render } from "@testing-library/react";
import { beforeEach, afterEach, expect, it, vi } from "vitest";

const dialog = HTMLDialogElement.prototype;
const { showModal, close } = dialog;
beforeEach(() => {
  dialog.showModal = function () {
    this.open = true;
  };
  dialog.close = function () {
    this.open = false;
    this.dispatchEvent(new Event("close"));
  };
});
afterEach(() => {
  dialog.showModal = showModal;
  dialog.close = close;
  cleanup();
  vi.unstubAllGlobals();
  history.replaceState(null, "", "/");
});

it("offers public examples to guests without loading metadata", () => {
  const fetch = vi.fn();
  vi.stubGlobal("fetch", fetch);
  render(
    <WelcomeScreen>
      <p>Sign in</p>
    </WelcomeScreen>,
  );
  fireEvent.click(screen.getByText("Returns"));
  expect(screen.getByText(/Settlement dates are unavailable/)).toBeVisible();
  expect(screen.getByText(/Sign in as an analyst/)).toBeVisible();
  expect(fetch).not.toHaveBeenCalled();
});

it("keeps the draft while browsing foreign keys and handles discovery failure", async () => {
  const { fetch } = open();
  const input = screen.getByLabelText("Ask a question");
  fireEvent.change(input, { target: { value: "My draft" } });
  fetch.mockResolvedValueOnce(
    Response.json([
      {
        name: { schema: "public", table: "returns" },
        columns: [
          { name: "item_id", type: "integer", description: "<b>untrusted</b>" },
        ],
        keys: [],
        foreignKeys: [
          {
            target: { schema: "public", table: "order_items" },
            columns: [{ source: "item_id", target: "id" }],
          },
        ],
      },
      {
        name: { schema: "public", table: "order_items" },
        columns: [{ name: "unit_price", type: "numeric" }],
        keys: [],
        foreignKeys: [],
      },
    ]),
  );
  fireEvent.click(screen.getByText("Returns"));
  expect(await screen.findByText("<b>untrusted</b>")).toBeVisible();
  fireEvent.click(screen.getByText("→ order_items.id"));
  expect(screen.getByText("unit_price")).toBeVisible();
  fireEvent.click(screen.getByLabelText("Close data explorer"));
  expect(input).toHaveValue("My draft");
  fetch.mockResolvedValueOnce(new Response(null, { status: 503 }));
  fireEvent.click(screen.getByText("Explore data"));
  expect(await screen.findByText(/Columns unavailable/)).toBeVisible();
  fireEvent.click(screen.getByLabelText("Close data explorer"));
  expect(input).toBeEnabled();
  expect(input).toHaveValue("My draft");
});

it("starts and continues a real conversation only on explicit submit", async () => {
  const { fetch } = open();
  for (const starter of starters) {
    fireEvent.click(screen.getByText(starter.title));
    expect(screen.getByLabelText("Ask a question")).toHaveValue(
      starter.question,
    );
  }
  expect(fetch).not.toHaveBeenCalled();
  const starter = starters[3];
  fetch.mockResolvedValueOnce(
    Response.json({ ...answer, question: starter.question }),
  );
  fireEvent.click(screen.getByRole("button", { name: "Ask" }));
  fireEvent.click(await screen.findByText(starter.follow));
  expect(screen.getByLabelText("Reply to this answer")).toHaveValue(
    starter.follow,
  );
  expect(fetch).toHaveBeenCalledTimes(1);
});
