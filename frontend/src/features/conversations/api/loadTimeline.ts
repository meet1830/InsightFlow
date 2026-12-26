import type { Version } from "@/features/conversations/model/answer.types";
import { validVersion } from "@/features/conversations/model/answerValidation";
import {
  type Turn,
  branch,
} from "@/features/conversations/model/conversationTree";
import { apiFetch } from "@/lib/http/apiFetch";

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
