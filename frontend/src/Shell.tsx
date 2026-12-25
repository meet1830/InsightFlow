import { useEffect, useRef, useState, type ReactNode } from "react";
import {
  ArrowLeft,
  BookOpen,
  ChartNoAxesCombined,
  Ellipsis,
  LogOut,
  Monitor,
  Moon,
  PanelLeft,
  SquarePen,
  Sun,
  Users,
  X,
  Copy,
  Check,
} from "lucide-react";
import type { Session } from "./Account";
import { Glossary } from "./Glossary";
import { Team } from "./Team";

function Theme() {
  const [theme, setTheme] = useState(() => {
    try {
      return localStorage.getItem("appearance") || "system";
    } catch {
      return "system";
    }
  });
  useEffect(() => {
    const media = window.matchMedia?.("(prefers-color-scheme: dark)");
    function apply() {
      document.documentElement.dataset.theme =
        theme === "system" ? (media?.matches ? "dark" : "light") : theme;
    }
    apply();
    media?.addEventListener("change", apply);
    return () => media?.removeEventListener("change", apply);
  }, [theme]);
  return (
    <label className="theme-picker" title="Appearance">
      {theme === "system" ? (
        <Monitor size={17} />
      ) : theme === "dark" ? (
        <Moon size={17} />
      ) : (
        <Sun size={17} />
      )}
      <select
        aria-label="Appearance"
        value={theme}
        onChange={(e) => {
          setTheme(e.target.value);
          try {
            localStorage.setItem("appearance", e.target.value);
          } catch {
            /* Use the in-memory preference when storage is blocked. */
          }
        }}
      >
        <option value="system">System</option>
        <option value="light">Light</option>
        <option value="dark">Dark</option>
      </select>
    </label>
  );
}

function Profile({ session }: { session: Session }) {
  const [open, setOpen] = useState(false);
  const [copied, setCopied] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const root = useRef<HTMLDivElement>(null);
  const name = session.displayName?.trim() || "Account";
  useEffect(() => {
    if (!open) return;
    function outside(e: Event) {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    }
    document.addEventListener("pointerdown", outside);
    document.addEventListener("focusin", outside);
    return () => {
      document.removeEventListener("pointerdown", outside);
      document.removeEventListener("focusin", outside);
    };
  }, [open]);
  return (
    <div
      className="relative"
      ref={root}
      onKeyDown={(e) => {
        if (open && e.key === "Escape") {
          e.stopPropagation();
          setOpen(false);
          trigger.current?.focus();
        }
      }}
    >
      <button
        ref={trigger}
        className="nav-row"
        aria-expanded={open}
        onClick={() => {
          setOpen(!open);
          setCopied(false);
        }}
      >
        <span className="avatar" aria-hidden>
          {name
            .split(/\s+/)
            .slice(0, 2)
            .map((word) => word[0])
            .join("")
            .toUpperCase()}
        </span>
        <span className="truncate font-medium">{name}</span>
        <Ellipsis size={18} className="ml-auto" />
      </button>
      {open && (
        <section aria-label="Profile" className="profile">
          <strong>{name}</strong>
          <p>{session.email}</p>
          <p className="mt-4 text-xs">Account ID</p>
          <div className="flex items-center gap-2 text-xs">
            <span className="select-all">{session.id}</span>
            <button
              aria-label={copied ? "Copied" : "Copy account ID"}
              onClick={async () => {
                try {
                  await navigator.clipboard.writeText(session.id);
                  setCopied(true);
                } catch {
                  setCopied(false);
                }
              }}
            >
              {copied ? <Check size={16} /> : <Copy size={16} />}
            </button>
          </div>
          <div className="role-list my-4 flex flex-wrap gap-2 text-xs">
            {session.analyst && <span>Analyst</span>}
            {session.administrator && <span>Administrator</span>}
          </div>
          <form action="/api/v1/logout" method="post">
            <input type="hidden" name="_csrf" value={session.csrfToken} />
            <button className="nav-row">
              <LogOut size={16} />
              Sign out
            </button>
          </form>
        </section>
      )}
    </div>
  );
}

