import type { Session } from "@/features/account/session.types";
import type { ReactNode } from "react";

export type ShellProps = {
  session?: Session | null;
  accountAction?: ReactNode;
  health?: ReactNode;
  chat?: {
    title?: string;
    pending: boolean;
    start: () => void;
    history: (show: () => void) => ReactNode;
  };
  onExpired: () => void;
  children: ReactNode;
};

export type Panel = "chat" | "team" | "glossary";
