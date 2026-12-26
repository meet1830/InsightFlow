import { apiFetch } from "./connectivity";
import { validVersion, type Version } from "./savedAnswer";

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

export async function loadTimeline(
  base: string,
  selected: Version,
  previous: Turn[],
  signal: AbortSignal,
): Promise<Turn[]> {
  async function read(path: string) {
    const response = await apiFetch(base + path, { cache: "no-store", signal });
    if (!response.ok) throw response;
    return response.json();
  }
  const parents = selected.latestVersion === 1 ? [0] : await read("/branches");
  if (!Array.isArray(parents) || parents.length < selected.latestVersion)
    throw new Error();
  const saved = new Map(
    previous
      .filter(
        (t) =>
          t.answer.id === selected.id &&
          t.answer.type !== "UNCONFIRMED" &&
          !(t.answer.type === "TABLE" && t.answer.proposal),
      )
      .map((t) => [t.answer.version, t.answer]),
  );
  saved.set(selected.version, selected);
  const turns: Turn[] = [];
  for (const { version, siblings } of branch(
    parents.slice(0, selected.latestVersion),
    selected.version,
  )) {
    const answer = saved.get(version) ?? (await read("?version=" + version));
    if (
      !validVersion(answer) ||
      answer.version !== version ||
      answer.id !== selected.id
    )
      throw new Error();
    turns.push({ answer, siblings });
  }
  return turns;
}
