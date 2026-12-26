import { branch } from "@/features/conversations/model/conversationTree";
import { expect, it } from "vitest";

it("restores the newest continuation even when it extends an older revision", () => {
  const parents = [0, 1, 1, 3, 0, 2, 6, 5];
  expect(branch(parents, 1).map((turn) => turn.version)).toEqual([1, 2, 6, 7]);
  expect(branch(parents, 3).map((turn) => turn.version)).toEqual([1, 3, 4]);
  expect(branch(parents, 8)).toEqual([
    { version: 5, siblings: [1, 5] },
    { version: 8, siblings: [8] },
  ]);
});

it("rejects a cyclic parent reference before walking the path", () => {
  expect(() => branch([0, 2], 2)).toThrow();
});
