import type { Entry } from "@/features/glossary/glossary.types";

export function TermWording({ entry }: { entry: Entry }) {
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
