export class ApiError extends Error {
  readonly status: number;
  readonly requestId: string | null;

  constructor(response: Response) {
    super(`Request failed with status ${response.status}`);
    this.status = response.status;
    this.requestId = response.headers.get("X-Request-Id");
  }
}

export async function get(path: string): Promise<unknown> {
  const response = await fetch("/api/v1/" + path, {
    cache: "no-store",
    signal: AbortSignal.timeout(8000),
  });
  if (!response.ok) throw new ApiError(response);
  return response.json();
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}
