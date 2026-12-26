import { FindingsPanel } from "@/features/conversations/evidence/FindingsPanel";
import { ResultTable } from "@/features/conversations/evidence/ResultTable";
import {
  type Answer,
  stops,
} from "@/features/conversations/model/answer.types";

export function AnswerEvidence({
  answer,
  version,
}: {
  answer: Answer;
  version: number;
}) {
  if (answer.type === "DEFINITION" || !answer.investigation)
    return <ResultTable answer={answer} />;
  const { stop, clarification, following, findings } = answer.investigation;
  return (
    <section className="space-y-5">
      <div role="status" className="rounded-lg bg-slate-50 p-4 break-words">
        {clarification && <p className="font-medium">{clarification}</p>}
        {stop.endsWith("_FAILED") ? (
          <>
            Check {following.length + 2} failed. {stops[stop]} The investigation
            is incomplete. Earlier results cannot confirm the failed check.
          </>
        ) : (
          stops[stop]
        )}
      </div>
      {findings && <FindingsPanel version={version} findings={findings} />}
      {[answer, ...following].map((item, index) => (
        <section key={index}>
          <h3 className="font-semibold break-words">
            Check {index + 1} · {item.check?.purpose}
          </h3>
          {item.check?.dependsOn && (
            <p className="text-sm text-slate-600">
              Based on check {item.check.dependsOn}
            </p>
          )}
          <ResultTable version={version} answer={item} check={index + 1} />
        </section>
      ))}
    </section>
  );
}
