export const apiEvents = new EventTarget();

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
