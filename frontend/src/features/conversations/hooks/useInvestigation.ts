import type { Progress } from "@/features/conversations/model/answer.types";
import { useEffect, useEffectEvent, useState } from "react";

export function useInvestigation(
  path: string,
  initial: Progress,
  refresh: () => void,
) {
  const [progress, setProgress] = useState(initial);
  const [offline, setOffline] = useState(false);
  const reload = useEffectEvent(refresh);
  useEffect(() => {
    let closed = false;
    let retry: number;
    let revision = initial.revision;
    const stream = new EventSource(path + "/events");
    function reconnect() {
      if (closed) return;
      stream.close();
      setOffline(true);
      window.clearTimeout(retry);
      retry = window.setTimeout(() => {
        if (!closed) reload();
      }, 1500);
    }
    stream.onerror = reconnect;
    stream.onmessage = (event) => {
      if (closed) return;
      try {
        const next: Progress = JSON.parse(event.data);
        if (
          !Number.isSafeInteger(next.revision) ||
          typeof next.state !== "string"
        )
          throw new Error();
        if (next.revision <= revision) return;
        revision = next.revision;
        if (["QUEUED", "RUNNING", "CANCELLING"].includes(next.state))
          setProgress(next);
        else {
          stream.close();
          reload();
        }
      } catch {
        reconnect();
      }
    };
    return () => {
      closed = true;
      window.clearTimeout(retry);
      stream.close();
    };
  }, [path, initial.revision]);
  return { progress, offline };
}
