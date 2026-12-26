import { Button } from "@/components/ui/button";
import {
  type Decision,
  type TableResult,
} from "@/features/conversations/model/answer.types";

export function GlossaryDecision({
  answer,
  onDecide,
  latest,
}: {
  latest: boolean;
  answer: TableResult;
  onDecide: (decision: Decision) => void;
}) {
  const offer = answer.proposal;
  if (!offer) return null;
  if (!latest || answer.glossaryDecision)
    return (
      <section className="rounded-lg bg-slate-50 p-4 break-words">
        <h4 className="font-semibold">Rule from this question</h4>
        <p className="whitespace-pre-wrap">
          {offer.term} — {offer.definition}
        </p>
        {answer.glossaryDecision && (
          <p role="status">
            {answer.glossaryDecision === "USE_ONCE"
              ? "Used once. The shared glossary was unchanged."
              : "Saved to the shared glossary."}
          </p>
        )}
      </section>
    );
  return (
    <section className="space-y-3 rounded-lg border border-slate-200 p-4 break-words">
      <h4 className="font-semibold">
        Share this definition with all analysts?
      </h4>
      <p className="whitespace-pre-wrap font-medium">{offer.term}</p>
      {offer.previous && (
        <div>
          <p className="text-sm text-slate-600">Current definition</p>
          <p className="whitespace-pre-wrap">{offer.previous.definition}</p>
        </div>
      )}
      <div>
        <p className="text-sm text-slate-600">
          Proposed definition from your question
        </p>
        <p className="whitespace-pre-wrap">{offer.definition}</p>
      </div>
      <p className="text-sm">
        This answer stays private. Share only reusable rules without sensitive
        details.
      </p>
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => onDecide("USE_ONCE")}>Use once</Button>
        <Button onClick={() => onDecide(offer.previous ? "REPLACE" : "ADD")}>
          {offer.previous ? "Confirm replacement" : "Add to glossary"}
        </Button>
      </div>
    </section>
  );
}
