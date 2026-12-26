import styles from "@/app/layout/AppShell.module.css";
import { type Panel, type ShellProps } from "@/app/layout/layout.types";
import { AccountMenu } from "@/features/account/components/AccountMenu";
import {
  BookOpen,
  ChartNoAxesCombined,
  SquarePen,
  Users,
  X,
} from "lucide-react";

type Props = Pick<
  ShellProps,
  "session" | "chat" | "accountAction" | "health"
> & {
  current: Panel;
  close: React.RefObject<HTMLButtonElement | null>;
  dismiss: () => void;
  show: () => void;
  onGlossary: () => void;
  onTeam: () => void;
};

export function Sidebar({
  session,
  chat,
  accountAction,
  health,
  current,
  close,
  dismiss,
  show,
  onGlossary,
  onTeam,
}: Props) {
  return (
    <aside className={styles.drawer} aria-label="Navigation">
      <div className={styles.brand}>
        <ChartNoAxesCombined size={24} />
        InsightFlow
        <button
          ref={close}
          aria-label="Close navigation"
          className="icon-action ml-auto md:hidden"
          onClick={dismiss}
        >
          <X size={18} />
        </button>
      </div>
      <nav>
        {(chat || !session) && (
          <button
            className="nav-row"
            disabled={!chat || chat.pending}
            aria-current={current === "chat" && !chat?.title}
            onClick={() => {
              chat?.start();
              show();
            }}
          >
            <SquarePen size={18} />
            New conversation
          </button>
        )}
        {chat && (
          <button
            className="nav-row"
            aria-current={current === "glossary"}
            onClick={onGlossary}
          >
            <BookOpen size={18} />
            Shared glossary
          </button>
        )}
        {session?.administrator && (
          <button
            className="nav-row"
            aria-current={current === "team"}
            onClick={onTeam}
          >
            <Users size={18} />
            Manage team
          </button>
        )}
      </nav>
      {chat?.history(show)}
      <div className={styles.accountSlot}>
        {health}
        {session ? <AccountMenu session={session} /> : accountAction}
      </div>
    </aside>
  );
}
