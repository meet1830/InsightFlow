import { useCallback, useEffect, useState } from "react";
import { Button } from "@/components/ui/button";

import { Glossary } from "./Glossary";
import { Team } from "./Team";
import { Workspace } from "./Workspace";

const sessionChanges = new BroadcastChannel("insightflow-session");

type Session = {
  id: string;
  email: string;
  administrator: boolean;
  analyst: boolean;
  csrfToken: string;
};

async function currentSession(signal: AbortSignal): Promise<Session | null> {
  const response = await fetch("/api/v1/me", { signal, cache: "no-store" });
  if (response.status === 401) return null;
  if (!response.ok) throw new Error("Session unavailable");
  const data = await response.json();
  if (
    typeof data?.id !== "string" ||
    typeof data.email !== "string" ||
    typeof data.administrator !== "boolean" ||
    typeof data.analyst !== "boolean" ||
    typeof data.csrfToken !== "string"
  ) {
    throw new Error("Invalid session");
  }
  return data;
}

function AnalystViews({
  session,
  onExpired,
}: {
  session: Session;
  onExpired: () => void;
}) {
  const [glossary, setGlossary] = useState(false);
  const [opened, setOpened] = useState(false);
  const props = { csrfToken: session.csrfToken, onExpired };
  return (
    <>
      <nav aria-label="Analyst tools" className="flex gap-2">
        <Button
          className="aria-pressed:ring-2 aria-pressed:ring-offset-2"
          aria-pressed={!glossary}
          onClick={() => setGlossary(false)}
        >
          Workspace
        </Button>
        <Button
          className="aria-pressed:ring-2 aria-pressed:ring-offset-2"
          aria-pressed={glossary}
          onClick={() => {
            setOpened(true);
            setGlossary(true);
          }}
        >
          Shared glossary
        </Button>
      </nav>
      <div hidden={glossary}>
        <Workspace {...props} />
      </div>
      {opened && (
        <div hidden={!glossary}>
          <Glossary {...props} />
        </div>
      )}
    </>
  );
}

export function Account() {
  const [session, setSession] = useState<Session | null>();
  const [error, setError] = useState("");
  const [attempt, setAttempt] = useState(0);

  const expire = useCallback(() => {
    setSession(null);
    setAttempt((n) => n + 1);
  }, []);

  useEffect(() => {
    let controller = new AbortController();
    async function refresh() {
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
          setSession(undefined);
          setError("Could not check your session.");
        }
      }
    }
    if (new URLSearchParams(location.search).get("logout") === "done") {
      window.history.replaceState(null, "", "/");
      sessionChanges.postMessage("logout");
    }
    void refresh();
    window.addEventListener("focus", refresh);
    sessionChanges.addEventListener("message", refresh);
    return () => {
      controller.abort();
      window.removeEventListener("focus", refresh);
      sessionChanges.removeEventListener("message", refresh);
    };
  }, [attempt]);

  const failed = new URLSearchParams(location.search).get("login") === "failed";
  return (
    <section className="mt-12 space-y-4">
      <h1 className="text-3xl font-semibold tracking-tight">Team access</h1>
      {error && <p role="alert">{error}</p>}
      {session === undefined && !error && <p>Checking session…</p>}
      {session === undefined && error && (
        <Button onClick={() => setAttempt((n) => n + 1)}>Check session</Button>
      )}
      {session && (
        <>
          <div>
            <p className="break-all font-medium">{session.email}</p>
            <p className="break-all text-sm text-slate-600">
              Account ID · {session.id}
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            {session.administrator && (
              <span className="rounded-lg bg-blue-50 px-3 py-1 text-blue-900">
                Administrator · Manage users
              </span>
            )}
            {session.analyst && (
              <span className="rounded-lg bg-emerald-50 px-3 py-1 text-emerald-900">
                Analyst · Analyze data
              </span>
            )}
          </div>
          <form action="/api/v1/logout" method="post">
            <input type="hidden" name="_csrf" value={session.csrfToken} />
            <Button type="submit">Sign out</Button>
          </form>
          {session.analyst && (
            <AnalystViews
              key={session.id}
              session={session}
              onExpired={expire}
            />
          )}
          {session.administrator && (
            <Team
              key={session.id}
              csrfToken={session.csrfToken}
              onExpired={expire}
            />
          )}
        </>
      )}
      {session === null && (
        <>
          {failed && (
            <p role="alert">
              Sign-in failed. Check your team access or try again.
            </p>
          )}
          <p>
            New here? Select Register on the Keycloak screen for instant analyst
            access. Use a sample email and a unique password. Emails are
            unverified and visible to team administrators.
          </p>
          <Button asChild>
            <a href="/oauth2/authorization/keycloak">
              Sign in or create account
            </a>
          </Button>
        </>
      )}
    </section>
  );
}
