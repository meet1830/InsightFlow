import { CitationLink } from "@/features/conversations/evidence/CitationLink";
import type { Findings } from "@/features/conversations/model/answer.types";

export function FindingsPanel({
  findings,
  version,
}: {
  findings: Findings;
  version: number;
}) {
  return (
    <div className="space-y-3 break-words">
      {findings.measured.length > 0 && (
        <section>
          <h3 className="font-semibold">Measured findings</h3>
          <ul className="list-disc space-y-2 pl-5">
            {findings.measured.map(
              ({ label, current, earlier, direction }, index) => (
                <li key={index}>
                  {label}{" "}
                  {earlier ? (
                    <>
                      {direction} from{" "}
                      <CitationLink version={version} cell={earlier} /> to{" "}
                    </>
                  ) : (
                    "was "
                  )}
                  <CitationLink version={version} cell={current} />
                </li>
              ),
            )}
          </ul>
        </section>
      )}
      {findings.hypothesis && (
        <section>
          <h3 className="font-semibold">Hypothesis to test</h3>
          <p>{findings.hypothesis}</p>
        </section>
      )}
      <section>
        <h3 className="font-semibold">Limitations</h3>
        {findings.limitations.map((text) => (
          <p key={text}>{text}</p>
        ))}
      </section>
    </div>
  );
}
