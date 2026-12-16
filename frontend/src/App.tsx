import { Session } from "./features/auth/Session";
import { SystemStatus } from "./components/SystemStatus";
import { ChartNoAxesCombined } from "lucide-react";

export function App() {
  return (
    <main className="mx-auto max-w-2xl px-5 py-10 sm:py-20">
      <header className="flex items-center gap-3 text-xl font-bold tracking-tight">
        <span className="rounded-xl bg-primary p-2 text-white">
          <ChartNoAxesCombined aria-hidden />
        </span>
        InsightFlow
      </header>
      <Session />
      <SystemStatus />
    </main>
  );
}
