import type { Member } from "@/features/team/team.types";

export function roles(member: Member) {
  return [member.administrator && "Administrator", member.analyst && "Analyst"]
    .filter(Boolean)
    .join(" · ");
}
