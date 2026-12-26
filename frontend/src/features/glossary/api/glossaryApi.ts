import { type Draft, type Entry } from "@/features/glossary/glossary.types";
import { apiFetch } from "@/lib/http/apiFetch";

const GLOSSARY_URL = "/api/v1/glossary";
export function searchGlossary(
  search: { q: string; page: number },
  signal: AbortSignal,
) {
  const params = new URLSearchParams({
    q: search.q,
    page: String(search.page),
  });
  return apiFetch(GLOSSARY_URL + "?" + params, {
    cache: "no-store",
    signal: AbortSignal.any([signal, AbortSignal.timeout(8000)]),
  });
}

export function requestTerm(
  method: "POST" | "PUT" | "DELETE" | "GET",
  csrfToken: string,
  entry?: Entry,
  draft?: Draft,
) {
  const path = entry ? "/" + encodeURIComponent(entry.id) : "";
  const saving = method === "POST" || method === "PUT";
  return apiFetch(
    GLOSSARY_URL +
      path +
      (method === "DELETE" ? "?version=" + entry?.version : ""),
    {
      method,
      cache: "no-store",
      signal: AbortSignal.timeout(8000),
      headers: {
        "X-CSRF-TOKEN": csrfToken,
        ...(saving ? { "Content-Type": "application/json" } : {}),
      },
      body: saving
        ? JSON.stringify({
            term: draft?.term,
            definition: draft?.definition,
            version: entry?.version,
          })
        : undefined,
    },
  );
}