export function Welcome({ children }: { children: ReactNode }) {
  return (
    <section className="welcome">
      <ChartNoAxesCombined size={34} className="mx-auto text-primary" />
      <h1>What would you like to analyze?</h1>
      {children}
    </section>
  );
}

type Props = {
  session?: Session | null;
  accountAction?: ReactNode;
  footer?: ReactNode;
  chat?: {
    title?: string;
    pending: boolean;
    start: () => void;
    history: React.ConsumerProps<() => void>["children"];
  };
  onExpired: () => void;
  children: ReactNode;
};
export function Shell({
  session,
  accountAction,
  footer,
  chat,
  onExpired,
  children,
}: Props) {
  const [panel, setPanel] = useState<"chat" | "glossary" | "team">(
    chat || !session?.administrator ? "chat" : "team",
  );
  const [opened, setOpened] = useState(false);
  const [mobile, setMobile] = useState(false);
  const [collapsed, setCollapsed] = useState(false);
  const toggle = useRef<HTMLButtonElement>(null);
  const close = useRef<HTMLButtonElement>(null);
  const current = panel === "team" && !session?.administrator ? "chat" : panel;
  const title =
    current === "team"
      ? "Manage team"
      : current === "glossary"
        ? "Shared glossary"
        : chat?.title || "New conversation";
  function dismiss() {
    if (mobile) {
      setMobile(false);
      requestAnimationFrame(() => toggle.current?.focus());
    }
  }
  function show() {
    setPanel("chat");
    dismiss();
  }
  useEffect(() => {
    const desktop = window.matchMedia?.("(min-width: 768px)");
    function reset() {
      setMobile(false);
    }
    desktop?.addEventListener("change", reset);
    return () => desktop?.removeEventListener("change", reset);
  }, []);
  useEffect(() => {
    if (mobile) close.current?.focus();
  }, [mobile]);
  return (
    <div
      className={
        "app-shell" +
        (mobile ? " drawer-open" : "") +
        (collapsed ? " collapsed" : "")
      }
      onKeyDown={(e) => {
        if (e.key === "Escape") dismiss();
      }}
    >
      {mobile && <div className="scrim" onClick={dismiss} />}
      <aside className="drawer" aria-label="Navigation">
        <div className="brand">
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
              onClick={() => {
                setOpened(true);
                setPanel("glossary");
                dismiss();
              }}
            >
              <BookOpen size={18} />
              Shared glossary
            </button>
          )}
          {session?.administrator && (
            <button
              className="nav-row"
              aria-current={current === "team"}
              onClick={() => {
                setPanel("team");
                dismiss();
              }}
            >
              <Users size={18} />
              Manage team
            </button>
          )}
        </nav>
        {chat?.history(show)}
        <div className="account-slot">
          {session ? <Profile session={session} /> : accountAction}
        </div>
      </aside>
      <main className="stage" inert={mobile}>
        <header className="topbar">
          <button
            ref={toggle}
            className="icon-action"
            title="Toggle navigation"
            aria-label="Toggle navigation"
            onClick={() =>
              window.matchMedia?.("(min-width: 768px)").matches
                ? setCollapsed(!collapsed)
                : setMobile(true)
            }
          >
            <PanelLeft size={19} />
          </button>
          {current !== "chat" && chat && (
            <button
              className="icon-action"
              title="Workspace"
              aria-label="Workspace"
              onClick={show}
            >
              <ArrowLeft size={18} />
            </button>
          )}
          <h2 className="min-w-0 truncate text-sm font-medium" title={title}>
            {title}
          </h2>
          <Theme />
          {session === null && (
            <button
              className="mobile-login"
              onClick={() => location.assign("/oauth2/authorization/keycloak")}
            >
              Sign in
            </button>
          )}
        </header>
        <div hidden={current !== "chat"} className="chat-pane">
          {children}
        </div>
        {opened && session?.analyst && (
          <div hidden={current !== "glossary"} className="tool-pane">
            <Glossary csrfToken={session.csrfToken} onExpired={onExpired} />
          </div>
        )}
        {current === "team" && session?.administrator && (
          <div className="tool-pane">
            <Team csrfToken={session.csrfToken} onExpired={onExpired} />
          </div>
        )}
        <footer>{footer}</footer>
      </main>
    </div>
  );
}
