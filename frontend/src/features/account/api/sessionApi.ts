import type { Session } from "@/features/account/session.types";
import { apiFetch } from "@/lib/http/apiFetch";

export async function currentSession(
  signal: AbortSignal,
): Promise<Session | null> {
  const response = await apiFetch("/api/v1/me", { signal, cache: "no-store" });
  if (response.status === 401) return null;
  if (!response.ok) throw new Error("Session unavailable");
  const data = await response.json();
  if (
    typeof data?.id !== "string" ||
    (data.displayName != null && typeof data.displayName !== "string") ||
    typeof data.email !== "string" ||
    typeof data.administrator !== "boolean" ||
    typeof data.analyst !== "boolean" ||
    typeof data.csrfToken !== "string"
  ) {
    throw new Error("Invalid session");
  }
  return data;
}
