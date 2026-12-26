import {
  QUESTIONS_URL,
  conversationUrl,
  requestConversation,
  versionPath,
  type Submission,
} from "@/features/conversations/api/conversationApi";
import { loadTimeline } from "@/features/conversations/api/loadTimeline";
import { useConversationScroll } from "@/features/conversations/hooks/useConversationScroll";
import {
  type Decision,
  type Version,
} from "@/features/conversations/model/answer.types";
import type { Turn } from "@/features/conversations/model/conversationTree";
import { useEffectEvent, useLayoutEffect, useRef, useState } from "react";

export function useConversation(csrfToken: string, onExpired: () => void) {
  const [revision, setRevision] = useState(0);
  const [question, setQuestion] = useState("");
  const [turns, setTurns] = useState<Turn[]>([]);
  const visibleAnswers = turns.map((turn) => turn.answer);
  const view = visibleAnswers.at(-1);
  const [head, setHead] = useState(0);
  const { timeline, away, setAway, scrollOnOpen, latest } =
    useConversationScroll(turns);
  const [reply, setReply] = useState("");
  const [editing, setEditing] = useState<number>();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [conflict, setConflict] = useState(false);
  const active = useRef<AbortController | null>(null);

  async function request(
    url: string,

    submission?: Submission,
    previous: Turn[] = [],
    matchVersion?: number,
  ) {
    if (active.current) return;
    const controller = new AbortController();
    active.current = controller;
    const { signal } = controller;
    setPending(true);
    setConflict(false);
    setError("");
    try {
      const response = await requestConversation(url, signal, submission);
      if (signal.aborted) return;
      if ("error" in response) {
        setConflict(response.conflict);
        setError(response.error);
        return;
      }
      const data = response.answer;
      const next = await loadTimeline(
        conversationUrl(data.id),
        data,
        previous,
        signal,
      );
      if (signal.aborted) return;
      setReply("");
      setTurns(next);
      setHead(data.latestVersion);
      scrollOnOpen.current =
        matchVersion ||
        (!!submission && url.endsWith("/versions")) ||
        (!submission && !url.includes("?version="));
      setQuestion(data.question);
      setEditing(undefined);
      history.replaceState(null, "", "/?answer=" + encodeURIComponent(data.id));
    } catch (failure) {
      if (
        !signal.aborted &&
        failure instanceof Response &&
        [401, 403].includes(failure.status)
      ) {
        setTurns([]);
        setEditing(undefined);
        setQuestion("");
        setReply("");
        history.replaceState(null, "", "/");
        onExpired();
        return;
      }
      if (!signal.aborted)
        setError(
          submission
            ? "Could not confirm the result. Check history before trying again."
            : "Could not load the answer. Try again.",
        );
    } finally {
      if (!signal.aborted) {
        if (submission) setRevision((value) => value + 1);
        setPending(false);
        active.current = null;
      }
    }
  }
  const restore = useEffectEvent(request);
  // Abort during unmount so a late response cannot rewrite the guest URL.
  useLayoutEffect(() => {
    const id = new URLSearchParams(location.search).get("answer");
    if (id) void restore(conversationUrl(id));
    return () => {
      active.current?.abort();
      active.current = null;
    };
  }, [onExpired]);

  function submit(
    target?: Version,
    action: "edit" | "retry" | "reply" = "edit",
  ) {
    const text =
      action === "retry"
        ? target?.question
        : (action === "reply" ? reply : question).trim();
    if (!text) return;
    const body = {
      ...(target && {
        expectedVersion: head,
        ...(target.version !== head && { baseVersion: target.version }),
      }),
      ...(action === "reply"
        ? { reply: text }
        : action === "edit"
          ? { question: text }
          : {}),
    };
    if (!target) history.replaceState(null, "", "/");
    void request(
      target ? conversationUrl(target.id) + "/versions" : QUESTIONS_URL,
      { body, text, token: csrfToken },
      turns,
    );
  }
  function open(id: string, version?: number, fromHistory = false) {
    void request(
      conversationUrl(id, version),
      undefined,
      version && !fromHistory ? turns : [],
      fromHistory ? version : undefined,
    );
  }
  const busy = view?.type === "UNCONFIRMED" && !!view.progress;

  function beginEdit(answer: Version) {
    setQuestion(answer.question);
    setEditing(answer.version);
  }
  function cancelEdit(answer: Version) {
    setEditing(undefined);
    setQuestion(answer.question);
    setError("");
  }
  function refreshHistory() {
    setRevision((value) => value + 1);
  }
  function start() {
    setQuestion("");
    setReply("");
    setTurns([]);
    setEditing(undefined);
    setError("");
    setAway(false);
    history.replaceState(null, "", "/");
  }
  function cancelInvestigation(view: Version) {
    void request(versionPath(view) + "/cancel", {
      body: {},
      text: view.question,
      token: csrfToken,
    });
  }
  function decide(view: Version, decision: Decision) {
    void request(conversationUrl(view.id) + "/glossary", {
      body: { expectedVersion: view.version, decision },
      text: view.question,
      token: csrfToken,
    });
  }
  return {
    revision,
    refreshHistory,
    question,
    setQuestion,
    turns,
    visibleAnswers,
    view,
    head,
    timeline,
    away,
    setAway,
    latest,
    reply,
    setReply,
    editing,
    beginEdit,
    cancelEdit,
    pending,
    error,

    conflict,
    submit,
    open,
    busy,
    start,
    cancelInvestigation,
    decide,
  };
}

export type ConversationState = ReturnType<typeof useConversation>;
