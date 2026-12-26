import {
  historyLabels,
  type Summary,
} from "@/features/conversations/history/history.types";
import { apiFetch } from "@/lib/http/apiFetch";
import { QUESTIONS_URL } from "./conversationApi";

export async function loadHistory(
  query: string,
  cursor: string | null,
  signal: AbortSignal,
) {
  const params = new URLSearchParams();
  if (query) params.set("q", query);
  if (cursor) params.set("cursor", cursor);
  const suffix = params.size ? "?" + params : "";
  const response = await apiFetch(QUESTIONS_URL + suffix, {
    cache: "no-store",
    signal,
  });
  if (!response.ok) throw response;
  const page = await response.json();
  if (
    !Array.isArray(page.items) ||
    !page.items.every(
      (item: Summary) =>
        typeof item?.id === "string" &&
        (query === "" ||
          (Number.isSafeInteger(item.matchVersion) &&
            Number(item.matchVersion) > 0)) &&
        typeof item.question === "string" &&
        Object.hasOwn(historyLabels, item.type) &&
        (item.savedAt == null || typeof item.savedAt === "string"),
    ) ||
    (page.nextCursor != null && typeof page.nextCursor !== "string")
  )
    throw new Error();
  return page as { items: Summary[]; nextCursor?: string };
}
