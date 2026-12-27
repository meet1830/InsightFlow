import { useRef } from "react";
import { AppShell } from "@/app/layout/AppShell";
import { WelcomeScreen } from "@/app/layout/WelcomeScreen";
import { Explore, FollowUp } from "@/features/exploration/Explore";
import { Button } from "@/components/ui/button";
import type { Session } from "@/features/account/session.types";
import { ConversationTurn } from "@/features/conversations/components/ConversationTurn";
import { QuestionComposer } from "@/features/conversations/components/QuestionComposer";
import styles from "@/features/conversations/ConversationWorkspace.module.css";
import { ConversationHistory } from "@/features/conversations/history/ConversationHistory";
import { useConversation } from "@/features/conversations/hooks/useConversation";
import { ReportDownload } from "@/features/reports/components/ReportDownload";
import { ArrowDown } from "lucide-react";

export function ConversationWorkspace({
  session,
  health,
  csrfToken,
  onExpired,
}: {
  session?: Session;
  health?: React.ReactNode;
  csrfToken: string;
  onExpired: () => void;
}) {
  const state = useConversation(csrfToken, onExpired);
  const {
    turns,
    pending,
    start,
    revision,
    refreshHistory,
    view,
    open,
    question,
    setQuestion,
    submit,
    timeline,
    setAway,
    away,
    latest,
    error,
    conflict,
    editing,
    reply,
    setReply,
    visibleAnswers,
  } = state;
  const composer = useRef<HTMLTextAreaElement>(null);
  function choose(text: string) {
    if (view) setReply(text);
    else setQuestion(text);
    composer.current?.focus();
  }
  return (
    <AppShell
      session={session}
      health={health}
      onExpired={onExpired}
      chat={{
        title: turns[0]?.answer.question,
        pending,
        start,
        history: (show) => (
          <ConversationHistory
            revision={revision}
            onRefresh={refreshHistory}
            selected={view?.id}
            disabled={pending}
            onExpired={onExpired}
            onOpen={({ id, matchVersion: version }) => {
              show();
              open(id, version, true);
            }}
          />
        ),
      }}
    >
      {!view && (
        <WelcomeScreen
          onChoose={choose}
          pending={pending}
          onExpired={onExpired}
        >
          <QuestionComposer
            inputRef={composer}
            initial
            value={question}
            onChange={setQuestion}
            pending={pending}
            onSubmit={() => submit()}
          />
          <p className="hint">
            Use synthetic data only. Your questions are saved in private
            history.
          </p>
        </WelcomeScreen>
      )}
      {view && (
        <div
          className={styles.thread}
          ref={timeline}
          onScroll={(e) => {
            const el = e.currentTarget;
            setAway(el.scrollHeight - el.scrollTop - el.clientHeight > 160);
          }}
        >
          <div className={styles.conversation}>
            {turns.map((turn) => (
              <ConversationTurn
                key={turn.answer.id + "-" + turn.answer.version}
                turn={turn}
                state={state}
              >
                <ReportDownload
                  view={turn.answer}
                  items={visibleAnswers}
                  onExpired={onExpired}
                />
              </ConversationTurn>
            ))}{" "}
          </div>
        </div>
      )}
      {view && away && (
        <div className={styles.jump}>
          <button
            aria-label="Jump to latest"
            title="Jump to latest"
            onClick={latest}
          >
            <ArrowDown size={18} />
          </button>
        </div>
      )}
      <div className={styles.chatControls}>
        {view && (
          <Explore
            compact
            onChoose={
              !editing && view.type !== "UNCONFIRMED" && view.type !== "FAILED"
                ? choose
                : undefined
            }
            pending={pending}
            onExpired={onExpired}
          />
        )}
        {view?.type === "TABLE" && !editing && (
          <FollowUp
            question={view.question}
            onChoose={choose}
            pending={pending}
          />
        )}
        {error && (
          <p role="alert" className="text-red-700">
            {error}
          </p>
        )}
        {conflict && error && view && (
          <Button onClick={() => open(view.id)}>Open latest version</Button>
        )}
        {pending && <p role="status">Loading answer…</p>}
        {view &&
          !editing &&
          view.type !== "UNCONFIRMED" &&
          view.type !== "FAILED" && (
            <QuestionComposer
              inputRef={composer}
              value={reply}
              onChange={setReply}
              pending={pending}
              onSubmit={() => submit(view, "reply")}
            />
          )}
      </div>
    </AppShell>
  );
}
