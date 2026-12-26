import { apiFetch } from "./connectivity";
import { useCallback, useEffect, useState } from "react";
import { Button } from "@/components/ui/button";

import { Shell, Welcome } from "./Shell";
import { Workspace } from "./Workspace";

const sessionChanges = new BroadcastChannel("insightflow-session");

export type Session = {
  displayName?: string;
  id: string;
  email: string;
  administrator: boolean;
  analyst: boolean;
  csrfToken: string;
};

async function currentSession(signal: AbortSignal): Promise<Session | null> {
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

export function Account({ health }: { health?: React.ReactNode }) {
  const [session, setSession] = useState<Session | null>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);

  const expire = useCallback(() => {
    setSession(null);
    setAttempt((n) => n + 1);
  }, []);

  useEffect(() => {
    let controller = new AbortController();
    let retryOnRecovery = false;
    async function refresh(automatic = false) {
      retryOnRecovery = false;
      controller.abort();
      controller = new AbortController();
      const signal = controller.signal;
      try {
        const current = await currentSession(
          AbortSignal.any([signal, AbortSignal.timeout(5000)]),
        );
        if (!signal.aborted) {
          setSession(current);
          setError("");
        }
      } catch {
        if (!signal.aborted) {
          retryOnRecovery = !automatic;
          setError("Could not check your session.");
        }
      }
    }
    if (new URLSearchParams(location.search).get("logout") === "done") {
      window.history.replaceState(null, "", "/");
      sessionChanges.postMessage("logout");
    }
    const recheck = () => void refresh();
    const recover = () => {
      if (retryOnRecovery) void refresh(true);
    };
    const logout = () => {
      setSession(undefined);
      recheck();
    };
    recheck();
    window.addEventListener("insightflow-recovered", recover);
    window.addEventListener("focus", recheck);
    sessionChanges.addEventListener("message", logout);
    return () => {
      controller.abort();
      window.removeEventListener("insightflow-recovered", recover);
      window.removeEventListener("focus", recheck);
      sessionChanges.removeEventListener("message", logout);
    };
  }, [attempt]);

  const failed = new URLSearchParams(location.search).get("login") === "failed";
  return (
    <>
      {session?.analyst && (
        <div hidden={!!error} inert={!!error}>
          <Workspace
            key={session.id}
            session={session}
            csrfToken={session.csrfToken}
            onExpired={expire}
            health={health}
          />
        </div>
      )}
      {(!session?.analyst || error) && (
        <Shell
          key={error ? "unverified" : (session?.id ?? "guest")}
          session={error ? undefined : session}
          health={health}
          onExpired={expire}
          accountAction={
            session === null && !error ? (
              <Button asChild>
                <a href="/oauth2/authorization/keycloak">
                  Sign in or create account
                </a>
              </Button>
            ) : error ? (
              <Button onClick={() => setAttempt((n) => n + 1)}>
                Check session
              </Button>
            ) : (
              <span>Checking session…</span>
            )
          }
        >
          <Welcome>
            <textarea
              disabled
              rows={1}
              className="composer"
              aria-label="Ask a question"
              placeholder="Sign in or register to start chatting"
            />
            {error && <p role="alert">{error}</p>}
            {session === null && !error && (
              <>
                {failed && (
                  <p role="alert">
                    Sign-in failed. Check your team access or try again.
                  </p>
                )}
                <p className="hint">
                  Register with a sample email and a unique password. Unverified
                  emails are visible to team administrators.
                </p>
              </>
            )}
          </Welcome>
        </Shell>
      )}
    </>
  );
}
