import { apiFetch } from "./connectivity";
import { useState, useEffect, useEffectEvent } from "react";
import { Button } from "@/components/ui/button";

type Member = {
  id: string;
  email: string;
  administrator: boolean;
  analyst: boolean;
  self: boolean;
};

function roles(member: Member) {
  return [member.administrator && "Administrator", member.analyst && "Analyst"]
    .filter(Boolean)
    .join(" · ");
}

const endpoint = "/api/v1/team";

export function Team({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const [members, setMembers] = useState<Member[]>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function request(url: string, options?: RequestInit) {
    const response = await apiFetch(url, {
      cache: "no-store",
      signal: AbortSignal.timeout(8000),
      ...options,
    });
    if (response.status === 401 || response.status === 403) {
      onExpired();
      return;
    }
    return response;
  }

  async function refresh() {
    setBusy(true);
    setError("");
    try {
      const response = await request(endpoint);
      if (!response) return;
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
      setMembers(list);
    } catch {
      setMembers(undefined);
      setError("Could not load the team. Try again.");
    } finally {
      setBusy(false);
    }
  }

  async function change(
    member: Member,
    action: "promote" | "demote" | "remove",
  ) {
    const warnings = {
      promote:
        "Make this account an administrator? They will see member emails and can promote, demote or remove other users. Confirm the account ID independently.",
      demote:
        "Remove administrator access? Analyst access and private work will be preserved.",
      remove:
        "Remove this account? All access will end and signing in again will be blocked.",
    };
    if (
      !window.confirm(
        `${warnings[action]}\n\n${member.email} · ${roles(member)}\n${member.id}`,
      )
    )
      return;
    setBusy(true);
    setError("");
    try {
      const path = endpoint + "/" + encodeURIComponent(member.id);
      const response = await request(
        action === "remove" ? path : path + "/admin",
        {
          method: action === "promote" ? "PUT" : "DELETE",
          headers: { "X-CSRF-TOKEN": csrfToken },
        },
      );
      if (!response) return;
      if (response.status !== 204) throw new Error();
      await refresh();
    } catch {
      setError(
        "Could not confirm the change. Refresh the team before retrying.",
      );
    } finally {
      setBusy(false);
    }
  }

  const load = useEffectEvent(refresh);
  useEffect(() => {
    void load();
  }, []);
  return (
    <section className="space-y-4" aria-busy={busy}>
      <Button disabled={busy} onClick={() => void refresh()}>
        Refresh team
      </Button>
      {error && (
        <p role="alert" className="text-red-700">
          {error}
        </p>
      )}
      {members && (
        <>
          <h2 className="text-xl font-semibold">
            Team members ({members.length})
          </h2>
          <p className="text-sm text-slate-600">
            Emails are unverified. Check the account ID before granting
            administrator access.
          </p>
          {members.length === 0 && <p>No other members yet.</p>}
          <ul className="divide-y rounded-xl border bg-white px-4">
            {members.map((member) => (
              <li
                key={member.id}
                className="flex flex-wrap items-center justify-between gap-3 py-4"
              >
                <div className="min-w-0">
                  <p className="break-all font-medium">{member.email}</p>
                  <p className="text-sm text-slate-600">
                    {roles(member)}
                    {member.self && " · You"}
                  </p>
                  <p className="break-all text-xs text-slate-500">
                    {member.id}
                  </p>
                </div>
                {!member.self && (
                  <div className="flex flex-wrap gap-2">
                    <Button
                      disabled={busy}
                      aria-label={
                        (member.administrator
                          ? "Remove admin access for "
                          : "Make admin ") + member.email
                      }
                      onClick={() =>
                        void change(
                          member,
                          member.administrator ? "demote" : "promote",
                        )
                      }
                    >
                      {member.administrator
                        ? "Remove admin access"
                        : "Make admin"}
                    </Button>
                    <Button
                      disabled={busy}
                      className="bg-red-700 hover:bg-red-800"
                      aria-label={"Remove " + member.email}
                      onClick={() => void change(member, "remove")}
                    >
                      Remove
                    </Button>
                  </div>
                )}
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
