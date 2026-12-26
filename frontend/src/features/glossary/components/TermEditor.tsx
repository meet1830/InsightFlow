import { Button } from "@/components/ui/button";
import type { Draft, Entry } from "@/features/glossary/glossary.types";
import { TermWording } from "./TermWording";
import { FIELD, SECONDARY } from "./formStyles";

type Props = {
  draft: Draft;
  busy: boolean;
  stale: boolean;
  latest?: Entry;
  onChange: (draft: Draft) => void;
  onSave: () => void;
  onCompare: () => void;
  onKeepDraft: () => void;
  onCancel: () => void;
};

export function TermEditor({
  draft,
  busy,
  stale,
  latest,
  onChange,
  onSave,
  onCompare,
  onKeepDraft,
  onCancel,
}: Props) {
  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        if (!busy && !stale) onSave();
      }}
    >
      <fieldset disabled={busy} className="space-y-3">
        <legend className="font-semibold">
          {draft.original ? "Edit term" : "New term"}
        </legend>
        {stale && !latest && (
          <Button type="button" onClick={onCompare}>
            Load latest version
          </Button>
        )}
        {latest && (
          <div className="space-y-3 rounded-lg bg-amber-50 p-4">
            <p>Latest shared version</p>
            <TermWording entry={latest} />
            <Button type="button" onClick={onKeepDraft}>
              Keep my draft for review
            </Button>
          </div>
        )}
        <label className="block">
          Term
          <input
            className={FIELD}
            required
            maxLength={160}
            value={draft.term}
            onChange={(e) => onChange({ ...draft, term: e.target.value })}
          />
        </label>
        <label className="block">
          Definition
          <textarea
            className={FIELD}
            required
            rows={5}
            maxLength={4000}
            value={draft.definition}
            onChange={(e) => onChange({ ...draft, definition: e.target.value })}
          />
        </label>
        <div className="flex gap-2">
          <Button
            type="submit"
            disabled={stale || !draft.term.trim() || !draft.definition.trim()}
          >
            {draft.original ? "Save changes" : "Create term"}
          </Button>
          <Button type="button" className={SECONDARY} onClick={onCancel}>
            Cancel
          </Button>
        </div>
      </fieldset>
    </form>
  );
}
