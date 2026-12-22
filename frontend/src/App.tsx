import { useEffect, useState } from "react";
import {
  ChartNoAxesCombined,
  CircleCheck,
  CircleAlert,
  RefreshCw,
  LoaderCircle,
} from "lucide-react";
import { Button } from "@/components/ui/button";

import { Account } from "./Account";

type State = "checking" | "available" | "unavailable";
export function App() {
  return (
    <main className="mx-auto max-w-5xl px-5 py-10 sm:py-20">
      <header className="flex items-center gap-3 text-xl font-bold tracking-tight">
        <span className="rounded-xl bg-primary p-2 text-white">
          <ChartNoAxesCombined aria-hidden />
        </span>
        InsightFlow
      </header>
      <Account />
      <Health />
    </main>
  );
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
    <>
      <h2 className="mt-16 text-xl font-semibold tracking-tight">
        System status
      </h2>
      <section className="mt-7 rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-4 p-6">
          <div>
            <h2 className="font-semibold">Backend API</h2>
            <code className="text-sm text-slate-500">/api/health</code>
          </div>
          <div role="status" className="text-sm font-medium">
            {pending ? (
              <span className="flex gap-2">
                <LoaderCircle className="animate-spin" size={18} />
                Checking connection…
              </span>
            ) : up ? (
              <span className="flex gap-2 text-emerald-700">
                <CircleCheck size={18} />
                Available
              </span>
            ) : (
              <span className="flex gap-2 text-red-700">
                <CircleAlert size={18} />
                Unavailable
              </span>
            )}
          </div>
        </div>
        <div className="flex flex-wrap items-center justify-between gap-4 border-t border-slate-100 p-6">
          <p className="text-sm text-slate-600">
            Checks automatically every 15 seconds.
          </p>
          <Button
            disabled={pending}
            onClick={() => {
              setState("checking");
              setAttempt((v) => v + 1);
            }}
          >
            <RefreshCw size={16} />
            {state === "unavailable" ? "Retry" : "Check now"}
          </Button>
        </div>
      </section>
    </>
  );
}
