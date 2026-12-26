import type { Version } from "@/features/conversations/model/answer.types";

export type Turn = { answer: Version; siblings: number[] };

// Versions are append-only. The most recently saved descendant identifies
// the continuation to restore, even if it extends an older sibling.
export function branch(parents: number[], selected: number) {
  const children = new Map<number, number[]>();
  const descendants = new Set([selected]);
  let leaf = selected;
  parents.forEach((parent, index) => {
    if (!Number.isInteger(parent) || parent < 0 || parent > index)
      throw new Error();
    const version = index + 1;
    const siblings = children.get(parent) ?? [];
    siblings.push(version);
    children.set(parent, siblings);
    if (descendants.has(parent)) {
      descendants.add(version);
      leaf = version;
    }
  });
  const path = [];
  for (let v = leaf; v > 0; v = parents[v - 1]) {
    path.push({ version: v, siblings: children.get(parents[v - 1])! });
  }
  return path.reverse();
}
