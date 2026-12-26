import { listMembers, updateMember } from "@/features/team/api/teamApi";
import { roles } from "@/features/team/roles";
import type { Member } from "@/features/team/team.types";
import { useEffect, useEffectEvent, useState } from "react";

export function useTeam({
  csrfToken,
  onExpired,
}: {
  csrfToken: string;
  onExpired: () => void;
}) {
  const [members, setMembers] = useState<Member[]>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  async function refresh() {
    setBusy(true);
    setError("");
    try {
      const list = await listMembers();
      if (!list) return onExpired();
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
      const response = await updateMember(member, action, csrfToken);
      if (response.status === 401 || response.status === 403)
        return onExpired();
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
  return { members, busy, error, refresh, change };
}
