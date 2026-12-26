import { apiFetch } from "./connectivity";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";

const endpoint = "/api/v1/glossary";
type Entry = {
  id: string;
  term: string;
  definition: string;
  editor: string;
  changedAt: string;
  version: number;
};
type Page = { alias: string; entries: Entry[]; hasNext: boolean };
type Draft = { original?: Entry; term: string; definition: string };
const field = "block w-full rounded-lg border bg-white p-2";
const secondary = "bg-slate-100 text-slate-900 hover:bg-slate-200";

function Wording({ entry }: { entry: Entry }) {
  return (
    <div className="min-w-0 space-y-1 break-words">
      <h3 className="font-semibold">{entry.term}</h3>
      <p className="whitespace-pre-wrap">{entry.definition}</p>
      <p className="text-sm text-slate-600">
        {entry.editor} ·{" "}
        <time dateTime={entry.changedAt}>
          {new Date(entry.changedAt).toLocaleString()}
        </time>
      </p>
    </div>
  );
}

export function Glossary({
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
        const params = new URLSearchParams({
          q: search.q,
          page: String(search.page),
        });
        const response = await apiFetch(endpoint + "?" + params, {
          cache: "no-store",
          signal: AbortSignal.any([
            controller.signal,
            AbortSignal.timeout(8000),
          ]),
        });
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
      const path = entry ? "/" + encodeURIComponent(entry.id) : "";
      const saving = method === "POST" || method === "PUT";
      const response = await apiFetch(
        endpoint +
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

  return (
    <section className="space-y-4 border-t pt-5">
      <h2 className="text-xl font-semibold">Shared glossary</h2>
      <p className="text-sm text-slate-600">
        {results && "You are " + results.alias + ". "}All analysts can read and
        change these definitions.
      </p>
      {error && (
        <p role="alert" className="text-red-700">
          {error}
        </p>
      )}
      {notice && <p role="status">{notice}</p>}
      {draft ? (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (!busy && !stale)
              void change(draft.original ? "PUT" : "POST", draft.original);
          }}
        >
          <fieldset disabled={busy} className="space-y-3">
            <legend className="font-semibold">
              {draft.original ? "Edit term" : "New term"}
            </legend>
            {stale && !latest && (
              <Button
                type="button"
                onClick={() => void change("GET", draft.original)}
              >
                Load latest version
              </Button>
            )}
            {latest && (
              <div className="space-y-3 rounded-lg bg-amber-50 p-4">
                <p>Latest shared version</p>
                <Wording entry={latest} />
                <Button
                  type="button"
                  onClick={() => {
                    setDraft({ ...draft, original: latest });
                    setStale(false);
                    setLatest(undefined);
                    setNotice(
                      "Review your draft before replacing the latest version.",
                    );
                  }}
                >
                  Keep my draft for review
                </Button>
              </div>
            )}
            <label className="block">
              Term
              <input
                className={field}
                required
                maxLength={160}
                value={draft.term}
                onChange={(e) => setDraft({ ...draft, term: e.target.value })}
              />
            </label>
            <label className="block">
              Definition
              <textarea
                className={field}
                required
                rows={5}
                maxLength={4000}
                value={draft.definition}
                onChange={(e) =>
                  setDraft({ ...draft, definition: e.target.value })
                }
              />
            </label>
            <div className="flex gap-2">
              <Button
                type="submit"
                disabled={
                  stale || !draft.term.trim() || !draft.definition.trim()
                }
              >
                {draft.original ? "Save changes" : "Create term"}
              </Button>
              <Button
                type="button"
                className={secondary}
                onClick={() => {
                  begin();
                  browse(search.q, search.page);
                }}
              >
                Cancel
              </Button>
            </div>
          </fieldset>
        </form>
      ) : (
        <>
          <form
            className="flex flex-wrap gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              browse(query);
            }}
          >
            <input
              className={field + " min-w-0 flex-1"}
              aria-label="Search glossary"
              placeholder="Search terms and definitions"
              maxLength={4000}
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
            <Button disabled={busy} type="submit">
              Search
            </Button>
            <Button
              disabled={busy || !results}
              type="button"
              onClick={() => begin({ term: "", definition: "" })}
            >
              Add term
            </Button>
          </form>
          {!results && !error && <p>Loading glossary…</p>}
          {results && (
            <>
              {!results.entries.length && <p>No terms found.</p>}
              <ul className="divide-y rounded-xl bg-white px-4">
                {results.entries.map((entry) => (
                  <li key={entry.id} className="space-y-3 py-4">
                    <Wording entry={entry} />
                    <div className="flex gap-2">
                      <Button
                        disabled={busy}
                        className={secondary}
                        aria-label={"Edit " + entry.term}
                        onClick={() => begin({ ...entry, original: entry })}
                      >
                        Edit
                      </Button>
                      <Button
                        disabled={busy}
                        className="bg-red-700 hover:bg-red-800"
                        aria-label={"Delete " + entry.term}
                        onClick={() => void change("DELETE", entry)}
                      >
                        Delete
                      </Button>
                    </div>
                  </li>
                ))}
              </ul>
              {(search.page > 0 || results.hasNext) && (
                <div className="flex items-center gap-3">
                  <Button
                    disabled={busy || !search.page}
                    onClick={() => browse(search.q, search.page - 1)}
                  >
                    Previous
                  </Button>
                  Page {search.page + 1}
                  <Button
                    disabled={busy || !results.hasNext}
                    onClick={() => browse(search.q, search.page + 1)}
                  >
                    Next
                  </Button>
                </div>
              )}
            </>
          )}
        </>
      )}
    </section>
  );
}
