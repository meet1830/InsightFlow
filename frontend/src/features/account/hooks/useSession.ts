import { currentSession } from "@/features/account/api/sessionApi";
import type { Session } from "@/features/account/session.types";
import { useCallback, useEffect, useState } from "react";

const sessionChanges = new BroadcastChannel("insightflow-session");

export function useSession() {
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

  return { session, error, expire, retry: () => setAttempt((n) => n + 1) };
}
