import { useState } from "react";
import { Button } from "@/components/ui/button";

type Member = {
  id: string;
  email: string;
  administrator: boolean;
  analyst: boolean;
  signedInBefore: boolean;
  removable: boolean;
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
  const [email, setEmail] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function request(url: string, options?: RequestInit) {
    const response = await fetch(url, {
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
            typeof m.signedInBefore === "boolean" &&
            typeof m.removable === "boolean",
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

  async function change(member?: Member) {
    if (
      member &&
      !window.confirm(
        "Remove " +
          member.email +
          "? They will lose all access (" +
          roles(member) +
          ").",
      )
    )
      return;
    setBusy(true);
    setError("");
    try {
      const response = await request(
        member ? endpoint + "/" + encodeURIComponent(member.id) : endpoint,
        {
          method: member ? "DELETE" : "POST",
          headers: {
            "X-CSRF-TOKEN": csrfToken,
            "Content-Type": "application/json",
          },
          body: member ? undefined : JSON.stringify({ email: email.trim() }),
        },
      );
      if (!response) return;
      if (!member && response.status === 409) {
        setError("This email already belongs to a team member.");
        return;
      }
      if (response.status === 400) {
        setError("Enter a valid email address.");
        return;
      }
      if (response.status !== (member ? 204 : 201)) throw new Error();
      if (!member) setEmail("");
      await refresh();
    } catch {
      setError(
        "Could not confirm the change. Refresh the team before retrying.",
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="space-y-4 border-t pt-5" aria-busy={busy}>
      <Button disabled={busy} onClick={() => void refresh()}>
        {members ? "Refresh team" : "Manage team"}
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
          <form
            className="flex flex-wrap items-end gap-2"
            onSubmit={(event) => {
              event.preventDefault();
              void change();
            }}
          >
            <label className="grow text-sm font-medium">
              Analyst email
              <input
                type="email"
                required
                maxLength={254}
                value={email}
                disabled={busy}
                onChange={(e) => setEmail(e.target.value)}
                className="mt-1 block w-full rounded-lg border bg-white p-2"
              />
            </label>
            <Button disabled={busy}>Add analyst</Button>
          </form>
          <ul className="divide-y rounded-xl border bg-white px-4">
            {members.map((member) => (
              <li
                key={member.id}
                className="flex flex-wrap items-center justify-between gap-3 py-4"
              >
                <div className="min-w-0">
                  <p className="break-all font-medium">{member.email}</p>
                  <p className="text-sm text-slate-600">
                    {roles(member)} ·{" "}
                    {member.signedInBefore
                      ? "Has signed in"
                      : "Awaiting first sign-in"}
                  </p>
                </div>
                {member.removable && (
                  <Button
                    disabled={busy}
                    className="bg-red-700 hover:bg-red-800"
                    aria-label={"Remove " + member.email}
                    onClick={() => void change(member)}
                  >
                    Remove
                  </Button>
                )}
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
