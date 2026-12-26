import type { Member } from "@/features/team/team.types";
import { apiFetch } from "@/lib/http/apiFetch";

const TEAM_URL = "/api/v1/team";

async function request(url: string, options?: RequestInit) {
  const response = await apiFetch(url, {
    cache: "no-store",
    signal: AbortSignal.timeout(8000),
    ...options,
  });
  return response;
}

export async function listMembers() {
  const response = await request(TEAM_URL);
  if (response.status === 401 || response.status === 403) return;
  if (!response.ok) throw new Error();
  const list = await response.json();
  if (
    !Array.isArray(list) ||
    !list.every(
      (m) =>
        typeof m?.id === "string" &&
        typeof m.email === "string" &&
        typeof m.administrator === "boolean" &&
        typeof m.analyst === "boolean" &&
        typeof m.self === "boolean",
    )
  )
    throw new Error();
  return list as Member[];
}

export async function updateMember(
  member: Member,
  action: "promote" | "demote" | "remove",
  csrfToken: string,
) {
  const path = TEAM_URL + "/" + encodeURIComponent(member.id);
  const response = await request(action === "remove" ? path : path + "/admin", {
    method: action === "promote" ? "PUT" : "DELETE",
    headers: { "X-CSRF-TOKEN": csrfToken },
  });
  return response;
}
