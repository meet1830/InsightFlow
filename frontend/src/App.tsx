import { useEffect, useRef, useState } from "react";
import { Account } from "./Account";
import { monitorConnection, type Connection } from "./connectivity";

const labels = {
  connecting: "Connecting…",
  available: "Connected",
  offline: "Offline",
  unavailable: "Server unavailable",
  reconnecting: "Reconnecting…",
};

export function useConnection() {
  const [state, setState] = useState<Connection>("connecting");
  const monitor = useRef<ReturnType<typeof monitorConnection> | null>(null);
  useEffect(() => {
    const current = monitorConnection(setState);
    monitor.current = current;
    return () => current.stop();
  }, []);
  return (
    <div role="status" className={"health " + state}>
      {labels[state]}
      {state === "unavailable" && (
        <button className="underline" onClick={() => monitor.current?.retry()}>
          Retry
        </button>
      )}
    </div>
  );
}

export function App() {
  const health = useConnection();
  return <Account health={health} />;
}
