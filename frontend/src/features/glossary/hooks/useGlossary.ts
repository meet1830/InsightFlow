import {
  requestTerm,
  searchGlossary,
} from "@/features/glossary/api/glossaryApi";
import {
  type Draft,
  type Entry,
  type Page,
} from "@/features/glossary/glossary.types";
import { useEffect, useState } from "react";

export function useGlossary({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const [query, setQuery] = useState("");
  const [search, setSearch] = useState({ q: "", page: 0 });
  const [results, setResults] = useState<Page>();
  const [draft, setDraft] = useState<Draft>();
  const [latest, setLatest] = useState<Entry>();
  const [stale, setStale] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  useEffect(() => {
    const controller = new AbortController();
    async function load() {
      try {
        const response = await searchGlossary(search, controller.signal);
        if (controller.signal.aborted) return;
        if (response.status === 401 || response.status === 403)
          return onExpired();
        if (!response.ok) throw new Error();
        const data = await response.json();
        if (!Array.isArray(data.entries)) throw new Error();
        if (!controller.signal.aborted) setResults(data);
      } catch {
        if (!controller.signal.aborted)
          setError("Could not load the glossary. Search again to retry.");
      }
    }
    void load();
    return () => controller.abort();
  }, [search, onExpired]);

  function browse(q: string, page = 0) {
    setResults(undefined);
    setError("");
    setNotice("");
    setSearch({ q, page });
  }

  function begin(next?: Draft) {
    setDraft(next);
    setLatest(undefined);
    setStale(false);
    setError("");
    setNotice("");
  }

  async function change(
    method: "POST" | "PUT" | "DELETE" | "GET",
    entry?: Entry,
  ) {
    if (
      method === "DELETE" &&
      !window.confirm(
        "Delete “" + entry?.term + "” for everyone? This cannot be undone.",
      )
    )
      return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const response = await requestTerm(method, csrfToken, entry, draft);
      if (response.status === 401 || response.status === 403)
        return onExpired();
      if (response.status === 404) {
        setStale(false);
        setLatest(undefined);
        if (draft) setDraft({ term: draft.term, definition: draft.definition });
        setError(
          draft
            ? "This term was deleted. You can create a new term from your draft."
            : "This term was already deleted. Search again to refresh.",
        );
        return;
      }
      if (response.status === 409) {
        const problem = await response.json();
        if (problem.errorCode === "DUPLICATE")
          setError("That term already exists. Choose a different name.");
        else if (draft) {
          setStale(true);
          setLatest(undefined);
          setError(
            "This term changed. Compare the latest version before saving.",
          );
        } else
          setError(
            "This term changed. Search again and review it before deleting.",
          );
        return;
      }
      if (!response.ok) throw new Error();
      if (method === "GET") {
        setLatest(await response.json());
        return;
      }
      begin();
      setQuery("");
      browse("");
      setNotice(method === "DELETE" ? "Term deleted." : "Term saved.");
    } catch {
      setError(
        method === "GET"
          ? "Could not load the latest version. Try again."
          : "Could not confirm the change. Check the glossary before retrying.",
      );
    } finally {
      setBusy(false);
    }
  }

  function keepDraft() {
    if (!draft || !latest) return;
    setDraft({ ...draft, original: latest });
    setStale(false);
    setLatest(undefined);
    setNotice("Review your draft before replacing the latest version.");
  }
  return {
    query,
    setQuery,
    search,
    results,
    draft,
    setDraft,
    latest,
    keepDraft,
    stale,

    busy,
    error,
    notice,

    browse,
    begin,
    change,
  };
}
