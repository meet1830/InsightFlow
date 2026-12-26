const apiEvents = new EventTarget();

// Report transport outcomes only. Callers still own the response and any error.
export async function apiFetch(url: string, options: RequestInit) {
  let response: Response;
  try {
    response = await fetch(url, options);
  } catch (error) {
    if (
      !options.signal?.aborted ||
      options.signal.reason?.name === "TimeoutError"
    )
      apiEvents.dispatchEvent(new Event("unreachable"));
    throw error;
  }
  if (!options.signal?.aborted) {
    // Spring also uses 503 for individual operations. Proxy outages return
    // unstructured error pages instead of an application JSON response.
    const gatewayFailure =
      [502, 503, 504].includes(response.status) &&
      !response.headers.get("content-type")?.includes("json");
    apiEvents.dispatchEvent(
      new Event(gatewayFailure ? "unreachable" : "reachable"),
    );
  }
  return response;
}

export type Connection =
  "connecting" | "available" | "offline" | "unavailable" | "reconnecting";

export function monitorConnection(update: React.Dispatch<Connection>) {
  let state: Connection = "connecting";
  let delay = 5000;
  let timer: number | undefined;
  let probe: AbortController | undefined;
  let stopped = false;

  function cancel() {
    window.clearTimeout(timer);
    probe?.abort();
    probe = undefined;
  }
  function show(next: Connection) {
    state = next;
    update(next);
  }
  function connected() {
    if (state === "offline") return;
    const recovering = state === "unavailable" || state === "reconnecting";
    cancel();
    delay = 5000;
    show("available");
    if (recovering) window.dispatchEvent(new Event("insightflow-recovered"));
  }
  function unavailable() {
    // A burst of failing requests must not postpone an existing retry.
    if (state === "offline" || state === "unavailable") return;
    cancel();
    show("unavailable");
    if (!document.hidden) {
      timer = window.setTimeout(check, delay);
      delay = Math.min(delay * 2, 60000);
    }
  }
  async function check() {
    if (stopped || document.hidden || state === "offline" || probe) return;
    window.clearTimeout(timer);
    if (state !== "connecting") show("reconnecting");
    const controller = new AbortController();
    probe = controller;
    let up = false;
    try {
      const response = await fetch("/api/health", {
        cache: "no-store",
        credentials: "omit",
        signal: AbortSignal.any([controller.signal, AbortSignal.timeout(5000)]),
      });
      up = response.ok && (await response.json())?.status === "UP";
    } catch {
      // A timeout, malformed body or network failure needs the same recovery.
    }
    if (controller.signal.aborted) return;
    if (up) connected();
    else unavailable();
  }
  function offline() {
    cancel();
    show("offline");
  }
  function online() {
    if (state === "available") return;
    if (state === "offline") show("unavailable");
    void check();
  }
  function visibility() {
    if (document.hidden) cancel();
    else if (state !== "available" && state !== "offline") void check();
  }
  apiEvents.addEventListener("reachable", connected);
  apiEvents.addEventListener("unreachable", unavailable);
  window.addEventListener("offline", offline);
  window.addEventListener("online", online);
  document.addEventListener("visibilitychange", visibility);
  if (!navigator.onLine) offline();
  else
    queueMicrotask(() => {
      if (state === "connecting") void check();
    });
  return {
    retry: check,
    stop() {
      stopped = true;
      cancel();
      apiEvents.removeEventListener("reachable", connected);
      apiEvents.removeEventListener("unreachable", unavailable);
      window.removeEventListener("offline", offline);
      window.removeEventListener("online", online);
      document.removeEventListener("visibilitychange", visibility);
    },
  };
}
