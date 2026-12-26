import styles from "@/app/layout/AppShell.module.css";
import type { useConnectivity } from "@/lib/connectivity/useConnectivity";

const labels = {
  connecting: "Connecting…",
  available: "Connected",
  offline: "Offline",
  unavailable: "Server unavailable",
  reconnecting: "Reconnecting…",
};

export function ConnectionStatus({
  state,
  retry,
}: ReturnType<typeof useConnectivity>) {
  return (
    <div role="status" className={styles.health + " " + (styles[state] ?? "")}>
      {labels[state]}
      {state === "unavailable" && (
        <button className="underline" onClick={retry}>
          Retry
        </button>
      )}
    </div>
  );
}
