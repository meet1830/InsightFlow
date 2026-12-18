import { Session } from "./features/auth/Session";
import { SystemStatus } from "./components/SystemStatus";
import { ChartNoAxesCombined } from "lucide-react";

export function App() {
  return (
    <main className="mx-auto max-w-6xl px-3 py-6 sm:px-6 sm:py-10">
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
