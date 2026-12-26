import {
  type Connection,
  monitorConnection,
} from "@/lib/connectivity/connectionMonitor";
import { useEffect, useRef, useState } from "react";

export function useConnectivity() {
  const [state, setState] = useState<Connection>("connecting");
  const monitor = useRef<ReturnType<typeof monitorConnection> | null>(null);
  useEffect(() => {
    const current = monitorConnection(setState);
    monitor.current = current;
    return () => current.stop();
  }, []);
  return { state, retry: () => monitor.current?.retry() };
}
