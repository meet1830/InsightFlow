import type { Version } from "@/features/conversations/model/answer.types";
import { validVersion } from "@/features/conversations/model/answerValidation";
import { apiFetch } from "@/lib/http/apiFetch";

export const QUESTIONS_URL = "/api/v1/questions";

export type Submission = { body: object; text: string; token: string };
export function conversationUrl(id: string, version?: number) {
  return (
    QUESTIONS_URL +
    "/" +
    encodeURIComponent(id) +
    (version ? "?version=" + version : "")
  );
}

type ConversationResponse =
  { answer: Version } | { error: string; conflict: boolean };
export async function requestConversation(
  url: string,
  signal: AbortSignal,
  submission?: Submission,
): Promise<ConversationResponse> {
  const response = await apiFetch(url, {
    cache: "no-store",
    signal,
    ...(submission && {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-CSRF-TOKEN": submission.token,
      },
      body: JSON.stringify(submission.body),
    }),
  });
  if (response.status === 401 || response.status === 403) throw response;
  let data = await response.json();
  if (!response.ok) {
    // A failed analysis can still have a persisted, addressable version.
    if (submission && typeof data.conversationId === "string") {
      data = {
        type: "FAILED",
        id: data.conversationId,
        version: data.version,
        latestVersion: data.version,
        question: submission.text,
        detail: data.detail,
      };
    } else {
      const message =
        typeof data.detail === "string" ? data.detail : "Request failed.";
      const reference = data.requestId ? " Request ID " + data.requestId : "";
      return {
        conflict: response.status === 409,
        error:
          response.status === 404
            ? "This answer is unavailable."
            : message + reference,
      };
    }
  }
  if (!validVersion(data)) throw new Error();
  return { answer: data };
}

export function versionPath(view: Version) {
  return conversationUrl(view.id) + "/versions/" + view.version;
}

export async function readVersion(
  id: string,
  version: number,
  signal: AbortSignal | undefined,
  onExpired: () => void,
) {
  const response = await apiFetch(conversationUrl(id, version), {
    cache: "no-store",
    signal,
  });
  if (response.status === 401 || response.status === 403) {
    onExpired();
    throw new Error();
  }
  if (!response.ok) throw new Error();
  const item: Version = await response.json();
  if (!validVersion(item) || item.id !== id || item.version !== version)
    throw new Error();
  return item;
}
