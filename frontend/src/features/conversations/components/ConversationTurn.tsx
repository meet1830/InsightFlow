import styles from "@/features/conversations/ConversationWorkspace.module.css";
import { versionPath } from "@/features/conversations/api/conversationApi";
import { InvestigationProgress } from "@/features/conversations/components/InvestigationProgress";
import { QuestionEditor } from "@/features/conversations/components/QuestionEditor";
import { VersionSelector } from "@/features/conversations/components/VersionSelector";
import { AnswerEvidence } from "@/features/conversations/evidence/AnswerEvidence";
import { GlossaryDecision } from "@/features/conversations/evidence/GlossaryDecision";
import type { ConversationState } from "@/features/conversations/hooks/useConversation";
import type { Turn } from "@/features/conversations/model/conversationTree";
import { Pencil, RotateCcw } from "lucide-react";
import type { ReactNode } from "react";

export function ConversationTurn({
  turn,
  state,
  children,
}: {
  turn: Turn;
  state: ConversationState;
  children: ReactNode;
}) {
  const { answer: view, siblings } = turn;
  const {
    editing,
    busy,
    pending,
    setQuestion,
    question,
    beginEdit,
    cancelEdit,
    revision,
    refreshHistory,
    open,
    cancelInvestigation,
    head,
    decide,
    submit,
  } = state;
  const path = versionPath(view);
  const running = view.type === "UNCONFIRMED" && view.progress;
  return (
    <article
      data-version={view.version}
      className={`${styles.turn} min-w-0 space-y-5`}
    >
      {editing === view.version ? (
        <QuestionEditor
          value={question}
          pending={pending}
          onChange={setQuestion}
          onSave={() => submit(view)}
          onCancel={() => cancelEdit(view)}
        />
      ) : (
        <div className={styles.questionBubble}>
          <h3 className="font-medium whitespace-pre-wrap break-words">
            {view.question}
          </h3>
          <div className="flex flex-wrap items-center justify-end gap-3 text-sm text-slate-600">
            <VersionSelector
              siblings={siblings}
              version={view.version}
              disabled={pending || busy || !!editing}
              onSelect={(version) => open(view.id, version)}
            />
            {!busy && (
              <button
                disabled={pending || !!editing}
                title="Edit question"
                className="icon-action"
                onClick={() => beginEdit(view)}
              >
                <Pencil size={14} />
                <span className="sr-only">Edit</span>
              </button>
            )}
          </div>
        </div>
      )}
      {view.changes && view.changes.length > 0 && (
        <section className="rounded-lg bg-slate-50 p-3 text-sm break-words">
          <h4 className="font-semibold">What changed</h4>
          <ul>
            {view.changes.map((item, i) => (
              <li key={i}>{item}</li>
            ))}
          </ul>
        </section>
      )}
      {view.type === "EXPLANATION" && (
        <section className="space-y-2 break-words">
          <h4 className="font-semibold">Explanation of the saved answer</h4>
          <p className="whitespace-pre-wrap">{view.detail}</p>
        </section>
      )}
      {view.type === "FAILED" && (
        <p role="alert" className="text-red-700">
          {view.detail}
        </p>
      )}
      {view.type === "CLARIFICATION" && (
        <p role="status" className="break-words">
          {view.clarification}
        </p>
      )}
      {running && (
        <InvestigationProgress
          key={path + "-" + revision}
          initial={running}
          path={path}
          onRefresh={() => {
            refreshHistory();
            open(view.id, view.version);
          }}
          onCancel={() => cancelInvestigation(view)}
        />
      )}
      {view.type === "UNCONFIRMED" && !running && (
        <p role="status">
          Outcome unconfirmed. This request may still be running. Reopen to
          check for a result.
        </p>
      )}
      {view.type === "TABLE" && (
        <GlossaryDecision
          latest={view.version === head}
          answer={view}
          onDecide={(decision) => decide(view, decision)}
        />
      )}
      {(view.type === "TABLE" || view.type === "DEFINITION") && (
        <AnswerEvidence version={view.version} answer={view} />
      )}
      <div className="flex flex-wrap gap-2">
        {!busy && (
          <button
            title="Retry"
            className="icon-action"
            disabled={pending || !!editing}
            onClick={() => submit(view, "retry")}
          >
            <RotateCcw size={16} />
            <span className="sr-only">Retry</span>
          </button>
        )}
        {children}
      </div>
    </article>
  );
}
