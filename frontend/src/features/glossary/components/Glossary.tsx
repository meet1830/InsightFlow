import { Button } from "@/components/ui/button";
import { TermWording } from "@/features/glossary/components/TermWording";
import { useGlossary } from "@/features/glossary/hooks/useGlossary";
import { TermEditor } from "./TermEditor";
import { FIELD, SECONDARY } from "./formStyles";

export function Glossary({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const {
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
  } = useGlossary({ csrfToken, onExpired });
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
        <TermEditor
          draft={draft}
          latest={latest}
          busy={busy}
          stale={stale}
          onChange={setDraft}
          onSave={() =>
            void change(draft.original ? "PUT" : "POST", draft.original)
          }
          onCompare={() => void change("GET", draft.original)}
          onKeepDraft={keepDraft}
          onCancel={() => {
            begin();
            browse(search.q, search.page);
          }}
        />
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
              className={FIELD + " min-w-0 flex-1"}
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
                    <TermWording entry={entry} />
                    <div className="flex gap-2">
                      <Button
                        disabled={busy}
                        className={SECONDARY}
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
