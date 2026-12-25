import { useEffect, useState } from "react";
import { Account } from "./Account";
type State = "checking" | "available" | "unavailable";
export function App() {
  return <Account footer={<Health />} />;
}

export function Health() {
  const [state, setState] = useState<State>("checking");
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    let active = true;

    async function check() {
      try {
        const response = await fetch("/api/health", {
          signal: AbortSignal.any([
            controller.signal,
            AbortSignal.timeout(5000),
          ]),
          cache: "no-store",
          credentials: "omit",
        });
        const healthy = response.ok && (await response.json())?.status === "UP";
        if (active) setState(healthy ? "available" : "unavailable");
      } catch {
        if (active) setState("unavailable");
      }
    }
    void check();
    const refresh = setInterval(check, 15000);
    return () => {
      active = false;
      clearInterval(refresh);
      controller.abort();
    };
  }, [attempt]);
  const pending = state === "checking";
  const up = state === "available";
  return (
    <div role="status" className={"health " + state}>
      {pending
        ? "Checking connection…"
        : up
          ? "All systems operational"
          : "Server unavailable"}
      {state === "unavailable" && (
        <button
          className="underline"
          onClick={() => {
            setState("checking");
            setAttempt((v) => v + 1);
          }}
        >
          Retry
        </button>
      )}
    </div>
  );
}
