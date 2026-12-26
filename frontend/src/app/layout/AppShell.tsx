import styles from "@/app/layout/AppShell.module.css";
import { Header } from "@/app/layout/Header";
import { type Panel, type ShellProps } from "@/app/layout/layout.types";
import { Sidebar } from "@/app/layout/Sidebar";
import { Glossary } from "@/features/glossary/components/Glossary";
import { Team } from "@/features/team/components/Team";
import { useEffect, useRef, useState } from "react";

export function AppShell({
  session,
  accountAction,
  health,
  chat,
  onExpired,
  children,
}: ShellProps) {
  const [panel, setPanel] = useState<Panel>(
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
        styles.appShell +
        (mobile ? " " + styles.drawerOpen : "") +
        (collapsed ? " " + styles.collapsed : "")
      }
      onKeyDown={(e) => {
        if (e.key === "Escape") dismiss();
      }}
    >
      {mobile && <div className={styles.scrim} onClick={dismiss} />}
      <Sidebar
        {...{
          session,
          chat,
          health,
          accountAction,
          current,
          close,
          dismiss,
          show,
        }}
        onGlossary={() => {
          setOpened(true);
          setPanel("glossary");
          dismiss();
        }}
        onTeam={() => {
          setPanel("team");
          dismiss();
        }}
      />
      <main className={styles.stage} inert={mobile}>
        <Header
          title={title}
          showLogin={session === null}
          showWorkspace={current !== "chat" && !!chat}
          toggle={toggle}
          onWorkspace={show}
          onToggle={() =>
            window.matchMedia?.("(min-width: 768px)").matches
              ? setCollapsed(!collapsed)
              : setMobile(true)
          }
        />
        <div hidden={current !== "chat"} className={styles.chatPane}>
          {children}
        </div>
        {opened && session?.analyst && (
          <div hidden={current !== "glossary"} className={styles.toolPane}>
            <Glossary csrfToken={session.csrfToken} onExpired={onExpired} />
          </div>
        )}
        {current === "team" && session?.administrator && (
          <div className={styles.toolPane}>
            <Team csrfToken={session.csrfToken} onExpired={onExpired} />
          </div>
        )}
      </main>
    </div>
  );
}
