import { Button } from "@/components/ui/button";
import { useTeam } from "@/features/team/hooks/useTeam";
import { roles } from "@/features/team/roles";

export function Team({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const { members, busy, error, refresh, change } = useTeam({
    csrfToken,
    onExpired,
  });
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
